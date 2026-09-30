import SwiftUI

/// Büyünün adı söylenip hazır olunca çıkması için beklenen hareket.
enum BuyuHareketi {
    case savur      // dönme hızı tepesi
    case durt       // ileri dürt (savurma da sayılır)
    case cek        // kendine doğru çek
    case yok        // söylenince hemen olur
}

enum Buyu: String, CaseIterable, Identifiable {
    case lumos, nox, expelliarmus, stupefy, protego, leviosa, accio
    var id: Self { self }

    var ad: String {
        switch self {
        case .lumos: "Lumos"
        case .nox: "Nox"
        case .expelliarmus: "Expelliarmus"
        case .stupefy: "Stupefy"
        case .protego: "Protego"
        case .leviosa: "Wingardium Leviosa"
        case .accio: "Accio"
        }
    }

    var kisaAd: String { self == .leviosa ? "Leviosa" : ad }

    var renk: Color {
        switch self {
        case .lumos: Color(red: 1, green: 0.97, blue: 0.85)
        case .nox: Color(red: 0.45, green: 0.4, blue: 0.7)
        case .expelliarmus: Color(red: 1, green: 0.15, blue: 0.1)
        case .stupefy: Color(red: 1, green: 0.45, blue: 0.1)
        case .protego: Color(red: 0.35, green: 0.7, blue: 1)
        case .leviosa: Color(red: 0.75, green: 1, blue: 0.7)
        case .accio: Color(red: 1, green: 0.85, blue: 0.3)
        }
    }

    var hareket: BuyuHareketi {
        switch self {
        case .lumos, .leviosa, .protego: .savur
        case .nox: .yok
        case .expelliarmus, .stupefy: .durt
        case .accio: .cek
        }
    }

    var ipucu: String {
        switch hareket {
        case .savur: self == .protego ? "savur ya da asayı dik tut" : "asayı savur"
        case .durt: "ileri dürt"
        case .cek: "kendine doğru çek"
        case .yok: ""
        }
    }

    /// Tanıyıcının bu büyü için yazabileceği biçimler (sadeleştirilmiş, boşluksuz).
    /// Türkçe ağızla söylenen Latince'yi İngilizce tanıyıcı farklı yazabilir; yenileri teşhis satırından eklenir.
    var yazimlar: [String] {
        switch self {
        case .lumos: ["lumos", "lumus", "lumose", "loomis", "lumo", "lummos", "lewmos", "lumas"]
        case .nox: ["nox", "knox", "knocks", "nocks", "noks", "nokes"]
        case .expelliarmus: ["expelliarmus", "expeliarmus", "expelliarmos", "expelarmus", "expeliarmos",
                             "ekspelliarmus", "ekspeliarmus", "spelliarmus", "expelliamus"]
        case .stupefy: ["stupefy", "stupify", "stupefai", "stupefi", "stupafy", "stupafai", "stupidfy"]
        case .protego: ["protego", "protago", "protecgo", "protegu", "proteigo", "protegoh", "pertego"]
        case .leviosa: ["wingardiumleviosa", "leviosa", "leviousa", "leviossa", "leviosar", "levioza",
                        "wingardium", "vingardium"]
        case .accio: ["accio", "akio", "akyo", "axio", "akkio", "achio", "akeo", "ackio", "acio", "aqio"]
        }
    }

    /// Metnin son sözcüklerinde bir büyü adı arar (son söylenen kazanır).
    static func eslestir(_ metin: String) -> Buyu? {
        let sozcukler = sadelestir(metin).split(separator: " ").map(String.init)
        guard !sozcukler.isEmpty else { return nil }
        // Sondan başa: 1–3 sözcüklük pencereleri birleştirip her yazımla karşılaştır.
        for bitis in stride(from: sozcukler.count, to: 0, by: -1) {
            for uzunluk in 1...3 where bitis - uzunluk >= 0 {
                let aday = sozcukler[(bitis - uzunluk)..<bitis].joined()
                if let b = enYakin(aday) { return b }
            }
        }
        return nil
    }

    private static func enYakin(_ aday: String) -> Buyu? {
        guard aday.count >= 3 else { return nil }
        var enIyi: (Buyu, Int)?
        for b in allCases {
            for y in b.yazimlar {
                let sinir = y.count <= 4 ? 0 : (y.count <= 6 ? 1 : 2)
                guard abs(y.count - aday.count) <= sinir else { continue }
                let m = mesafe(aday, y)
                if m <= sinir, m < (enIyi?.1 ?? .max) { enIyi = (b, m) }
            }
        }
        return enIyi?.0
    }

    static func sadelestir(_ metin: String) -> String {
        let harita: [Character: Character] = ["ç": "c", "ş": "s", "ğ": "g", "ı": "i", "ö": "o", "ü": "u", "â": "a"]
        let kucuk = metin.lowercased().folding(options: .diacriticInsensitive, locale: nil)
        return String(kucuk.map { c -> Character in
            let c = harita[c] ?? c
            return c.isLetter && c.isASCII ? c : " "
        })
    }

    /// Levenshtein uzaklığı.
    static func mesafe(_ a: String, _ b: String) -> Int {
        let a = Array(a), b = Array(b)
        guard !a.isEmpty, !b.isEmpty else { return max(a.count, b.count) }
        var onceki = Array(0...b.count)
        for i in 1...a.count {
            var satir = [i] + Array(repeating: 0, count: b.count)
            for j in 1...b.count {
                satir[j] = min(onceki[j] + 1, satir[j - 1] + 1, onceki[j - 1] + (a[i - 1] == b[j - 1] ? 0 : 1))
            }
            onceki = satir
        }
        return onceki[b.count]
    }
}
