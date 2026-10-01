import SwiftUI

/// Org ekranı: yıldızlar, ortada Gargantua (kara delik + bükülmüş ışık diski) orgla parlar, tiklerde nabız atar.
struct OrgEkrani: View {
    @ObservedObject var org: Org
    @Environment(\.scenePhase) private var sahne

    private let sicak = Color(red: 1, green: 0.78, blue: 0.5)

    var body: some View {
        ZStack {
            Color.black.ignoresSafeArea()
            TimelineView(.animation) { zaman in
                Canvas { ctx, boyut in
                    Gargantua(guc: Double(org.ses.gucSimdi), t: zaman.date.timeIntervalSinceReferenceDate,
                              tik: zaman.date.timeIntervalSince(org.tikZamani),
                              akor: zaman.date.timeIntervalSince(org.akorZamani)).ciz(&ctx, boyut)
                }
            }
            .ignoresSafeArea()
            .allowsHitTesting(false)

            BasmaAlani { org.nefes.kaydirma = $0 }
                .ignoresSafeArea()

            VStack(spacing: 10) {
                HStack(spacing: 10) {
                    dugme(org.arpejAcik ? "Arpej: açık" : "Arpej: kapalı") { org.arpejAcik.toggle() }
                    dugme(org.saatAcik ? "Saat: açık" : "Saat: kapalı") { org.saatAcik.toggle() }
                }
                NefesSecici(nefes: org.nefes, renk: sicak)
                Spacer()
                VStack(spacing: 6) {
                    Text(org.akorAdi)
                        .font(.system(size: 48, weight: .ultraLight, design: .default))
                        .foregroundStyle(sicak)
                    Text(org.nefes.kaynak.ipucu + " · eğ: akor")
                        .font(.caption)
                        .foregroundStyle(.white.opacity(0.5))
                    SeviyeCubugu(nefes: org.nefes, renk: sicak)
                }
                .allowsHitTesting(false)
                .padding(.bottom, 40)
            }
            .padding(.top, 60)
        }
        .onAppear { org.baslat() }
        .onDisappear { org.durdur() }
        .onChange(of: sahne) { _, yeni in
            if yeni == .background { org.durdur() } else if yeni == .active { org.baslat() }
        }
    }

    private func dugme(_ baslik: String, _ eylem: @escaping () -> Void) -> some View {
        Button(baslik, action: eylem)
            .font(.subheadline.bold())
            .padding(.horizontal, 14).padding(.vertical, 6)
            .background(Capsule().stroke(sicak.opacity(0.6)))
            .foregroundStyle(sicak)
    }
}

/// Yıldızlar + kara delik: gölge, foton halkası, üstte/altta bükülen arka disk, önden geçen düz disk.
private struct Gargantua {
    let guc: Double, t: Double, tik: Double, akor: Double

    func ciz(_ ctx: inout GraphicsContext, _ boyut: CGSize) {
        // Yıldızlar: sabit konumlar (sıra numarasından), yavaşça göz kırpar.
        for i in 0..<140 {
            let x = Double((i * 7919) % 1000) / 1000 * boyut.width
            let y = Double((i * 104729) % 1000) / 1000 * boyut.height
            let parilti = 0.25 + 0.35 * (0.5 + 0.5 * sin(t * (0.5 + Double(i % 7) * 0.13) + Double(i)))
            let r = i % 11 == 0 ? 1.6 : 0.9
            ctx.fill(Path(ellipseIn: CGRect(x: x - r, y: y - r, width: r * 2, height: r * 2)),
                     with: .color(.white.opacity(parilti)))
        }

        let m = CGPoint(x: boyut.width / 2, y: boyut.height * 0.45)
        let R = min(boyut.width, boyut.height) * 0.16
        let nabiz = max(0, 1 - tik / 0.5) * 0.25 + max(0, 1 - akor / 1.2) * 0.3
        let parlak = 0.3 + 0.7 * guc + nabiz
        let sicak = Color(red: 1, green: 0.72, blue: 0.4)
        let beyaz = Color(red: 1, green: 0.95, blue: 0.85)

        // Çevre parıltısı
        ctx.fill(Path(ellipseIn: CGRect(x: m.x - R * 4, y: m.y - R * 4, width: R * 8, height: R * 8)),
                 with: .radialGradient(Gradient(colors: [sicak.opacity(0.25 * parlak), .clear]),
                                       center: m, startRadius: R, endRadius: R * 4))

        // Arka disk ışığı gölgenin üstünden ve altından bükülür: kalın, bulanık halka.
        ctx.drawLayer { k in
            k.addFilter(.blur(radius: 10))
            k.stroke(Path(ellipseIn: CGRect(x: m.x - R * 1.35, y: m.y - R * 1.3, width: R * 2.7, height: R * 2.6)),
                     with: .color(sicak.opacity(0.8 * parlak)), lineWidth: R * 0.35)
        }
        // Foton halkası: ince, parlak çember.
        ctx.stroke(Path(ellipseIn: CGRect(x: m.x - R * 1.08, y: m.y - R * 1.08, width: R * 2.16, height: R * 2.16)),
                   with: .color(beyaz.opacity(min(1, 0.6 * parlak))), lineWidth: 2)
        // Gölge
        ctx.fill(Path(ellipseIn: CGRect(x: m.x - R, y: m.y - R, width: R * 2, height: R * 2)), with: .color(.black))

        // Önden geçen yığılma diski: yassı elips, sol yanı (bize dönen) daha parlak; yavaşça akar.
        let akis = t * 0.15
        let disk = Path(ellipseIn: CGRect(x: m.x - R * 3.2, y: m.y - R * 0.32, width: R * 6.4, height: R * 0.64))
        ctx.drawLayer { k in
            k.addFilter(.blur(radius: 6))
            k.stroke(disk, with: .linearGradient(
                Gradient(stops: [.init(color: beyaz.opacity(0.95 * parlak), location: 0),
                                 .init(color: sicak.opacity(0.7 * parlak), location: 0.45 + 0.05 * sin(akis)),
                                 .init(color: sicak.opacity(0.25 * parlak), location: 1)]),
                startPoint: CGPoint(x: m.x - R * 3.2, y: m.y), endPoint: CGPoint(x: m.x + R * 3.2, y: m.y)),
                lineWidth: R * 0.28)
        }
        ctx.stroke(disk, with: .color(beyaz.opacity(0.5 * parlak)), lineWidth: 1.2)
    }
}
