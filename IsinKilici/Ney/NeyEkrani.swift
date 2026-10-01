import SwiftUI

/// Ney ekranı: üstte nefesle soluyan halkalar ve perde adı, altta dokunulan bendir.
struct NeyEkrani: View {
    @ObservedObject var ney: Ney
    @Environment(\.scenePhase) private var sahne

    private let altin = Color(red: 0.95, green: 0.8, blue: 0.5)

    var body: some View {
        GeometryReader { g in
            let cap = min(g.size.width * 0.78, 310)
            ZStack {
                LinearGradient(colors: [Color(red: 0.03, green: 0.05, blue: 0.12), Color(red: 0.02, green: 0.15, blue: 0.17)],
                               startPoint: .top, endPoint: .bottom)
                    .ignoresSafeArea()

                VStack(spacing: 0) {
                    HStack(spacing: 10) {
                        dugme("Makam: \(ney.makam.ad)") { ney.makamDegistir() }
                        dugme("Usûl: \(ney.usulAdi)") { ney.usulDegistir() }
                    }
                    .padding(.top, 60)
                    kaynakSecici.padding(.top, 10)

                    // Nefes alanı: basma modunda parmağı yukarı kaydırmak nefesi verir.
                    ZStack {
                        BasmaAlani { ney.kaydirma = $0 }
                        TimelineView(.animation) { zaman in
                            Canvas { ctx, boyut in
                                Soluk(nefes: Double(ney.ses.nefesSimdi), titreme: Double(ney.ses.titremeSimdi),
                                      t: zaman.date.timeIntervalSinceReferenceDate, renk: altin).ciz(&ctx, boyut)
                            }
                        }
                        .allowsHitTesting(false)
                        VStack(spacing: 4) {
                            Text(ney.perdeAdi)
                                .font(.system(size: 44, weight: .medium, design: .serif))
                                .foregroundStyle(altin)
                            Text(ney.kaynak.ipucu)
                                .font(.caption)
                                .multilineTextAlignment(.center)
                                .foregroundStyle(.white.opacity(0.5))
                            seviyeCubugu.padding(.top, 8)
                        }
                        .allowsHitTesting(false)
                    }
                    .frame(maxHeight: .infinity)

                    BendirGorunumu(ney: ney, cap: cap)
                        .frame(width: cap, height: cap)
                        .padding(.bottom, 36)
                }
            }
        }
        .onAppear { ney.baslat() }
        .onDisappear { ney.durdur() }
        .onChange(of: sahne) { _, yeni in
            if yeni == .background { ney.durdur() } else if yeni == .active { ney.baslat() }
        }
    }

    private var kaynakSecici: some View {
        HStack(spacing: 0) {
            ForEach(NefesKaynagi.allCases) { k in
                Button { ney.kaynak = k } label: {
                    Text(k.ad)
                        .font(.subheadline.bold())
                        .frame(width: 64)
                        .padding(.vertical, 5)
                        .background(Capsule().fill(altin.opacity(ney.kaynak == k ? 0.25 : 0)))
                        .foregroundStyle(altin.opacity(ney.kaynak == k ? 1 : 0.55))
                }
            }
        }
        .padding(3)
        .background(Capsule().stroke(altin.opacity(0.4)))
    }

    /// Nefes hedefi (0–1) ve ham ölçüm; eşikleri telefonda ayarlamak için.
    private var seviyeCubugu: some View {
        VStack(spacing: 3) {
            ZStack(alignment: .leading) {
                Capsule().fill(Color.white.opacity(0.12))
                Capsule().fill(altin.opacity(0.8)).frame(width: 140 * ney.seviye)
            }
            .frame(width: 140, height: 5)
            Text(ney.mikrofonHatasi ?? ney.olcum)
                .font(.caption2.monospacedDigit())
                .foregroundStyle(ney.mikrofonHatasi == nil ? .white.opacity(0.45) : .orange.opacity(0.8))
        }
    }

    private func dugme(_ baslik: String, _ eylem: @escaping () -> Void) -> some View {
        Button(baslik, action: eylem)
            .font(.subheadline.bold())
            .padding(.horizontal, 14).padding(.vertical, 6)
            .background(Capsule().stroke(altin.opacity(0.6)))
            .foregroundStyle(altin)
    }
}

/// Parmağın dokunduğu yerden ne kadar yukarı kaydığını bildirir (pt, aşağı eksi); her dokunuş sıfırdan
/// başlar, parmak kalkınca nil.
private struct BasmaAlani: UIViewRepresentable {
    let degisti: (Double?) -> Void

    func makeUIView(context: Context) -> Gorunum {
        let g = Gorunum()
        g.degisti = degisti
        g.isMultipleTouchEnabled = false
        return g
    }

    func updateUIView(_ g: Gorunum, context: Context) { g.degisti = degisti }

