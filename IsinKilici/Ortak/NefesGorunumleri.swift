import SwiftUI

/// Üfle | Bas | Salla seçici.
struct NefesSecici: View {
    @ObservedObject var nefes: Nefes
    let renk: Color

    var body: some View {
        HStack(spacing: 0) {
            ForEach(NefesKaynagi.allCases) { k in
                Button { nefes.kaynak = k } label: {
                    Text(k.ad)
                        .font(.subheadline.bold())
                        .frame(width: 64)
                        .padding(.vertical, 5)
                        .background(Capsule().fill(renk.opacity(nefes.kaynak == k ? 0.25 : 0)))
                        .foregroundStyle(renk.opacity(nefes.kaynak == k ? 1 : 0.55))
                }
            }
        }
        .padding(3)
        .background(Capsule().stroke(renk.opacity(0.4)))
    }
}

/// Nefes hedefi (0–1) ve ham ölçüm; eşikleri telefonda ayarlamak için.
struct SeviyeCubugu: View {
    @ObservedObject var nefes: Nefes
    let renk: Color

    var body: some View {
        VStack(spacing: 3) {
            ZStack(alignment: .leading) {
                Capsule().fill(Color.white.opacity(0.12))
                Capsule().fill(renk.opacity(0.8)).frame(width: 140 * nefes.seviye)
            }
            .frame(width: 140, height: 5)
            Text(nefes.mikrofonHatasi ?? nefes.olcum)
                .font(.caption2.monospacedDigit())
                .foregroundStyle(nefes.mikrofonHatasi == nil ? .white.opacity(0.45) : .orange.opacity(0.8))
        }
    }
}

/// Parmağın dokunduğu yerden ne kadar yukarı kaydığını bildirir (pt, aşağı eksi); her dokunuş sıfırdan
/// başlar, parmak kalkınca nil.
struct BasmaAlani: UIViewRepresentable {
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
