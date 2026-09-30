import Foundation
import simd

enum PaketTuru: UInt8 {
    case ping = 0x02, pong = 0x03, carpisma = 0x10
    case poz = 0x20, sayim = 0x21, hazir = 0x22, isabet = 0x23, bitti = 0x24
    case nisan = 0x25, kalibre = 0x26
}

enum Evre: Equatable {
    case bekliyor, sayim(Int), oyun, bitti(kazandim: Bool), nisan
}

/// Karşı telefonla bağlantı, geri sayım + kalibrasyon ve hakemlik (PROTOKOL.md). iPhone hakemdir.
final class Duello: ObservableObject {
    static let tamCan = 5

    @Published private(set) var aktif = false
    @Published private(set) var bagli = false
    @Published private(set) var gecikme: Int?
    @Published private(set) var hata: String?
    @Published private(set) var evre = Evre.bekliyor
    @Published private(set) var benimCan = tamCan
    @Published private(set) var rakipCan = tamCan
    @Published private(set) var teshis = ""
    @Published private(set) var rakipRenk = 0

    var carpismaGeldi: (() -> Void)?
    var isabetGeldi: ((_ bana: Bool) -> Void)?
    var kilicAc: (() -> Void)?
    /// Nişan modunda her POZ'da rakibin arena çerçevesindeki bıçak yönü.
    var pozGeldi: ((V3) -> Void)?

    private let ag = AgSunucu()
    private var zamanlayici: Timer?
    private var sayimZamanlayici: Timer?
    private var sira: UInt8 = 0
    private var sonAlinan: TimeInterval = 0
    private var gorulenSiralar: [UInt8] = []

    private var kalibreAci: Double?
    private var sonYerel = V3(0, 1, 0)
    private var rakipYon: V3?
    private var rakipHiz = 0.0
    private var rakipZaman: TimeInterval = 0
    private var hakem = Hakem()
    private var sonTeshis: TimeInterval = 0

    init() {
        ag.alindi = { [weak self] in self?.al($0) }
        ag.hataOldu = { [weak self] in self?.hata = $0 }
    }

    var oyunda: Bool { evre == .oyun }

    var durumMetni: String {
        if let hata { return hata }
        guard bagli else { return "Android bekleniyor… (aynı Wi-Fi)" }
        return gecikme.map { "Bağlandı · gecikme ≈ \($0) ms" } ?? "Bağlandı"
    }

    func degistir() { aktif ? durdur() : baslat() }

    func baslat() {
        guard !aktif else { return }
        aktif = true
        hata = nil
        ag.baslat()
        zamanlayici = Timer.scheduledTimer(withTimeInterval: 1, repeats: true) { [weak self] _ in self?.tik() }
    }

    func durdur() {
        guard aktif else { return }
        aktif = false
        zamanlayici?.invalidate(); zamanlayici = nil
        ag.durdur()
        bagli = false
        gecikme = nil
        oyunuBirak()
    }

    /// "Başla" / "Rövanş": iki telefonda 3-2-1, sıfırda kalibrasyon.
    func basla() {
        guard bagli else { return }
        sayimBaslat()
    }

    /// Nişan: iPhone kamerasında rakibin kılıcı. Android kılıcını açar, Kilitle'de kalibre olur.
    func nisanBaslat() {
        guard bagli, !oyunda else { return }
        sayimZamanlayici?.invalidate()
        evre = .nisan
        gonderGuvenli(.nisan, [1])
    }

    func nisanBitir() {
        guard evre == .nisan else { return }
        gonderGuvenli(.nisan, [0])
        evre = .bekliyor
    }

    /// iPhone rakibi kilitlediği an Android yatay açısını −Y'ye sıfırlar.
    func kilitle() {
        if evre == .nisan { gonderGuvenli(.kalibre) }
    }

    /// Düello dışında yerel ivme çarpışması öbür telefona aynalanır.
    func carpismaBildir() {
        if bagli, !oyunda { gonder(.carpisma) }
    }

    /// Kılıçtan her hareket örneği: `yerelYon` telefonun üst kenarının (bıçağın) kendi dünyasındaki yönü.
    func hareket(yerelYon: V3, hiz: Double) {
        sonYerel = yerelYon
        guard oyunda, let aci = kalibreAci else { return }
        let benim = Arena.dondur(yerelYon, aci)
        let t = simdi()
        guard let rakip = rakipYon, t - rakipZaman < 0.25 else { return }
        let olay = hakem.adim(iphone: benim, iphoneHiz: hiz, android: rakip, androidHiz: rakipHiz, zaman: t)
        if t - sonTeshis > 0.1 {
            sonTeshis = t
            teshis = String(format: "yön %.2f %.2f %.2f · bıçaklar arası %.2f m",
                            benim.x, benim.y, benim.z, hakem.sonBicakMesafesi)
        }
        switch olay {
        case .carpisma?:
            gonderGuvenli(.carpisma)
            carpismaGeldi?()
        case .isabet(let hedefAndroid)?:
            if hedefAndroid { rakipCan -= 1 } else { benimCan -= 1 }
            gonderGuvenli(.isabet, [hedefAndroid ? 1 : 0, UInt8(benimCan), UInt8(rakipCan)])
            isabetGeldi?(!hedefAndroid)
            if benimCan == 0 || rakipCan == 0 {
                let kazandim = rakipCan == 0
                gonderGuvenli(.bitti, [kazandim ? 0 : 1])
                evre = .bitti(kazandim: kazandim)
            }
        case nil: break
        }
    }

