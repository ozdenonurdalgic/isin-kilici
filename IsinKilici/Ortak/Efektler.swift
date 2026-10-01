import Foundation

/// Nefesten/güçten ses yüksekliği: sıfırdan başlar, 30 dB'lik üstel eğri (kulakta düzgün kabarır).
func ustelSes(_ x: Float) -> Float { (pow(10, 1.5 * x) - 1) / (pow(10, 1.5) - 1) }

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

/// Küçük Schroeder/Freeverb yankısı: 4 tarak + 2 tüm-geçiren, mono.
/// Varsayılan: geniş, yumuşak bir oda (cami/tekke). Org için uzun, katedral gibi (uzunluk 2, geri besleme 0,92).
struct Yanki {
    private var taraklar: [[Float]] = []
    private var tarakSira: [Int] = []
    private var tarakSuz: [Float] = []
    private var tumler: [[Float]] = []
    private var tumSira: [Int] = []
    private var geriBesleme: Float = 0.86
    private let sonum: Float = 0.3

    init(sr: Float = 48000, uzunluk: Float = 1.4, geriBesleme: Float = 0.86) {
        let olcek = sr / 44100
        self.geriBesleme = geriBesleme
        taraklar = [1557, 1617, 1491, 1422].map { [Float](repeating: 0, count: Int(Float($0) * olcek * uzunluk)) }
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
