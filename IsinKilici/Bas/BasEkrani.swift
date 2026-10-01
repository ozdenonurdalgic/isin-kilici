import SwiftUI

/// Wobble bas ekranı: sesin harmonikleri spektrogram sütunları gibi, süzgeçle birlikte açılıp kapanır.
struct BasEkrani: View {
    @ObservedObject var bas: Bas
    @Environment(\.scenePhase) private var sahne
    @State private var parlama = 0.0

    var body: some View {
        ZStack {
            Color.black.ignoresSafeArea()
            TimelineView(.animation) { _ in
                Canvas { ctx, boyut in Spektrum(ses: bas.ses).ciz(&ctx, boyut) }
            }
            .ignoresSafeArea()
            .allowsHitTesting(false)

            Color.white.opacity(0.35 * parlama).ignoresSafeArea().allowsHitTesting(false)

            VStack(spacing: 6) {
                Text(bas.notaAdi)
                    .font(.system(size: 64, weight: .heavy, design: .rounded))
                    .foregroundStyle(.white)
                Text("salla: ses + wobble · eğ: parlaklık\nçevir: nota · sert vur: drop")
                    .font(.caption)
                    .multilineTextAlignment(.center)
                    .foregroundStyle(.white.opacity(0.6))
                Spacer()
                Button {
                    bas.davulAcik.toggle()
                } label: {
                    Text(bas.davulAcik ? "Davul: açık · \(Int(BasSesi.tempo)) BPM" : "Davul: kapalı")
                        .font(.subheadline.bold())
                        .padding(.horizontal, 18).padding(.vertical, 8)
                        .background(Capsule().stroke(Color.white.opacity(0.6)))
                        .foregroundStyle(.white)
                }
                .padding(.bottom, 30)
            }
            .padding(.top, 60)
        }
        .onAppear { bas.baslat() }
        .onDisappear { bas.durdur() }
        .onChange(of: sahne) { _, yeni in
            if yeni == .background { bas.durdur() } else if yeni == .active { bas.baslat() }
        }
        .onChange(of: bas.dropSayaci) { _, _ in
            parlama = 1
            withAnimation(.easeOut(duration: 0.4)) { parlama = 0 }
        }
    }
}

/// Her sütun bir harmonik (k × nota); yüksekliği süzgeçten geçen payı. Renk alçakta kırmızı, tizde mavi.
private struct Spektrum {
    let ses: BasSesi

    func ciz(_ ctx: inout GraphicsContext, _ boyut: CGSize) {
        let sutun = 40
        let f = Double(ses.frekansSimdi), kesim = Double(ses.kesimSimdi), guc = Double(ses.sesSimdi)
        let genislik = boyut.width / Double(sutun)
        let orta = boyut.height * 0.58
        // Arka parıltı: ses ve wobble'la nabız atar.
        ctx.fill(Path(CGRect(origin: .zero, size: boyut)),
                 with: .radialGradient(Gradient(colors: [Color(red: 0.8, green: 0.1, blue: 0.6).opacity(0.35 * guc), .clear]),
                                       center: CGPoint(x: boyut.width / 2, y: orta), startRadius: 0,
                                       endRadius: boyut.height * (0.3 + 0.3 * Double(ses.lfoSimdi))))
        for k in 1...sutun {
            let fk = f * Double(k)
            let suzgec = 1 / (1 + pow(fk / kesim, 4)).squareRoot()
            let yukseklik = boyut.height * 0.42 * guc * suzgec / Double(k).squareRoot() + 2
            let s = Double(k - 1) / Double(sutun - 1)
            let renk = Color(hue: 0.98 - 0.35 * s, saturation: 0.85, brightness: 0.55 + 0.45 * suzgec)
            let x = Double(k - 1) * genislik
            let dikdortgen = CGRect(x: x + 1, y: orta - yukseklik, width: genislik - 2, height: yukseklik * 2)
            ctx.fill(Path(roundedRect: dikdortgen, cornerRadius: 2), with: .color(renk.opacity(0.85)))
        }
    }
}
