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
                    NefesSecici(nefes: ney.nefes, renk: altin).padding(.top, 10)

                    // Nefes alanı: basma modunda parmağı yukarı kaydırmak nefesi verir.
                    ZStack {
                        BasmaAlani { ney.nefes.kaydirma = $0 }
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
                            Text(ney.nefes.kaynak.ipucu + " · eğ: perde")
                                .font(.caption)
                                .multilineTextAlignment(.center)
                                .foregroundStyle(.white.opacity(0.5))
                            SeviyeCubugu(nefes: ney.nefes, renk: altin).padding(.top, 8)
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

    private func dugme(_ baslik: String, _ eylem: @escaping () -> Void) -> some View {
        Button(baslik, action: eylem)
            .font(.subheadline.bold())
            .padding(.horizontal, 14).padding(.vertical, 6)
            .background(Capsule().stroke(altin.opacity(0.6)))
            .foregroundStyle(altin)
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
