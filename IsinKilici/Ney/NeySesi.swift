import AVFoundation

/// Makam dizisi: perdeler karar perdesinden koma (53 eşit bölüm) cinsinden.
struct Makam {
    let ad: String
    let karar: Float          // Hz
    let komalar: [Int]
    let perdeler: [String]

    func hz(_ sira: Int) -> Float { karar * pow(2, Float(komalar[sira]) / 53) }

    static let hepsi: [Makam] = [
        Makam(ad: "Rast", karar: 293.66, komalar: [0, 9, 17, 22, 31, 40, 48, 53],
              perdeler: ["Rast", "Dügâh", "Segâh", "Çârgâh", "Nevâ", "Hüseynî", "Eviç", "Gerdâniye"]),
        Makam(ad: "Uşşak", karar: 329.63, komalar: [0, 8, 13, 22, 31, 35, 44, 53],
              perdeler: ["Dügâh", "Segâh", "Çârgâh", "Nevâ", "Hüseynî", "Acem", "Gerdâniye", "Muhayyer"]),
        Makam(ad: "Hicaz", karar: 329.63, komalar: [0, 5, 17, 22, 31, 39, 44, 53],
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

/// Ney (nefesli, perdeler arası kayan, titreşimli) + bendir + yankı; dosyasız, anlık sentez.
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
    private var boru = NeyBorusu(), tekSuz = Suzgec(), zilSuz = Suzgec(), hava: Float = 0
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

    /// Nefesten ses yüksekliği: sıfırdan başlar, 30 dB'lik üstel eğri (kulakta düzgün kabarır).
    static func yumusakSes(_ nefes: Float) -> Float { (pow(10, 1.5 * nefes) - 1) / (pow(10, 1.5) - 1) }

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

            // Vibrato: nota tutuldukça yavaşça derinleşir (en çok ±14 sent).
            vibFaz += 5.2 * dt; vibFaz -= floor(vibFaz)
            let vibDerinlik = 0.008 * min(max((tutma - 0.5) / 1.2, 0), 1) * (0.5 + 0.5 * genlik)
            let fAn = f * (1 + vibDerinlik * sin(ikiPi * vibFaz))

            // Ney borusu (fiziksel model): az nefeste hışırtılı ve titrek, nefes arttıkça dolgun.
            let gr = gurultu()
            hava += (gr - hava) * hk
            var neySesi = 1.1 * boru.isle(f: fAn, nefes: genlik, gurultu: gr, sr: sr) * Self.yumusakSes(genlik)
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

/// Ney borusu: STK Flute türü dalga kılavuzu (Cook). Nefes basıncı ağızlıktaki jet gecikmesinden geçip
/// x·(x²−1) doğrusalsızlığına çarpar, boru gecikmesinde gidip gelir; perdeyi boru uzunluğu belirler.
/// Boru gecikmesi sr / (f·⅔) + 0,8: model ³⁄₂ oranında tiz çalar; +0,8 örnek ölçülerek bulundu (±10 sent).
struct NeyBorusu {
    private var boru = [Float](repeating: 0, count: 2048), jet = [Float](repeating: 0, count: 2048)
    private var yaz = 0
    private var suz: Float = 0, dcX: Float = 0, dcY: Float = 0

    private func oku(_ hat: [Float], _ gecikme: Float) -> Float {
        var r = Float(yaz) - gecikme
        if r < 0 { r += Float(hat.count) }
        let i = Int(r), k = r - Float(i)
        return hat[i & 2047] * (1 - k) + hat[(i + 1) & 2047] * k
    }

    mutating func isle(f: Float, nefes: Float, gurultu: Float, sr: Float) -> Float {
        let gecikme = min(sr / (f * 0.66666) + 0.8, 2000)
        let kutup = 0.7 - 0.1 * 22050 / sr
        // Basınç 0,9–1,25 dışında model susar ya da üst registere atlar (bütün perdelerde ölçüldü).
        // Az nefeste de çalabilsin diye hemen bu aralığa çıkar; ses yüksekliğini yumusakSes ayarlar.
        var basinc = (0.95 + 0.17 * nefes) * min(nefes * 25, 1)
        basinc += basinc * 0.3 * gurultu                         // nefes türbülansı
        let boruCikis = oku(boru, gecikme)
        suz = (1 - kutup) * -boruCikis + kutup * suz              // borudaki kayıp (alçak geçiren)
        dcY = suz - dcX + 0.995 * dcY; dcX = suz                  // DC engelleyici
        jet[yaz] = basinc - 0.5 * dcY
        let fark = oku(jet, gecikme * 0.32 - 1)
        let j = min(max(fark * (fark * fark - 1), -1), 1)
        boru[yaz] = j + 0.5 * dcY
        yaz = (yaz + 1) & 2047
        return 0.3 * boruCikis
    }
}

/// TPT durum değişkenli süzgeç (Zavalishin); g = tan(π·fc/sr), r2 = 1/Q.
struct Suzgec {
    private var s1: Float = 0, s2: Float = 0

    mutating func bant(_ x: Float, _ g: Float, _ r2: Float) -> Float {
        let yuksek = (x - (r2 + g) * s1 - s2) / (1 + r2 * g + g * g)
        let bant = g * yuksek + s1
        s1 = g * yuksek + bant
        let alcak = g * bant + s2
        s2 = g * bant + alcak
        return bant
    }
}

/// Küçük Schroeder/Freeverb yankısı: 4 tarak + 2 tüm-geçiren, mono. Geniş, yumuşak bir oda (cami/tekke hissi).
struct Yanki {
    private var taraklar: [[Float]] = []
    private var tarakSira: [Int] = []
    private var tarakSuz: [Float] = []
    private var tumler: [[Float]] = []
    private var tumSira: [Int] = []
    private let geriBesleme: Float = 0.86
    private let sonum: Float = 0.3

    init(sr: Float = 48000) {
        let olcek = sr / 44100
        taraklar = [1557, 1617, 1491, 1422].map { [Float](repeating: 0, count: Int(Float($0) * olcek * 1.4)) }
        tarakSira = [0, 0, 0, 0]
        tarakSuz = [0, 0, 0, 0]
        tumler = [556, 441].map { [Float](repeating: 0, count: Int(Float($0) * olcek)) }
        tumSira = [0, 0]
    }

    mutating func isle(_ x: Float) -> Float {
        guard !taraklar.isEmpty else { return 0 }
        var cikis: Float = 0
        for k in 0..<4 {
            let i = tarakSira[k]
            let y = taraklar[k][i]
            tarakSuz[k] = y * (1 - sonum) + tarakSuz[k] * sonum
            taraklar[k][i] = x * 0.25 + tarakSuz[k] * geriBesleme
            tarakSira[k] = (i + 1) % taraklar[k].count
            cikis += y
        }
        for k in 0..<2 {
            let i = tumSira[k]
            let b = tumler[k][i]
            let y = -cikis + b
            tumler[k][i] = cikis + b * 0.5
            tumSira[k] = (i + 1) % tumler[k].count
            cikis = y
        }
        return cikis
    }
}
