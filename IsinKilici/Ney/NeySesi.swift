import AVFoundation

/// Makam dizisi: perdeler karar perdesinden koma (53 eşit bölüm) cinsinden.
struct Makam {
    let ad: String
    let karar: Float          // Hz
    let komalar: [Int]
    let perdeler: [String]

    func hz(_ sira: Int) -> Float { karar * pow(2, Float(komalar[sira]) / 53) }

    static let hepsi: [Makam] = [
        Makam(ad: "Rast", karar: 392.0, komalar: [0, 9, 17, 22, 31, 40, 48, 53],
              perdeler: ["Rast", "Dügâh", "Segâh", "Çârgâh", "Nevâ", "Hüseynî", "Eviç", "Gerdâniye"]),
        Makam(ad: "Uşşak", karar: 440.0, komalar: [0, 8, 13, 22, 31, 35, 44, 53],
              perdeler: ["Dügâh", "Segâh", "Çârgâh", "Nevâ", "Hüseynî", "Acem", "Gerdâniye", "Muhayyer"]),
        Makam(ad: "Hicaz", karar: 440.0, komalar: [0, 5, 17, 22, 31, 39, 44, 53],
              perdeler: ["Dügâh", "Dik Kürdî", "Nîm Hicâz", "Nevâ", "Hüseynî", "Eviç", "Gerdâniye", "Muhayyer"]),
    ]
}

/// Bendir usûlü: 8'lik adımlarda düm (kalın) ve tek (ince) vuruşlar.
struct Usul {
    let ad: String
    let adimSayisi: Int
    let dum: Set<Int>
    let tek: [Int: Float]     // adım → güç

    static let hepsi: [Usul] = [
        Usul(ad: "Sofyan", adimSayisi: 8, dum: [0], tek: [4: 1, 5: 0.5, 6: 0.9]),
        Usul(ad: "Düyek", adimSayisi: 8, dum: [0, 4], tek: [1: 0.9, 3: 0.8, 6: 0.9]),
        Usul(ad: "Semâî", adimSayisi: 6, dum: [0], tek: [2: 0.8, 4: 0.9]),
    ]
}

/// Ney (gerçek ney kaydından döngü, perdeye göre kaydırılır) + bendir + yankı.
/// Ahenk: Rast Sol4, Uşşak/Hicaz La4 — kaydı (≈620 Hz) dizinin ortasında tutar, kaydırma ±8 yarım sesi geçmez.
final class NeySesi {
    static let tempo: Double = 66   // usûl temposu (dörtlük/dk); sekizlik adımlar bunun iki katı

    private let motor = AVAudioEngine()
    private var kaynak: AVAudioSourceNode?
    private(set) var calisiyor = false

    // Ana iş parçacığı yazar, ses iş parçacığı okur.
    var notaHz: Float = 293.66
    var nefes: Float = 0                // 0–1
    var usul: Usul?
    private var dumSayaci = 0, tekSayaci = 0
    private var dumGuc: Float = 1, tekGuc: Float = 1

    // Ses iş parçacığı yazar, ana iş parçacığı okur.
    private(set) var nefesSimdi: Float = 0
    private(set) var titremeSimdi: Float = 0
    private(set) var usulDum = 0, usulTek = 0   // usûl vuruş sayaçları (titreşim/görüntü)

    // Yalnız ses iş parçacığının durumu
    private var f: Float = 293.66, sonHedef: Float = 293.66, genlik: Float = 0, tutma: Float = 0
    private var vibFaz: Float = 0, uflemeZ: Float = 0
    private var neyOrnek = NeyOrnegi(), tekSuz = Suzgec(), zilSuz = Suzgec(), hava: Float = 0
    private var sonDum = 0, sonTek = 0
    private var dumZ: Float = 0, dumP: Float = 0, dumFaz: Float = 0, dumSuz: Float = 0, dumA: Float = 1
    private var tekZ: Float = 0, tekFaz: Float = 0, tekA: Float = 1, zilZ: Float = 0
    private var ornek: Int64 = 0, sonAdim = -1
    private var yanki = Yanki()
    private var tohum: UInt32 = 0x1B873593

