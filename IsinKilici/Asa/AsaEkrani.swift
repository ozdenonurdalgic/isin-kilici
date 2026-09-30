import SwiftUI

struct AsaEkrani: View {
    @ObservedObject var asa: Asa
    @Environment(\.scenePhase) private var sahne

    var body: some View {
        GeometryReader { g in
            let asaBoyu = g.size.height * 0.46
            let uc = CGPoint(x: g.size.width / 2, y: g.size.height - 30 - asaBoyu)
            ZStack(alignment: .bottom) {
                Color.black.ignoresSafeArea()
                if asa.isikAcik {
                    RadialGradient(colors: [Color(red: 1, green: 0.96, blue: 0.85).opacity(0.55), .clear],
                                   center: UnitPoint(x: 0.5, y: uc.y / g.size.height),
                                   startRadius: 0, endRadius: g.size.height * 0.7)
                        .ignoresSafeArea()
                        .transition(.opacity)
                }

                TimelineView(.animation) { zaman in
                    Canvas { ctx, boyut in
                        BuyuCizimi(asa: asa, zaman: zaman.date, uc: uc, boyut: boyut).ciz(&ctx)
                    }
                }
                .allowsHitTesting(false)

                AsaSekli()
                    .fill(LinearGradient(colors: [Color(red: 0.22, green: 0.12, blue: 0.06),
                                                  Color(red: 0.55, green: 0.36, blue: 0.2),
                                                  Color(red: 0.25, green: 0.14, blue: 0.07)],
                                         startPoint: .leading, endPoint: .trailing))
                    .overlay(AsaHalkalari().fill(Color.black.opacity(0.45)))
                    .frame(width: 36, height: asaBoyu)
                    .padding(.bottom, 30)

                ust
                    .frame(maxHeight: .infinity, alignment: .top)
                    .padding(.top, 60)
            }
            .animation(.easeInOut(duration: 0.4), value: asa.isikAcik)
        }
        .onAppear { asa.baslat() }
        .onDisappear { asa.durdur() }
        .onChange(of: sahne) { _, yeni in
            if yeni == .background { asa.durdur() } else if yeni == .active { asa.baslat() }
        }
    }

    @ViewBuilder private var ust: some View {
        VStack(spacing: 10) {
            BuyuCipleri { asa.hazirla($0) }
            Group {
                switch asa.evre {
                case .hazir(let b):
                    Text(b.ad + "!").font(.system(size: 34, weight: .bold, design: .serif)).foregroundStyle(b.renk)
                    Text(b.ipucu).font(.subheadline).foregroundStyle(.white.opacity(0.8))
                case .etki(let b, _):
                    Text(b.ad).font(.system(size: 28, weight: .semibold, design: .serif))
                        .foregroundStyle(b.renk.opacity(0.7))
                case .bos:
                    Text(asa.dinliyor ? "Büyünün adını söyle" : "Bir büyü seç")
                        .font(.system(size: 20, design: .serif)).foregroundStyle(.white.opacity(0.55))
                }
            }
            .multilineTextAlignment(.center)
            VStack(spacing: 2) {
                if let hata = asa.dinlemeHatasi {
                    Text(hata).foregroundStyle(.orange.opacity(0.8))
                } else if asa.dinliyor {
                    Text("🎙 dinliyor").foregroundStyle(.green.opacity(0.7))
                }
                if !asa.duyulanMetin.isEmpty {
                    Text("“\(asa.duyulanMetin.suffix(40))”").foregroundStyle(.white.opacity(0.45))
                }
            }
            .font(.caption2.monospaced())
        }
        .padding(.horizontal, 16)
    }
}

private struct BuyuCipleri: View {
    let sec: (Buyu) -> Void
    private let sutunlar = [GridItem(.adaptive(minimum: 86), spacing: 8)]

    var body: some View {
        LazyVGrid(columns: sutunlar, spacing: 8) {
            ForEach(Buyu.allCases) { b in
                Button { sec(b) } label: {
                    Text(b.kisaAd)
                        .font(.caption.bold())
                        .lineLimit(1)
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 6)
                        .background(Capsule().stroke(b.renk.opacity(0.7)))
                        .foregroundStyle(b.renk)
                }
            }
        }
    }
}

/// Uca doğru incelen tahta asa; altta kalın kabza ve topuz.
private struct AsaSekli: Shape {
    func path(in r: CGRect) -> Path {
        var p = Path()
        let w = r.width, h = r.height, cx = r.midX
        let kabzaUst = h * 0.68
        p.move(to: CGPoint(x: cx - 3, y: 0))
        p.addLine(to: CGPoint(x: cx + 3, y: 0))
        p.addLine(to: CGPoint(x: cx + w * 0.22, y: kabzaUst))
        p.addQuadCurve(to: CGPoint(x: cx + w * 0.34, y: kabzaUst + 10), control: CGPoint(x: cx + w * 0.34, y: kabzaUst))
        p.addLine(to: CGPoint(x: cx + w * 0.3, y: h - 22))
        p.addQuadCurve(to: CGPoint(x: cx, y: h), control: CGPoint(x: cx + w * 0.55, y: h))
        p.addQuadCurve(to: CGPoint(x: cx - w * 0.3, y: h - 22), control: CGPoint(x: cx - w * 0.55, y: h))
        p.addLine(to: CGPoint(x: cx - w * 0.34, y: kabzaUst + 10))
        p.addQuadCurve(to: CGPoint(x: cx - w * 0.22, y: kabzaUst), control: CGPoint(x: cx - w * 0.34, y: kabzaUst))
        p.closeSubpath()
        return p
    }
}

