import SwiftUI
import CoreMotion

/// Ney modu: telefonu yavaşça sallamak nefes verir, eğim perdeyi seçer (makam dizisinde),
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
    /// Ekrana parmak basılıyken de nefes verilir (hareketsiz çalmak için).
    var dokunuyor = false

    // Ayar sabitleri: telefonda denerken buradan inceltilir.
    private let nefesEsigi = 0.12       // rad/s; altı "durgun"
    private let nefesAraligi = 1.3      // rad/s; eşik + bu = tam nefes (sakin salınım yeter)
    private let egimAlt = -0.2          // yerçekimi -Y payı: bu eğimde en pes perde
    private let egimUst = 0.95          // bu eğimde en tiz perde
    private let perdeTutma = 0.15       // perde sınırında titremesin diye pay (perde genişliği oranı)

    let ses = NeySesi()
    private let hareket = CMMotionManager()
    private let titresim = Titresim()
    private var nefes = 0.0
    private var sonDum = 0, sonTek = 0
    private var acik = false

    init() { titresim.baslat() }

    var makam: Makam { Makam.hepsi[makamSirasi] }
    var perdeAdi: String { makam.perdeler[perdeSirasi] }
    var usulAdi: String { usulSirasi >= 0 ? Usul.hepsi[usulSirasi].ad : "kapalı" }

    func makamDegistir() { makamSirasi = (makamSirasi + 1) % Makam.hepsi.count }
    func usulDegistir() { usulSirasi = usulSirasi + 1 < Usul.hepsi.count ? usulSirasi + 1 : -1 }

    func baslat() {
        guard !acik else { return }
        acik = true
        notaGuncelle()
        ses.baslat()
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
        let hedef = max(min(max((w - nefesEsigi) / nefesAraligi, 0), 1), dokunuyor ? 0.6 : 0)
        nefes += (hedef - nefes) * 0.08  // ani kıpırtılar nefesi kesmesin
        ses.nefes = Float(nefes)

        // Yerçekimi aşağı yönlü: telefonun üst kenarı yukarı baktıkça -y artar.
        let egim = -veri.gravity.y
        let sayi = makam.komalar.count
        let konum = (egim - egimAlt) / (egimUst - egimAlt) * Double(sayi)
        let sira = Double(perdeSirasi)
        if konum < sira - perdeTutma || konum > sira + 1 + perdeTutma {
            let yeni = min(max(Int(konum), 0), sayi - 1)
            if yeni != perdeSirasi { perdeSirasi = yeni; notaGuncelle() }
        }

        // Titreşim: nefesle birlikte, vibratoyla hafifçe dalgalanan yumuşak akış.
        let siddet = Float(nefes) * 0.32 * (0.85 + 0.15 * ses.titremeSimdi)
        titresim.ham(siddet, keskinlik: 0.05)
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