    /// `kayit`: mikrofon da açılacak (üfleme); oturum türü buna göre.
    func baslat(kayit: Bool) {
        SesOturumu.ayarla(kayit: kayit)
        if kaynak == nil {
            let orneklem = motor.outputNode.outputFormat(forBus: 0).sampleRate
            let sr = orneklem > 0 ? orneklem : 48000
            let bicim = AVAudioFormat(standardFormatWithSampleRate: sr, channels: 1)!
            yanki = Yanki(sr: Float(sr))
            let k = AVAudioSourceNode(format: bicim) { [unowned self] _, _, kareSayisi, liste -> OSStatus in
                let tampon = UnsafeMutableAudioBufferListPointer(liste)
                guard let cikis = tampon[0].mData?.assumingMemoryBound(to: Float.self) else { return noErr }
                self.uret(cikis, Int(kareSayisi), Float(sr))
                return noErr
            }
            motor.attach(k)
            motor.connect(k, to: motor.mainMixerNode, format: bicim)
            kaynak = k
        }
        calisiyor = (try? motor.start()) != nil
    }

    func durdur() {
        motor.stop()
        calisiyor = false
    }

    /// Ekrandaki bendire vuruş: merkez = düm, kenar = tek.
    func dum(_ guc: Float) { dumGuc = guc; dumSayaci &+= 1 }
    func tek(_ guc: Float) { tekGuc = guc; tekSayaci &+= 1 }

    private func gurultu() -> Float {
        tohum ^= tohum << 13; tohum ^= tohum >> 17; tohum ^= tohum << 5
        return Float(tohum) / Float(UInt32.max) * 2 - 1
    }

    private func uret(_ cikis: UnsafeMutablePointer<Float>, _ n: Int, _ sr: Float) {
        let hedef = notaHz, nefesH = nefes, u = usul
        if dumSayaci != sonDum { sonDum = dumSayaci; dumZ = 1; dumP = 1; dumA = dumGuc; zilZ = max(zilZ, 0.5 * dumGuc) }
        if tekSayaci != sonTek { sonTek = tekSayaci; tekZ = 1; tekA = tekGuc; zilZ = max(zilZ, 0.8 * tekGuc) }
        // Perde değişince kısa bir üfleme "çuf"u.
        if abs(hedef - sonHedef) > 1 { sonHedef = hedef; uflemeZ = max(uflemeZ, 0.6 * genlik); tutma = 0 }

        let dt = 1 / sr
        let ikiPi = 2 * Float.pi
        let kayma = 1 - exp(-dt / 0.09)                 // perdeler arası kayış
        let atak = 1 - exp(-dt / 0.18), birakma = 1 - exp(-dt / 0.7)
        let uflemeS = exp(-dt / 0.06)
        let dumS = exp(-dt / 0.38), dumPS = exp(-dt / 0.05), tekS = exp(-dt / 0.07), zilS = exp(-dt / 0.16)
        let ornekBasinaAdim = Self.tempo / 60 * 2 / Double(sr)
        let gt = tan(Float.pi * 900 / sr), gz = tan(Float.pi * 3200 / sr)
        let hk = 1 - exp(-ikiPi * 1800 / sr)

        for i in 0..<n {
            f += (hedef - f) * kayma
            genlik += (nefesH - genlik) * (nefesH > genlik ? atak : birakma)
            tutma = min(tutma + dt, 3)
            uflemeZ *= uflemeS

            // Vibrato: kaydın kendi titreşimine ek, nota tutuldukça yavaşça derinleşir (en çok ±7 sent).
            vibFaz += 5.2 * dt; vibFaz -= floor(vibFaz)
            let vibDerinlik = 0.004 * min(max((tutma - 0.5) / 1.2, 0), 1) * (0.5 + 0.5 * genlik)
            let fAn = f * (1 + vibDerinlik * sin(ikiPi * vibFaz))

            // Ney kaydı: perdeye göre kaydırılır; az nefeste koyu, nefes arttıkça parlak.
            let gr = gurultu()
            hava += (gr - hava) * hk
            var neySesi = 1.2 * neyOrnek.isle(f: fAn, nefes: genlik, sr: sr) * ustelSes(genlik)
            neySesi += 0.04 * hava * genlik + 0.25 * hava * uflemeZ

            // Usûl: sekizlik adımlarda düm/tek.
            if let u {
                let adim = Int(Double(ornek) * ornekBasinaAdim) % u.adimSayisi
                if adim != sonAdim {
                    sonAdim = adim
                    if u.dum.contains(adim) { dumZ = 1; dumP = 1; dumA = 0.8; zilZ = max(zilZ, 0.4); usulDum &+= 1 }
                    if let k = u.tek[adim] { tekZ = 1; tekA = 0.7 * k; zilZ = max(zilZ, 0.6 * k); usulTek &+= 1 }
                }
            } else { sonAdim = -1 }

            // Bendir: düm = 95→58 Hz kayan zar sesi; tek = kenarda kısa, parlak şaplak; zil = arkadaki teller.
            var bendir: Float = 0
            if dumZ > 0.0005 || tekZ > 0.0005 || zilZ > 0.0005 {
                dumZ *= dumS; dumP *= dumPS; tekZ *= tekS; zilZ *= zilS
                dumFaz += (58 + 37 * dumP) * dt; dumFaz -= floor(dumFaz)
                dumSuz += (gr - dumSuz) * 0.02
                bendir += (0.95 * sin(ikiPi * dumFaz) + 1.5 * dumSuz * dumP) * dumZ * dumA
                // tek: 900 Hz çevresinde bant gürültü + 340 Hz çınlama
                let tb = tekSuz.bant(gr, gt, 0.5)
                tekFaz += 340 * dt; tekFaz -= floor(tekFaz)
                bendir += (1.1 * tb + 0.25 * sin(ikiPi * tekFaz)) * tekZ * tekA
                bendir += 0.14 * zilSuz.bant(gr, gz, 0.7) * zilZ
            }

            ornek &+= 1
            let kuru = neySesi + 0.8 * bendir
            let islak = yanki.isle(kuru)
            cikis[i] = tanh((kuru * 0.75 + islak * 0.45) * 0.9) * 0.9
        }
        nefesSimdi = genlik
        titremeSimdi = sin(ikiPi * vibFaz)
    }
}

