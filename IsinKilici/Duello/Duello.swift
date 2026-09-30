import Foundation

enum PaketTuru: UInt8 {
    case ping = 0x02, pong = 0x03, carpisma = 0x10
}

/// Karşı telefonla bağlantı, gecikme ölçümü ve olay aynalama (PROTOKOL.md).
final class Duello: ObservableObject {
    @Published private(set) var aktif = false
    @Published private(set) var bagli = false
    @Published private(set) var gecikme: Int?
    @Published private(set) var hata: String?

    var carpismaGeldi: (() -> Void)?

    private let ag = AgSunucu()
    private var zamanlayici: Timer?
    private var sira: UInt8 = 0
    private var sonAlinan: TimeInterval = 0

    init() {
        ag.alindi = { [weak self] in self?.al($0) }
        ag.hataOldu = { [weak self] in self?.hata = $0 }
    }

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
    }

    func carpismaBildir() {
        if bagli { gonder(.carpisma) }
    }

    private func simdi() -> TimeInterval { ProcessInfo.processInfo.systemUptime }
    private func ms() -> UInt32 { UInt32(truncatingIfNeeded: Int64(simdi() * 1000)) }

    private func tik() {
        if bagli, simdi() - sonAlinan > 3 { bagli = false; gecikme = nil }
        if bagli { gonder(.ping, bayt(ms())) }
    }

    private func gonder(_ tur: PaketTuru, _ veri: [UInt8] = []) {
        sira &+= 1
        ag.gonder(Data([tur.rawValue, sira] + veri))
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
        case .carpisma: carpismaGeldi?()
        }
    }

    private func bayt(_ s: UInt32) -> [UInt8] { (0..<4).map { UInt8(truncatingIfNeeded: s >> (8 * $0)) } }
    private func sayi(_ b: [UInt8]) -> UInt32 { b.enumerated().reduce(0) { $0 | UInt32($1.element) << (8 * $1.offset) } }
}
