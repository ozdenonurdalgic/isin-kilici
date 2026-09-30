import Foundation
import simd

typealias V3 = SIMD3<Double>

/// Açı modeli (PLAN.md): eller sabit varsayılır, bıçaklar telefonların yönünden 3B hesaplanır.
/// Arena: iPhone eli orijinde, Android eli +Y'de, Z yukarı. Birimler metre.
enum Arena {
    // Ayar sabitleri: iki telefonla denerken buradan inceltilir.
    static let elArasi = 1.0
    static let kabzaPayi = 0.15          // elden bıçak başlangıcına
    static let bicakBoyu = 1.0
    static let govdeGeride = 0.2         // gövde ekseni elin bu kadar arkasında
    static let govdeYaricap = 0.22
    static let govdeAlt = -1.1, govdeUst = 0.5   // ele göre yükseklik
    static let carpismaMesafesi = 0.07
    static let isabetHizi = 0.15         // 0–1; bundan yavaş değme isabet sayılmaz
    static let savusturmaSuresi = 0.3    // s; çarpışmadan sonra bu kadar isabet yok
    static let isabetAraligi = 0.8       // s; aynı saldırganın iki isabeti arası
    static let carpismaAraligi = 0.25    // s

    static let iphoneEl = V3(0, 0, 0)
    static let androidEl = V3(0, elArasi, 0)
    static let iphoneGovde = (V3(0, -govdeGeride, govdeAlt), V3(0, -govdeGeride, govdeUst))
    static let androidGovde = (V3(0, elArasi + govdeGeride, govdeAlt), V3(0, elArasi + govdeGeride, govdeUst))

    static func bicak(el: V3, yon: V3) -> (V3, V3) {
        (el + kabzaPayi * yon, el + (kabzaPayi + bicakBoyu) * yon)
    }

    /// Kalibrasyon anında kılıç rakibe doğrultulmuştur: yerel yatay açıyı hedefe çeviren döndürme.
    static func kalibreAci(yerel: V3, hedef: Double) -> Double { hedef - atan2(yerel.y, yerel.x) }

    static func dondur(_ v: V3, _ aci: Double) -> V3 {
        let c = cos(aci), s = sin(aci)
        return V3(c * v.x - s * v.y, s * v.x + c * v.y, v.z)
    }

    /// İki doğru parçası arası en kısa mesafe (Ericson, Real-Time Collision Detection 5.1.9).
    static func mesafe(_ p1: V3, _ q1: V3, _ p2: V3, _ q2: V3) -> Double {
        let d1 = q1 - p1, d2 = q2 - p2, r = p1 - p2
        let a = simd_dot(d1, d1), e = simd_dot(d2, d2), f = simd_dot(d2, r)
        let c = simd_dot(d1, r), b = simd_dot(d1, d2), payda = a * e - b * b
        var s = payda > 1e-9 ? simd_clamp((b * f - c * e) / payda, 0, 1) : 0
        var t = (b * s + f) / e
        if t < 0 { t = 0; s = simd_clamp(-c / a, 0, 1) }
        else if t > 1 { t = 1; s = simd_clamp((b - c) / a, 0, 1) }
        return simd_length((p1 + d1 * s) - (p2 + d2 * t))
    }

    /// Bıçakların taşıdığı doğrular arası işaretli mesafe ve en yakın noktaların iki bıçağın içinde olup olmadığı.
    /// Hızlı savuruşta bıçaklar iki örnek arasında birbirinin içinden geçer; işaretin dönmesi bunu yakalar.
    static func gecis(_ p1: V3, _ q1: V3, _ p2: V3, _ q2: V3) -> (isaret: Double, icinde: Bool)? {
        let d1 = q1 - p1, d2 = q2 - p2
        let n = simd_cross(d1, d2)
        guard simd_length(n) > 1e-3 else { return nil }
        let r = p1 - p2
        let a = simd_dot(d1, d1), e = simd_dot(d2, d2), f = simd_dot(d2, r)
        let c = simd_dot(d1, r), b = simd_dot(d1, d2), payda = a * e - b * b
        let s = (b * f - c * e) / payda, t = (a * f - b * c) / payda
        return (simd_dot(p2 - p1, simd_normalize(n)), (0...1).contains(s) && (0...1).contains(t))
    }
}

/// iPhone hakemdir: her hareket örneğinde iki bıçağı ve gövdeleri karşılaştırır.
struct Hakem {
    enum Olay { case carpisma, isabet(hedefAndroid: Bool) }

    private(set) var sonBicakMesafesi = 0.0
    private var oncekiGecis: (isaret: Double, icinde: Bool)?
    private var oncekiYakin = false
    private var sonCarpisma = -10.0
    private var sonIsabet = [-10.0, -10.0]      // [iPhone vurdu, Android vurdu]
    private var oncekiGovdede = [false, false]

    mutating func adim(iphone: V3, iphoneHiz: Double, android: V3, androidHiz: Double, zaman: Double) -> Olay? {
        let (i0, i1) = Arena.bicak(el: Arena.iphoneEl, yon: iphone)
        let (a0, a1) = Arena.bicak(el: Arena.androidEl, yon: android)

        // 1) Bıçak bıçağa: yaklaşınca ya da içinden geçince.
        sonBicakMesafesi = Arena.mesafe(i0, i1, a0, a1)
        let yakin = sonBicakMesafesi < Arena.carpismaMesafesi
        let gecis = Arena.gecis(i0, i1, a0, a1)
        var carpti = yakin && !oncekiYakin
        if let g = gecis, let o = oncekiGecis, g.icinde, o.icinde, (g.isaret > 0) != (o.isaret > 0) { carpti = true }
        oncekiYakin = yakin
        oncekiGecis = gecis

        // 2) Bıçak gövdeye: girdiği an, yeterince hızlıysa ve az önce savuşturulmadıysa.
        let iphoneDegdi = govdeyeGirdi(0, i0, i1, Arena.androidGovde)
        let androidDegdi = govdeyeGirdi(1, a0, a1, Arena.iphoneGovde)

        if carpti, zaman - sonCarpisma > Arena.carpismaAraligi {
            sonCarpisma = zaman
            return .carpisma
        }
        guard zaman - sonCarpisma > Arena.savusturmaSuresi else { return nil }
        if iphoneDegdi, iphoneHiz > Arena.isabetHizi, zaman - sonIsabet[0] > Arena.isabetAraligi {
            sonIsabet[0] = zaman
            return .isabet(hedefAndroid: true)
        }
        if androidDegdi, androidHiz > Arena.isabetHizi, zaman - sonIsabet[1] > Arena.isabetAraligi {
            sonIsabet[1] = zaman
            return .isabet(hedefAndroid: false)
        }
        return nil
    }

    private mutating func govdeyeGirdi(_ k: Int, _ b0: V3, _ b1: V3, _ govde: (V3, V3)) -> Bool {
        let icerde = Arena.mesafe(b0, b1, govde.0, govde.1) < Arena.govdeYaricap
        defer { oncekiGovdede[k] = icerde }
        return icerde && !oncekiGovdede[k]
    }
}
