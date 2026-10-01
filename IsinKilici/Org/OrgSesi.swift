import AVFoundation

/// Org akoru: pedalda pes kök (16' + 8'), elde dört ses (8' + 4' + 2'). MIDI nota numaraları.
struct OrgAkoru {
    let ad: String
    let bas: Int
    let sesler: [Int]

    /// La minör; komşu akorlar ortak sesleri tutacak biçimde dizildi (yumuşak geçiş).
    static let hepsi: [OrgAkoru] = [
        OrgAkoru(ad: "Am", bas: 45, sesler: [57, 60, 64, 69]),
        OrgAkoru(ad: "F", bas: 41, sesler: [53, 57, 60, 65]),
        OrgAkoru(ad: "C", bas: 48, sesler: [55, 60, 64, 67]),
        OrgAkoru(ad: "G", bas: 43, sesler: [55, 59, 62, 67]),
        OrgAkoru(ad: "Em", bas: 40, sesler: [55, 59, 64, 67]),
        OrgAkoru(ad: "Dm", bas: 50, sesler: [53, 57, 62, 65]),
    ]

    static func hz(_ midi: Int) -> Float { 440 * pow(2, Float(midi - 69) / 12) }
}

/// Kilise orgu (Interstellar havası): borulu org akorları + arpej + saat tikleri + uzun katedral yankısı; anlık sentez.
final class OrgSesi {
    static let arpejTempo: Double = 96      // dörtlük/dk; arpej sekizlik çalar
    static let tikAraligi: Double = 1.25    // s; filmde Miller gezegeninde her tik Dünya'da bir gün
    private static let tabloBoyu = 2048

    private let motor = AVAudioEngine()
    private var kaynak: AVAudioSourceNode?
    private(set) var calisiyor = false

    // Ana iş parçacığı yazar, ses iş parçacığı okur.
    var guc: Float = 0              // 0–1; nefes/kabarma
    var akorSirasi = 0
    var arpejAcik = false
    var saatAcik = false

    // Ses iş parçacığı yazar, ana iş parçacığı okur.
    private(set) var gucSimdi: Float = 0
    private(set) var tikSayaci = 0
    private(set) var arpejSayaci = 0

    // Dalga tabloları: principal (diyapazon) borusu ve flüt borusu.
    private let principal: [Float]
    private let flut: [Float]

    // Yalnız ses iş parçacığının durumu
    // İki banka × 14 boru, düz dizide (banka b, boru j → b·14 + j).
    private var bankaF = [Float](repeating: 0, count: 28)
    private var bankaA = [Float](repeating: 0, count: 28)
    private var bankaFaz = [Float](repeating: 0, count: 28)
    private var aktif = 0, karisim: Float = 1, sonAkor = -1
    private var genlik: Float = 0
    private var ciflemeZ: Float = 0, cifleme = Suzgec()
    private var arpF: Float = 0, arpZ: Float = 0, arpAtak: Float = 0, arpFaz: Float = 0, arpFaz2: Float = 0
    private var tikZ: Float = 0, tikFaz1: Float = 0, tikFaz2: Float = 0
    private var ornek: Int64 = 0, sonArpAdim = -1, sonTik = -1
    private var yanki = Yanki()
    private var tohum: UInt32 = 0x3C6EF372

    init() {
        let n = Self.tabloBoyu
        func tablo(_ harmonikler: [Float]) -> [Float] {
            var t = [Float](repeating: 0, count: n)
            for i in 0..<n {
                let p = 2 * Float.pi * Float(i) / Float(n)
                for (k, a) in harmonikler.enumerated() { t[i] += a * sin(Float(k + 1) * p) }
            }
            let tepe = t.map(abs).max() ?? 1
            return t.map { $0 / tepe }
        }
        principal = tablo([1, 0.5, 0.32, 0.22, 0.14, 0.1, 0.07, 0.05])
        flut = tablo([1, 0.08, 0.22, 0, 0.06])
    }