    private func sayimBaslat() {
        gonderGuvenli(.sayim)
        kilicAc?()
        benimCan = Self.tamCan
        rakipCan = Self.tamCan
        kalibreAci = nil
        rakipYon = nil
        hakem = Hakem()
        evre = .sayim(3)
        sayimZamanlayici?.invalidate()
        var kalan = 3
        sayimZamanlayici = Timer.scheduledTimer(withTimeInterval: 1, repeats: true) { [weak self] z in
            guard let self else { z.invalidate(); return }
            kalan -= 1
            if kalan > 0 { self.evre = .sayim(kalan); return }
            z.invalidate()
            // iPhone rakibe +Y yönünde bakar.
            self.kalibreAci = Arena.kalibreAci(yerel: self.sonYerel, hedef: .pi / 2)
            self.evre = .oyun
        }
    }

    private func oyunuBirak() {
        sayimZamanlayici?.invalidate(); sayimZamanlayici = nil
        evre = .bekliyor
        teshis = ""
    }

    private func simdi() -> TimeInterval { ProcessInfo.processInfo.systemUptime }
    private func ms() -> UInt32 { UInt32(truncatingIfNeeded: Int64(simdi() * 1000)) }

    private func tik() {
        if bagli, simdi() - sonAlinan > 3 {
            bagli = false
            gecikme = nil
            oyunuBirak()
        }
        if bagli { gonder(.ping, bayt(ms())) }
    }

    private func gonder(_ tur: PaketTuru, _ veri: [UInt8] = []) {
        sira &+= 1
        ag.gonder(Data([tur.rawValue, sira] + veri))
    }

    /// Önemli olaylar UDP kaybına karşı aynı sırayla üç kez gider; alan taraf tekrarı atar.
    private func gonderGuvenli(_ tur: PaketTuru, _ veri: [UInt8] = []) {
        sira &+= 1
        let paket = Data([tur.rawValue, sira] + veri)
        for i in 0..<3 {
            DispatchQueue.main.asyncAfter(deadline: .now() + 0.03 * Double(i)) { [weak self] in self?.ag.gonder(paket) }
        }
    }

    private func al(_ d: Data) {
        let b = [UInt8](d)
        guard b.count >= 2, let tur = PaketTuru(rawValue: b[0]) else { return }
        sonAlinan = simdi()
        if !bagli { bagli = true; hata = nil }
        let veri = Array(b.dropFirst(2))
        switch tur {
        case .ping: gonder(.pong, veri)
        case .pong:
            guard veri.count == 4 else { return }
            gecikme = Int(ms() &- sayi(veri)) / 2
        case .poz:
            guard veri.count >= 7 else { return }
            if veri.count >= 8 { rakipRenk = Int(veri[7]) }
            let v = V3(Double(int16(veri, 0)), Double(int16(veri, 2)), Double(int16(veri, 4))) / 32767
            rakipYon = simd_length(v) > 0.5 ? simd_normalize(v) : nil
            rakipHiz = Double(veri[6]) / 255
            rakipZaman = simdi()
            if evre == .nisan, let y = rakipYon { pozGeldi?(y) }
        case .hazir:
            guard yeni(b[1]), evre != .oyun, evre != .nisan else { return }
            if case .sayim = evre { return }
            sayimBaslat()
        case .carpisma:
            if yeni(b[1]), !oyunda { carpismaGeldi?() }
        case .sayim, .isabet, .bitti, .nisan, .kalibre:
            break  // yalnız hakemden Android'e gider
        }
    }

    private func yeni(_ s: UInt8) -> Bool {
        if gorulenSiralar.contains(s) { return false }
        gorulenSiralar.append(s)
        if gorulenSiralar.count > 16 { gorulenSiralar.removeFirst() }
        return true
    }

    private func int16(_ b: [UInt8], _ i: Int) -> Int16 { Int16(bitPattern: UInt16(b[i]) | UInt16(b[i + 1]) << 8) }
    private func bayt(_ s: UInt32) -> [UInt8] { (0..<4).map { UInt8(truncatingIfNeeded: s >> (8 * $0)) } }
    private func sayi(_ b: [UInt8]) -> UInt32 { b.enumerated().reduce(0) { $0 | UInt32($1.element) << (8 * $1.offset) } }
}