/// Ney kaydı (Sesler/ney-dongu.wav, CC0 — LISANS.md): kesintisiz döngü, perdeye göre hızlandırılıp yavaşlatılarak çalınır.
/// Pes perdeler daha büyük bir ney gibi koyulaşır (gerçek neyde de öyle).
struct NeyOrnegi {
    static let tabanHz: Float = 620.4      // döngünün ölçülen perdesi
    static let ornekSiklik: Float = 44100
    private static let veri: [Float] = {
        guard let url = Bundle.main.url(forResource: "ney-dongu", withExtension: "wav"),
              let f = try? AVAudioFile(forReading: url),
              let b = AVAudioPCMBuffer(pcmFormat: f.processingFormat, frameCapacity: AVAudioFrameCount(f.length)),
              (try? f.read(into: b)) != nil, let k = b.floatChannelData?[0] else { return [] }
        return Array(UnsafeBufferPointer(start: k, count: Int(b.frameLength)))
    }()

    private let ornek = NeyOrnegi.veri
    private var konum: Double = 0
    private var parlak: Float = 0

    mutating func isle(f: Float, nefes: Float, sr: Float) -> Float {
        let n = ornek.count
        guard n > 4 else { return 0 }
        konum += Double(f / Self.tabanHz * Self.ornekSiklik / sr)
        if konum >= Double(n) { konum -= Double(n) }
        // Kübik (Catmull-Rom) ara değer
        let i = Int(konum), t = Float(konum - Double(i))
        let y0 = ornek[(i + n - 1) % n], y1 = ornek[i], y2 = ornek[(i + 1) % n], y3 = ornek[(i + 2) % n]
        let y = y1 + 0.5 * t * (y2 - y0 + t * (2 * y0 - 5 * y1 + 4 * y2 - y3 + t * (3 * (y1 - y2) + y3 - y0)))
        // Az nefeste koyu: tek kutuplu alçak geçiren 1,2 kHz → 10 kHz.
        let k = 1 - exp(-2 * Float.pi * (1200 + 8800 * nefes) / sr)
        parlak += (y - parlak) * k
        return parlak
    }
}