    func baslat(kayit: Bool) {
        SesOturumu.ayarla(kayit: kayit)
        if kaynak == nil {
            let orneklem = motor.outputNode.outputFormat(forBus: 0).sampleRate
            let sr = orneklem > 0 ? orneklem : 48000
            let bicim = AVAudioFormat(standardFormatWithSampleRate: sr, channels: 1)!
            yanki = Yanki(sr: Float(sr), uzunluk: 2, geriBesleme: 0.92)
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

    private func gurultu() -> Float {
        tohum ^= tohum << 13; tohum ^= tohum >> 17; tohum ^= tohum << 5
        return Float(tohum) / Float(UInt32.max) * 2 - 1
    }

    /// Akorun boruları: 0–1 pedal (16', 8'), sonra her ses için 8', 4', 2'.
    private func bankaKur(_ b: Int, _ akor: OrgAkoru) {
        let o = b * 14
        let kok = OrgAkoru.hz(akor.bas)
        bankaF[o] = kok; bankaA[o] = 0.55
        bankaF[o + 1] = kok * 2; bankaA[o + 1] = 0.3
        for (i, m) in akor.sesler.enumerated() {
            let f = OrgAkoru.hz(m)
            bankaF[o + 2 + i * 3] = f; bankaA[o + 2 + i * 3] = 0.3
            bankaF[o + 3 + i * 3] = f * 2; bankaA[o + 3 + i * 3] = 0.12
            bankaF[o + 4 + i * 3] = f * 4; bankaA[o + 4 + i * 3] = 0.05
        }
    }

    private func oku(_ t: [Float], _ faz: Float) -> Float {
        let x = faz * Float(Self.tabloBoyu)
        let i = Int(x), k = x - Float(i)
        return t[i & (Self.tabloBoyu - 1)] * (1 - k) + t[(i + 1) & (Self.tabloBoyu - 1)] * k
    }

    private func uret(_ cikis: UnsafeMutablePointer<Float>, _ n: Int, _ sr: Float) {
        let hedefGuc = ustelSes(guc), sira = akorSirasi, arpejVar = arpejAcik, saatVar = saatAcik
        let akor = OrgAkoru.hepsi[sira]
        if sira != sonAkor {
            // Yeni akor öbür bankaya kurulur, 0,6 s'de oraya geçilir; borular konuşurken kısa bir hava "çuf"u.
            if sonAkor < 0 { bankaKur(aktif, akor); karisim = 1 } else {
                aktif = 1 - aktif
                bankaKur(aktif, akor)
                karisim = 0
                ciflemeZ = 1
            }
            sonAkor = sira
        }
        let dt = 1 / sr
        let ikiPi = 2 * Float.pi
        let atak = 1 - exp(-dt / 0.4), birakma = 1 - exp(-dt / 1.5)   // kabarma kutusu: yavaş açılır, daha yavaş kapanır
        let gecis = dt / 0.6
        let ciflemeS = exp(-dt / 0.06), arpS = exp(-dt / 0.35), tikS = exp(-dt / 0.015)
        let gc = tan(Float.pi * 1500 / sr)
        let ornekBasinaArp = Self.arpejTempo / 60 * 2 / Double(sr)
        let tikBasinaOrnek = Self.tikAraligi * Double(sr)
        let desen = [0, 1, 2, 3, 2, 1]

        for i in 0..<n {
            genlik += (hedefGuc - genlik) * (hedefGuc > genlik ? atak : birakma)
            karisim = min(karisim + gecis, 1)
            ciflemeZ *= ciflemeS

            // Akor boruları: iki banka arasında eşit güçlü geçiş.
            var ped: Float = 0
            let kA = sin(0.5 * Float.pi * karisim), kE = cos(0.5 * Float.pi * karisim)
            for b in 0..<2 {
                let k = b == aktif ? kA : kE
                guard k > 0.001 else { continue }
                var toplam: Float = 0
                for j in (b * 14)..<(b * 14 + 14) {
                    var f = bankaFaz[j] + bankaF[j] * dt
                    f -= floor(f)
                    bankaFaz[j] = f
                    toplam += bankaA[j] * oku(principal, f)
                }
                ped += toplam * k
            }
            let gr = gurultu()
            var kuru = 0.32 * ped * genlik + 0.12 * cifleme.bant(gr, gc, 0.6) * ciflemeZ * genlik

            // Arpej: sekizliklerle akorun sesleri bir oktav yukarıda (0-1-2-3-2-1), flüt borusu.
            if arpejVar {
                let adim = Int(Double(ornek) * ornekBasinaArp)
                if adim != sonArpAdim {
                    sonArpAdim = adim
                    arpF = OrgAkoru.hz(akor.sesler[desen[adim % desen.count]] + 12)
                    arpZ = 1; arpAtak = 0
                    arpejSayaci &+= 1
                }
            }
            if arpZ > 0.001 {
                arpZ *= arpS
                arpAtak = min(arpAtak + dt / 0.004, 1)
                arpFaz += arpF * dt; arpFaz -= floor(arpFaz)
                arpFaz2 += arpF * 2 * dt; arpFaz2 -= floor(arpFaz2)
                let ses = oku(flut, arpFaz) + 0.3 * oku(flut, arpFaz2)
                kuru += 0.3 * ses * arpZ * arpAtak * pow(genlik, 0.7)
            }

            // Saat: 1,25 s'de bir tahta tık; kabarmadan bağımsız.
            if saatVar {
                let tik = Int(Double(ornek) / tikBasinaOrnek)
                if tik != sonTik { sonTik = tik; tikZ = 1; tikSayaci &+= 1 }
            }
            if tikZ > 0.001 {
                tikZ *= tikS
                tikFaz1 += 2400 * dt; tikFaz1 -= floor(tikFaz1)
                tikFaz2 += 3700 * dt; tikFaz2 -= floor(tikFaz2)
                kuru += 0.3 * (sin(ikiPi * tikFaz1) + 0.5 * sin(ikiPi * tikFaz2) + 0.6 * gr) * tikZ
            }

            ornek &+= 1
            let islak = yanki.isle(kuru)
            cikis[i] = tanh((kuru * 0.6 + islak * 0.7) * 0.9) * 0.9
        }
        gucSimdi = genlik
    }
}
