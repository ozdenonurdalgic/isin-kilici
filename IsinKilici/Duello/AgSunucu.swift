import Foundation
import Network

/// iPhone tarafı: Bonjour ile `_isinkilici._udp` yayınlar, Android'den gelen UDP'yi dinler, aynı bağlantıdan cevap yazar (PROTOKOL.md).
final class AgSunucu {
    var alindi: ((Data) -> Void)?
    var hataOldu: ((String) -> Void)?

    private var dinleyici: NWListener?
    private var baglanti: NWConnection?

    func baslat() {
        guard dinleyici == nil else { return }
        do {
            let d = try NWListener(using: .udp)
            d.service = NWListener.Service(name: "IsinKilici", type: "_isinkilici._udp")
            d.newConnectionHandler = { [weak self] b in self?.kabul(b) }
            d.stateUpdateHandler = { [weak self] durum in
                if case .failed(let hata) = durum { self?.hataOldu?("Ağ: \(hata)") }
            }
            d.start(queue: .main)
            dinleyici = d
        } catch {
            hataOldu?("Ağ: \(error)")
        }
    }

    func durdur() {
        baglanti?.cancel(); baglanti = nil
        dinleyici?.cancel(); dinleyici = nil
    }

    func gonder(_ veri: Data) {
        baglanti?.send(content: veri, completion: .idempotent)
    }

    private func kabul(_ b: NWConnection) {
        baglanti?.cancel()  // yeni gelen eskisinin yerine geçer (Android yeniden açılmış olabilir)
        baglanti = b
        b.start(queue: .main)
        oku(b)
    }

    private func oku(_ b: NWConnection) {
        b.receiveMessage { [weak self] veri, _, _, hata in
            guard let self, self.baglanti === b else { return }
            if let veri, !veri.isEmpty { self.alindi?(veri) }
            if hata == nil { self.oku(b) }
        }
    }
}
