import SwiftUI
import CoreMotion
import AVFoundation

/// Asa: büyü adı duyulunca (ya da çipe dokununca) hazır olur, beklenen hareket gelince büyü çıkar.
final class Asa: ObservableObject {
    enum Evre: Equatable {
        case bos
        case hazir(Buyu)
        case etki(Buyu, baslangic: Date)
    }

    @Published private(set) var evre = Evre.bos
    @Published private(set) var isikAcik = false
    /// Leviosa: tüyün yüksekliği (0 alt, 1 üst), asanın eğiminden.
    @Published private(set) var yukseklik: Double = 0
    @Published private(set) var duyulanMetin = ""
    @Published private(set) var dinliyor = false
    @Published private(set) var dinlemeHatasi: String?

    // Ayar sabitleri: telefonda denerken buradan inceltilir.
    private let savurmaEsigi = 5.0      // rad/s
    private let durtmeEsigi = 1.1       // g; cihaz +Y (asa ucu) yönünde
    private let cekmeEsigi = 1.1        // g; ters yönde
    private let dikEsigi = 0.9          // yerçekimi -Y bileşeni; asa yukarı bakıyor
    private let dikSure = 0.4           // s
    private let hazirSure = 3.0         // s
    private let hareketAraligi = 0.25   // s; büyü hazır olur olmaz kazara tetiklenmesin

    private let hareket = CMMotionManager()
    private let ses = AsaSesi()
    private let titresim = Titresim()
    private let dinleyici = BuyuDinleyici()
    private var hazirZamani = Date.distantPast
    private var dikBaslangic: Date?
    private var zamanlayici: Timer?
    private var acik = false

    init() {
        titresim.baslat()
        dinleyici.duyuldu = { [weak self] in self?.hazirla($0) }
        dinleyici.metinGeldi = { [weak self] in self?.duyulanMetin = $0 }
    }

    func baslat() {
        guard !acik else { return }
        acik = true
        UIApplication.shared.isIdleTimerDisabled = true
        BuyuDinleyici.izinIste { [weak self] izin in
            guard let self, self.acik else { return }
            if izin {
                self.ses.baslat { [weak self] in self?.dinleyici.ekle($0) }
                self.dinleyici.baslat()
                self.dinliyor = self.dinleyici.kullanilabilir
                self.dinlemeHatasi = self.dinliyor ? nil : "Konuşma tanıma şu an kullanılamıyor"
            } else {
                self.ses.baslat(dinle: nil)
                self.dinlemeHatasi = "Mikrofon/konuşma izni yok — çiplere dokun"
            }
        }
        if hareket.isDeviceMotionAvailable {
            hareket.deviceMotionUpdateInterval = 1.0 / 100
            hareket.startDeviceMotionUpdates(using: .xArbitraryZVertical, to: .main) { [weak self] veri, _ in
                if let veri { self?.isle(veri) }
            }
        }
        zamanlayici = Timer.scheduledTimer(withTimeInterval: 0.1, repeats: true) { [weak self] _ in self?.tik() }
    }

    func durdur() {
        guard acik else { return }
        acik = false
        hareket.stopDeviceMotionUpdates()
        dinleyici.durdur()
        ses.durdur()
        zamanlayici?.invalidate()
        zamanlayici = nil
        fener(false)
        evre = .bos
        dinliyor = false
        UIApplication.shared.isIdleTimerDisabled = false
    }

    /// Büyü adı duyuldu ya da çipe dokunuldu.
    func hazirla(_ b: Buyu) {
        guard acik else { return }
        if case .etki(.protego, _) = evre { ses.kalkan(false) }
        if b.hareket == .yok { cikar(b); return }
        evre = .hazir(b)
        hazirZamani = Date()
        dikBaslangic = nil
        ses.hazir()
        titresim.hafif()
    }

    private func tik() {
        let simdi = Date()
        switch evre {
        case .hazir:
            if simdi.timeIntervalSince(hazirZamani) > hazirSure { evre = .bos }
        case .etki(let b, let t):
            if simdi.timeIntervalSince(t) > Self.etkiSuresi(b) {
                if b == .protego { ses.kalkan(false) }
                evre = .bos
            }
        case .bos:
            break
        }
    }

    static func etkiSuresi(_ b: Buyu) -> Double {
        switch b {
        case .lumos, .nox: 0.8
        case .expelliarmus, .stupefy: 1.0
        case .protego: 2.5
        case .leviosa: 8
        case .accio: 1.8
        }
    }

    private func isle(_ veri: CMDeviceMotion) {
        let yer = veri.gravity
        // Asa ucu (+Y) yukarı baktıkça yerçekimi -Y'ye biner.
        let egim = min(max(-yer.y, -1), 1)
        if case .etki(.leviosa, _) = evre {
            let hedef = min(max((egim + 0.2) / 1.1, 0), 1)
            if abs(hedef - yukseklik) > 0.01 { yukseklik = hedef }
        }

        guard case .hazir(let b) = evre, Date().timeIntervalSince(hazirZamani) > hareketAraligi else { return }
        let r = veri.rotationRate
        let w = (r.x * r.x + r.y * r.y + r.z * r.z).squareRoot()
        // CoreMotion ivmeyi ters işaretle verir (Android'in tersi): ileri itişte ilk tepe eksidir.
        let ay = -veri.userAcceleration.y
        switch b.hareket {
        case .savur:
            if w > savurmaEsigi { cikar(b); return }
            if b == .protego {
                if egim > dikEsigi {
                    if let d = dikBaslangic { if Date().timeIntervalSince(d) > dikSure { cikar(b) } }
                    else { dikBaslangic = Date() }
                } else { dikBaslangic = nil }
            }
        case .durt:
            if ay > durtmeEsigi || w > savurmaEsigi * 1.2 { cikar(b) }
        case .cek:
            if ay < -cekmeEsigi { cikar(b) }
        case .yok:
            cikar(b)
        }
    }

    private func cikar(_ b: Buyu) {
        evre = .etki(b, baslangic: Date())
        switch b {
        case .lumos:
            fener(true); ses.lumos(); titresim.hafif()
        case .nox:
            fener(false); ses.nox(); titresim.hafif()
        case .expelliarmus:
            ses.isin(); titresim.carp()
        case .stupefy:
            ses.simsek(); titresim.carp()
        case .protego:
            ses.kalkan(true); titresim.kalkan()
        case .leviosa:
            yukseklik = 0; ses.lumos(); titresim.hafif()
        case .accio:
            ses.accio(); titresim.hafif()
        }
    }

    private func fener(_ ac: Bool) {
        isikAcik = ac
        guard let cihaz = AVCaptureDevice.default(for: .video), cihaz.hasTorch,
              (try? cihaz.lockForConfiguration()) != nil else { return }
        if ac { try? cihaz.setTorchModeOn(level: AVCaptureDevice.maxAvailableTorchLevel) }
        else { cihaz.torchMode = .off }
        cihaz.unlockForConfiguration()
    }
}
