import SwiftUI
import CoreMotion

enum KilicRengi: String, CaseIterable, Identifiable {
    case mavi, yesil, kirmizi, mor
    var id: Self { self }
    var renk: Color {
        switch self {
        case .mavi: Color(red: 0.2, green: 0.55, blue: 1)
        case .yesil: Color(red: 0.25, green: 1, blue: 0.3)
        case .kirmizi: Color(red: 1, green: 0.12, blue: 0.08)
        case .mor: Color(red: 0.7, green: 0.3, blue: 1)
        }
    }
}

/// Hareketi okur; ses, titreşim ve görüntüyü birlikte sürer.
final class Kilic: ObservableObject {
    @Published private(set) var acik = false
    @Published private(set) var hiz: Double = 0
    @Published var parlama: Double = 0
    @Published var kirmizi: Double = 0

    // Ayar sabitleri: telefonda denerken buradan inceltilir.
    private let hizEsigi = 0.6          // rad/s; altı "durgun"
    private let hizAraligi = 7.0        // rad/s; eşik + bu = tam hız
    private let carpismaIvmesi = 1.8    // g
    private let carpismaSarsintisi = 1.5 // g; iki örnek arası ivme farkı
    private let carpismaAraligi = 0.3   // s

    private let hareket = CMMotionManager()
    private let ses = SesMotoru()
    private let titresim = Titresim()
    private var oncekiIvme = CMAcceleration(x: 0, y: 0, z: 0)
    private var sonCarpisma = Date.distantPast

    let duello = Duello()

    init() {
        ses.baslat()
        titresim.baslat()
        duello.carpismaGeldi = { [weak self] in self?.carp(bildir: false) }
        duello.isabetGeldi = { [weak self] bana in self?.isabet(bana: bana) }
        duello.kilicAc = { [weak self] in self?.ac() }
    }

    func degistir() { acik ? kapat() : ac() }

    func sesYenile() { ses.yenile() }

    func ac() {
        guard !acik else { return }
        acik = true
        ses.ac(true)
        titresim.atesle()
        titresim.ugultuCal(true)
        UIApplication.shared.isIdleTimerDisabled = true
        guard hareket.isDeviceMotionAvailable else { return }
        hareket.deviceMotionUpdateInterval = 1.0 / 100
        // Z dikey, yatay açı keyfi; düello kalibrasyonu yatay açıyı rakibe göre sıfırlar.
        let cerceve: CMAttitudeReferenceFrame =
            CMMotionManager.availableAttitudeReferenceFrames().contains(.xArbitraryCorrectedZVertical)
            ? .xArbitraryCorrectedZVertical : .xArbitraryZVertical
        hareket.startDeviceMotionUpdates(using: cerceve, to: .main) { [weak self] veri, _ in
            if let veri { self?.isle(veri) }
        }
    }

    func kapat() {
        guard acik else { return }
        acik = false
        hareket.stopDeviceMotionUpdates()
        ses.ac(false)
        ses.hizAyarla(0)
        titresim.ugultuCal(false)
        titresim.sondur()
        hiz = 0
        UIApplication.shared.isIdleTimerDisabled = false
    }

    private func isle(_ veri: CMDeviceMotion) {
        let r = veri.rotationRate
        let w = (r.x * r.x + r.y * r.y + r.z * r.z).squareRoot()
        let h = min(max((w - hizEsigi) / hizAraligi, 0), 1)
        ses.hizAyarla(Float(h))
        titresim.guncelle(Float(h))
        if abs(h - hiz) > 0.02 { hiz = h }

        // Telefonun üst kenarı (+Y) = bıçak. Matris dünyadan cihaza çevirir; 2. satır cihaz Y'sinin dünyadaki hâli.
        let m = veri.attitude.rotationMatrix
        duello.hareket(yerelYon: V3(m.m21, m.m22, m.m23), hiz: h)
        guard !duello.oyunda else { return }  // düelloda çarpışmayı hakem geometriden verir

        let a = veri.userAcceleration
        let g = (a.x * a.x + a.y * a.y + a.z * a.z).squareRoot()
        let dx = a.x - oncekiIvme.x, dy = a.y - oncekiIvme.y, dz = a.z - oncekiIvme.z
        let sarsinti = (dx * dx + dy * dy + dz * dz).squareRoot()
        oncekiIvme = a
        if g > carpismaIvmesi, sarsinti > carpismaSarsintisi,
           Date().timeIntervalSince(sonCarpisma) > carpismaAraligi {
            carp(bildir: true)
        }
    }

    private func carp(bildir: Bool) {
        guard acik else { return }
        if bildir { duello.carpismaBildir() }
        sonCarpisma = Date()
        ses.carp()
        titresim.carp()
        parlama = 1
        withAnimation(.easeOut(duration: 0.3)) { parlama = 0 }
    }

    private func isabet(bana: Bool) {
        guard acik else { return }
        if bana {
            ses.isabet()
            titresim.isabet()
            kirmizi = 1
            withAnimation(.easeOut(duration: 0.6)) { kirmizi = 0 }
        } else {
            titresim.hafif()
        }
    }
}
