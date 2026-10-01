import SwiftUI
import AVFoundation

/// Nefesli/kabaran enstrümanların (ney, org) gücü nereden gelir: mikrofona üfleme, ekrana basıp yukarı kaydırma ya da sallama.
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
        case .ufle: "alttaki mikrofona üfle"
        case .bas: "bas ve yukarı kaydır: güçlenir, aşağı: azalır"
        case .salla: "hafifçe salla"
        }
    }
}

/// Seçili kaynaktan 0–1 nefes üretir; mikrofonu açıp kapar, seviye çubuğu için ham ölçümü yayınlar.
/// Sahibi her hareket örneğinde (100 Hz) `guncelle` çağırır.
final class Nefes: ObservableObject {
    @Published var kaynak: NefesKaynagi {
        didSet {
            UserDefaults.standard.set(kaynak.rawValue, forKey: anahtar)
            if kaynak != oldValue { degisti?() }
        }
    }
    /// Seviye çubuğu: 0–1 nefes hedefi ve ham değer (dB ya da kaydırma).
    @Published private(set) var seviye = 0.0
    @Published private(set) var olcum = ""
    @Published private(set) var mikrofonHatasi: String?
    /// Basma modunda parmağın dokunduğu yerden yukarı kaydığı mesafe (pt, aşağı eksi); parmak kalkınca nil.
    var kaydirma: Double?
    /// Kaynak değişince sahibi sesi yeniden kurar (mikrofon için oturum türü değişir).
    var degisti: (() -> Void)?

    // Ayar sabitleri: telefonda denerken buradan inceltilir.
    private let sallaEsigi = 0.12       // rad/s; altı "durgun"
    private let sallaAraligi = 1.3      // rad/s; eşik + bu = tam nefes (sakin salınım yeter)
    private let ufleEsigi = -52.0       // dB; mikrofonda bunun altı "üflemiyor"
    private let ufleAraligi = 30.0      // dB; eşik + bu = tam nefes
    private let kaydirmaAraligi = 220.0 // pt; dokunulan yerden bu kadar yukarı = tam nefes

    private let anahtar: String
    private let mikrofon = MikrofonSeviyesi()
    private var mikrofonAcik = false
    private(set) var deger = 0.0
    private var tik = 0
    private var calisiyor = false

    init(anahtar: String) {
        self.anahtar = anahtar
        kaynak = NefesKaynagi(rawValue: UserDefaults.standard.string(forKey: anahtar) ?? "") ?? .ufle
    }

    /// Üflemede mikrofon izni istenir; `sesiKur(kayit)` sahibin ses motorunu doğru oturum türüyle başlatır.
    func baslat(sesiKur: @escaping (_ kayit: Bool) -> Void) {
        calisiyor = true
        mikrofonHatasi = nil
        deger = 0
        guard kaynak == .ufle else {
            mikrofonAcik = false
            sesiKur(false)
            return
        }
        AVAudioApplication.requestRecordPermission { izin in
            DispatchQueue.main.async {
                guard self.calisiyor, self.kaynak == .ufle else { return }
                self.mikrofonAcik = izin
                self.mikrofonHatasi = izin ? nil : "Mikrofon izni yok — Ayarlar'dan aç ya da Bas/Salla seç"
                sesiKur(izin)
                if izin { self.mikrofon.baslat() }
            }
        }
    }

    func durdur() {
        calisiyor = false
        mikrofon.durdur()
        mikrofonAcik = false
        deger = 0
    }

    /// `donmeHizi`: telefonun dönme hızı (rad/s). Yumuşatılmış nefesi döndürür.
    @discardableResult
    func guncelle(donmeHizi w: Double) -> Double {
        let sinirla = { (x: Double) in min(max(x, 0), 1) }
        let hedef: Double, yumusatma: Double
        var yazi = ""
        switch kaynak {
        case .ufle:
            let db = Double(mikrofon.db)
            hedef = mikrofonAcik ? sinirla((db - ufleEsigi) / ufleAraligi) : 0
            yumusatma = 0.25
            if mikrofonAcik { yazi = String(format: "%.0f dB", db) }
        case .bas:
            if let k = kaydirma {
                hedef = sinirla(k / kaydirmaAraligi)
                yazi = String(format: "↑ %.0f pt", max(k, 0))
            } else { hedef = 0 }
            yumusatma = 0.2
        case .salla:
            hedef = sinirla((w - sallaEsigi) / sallaAraligi)
            yumusatma = 0.08  // ani kıpırtılar nefesi kesmesin
        }
        deger += (hedef - deger) * yumusatma
        tik &+= 1
        if tik % 5 == 0 { seviye = hedef; olcum = yazi }
        return deger
    }
}

