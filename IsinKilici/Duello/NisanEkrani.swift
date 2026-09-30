import SwiftUI
import RealityKit
import ARKit

/// Nişan modu: kamerada rakibin bıçağını gerçek yerinde ve açısında gösterir (PLAN.md).
struct NisanEkrani: View {
    @ObservedObject var duello: Duello
    @StateObject private var sahne = NisanSahnesi()

    var body: some View {
        ZStack {
            ARKabugu(arView: sahne.arView).ignoresSafeArea()
            Image(systemName: "plus")
                .font(.system(size: 36, weight: .thin))
                .foregroundStyle(.white)
                .shadow(radius: 2)
            VStack {
                Text(sahne.durum)
                    .font(.footnote.monospacedDigit())
                    .foregroundStyle(.white)
                    .padding(8)
                    .background(.black.opacity(0.5), in: RoundedRectangle(cornerRadius: 8))
                    .padding(.top, 12)
                Spacer()
                HStack(spacing: 20) {
                    dugme("Kapat") { duello.nisanBitir() }
                    dugme("Kilitle") { if sahne.kilitle() { duello.kilitle() } }
                }
                .padding(.bottom, 30)
            }
        }
        .onAppear {
            duello.pozGeldi = { [weak sahne, weak duello] yon in
                sahne?.guncelle(yon: yon, renkSirasi: duello?.rakipRenk ?? 0)
            }
        }
        .onDisappear {
            duello.pozGeldi = nil
            sahne.durdur()
        }
    }

    private func dugme(_ baslik: String, _ eylem: @escaping () -> Void) -> some View {
        Button(baslik, action: eylem)
            .font(.headline)
            .padding(.horizontal, 22).padding(.vertical, 10)
            .background(.black.opacity(0.5), in: Capsule())
            .overlay(Capsule().stroke(Color.white.opacity(0.7)))
            .foregroundStyle(.white)
    }
}

private struct ARKabugu: UIViewRepresentable {
    let arView: ARView
    func makeUIView(context: Context) -> ARView { arView }
    func updateUIView(_ uiView: ARView, context: Context) {}
}

final class NisanSahnesi: ObservableObject {
    let arView = ARView(frame: .zero, cameraMode: .ar, automaticallyConfigureSession: false)
    @Published private(set) var durum = "Artıyı rakibin kabzasına getir, Kilitle'ye bas"

    private let capa = AnchorEntity(world: .zero)
    private let bicak = Entity()
    private let katmanlar: [(ModelEntity, Float)]   // (parça, saydamlık); renkli olanlar
    private var el: SIMD3<Float>?
    private var ileri = SIMD3<Float>(0, 0, -1)
    private var renkSirasi = -1

    init() {
        let boy = Float(Arena.bicakBoyu)
        let cekirdek = ModelEntity(mesh: .generateBox(width: 0.016, height: boy, depth: 0.016, cornerRadius: 0.008),
                                   materials: [UnlitMaterial(color: .white)])
        let ic = ModelEntity(mesh: .generateBox(width: 0.035, height: boy + 0.01, depth: 0.035, cornerRadius: 0.017),
                             materials: [])
        let dis = ModelEntity(mesh: .generateBox(width: 0.08, height: boy + 0.03, depth: 0.08, cornerRadius: 0.04),
                              materials: [])
        katmanlar = [(ic, 0.55), (dis, 0.18)]
        [cekirdek, ic, dis].forEach { bicak.addChild($0) }
        bicak.isEnabled = false
        capa.addChild(bicak)
        arView.scene.addAnchor(capa)

        let ayar = ARWorldTrackingConfiguration()
        ayar.worldAlignment = .gravity
        if ARWorldTrackingConfiguration.supportsFrameSemantics(.sceneDepth) {
            ayar.frameSemantics.insert(.sceneDepth)
        }
        arView.session.run(ayar)
    }

    func durdur() { arView.session.pause() }

    /// Ekran ortasındaki noktayı (LiDAR derinliği, yoksa 1.2 m) rakibin eli olarak sabitler.
    func kilitle() -> Bool {
        guard let kare = arView.session.currentFrame else { return false }
        let k = kare.camera.transform
        let konum = SIMD3<Float>(k.columns.3.x, k.columns.3.y, k.columns.3.z)
        let bakis = -SIMD3<Float>(k.columns.2.x, k.columns.2.y, k.columns.2.z)  // kamera −Z'ye bakar
        var yatay = SIMD3<Float>(bakis.x, 0, bakis.z)
        guard simd_length(yatay) > 0.1 else { durum = "Telefonu daha yatay tut"; return false }
        yatay = simd_normalize(yatay)

        var mesafe: Float = 1.2
        var lidar = false
        if let harita = kare.sceneDepth?.depthMap, let d = merkezDerinlik(harita), d > 0.2, d < 5 {
            mesafe = d
            lidar = true
        }
        el = konum + bakis * mesafe
        ileri = yatay
        durum = String(format: "Kilitlendi · %.2f m%@", mesafe, lidar ? "" : " (varsayılan)")
        return true
    }

    /// `yon` arena çerçevesinde: +Y iPhone'dan rakibe, Z yukarı. ARKit'e çevirip bıçağı yerleştirir.
    func guncelle(yon: V3, renkSirasi: Int) {
        guard let el else { return }
        if renkSirasi != self.renkSirasi { renkAyarla(renkSirasi) }
        let yukari = SIMD3<Float>(0, 1, 0)
        let sag = simd_cross(ileri, yukari)
        let d = simd_normalize(Float(yon.x) * sag + Float(yon.y) * ileri + Float(yon.z) * yukari)
        bicak.position = el + d * Float(Arena.kabzaPayi + Arena.bicakBoyu / 2)
        bicak.orientation = simd_quatf(from: yukari, to: d)
        bicak.isEnabled = true
    }

    private func renkAyarla(_ sira: Int) {
        renkSirasi = sira
        let tum = KilicRengi.allCases
        let renk = UIColor(tum[min(max(sira, 0), tum.count - 1)].renk)
        for (parca, saydamlik) in katmanlar {
            var m = UnlitMaterial(color: renk)
            m.blending = .transparent(opacity: .init(floatLiteral: saydamlik))
            parca.model?.materials = [m]
        }
    }

    /// Ortadaki 5×5 bölgenin ortancası: tek piksel gürültülü.
    private func merkezDerinlik(_ b: CVPixelBuffer) -> Float? {
        CVPixelBufferLockBaseAddress(b, .readOnly)
        defer { CVPixelBufferUnlockBaseAddress(b, .readOnly) }
        guard let taban = CVPixelBufferGetBaseAddress(b) else { return nil }
        let w = CVPixelBufferGetWidth(b), h = CVPixelBufferGetHeight(b), satir = CVPixelBufferGetBytesPerRow(b)
        var d: [Float] = []
        for y in (h / 2 - 2)...(h / 2 + 2) {
            let p = (taban + y * satir).assumingMemoryBound(to: Float32.self)
            for x in (w / 2 - 2)...(w / 2 + 2) where p[x].isFinite { d.append(p[x]) }
        }
        guard !d.isEmpty else { return nil }
        d.sort()
        return d[d.count / 2]
    }
}
