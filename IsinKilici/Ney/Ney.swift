import SwiftUI
import CoreMotion
import AVFoundation

/// Ney'e nefes nereden gelir: mikrofona üfleme, ekrana basıp yukarı kaydırma ya da sallama.
enum NefesKaynagi: String, CaseIterable, Identifiable {
    case ufle, bas, salla
    var id: Self { self }
    var ad: String {
        switch self {
        case .ufle: "Üfle"
        case .bas: "Bas"
        case .salla: "Salla"
        }
    }
    var ipucu: String {
        switch self {
        case .ufle: "alttaki mikrofona üfle · eğ: perde"
        case .bas: "bas ve yukarı kaydır: güçlenir, aşağı: azalır · eğ: perde"
        case .salla: "hafifçe salla: nefes · eğ: perde"
        }
    }
}

/// Ney modu: nefes mikrofona üflemekten, ekrana basmaktan ya da sallamaktan gelir; eğim perdeyi seçer (makam dizisinde),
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
    @Published var kaynak = NefesKaynagi(rawValue: UserDefaults.standard.string(forKey: "neyNefes") ?? "") ?? .ufle {
        didSet {
            UserDefaults.standard.set(kaynak.rawValue, forKey: "neyNefes")
            if acik, kaynak != oldValue { durdur(); baslat() }
        }
    }
    /// Seviye çubuğu: 0–1 nefes hedefi ve ölçülen ham değer (dB ya da kaydırma).
    @Published private(set) var seviye = 0.0
    @Published private(set) var olcum = ""
    @Published private(set) var mikrofonHatasi: String?
    /// Basma modunda parmağın dokunduğu yerden yukarı kaydığı mesafe (pt, aşağı eksi); parmak kalkınca nil.
    /// Her dokunuş sıfırdan başlar.
    var kaydirma: Double?

    // Ayar sabitleri: telefonda denerken buradan inceltilir.
    private let nefesEsigi = 0.12       // rad/s; altı "durgun"
    private let nefesAraligi = 1.3      // rad/s; eşik + bu = tam nefes (sakin salınım yeter)
    private let aciAlt = -15.0          // derece; telefonun üst kenarı bu açıdayken en pes perde
    private let aciUst = 80.0           // derece; en tiz perde (8 perde → perde başına ≈12°)
    private let aciYumusatma = 0.08     // 100 Hz'de; el titremesi perdeyi oynatmasın (τ ≈ 0,12 s)
    private let perdeTutma = 0.35       // perde sınırında pay (perde genişliği oranı, ≈4°)
    private let perdeBekleme = 0.12     // s; yeni perde bu kadar sabit kalınca geçilir
    private let ufleEsigi = -52.0       // dB; mikrofonda bunun altı "üflemiyor"
    private let ufleAraligi = 30.0      // dB; eşik + bu = tam nefes
    private let kaydirmaAraligi = 220.0 // pt; dokunulan yerden bu kadar yukarı = tam nefes

    let ses = NeySesi()
    private let hareket = CMMotionManager()
    private let titresim = Titresim()
    private var nefes = 0.0
    private var sonDum = 0, sonTek = 0
    private var acik = false
    private var mikrofonAcik = false
    private var tik = 0
    private var aci: Double?
    private var adayPerde = 0
    private var adayZamani = Date.distantPast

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
        mikrofonHatasi = nil
        if kaynak == .ufle {
            AVAudioApplication.requestRecordPermission { izin in
                DispatchQueue.main.async {
                    guard self.acik, self.kaynak == .ufle else { return }
                    self.mikrofonAcik = izin
                    self.mikrofonHatasi = izin ? nil : "Mikrofon izni yok — Ayarlar'dan aç ya da Bas/Salla seç"
                    self.ses.baslat(dinle: izin)
                }
            }
        } else {
            mikrofonAcik = false
            ses.baslat(dinle: false)
        }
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
        let sinirla = { (x: Double) in min(max(x, 0), 1) }
        let hedef: Double
        let yumusatma: Double
        switch kaynak {
        case .ufle:
            let db = Double(ses.mikrofonDb)
            hedef = mikrofonAcik ? sinirla((db - ufleEsigi) / ufleAraligi) : 0
            yumusatma = 0.25
            if tik % 5 == 0 { olcum = mikrofonAcik ? String(format: "%.0f dB", db) : "" }
        case .bas:
            if let k = kaydirma {
                hedef = sinirla(k / kaydirmaAraligi)
                if tik % 5 == 0 { olcum = String(format: "↑ %.0f pt", max(k, 0)) }
            } else {
                hedef = 0
                if tik % 5 == 0 { olcum = "" }
            }
            yumusatma = 0.2
        case .salla:
            hedef = sinirla((w - nefesEsigi) / nefesAraligi)
            yumusatma = 0.08  // ani kıpırtılar nefesi kesmesin
            if tik % 5 == 0 { olcum = "" }
        }
        nefes += (hedef - nefes) * yumusatma
        ses.nefes = Float(nefes)
        tik &+= 1
        if tik % 5 == 0 { seviye = hedef }

        // Yerçekimi aşağı yönlü: telefonun üst kenarı yukarı baktıkça -y artar; açıya çevrilip yumuşatılır.
        let hamAci = asin(min(max(-veri.gravity.y, -1), 1)) * 180 / .pi
        let a = aci.map { $0 + (hamAci - $0) * aciYumusatma } ?? hamAci
        aci = a
        let sayi = makam.komalar.count
        let konum = (a - aciAlt) / (aciUst - aciAlt) * Double(sayi)
        let sira = Double(perdeSirasi)
        var yeni = perdeSirasi
        if konum < sira - perdeTutma || konum > sira + 1 + perdeTutma {
            yeni = min(max(Int(konum), 0), sayi - 1)
        }
        if yeni == perdeSirasi {
            adayPerde = perdeSirasi
        } else if yeni != adayPerde {
            adayPerde = yeni
            adayZamani = Date()
        } else if Date().timeIntervalSince(adayZamani) > perdeBekleme {
            perdeSirasi = yeni
            notaGuncelle()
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