/// Kabzadaki oyma halkalar.
private struct AsaHalkalari: Shape {
    func path(in r: CGRect) -> Path {
        var p = Path()
        let h = r.height
        for (y, genislik) in [(0.72, 0.62), (0.8, 0.58), (0.88, 0.56)] {
            let w = r.width * genislik
            p.addRoundedRect(in: CGRect(x: r.midX - w / 2, y: h * y, width: w, height: 3),
                             cornerSize: CGSize(width: 1.5, height: 1.5))
        }
        return p
    }
}

/// Uç parıltısı, ışınlar, kalkan, tüy, uçan nesne.
private struct BuyuCizimi {
    let asa: Asa
    let zaman: Date
    let uc: CGPoint
    let boyut: CGSize

    private var t: Double { zaman.timeIntervalSinceReferenceDate }

    func ciz(_ ctx: inout GraphicsContext) {
        switch asa.evre {
        case .bos:
            if asa.isikAcik { ucParilti(&ctx, renk: Buyu.lumos.renk, yaricap: 26) }
            else { ucParilti(&ctx, renk: Color(white: 0.8), yaricap: 3) }
        case .hazir(let b):
            let nabiz = 0.75 + 0.25 * sin(t * 9)
            ucParilti(&ctx, renk: b.renk, yaricap: 16 * nabiz)
            yoruge(&ctx, renk: b.renk)
        case .etki(let b, let bas):
            let p = zaman.timeIntervalSince(bas)
            switch b {
            case .expelliarmus: isin(&ctx, renk: b.renk, p: p, simsek: false)
            case .stupefy: isin(&ctx, renk: b.renk, p: p, simsek: true)
            case .protego: kalkan(&ctx, renk: b.renk, p: p)
            case .leviosa: tuy(&ctx, p: p)
            case .accio: nesne(&ctx, p: p)
            case .lumos, .nox: break
            }
            let solma = max(0, 1 - p / 0.6)
            ucParilti(&ctx, renk: b.renk, yaricap: (asa.isikAcik ? 26 : 6) + 30 * solma)
            if b != .nox { kivilcim(&ctx, renk: b.renk, p: p, sayi: b == .lumos ? 40 : 24) }
        }
    }

    private func ucParilti(_ ctx: inout GraphicsContext, renk: Color, yaricap: Double) {
        ctx.drawLayer { k in
            k.addFilter(.blur(radius: yaricap * 0.9))
            k.fill(Path(ellipseIn: daire(uc, yaricap * 2)), with: .color(renk))
        }
        ctx.fill(Path(ellipseIn: daire(uc, max(2, yaricap * 0.35))), with: .color(.white))
    }

    /// Hazırken ucun çevresinde dönen parıltılar.
    private func yoruge(_ ctx: inout GraphicsContext, renk: Color) {
        for i in 0..<8 {
            let a = t * 3 + Double(i) * .pi / 4
            let r = 22 + 6 * sin(t * 5 + Double(i))
            let nokta = CGPoint(x: uc.x + cos(a) * r, y: uc.y + sin(a) * r * 0.8)
            ctx.fill(Path(ellipseIn: daire(nokta, 3.5)), with: .color(renk.opacity(0.9)))
        }
    }

    private func isin(_ ctx: inout GraphicsContext, renk: Color, p: Double, simsek: Bool) {
        let uzama = min(p / 0.12, 1)
        let alfa = p < 0.35 ? 1 : max(0, 1 - (p - 0.35) / 0.65)
        guard alfa > 0 else { return }
        let hedef = CGPoint(x: uc.x, y: uc.y - (uc.y + 40) * uzama)
        var yol = Path()
        yol.move(to: uc)
        if simsek {
            // Kare başına yeniden çizilen zikzak.
            var tohum = UInt64(t * 30)
            let adim = 14
            for i in 1...adim {
                let y = uc.y + (hedef.y - uc.y) * Double(i) / Double(adim)
                tohum = tohum &* 6364136223846793005 &+ 1442695040888963407
                let sapma = (Double(tohum >> 33) / Double(UInt32.max) - 0.5) * 50
                yol.addLine(to: CGPoint(x: uc.x + (i == adim ? 0 : sapma), y: y))
            }
        } else {
            yol.addLine(to: hedef)
        }
        ctx.drawLayer { k in
            k.opacity = alfa
            k.addFilter(.blur(radius: 16))
            k.stroke(yol, with: .color(renk), style: StrokeStyle(lineWidth: simsek ? 20 : 30, lineCap: .round))
        }
        ctx.drawLayer { k in
            k.opacity = alfa
            k.addFilter(.blur(radius: 3))
            k.stroke(yol, with: .color(renk), style: StrokeStyle(lineWidth: simsek ? 7 : 12, lineCap: .round, lineJoin: .round))
        }
        ctx.drawLayer { k in
            k.opacity = alfa
            k.stroke(yol, with: .color(.white), style: StrokeStyle(lineWidth: simsek ? 2.5 : 4, lineCap: .round, lineJoin: .round))
        }
    }

