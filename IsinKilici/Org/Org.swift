import SwiftUI
import CoreMotion

/// Org modu (Interstellar havası): nefes (üfle/bas/salla) orgu kabartır, eğim akoru seçer;
/// arpej ve saat tikleri açılıp kapanır. Titreşim pes pedalla derinden uğuldar, tiklerde tıklar.
final class Org: ObservableObject {
    @Published private(set) var akorSirasi = 0
    @Published var arpejAcik = UserDefaults.standard.bool(forKey: "orgArpej") {
        didSet { ses.arpejAcik = arpejAcik; UserDefaults.standard.set(arpejAcik, forKey: "orgArpej") }
    }
    @Published var saatAcik = UserDefaults.standard.bool(forKey: "orgSaat") {
        didSet { ses.saatAcik = saatAcik; UserDefaults.standard.set(saatAcik, forKey: "orgSaat") }
    }
    /// Son tik ve akor değişimi anı (görüntüde nabız).
    @Published private(set) var tikZamani = Date.distantPast
    @Published private(set) var akorZamani = Date.distantPast

    let nefes = Nefes(anahtar: "orgNefes")
    let ses = OrgSesi()
    private let hareket = CMMotionManager()
    private let titresim = Titresim()
    /// Eğim → akor: akor başına ≈16°; akorlar yavaş değişsin diye bekleme daha uzun.
    private var egim = EgimSecici(sayi: OrgAkoru.hepsi.count, bekleme: 0.2)
    private var sonTik = 0, sonArpej = 0
    private var acik = false

    init() {
        titresim.baslat()
        ses.arpejAcik = arpejAcik
        ses.saatAcik = saatAcik
        nefes.degisti = { [weak self] in
            guard let self, self.acik else { return }
            self.durdur(); self.baslat()
        }
    }

    var akorAdi: String { OrgAkoru.hepsi[akorSirasi].ad }

    func baslat() {
        guard !acik else { return }
        acik = true
        nefes.baslat { [weak self] kayit in self?.ses.baslat(kayit: kayit) }
        titresim.ugultuCal(true)
        titresim.ham(0, keskinlik: 0)
        UIApplication.shared.isIdleTimerDisabled = true
        guard hareket.isDeviceMotionAvailable else { return }
        hareket.deviceMotionUpdateInterval = 1.0 / 100
        hareket.startDeviceMotionUpdates(using: .xArbitraryZVertical, to: .main) { [weak self] veri, _ in
            if let veri { self?.isle(veri) }
        }
    }

    func durdur() {
        guard acik else { return }
        acik = false
        hareket.stopDeviceMotionUpdates()
        ses.guc = 0
        nefes.durdur()
        ses.durdur()
        titresim.ugultuCal(false)
        UIApplication.shared.isIdleTimerDisabled = false
    }

    private func isle(_ veri: CMDeviceMotion) {
        let r = veri.rotationRate
        let w = (r.x * r.x + r.y * r.y + r.z * r.z).squareRoot()
        ses.guc = Float(nefes.guncelle(donmeHizi: w))
        if let yeni = egim.guncelle(asagiYercekimiY: veri.gravity.y) {
            akorSirasi = yeni
            ses.akorSirasi = yeni
            akorZamani = Date()
            if ses.gucSimdi > 0.05 { titresim.vurus(0.5, keskinlik: 0.05) }
        }
        // Titreşim: pes pedal gibi derin, kabarmayla güçlenen uğultu; arpej notalarında hafif, tiklerde çıtır tık.
        titresim.ham(min(1, ses.gucSimdi * 0.8), keskinlik: 0.15)
        if ses.arpejSayaci != sonArpej {
            sonArpej = ses.arpejSayaci
            if ses.gucSimdi > 0.05 { titresim.vurus(0.25 + 0.45 * ses.gucSimdi, keskinlik: 0.5) }
        }
        if ses.tikSayaci != sonTik {
            sonTik = ses.tikSayaci
            titresim.vurus(0.45, keskinlik: 0.9)
            tikZamani = Date()
        }
    }
}