/// Mikrofonun 200 Hz altındaki seviyesi (dBFS), ayrı bir ses motorunda. Üfleme orada güçlü rüzgâr uğultusu yapar;
/// telefon hoparlörü o kadar pes ses veremediği için çalan enstrümanın kendi sesi buraya pek girmez.
/// Oturum türünü (kayıt) çalan motor ayarlar.
final class MikrofonSeviyesi {
    private let motor = AVAudioEngine()
    private(set) var db: Float = -100
    private var alcak1: Float = 0, alcak2: Float = 0   // yalnız mikrofon iş parçacığı

    func baslat() {
        let giris = motor.inputNode
        let bicim = giris.outputFormat(forBus: 0)
        guard bicim.sampleRate > 0 else { return }
        let k = 1 - exp(-2 * Float.pi * 200 / Float(bicim.sampleRate))
        giris.removeTap(onBus: 0)
        giris.installTap(onBus: 0, bufferSize: 512, format: bicim) { [weak self] tampon, _ in self?.olc(tampon, k) }
        try? motor.start()
    }

    func durdur() {
        motor.inputNode.removeTap(onBus: 0)
        motor.stop()
        db = -100
    }

    private func olc(_ tampon: AVAudioPCMBuffer, _ k: Float) {
        guard let veri = tampon.floatChannelData?[0] else { return }
        let n = Int(tampon.frameLength)
        var toplam: Float = 0
        for i in 0..<n {
            alcak1 += (veri[i] - alcak1) * k
            alcak2 += (alcak1 - alcak2) * k
            toplam += alcak2 * alcak2
        }
        db = 10 * log10(max(toplam / Float(max(n, 1)), 1e-10))
    }
}

/// Ses motorları için oturum: kayıt gerekiyorsa çal-kaydet (hoparlörden), yoksa yalnız çal.
enum SesOturumu {
    static func ayarla(kayit: Bool) {
        let oturum = AVAudioSession.sharedInstance()
        if kayit {
            try? oturum.setCategory(.playAndRecord, mode: .default, options: [.defaultToSpeaker, .allowBluetoothA2DP])
        } else {
            try? oturum.setCategory(.playback, mode: .default)
        }
        try? oturum.setActive(true)
    }
}

/// Eğimden sıra seçer (perde, akor): açı yumuşatılır, sınırda pay bırakılır, yeni sıra bir süre sabit kalınca geçilir.
/// El titremesi seçimi oynatmasın diye.
struct EgimSecici {
    let sayi: Int
    var aciAlt = -15.0          // derece; telefonun üst kenarı bu açıdayken ilk sıra
    var aciUst = 80.0           // derece; son sıra
    var yumusatma = 0.08        // 100 Hz'de (τ ≈ 0,12 s)
    var tutma = 0.35            // sınırda pay (sıra genişliği oranı)
    var bekleme = 0.12          // s
    private(set) var sira = 0
    private var aci: Double?
    private var aday = 0
    private var adayZamani = Date.distantPast

    init(sayi: Int, bekleme: Double = 0.12) {
        self.sayi = sayi
        self.bekleme = bekleme
    }

    /// `asagiYercekimiY`: CoreMotion yerçekiminin y'si (üst kenar yukarı baktıkça -1'e gider).
    /// Sıra değiştiyse yenisini döndürür.
    mutating func guncelle(asagiYercekimiY gy: Double) -> Int? {
        let ham = asin(min(max(-gy, -1), 1)) * 180 / .pi
        let a = aci.map { $0 + (ham - $0) * yumusatma } ?? ham
        aci = a
        let konum = (a - aciAlt) / (aciUst - aciAlt) * Double(sayi)
        var yeni = sira
        if konum < Double(sira) - tutma || konum > Double(sira) + 1 + tutma {
            yeni = min(max(Int(konum), 0), sayi - 1)
        }
        if yeni == sira {
            aday = sira
        } else if yeni != aday {
            aday = yeni
            adayZamani = Date()
        } else if Date().timeIntervalSince(adayZamani) > bekleme {
            sira = yeni
            return yeni
        }
        return nil
    }

    mutating func sifirla(_ s: Int = 0) { sira = s; aday = s }
}