    private func kalkan(_ ctx: inout GraphicsContext, renk: Color, p: Double) {
        let sure = Asa.etkiSuresi(.protego)
        let buyume = 1 - pow(1 - min(p / 0.3, 1), 3)
        let alfa = p > sure - 0.5 ? max(0, (sure - p) / 0.5) : 1
        let merkez = CGPoint(x: boyut.width / 2, y: uc.y - boyut.height * 0.08)
        let r = boyut.width * 0.46 * buyume
        ctx.drawLayer { k in
            k.opacity = alfa
            k.fill(Path(ellipseIn: daire(merkez, r * 2)),
                   with: .radialGradient(Gradient(colors: [renk.opacity(0.05), renk.opacity(0.35)]),
                                         center: merkez, startRadius: 0, endRadius: r))
            k.addFilter(.blur(radius: 4))
            for i in 0..<3 {
                let titreme = 1 + 0.015 * sin(t * 7 + Double(i) * 2)
                k.stroke(Path(ellipseIn: daire(merkez, r * 2 * titreme - Double(i) * 10)),
                         with: .color(renk.opacity(0.9 - Double(i) * 0.25)), lineWidth: 3)
            }
        }
    }

    private func tuy(_ ctx: inout GraphicsContext, p: Double) {
        let sure = Asa.etkiSuresi(.leviosa)
        let alfa = min(p / 0.4, 1) * (p > sure - 0.6 ? max(0, (sure - p) / 0.6) : 1)
        let alt = uc.y - 70, ust = boyut.height * 0.3
        let y = alt + (ust - alt) * asa.yukseklik + 8 * sin(t * 2.1)
        let nokta = CGPoint(x: boyut.width / 2 + 40 * sin(t * 1.3), y: y)
        ctx.opacity = alfa
        // Uçtan tüye ince büyü izi.
        for i in 0..<10 {
            let s = Double(i) / 10
            let a = CGPoint(x: uc.x + (nokta.x - uc.x) * s + 4 * sin(t * 6 + s * 9), y: uc.y + (nokta.y - uc.y) * s)
            ctx.fill(Path(ellipseIn: daire(a, 3)), with: .color(Buyu.leviosa.renk.opacity(0.35 + 0.3 * sin(t * 8 + s * 12))))
        }
        var k = ctx
        k.translateBy(x: nokta.x, y: nokta.y)
        k.rotate(by: .degrees(20 * sin(t * 1.3)))
        k.draw(Text("🪶").font(.system(size: 70)), at: .zero)
        ctx.opacity = 1
    }

    private func nesne(_ ctx: inout GraphicsContext, p: Double) {
        let s = min(p / 1.2, 1)
        let e = s * s * s  // uzaktan yavaş, yaklaşırken hızlı
        guard s < 1 else {
            let parlama = max(0, 1 - (p - 1.2) / 0.5)
            ctx.drawLayer { k in
                k.addFilter(.blur(radius: 30))
                k.fill(Path(ellipseIn: daire(uc, 160 * parlama)), with: .color(Buyu.accio.renk.opacity(parlama)))
            }
            return
        }
        let bas = CGPoint(x: boyut.width * 0.7, y: boyut.height * 0.22)
        let nokta = CGPoint(x: bas.x + (uc.x - bas.x) * e, y: bas.y + (uc.y - 50 - bas.y) * e)
        var k = ctx
        k.translateBy(x: nokta.x, y: nokta.y)
        k.scaleBy(x: 0.3 + 1.3 * e, y: 0.3 + 1.3 * e)
        k.rotate(by: .degrees(-40 + 40 * e + 6 * sin(t * 20)))
        k.draw(Text("🧹").font(.system(size: 64)), at: .zero)
    }

    /// Uçtan saçılan kıvılcımlar (her kıvılcımın yönü sırasından türetilir).
    private func kivilcim(_ ctx: inout GraphicsContext, renk: Color, p: Double, sayi: Int) {
        guard p < 0.9 else { return }
        let alfa = 1 - p / 0.9
        for i in 0..<sayi {
            let h = Double((i * 7919) % 1000) / 1000
            let aci = h * 2 * .pi
            let hiz = 120 + 260 * Double((i * 104729) % 1000) / 1000
            let nokta = CGPoint(x: uc.x + cos(aci) * hiz * p, y: uc.y + sin(aci) * hiz * p + 300 * p * p)
            ctx.fill(Path(ellipseIn: daire(nokta, 3.5 * alfa + 1)),
                     with: .color((i % 3 == 0 ? .white : renk).opacity(alfa)))
        }
    }

    private func daire(_ m: CGPoint, _ cap: Double) -> CGRect {
        CGRect(x: m.x - cap / 2, y: m.y - cap / 2, width: cap, height: cap)
    }
}
