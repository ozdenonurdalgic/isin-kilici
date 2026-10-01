import SwiftUI
import CoreMotion

/// Ney modu: nefes (Nefes) mikrofona üflemekten, ekrana basmaktan ya da sallamaktan gelir; eğim perdeyi seçer (makam dizisinde),
/// ekrandaki bendire dokunmak düm/tek çalar; isteğe bağlı usûl döngüsü. Titreşim nefesle yumuşakça akar.
final class Ney: ObservableObject {
    struct Halka: Identifiable {
        let id = UUID()
        let nokta: CGPoint      // bendir içinde, -1…1
        let dum: Bool
        let zaman: Date
    }

    @Published private(set) var perdeSirasi = 0
    @Published var makamSirasi = 0 { didSet { notaGuncelle() } }
    @Published var usulSirasi = -1 { didSet { ses.usul = usulSirasi >= 0 ? Usul.hepsi[usulSirasi] : nil } }
    @Published private(set) var halkalar: [Halka] = []
    let nefes = Nefes(anahtar: "neyNefes")
    let ses = NeySesi()
    private let hareket = CMMotionManager()
    private let titresim = Titresim()
    /// Eğim → perde: perde başına ≈12°, el titremesine karşı yumuşatmalı.
    private var egim = EgimSecici(sayi: 8)
    private var sonDum = 0, sonTek = 0
    private var acik = false

    init() {
        titresim.baslat()
        nefes.degisti = { [weak self] in
            guard let self, self.acik else { return }
            self.durdur(); self.baslat()
        }
    }

    var makam: Makam { Makam.hepsi[makamSirasi] }
    var perdeAdi: String { makam.perdeler[perdeSirasi] }
    var usulAdi: String { usulSirasi >= 0 ? Usul.hepsi[usulSirasi].ad : "kapalı" }

    func makamDegistir() { makamSirasi = (makamSirasi + 1) % Makam.hepsi.count }
    func usulDegistir() { usulSirasi = usulSirasi + 1 < Usul.hepsi.count ? usulSirasi + 1 : -1 }

    func baslat() {
        guard !acik else { return }
        acik = true
        notaGuncelle()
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
        ses.nefes = 0
        nefes.durdur()
        ses.durdur()
        titresim.ugultuCal(false)
        UIApplication.shared.isIdleTimerDisabled = false
    }

    /// Bendire dokunuş; nokta bendirin içinde -1…1 (merkez 0). Ortası düm, kenarı tek.
    func bendir(_ nokta: CGPoint) {
        let r = (nokta.x * nokta.x + nokta.y * nokta.y).squareRoot()
        guard r <= 1.05 else { return }
        let dum = r < 0.55
        if dum { ses.dum(1); titresim.vurus(1, keskinlik: 0.1) }
        else { ses.tek(0.9); titresim.vurus(0.6, keskinlik: 0.8) }
        halkaEkle(nokta, dum: dum)
    }

    private func halkaEkle(_ nokta: CGPoint, dum: Bool) {
        let simdi = Date()
        halkalar = halkalar.filter { simdi.timeIntervalSince($0.zaman) < 0.8 } + [Halka(nokta: nokta, dum: dum, zaman: simdi)]
    }

    private func notaGuncelle() { ses.notaHz = makam.hz(perdeSirasi) }

    private func isle(_ veri: CMDeviceMotion) {
        let r = veri.rotationRate
        let w = (r.x * r.x + r.y * r.y + r.z * r.z).squareRoot()
        let n = nefes.guncelle(donmeHizi: w)
        ses.nefes = Float(n)
        if let yeni = egim.guncelle(asagiYercekimiY: veri.gravity.y) {
            perdeSirasi = yeni
            notaGuncelle()
        }

        // Titreşim: nefesle birlikte, vibratoyla hafifçe dalgalanan yumuşak akış.
        let siddet = min(1, Float(n) * 0.75 * (0.8 + 0.2 * ses.titremeSimdi))
        titresim.ham(siddet, keskinlik: 0.25)
        if ses.usulDum != sonDum {
            sonDum = ses.usulDum
            titresim.vurus(0.7, keskinlik: 0.1)
            halkaEkle(.zero, dum: true)
        }
        if ses.usulTek != sonTek {
            sonTek = ses.usulTek
            titresim.vurus(0.35, keskinlik: 0.7)
            halkaEkle(CGPoint(x: 0.75, y: -0.3), dum: false)
        }
    }
}