    final class Gorunum: UIView {
        var degisti: ((Double?) -> Void)?
        private var baslangicY: CGFloat = 0
        override func touchesBegan(_ t: Set<UITouch>, with e: UIEvent?) {
            baslangicY = t.first?.location(in: self).y ?? 0
            degisti?(0)
        }
        override func touchesMoved(_ t: Set<UITouch>, with e: UIEvent?) {
            guard let y = t.first?.location(in: self).y else { return }
            degisti?(Double(baslangicY - y))
        }
        override func touchesEnded(_ t: Set<UITouch>, with e: UIEvent?) { degisti?(nil) }
        override func touchesCancelled(_ t: Set<UITouch>, with e: UIEvent?) { degisti?(nil) }
    }
}

/// Nefesle büyüyüp küçülen, yavaşça dönen eş merkezli halkalar.
private struct Soluk {
    let nefes: Double, titreme: Double, t: Double
    let renk: Color

    func ciz(_ ctx: inout GraphicsContext, _ boyut: CGSize) {
        let merkez = CGPoint(x: boyut.width / 2, y: boyut.height / 2)
        let taban = min(boyut.width, boyut.height) * 0.22
        ctx.fill(Path(ellipseIn: CGRect(x: merkez.x - taban * 2, y: merkez.y - taban * 2, width: taban * 4, height: taban * 4)),
                 with: .radialGradient(Gradient(colors: [renk.opacity(0.18 * nefes), .clear]),
                                       center: merkez, startRadius: 0, endRadius: taban * 2))
        for k in 0..<6 {
            let kd = Double(k)
            let r = taban * (0.7 + 0.22 * kd) * (1 + 0.18 * nefes + 0.015 * titreme * nefes) + 3 * sin(t * 0.6 + kd)
            let alfa = (0.08 + 0.4 * nefes) * (1 - kd / 7)
            var halka = Path()
            // Hafif dalgalı çember: sema dönüşü gibi yavaşça döner.
            for i in 0...120 {
                let a = Double(i) / 120 * 2 * .pi
                let dalga = 1 + 0.02 * sin(a * Double(3 + k) + t * (0.3 + 0.1 * kd) * (k % 2 == 0 ? 1 : -1))
                let p = CGPoint(x: merkez.x + cos(a) * r * dalga, y: merkez.y + sin(a) * r * dalga)
                i == 0 ? halka.move(to: p) : halka.addLine(to: p)
            }
            ctx.stroke(halka, with: .color(renk.opacity(alfa)), lineWidth: 1.5)
        }
    }
}

/// Ahşap çemberli, deri yüzlü bendir; dokunulan yerde halka yayılır. Ortası düm, kenarı tek.
private struct BendirGorunumu: View {
    @ObservedObject var ney: Ney
    let cap: Double

    var body: some View {
        TimelineView(.animation) { zaman in
            Canvas { ctx, boyut in
                let m = CGPoint(x: boyut.width / 2, y: boyut.height / 2)
                let r = boyut.width / 2
                let daire = { (yc: Double) in CGRect(x: m.x - yc, y: m.y - yc, width: yc * 2, height: yc * 2) }
                ctx.fill(Path(ellipseIn: daire(r)), with: .color(Color(red: 0.36, green: 0.22, blue: 0.11)))
                ctx.fill(Path(ellipseIn: daire(r - 12)),
                         with: .radialGradient(Gradient(colors: [Color(red: 0.93, green: 0.85, blue: 0.68),
                                                                 Color(red: 0.72, green: 0.6, blue: 0.42)]),
                                               center: m, startRadius: 0, endRadius: r))
                ctx.stroke(Path(ellipseIn: daire((r - 12) * 0.55)), with: .color(.black.opacity(0.08)), lineWidth: 1)
                for h in ney.halkalar {
                    let p = zaman.date.timeIntervalSince(h.zaman)
                    guard p < 0.8 else { continue }
                    let merkez = CGPoint(x: m.x + h.nokta.x * (r - 12), y: m.y + h.nokta.y * (r - 12))
                    let yc = (h.dum ? 30 : 14) + p * (h.dum ? 160 : 90)
                    let renk = h.dum ? Color(red: 0.45, green: 0.25, blue: 0.1) : Color.white
                    var k = ctx
                    k.clip(to: Path(ellipseIn: daire(r - 12)))
                    k.stroke(Path(ellipseIn: CGRect(x: merkez.x - yc, y: merkez.y - yc, width: yc * 2, height: yc * 2)),
                             with: .color(renk.opacity(0.55 * (1 - p / 0.8))), lineWidth: h.dum ? 4 : 2)
                }
            }
        }
        .contentShape(Circle())
        .gesture(SpatialTapGesture().onEnded { d in
            let yari = cap / 2
            ney.bendir(CGPoint(x: (d.location.x - yari) / (yari - 12), y: (d.location.y - yari) / (yari - 12)))
        })
    }
}
