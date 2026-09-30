# Düello ağ protokolü

iOS (`IsinKilici/Duello/`) ve Android (`android/.../duello/`) bunu birebir uygular. Değişirse iki tarafı birlikte güncelle.

## Taşıma: aynı Wi-Fi, UDP
- **iPhone = sunucu**: `NWListener` ile UDP dinler, Bonjour servisi yayınlar: tür `_isinkilici._udp`, ad `IsinKilici`. Port rastgele.
- **Android = istemci**: `NsdManager` ile servisi bulur ve çözer (IP + port), oraya UDP yollar. iPhone aynı bağlantıdan cevap verir.
- 3 s paket gelmezse bağlantı koptu sayılır; Android yeniden keşfe başlar (iPhone yeniden açılınca port değişir).

## Paket
`[tür:1][sıra:1][veri…]`, en fazla 32 bayt. Sayılar küçük uçlu (little endian).

| Tür | Kod | Veri | Anlamı |
|---|---|---|---|
| PING | 0x02 | u32 gönderenin ms saati | Her 1 s. Android bağlantıyı bununla başlatır |
| PONG | 0x03 | PING'deki 4 bayt aynen | Gönderen: gecikme = (şimdi − saat) / 2 |
| CARPISMA | 0x10 | — | Düello dışında: yerel ivme çarpışması aynalanır. Düelloda: hakem → Android |
| POZ | 0x20 | i16 x, i16 y, i16 z (×32767), u8 hız (0–255), u8 renk sırası (0 mavi, 1 yeşil, 2 kırmızı, 3 mor) | Android → iPhone, ≈60 Hz, oyunda ve kilitli nişanda. Arena çerçevesinde bıçak yönü. iPhone ≥7 baytı kabul eder |
| SAYIM | 0x21 | — | Hakem → Android: 3-2-1 başlat; sıfırda iki taraf kendini kalibre eder |
| HAZIR | 0x22 | — | Android → hakem: "Başla/Rövanş"a basıldı |
| ISABET | 0x23 | u8 hedef (0 iPhone, 1 Android), u8 iPhone canı, u8 Android canı | Hakem → Android |
| BITTI | 0x24 | u8 kazanan (0 iPhone, 1 Android) | Hakem → Android |
| NISAN | 0x25 | u8 1=başla / 0=bitir | iPhone → Android: nişan modu; Android kılıcını açar |
| KALIBRE | 0x26 | — | iPhone → Android (nişanda "Kilitle"): Android o an yatay açısını −Y'ye sıfırlar, POZ akışı başlar |

CARPISMA (düelloda), SAYIM, HAZIR, ISABET, BITTI, NISAN, KALIBRE "güvenli" gider: aynı sıra numarasıyla 30 ms arayla 3 kez;
alan taraf son 16 sıra numarasını tutup tekrarı atar.

## Açı modeli (hakem: iPhone, `IsinKilici/Duello/Arena.swift`)
- Arena: iPhone eli orijinde, Android eli (0, 1.0, 0)'da, Z yukarı, metre. Sabitler `Arena` içinde.
- Bıçak yönü = telefonun üst kenarı (+Y). iOS: `attitude.rotationMatrix` 2. satırı (`xArbitraryCorrectedZVertical`).
  Android: `TYPE_GAME_ROTATION_VECTOR` matrisinin 2. sütunu.
- Kalibrasyon (sayım sıfırı): kılıç rakibe doğrultulmuş kabul edilir. iPhone yatay açısını +Y'ye (π/2),
  Android −Y'ye (−π/2) döndürür.
- Çarpışma: bıçaklar arası < 7 cm'e girince ya da iki örnek arasında birbirinin içinden geçince.
- İsabet: bıçak rakibin gövde silindirine (r 0.22 m) girdiği an, hız ≥ 0.15, son çarpışmadan 0.3 s sonra.

## Nişan modu (izleyen iPhone, `IsinKilici/Duello/NisanEkrani.swift`)
- Kilitle: ekran ortasının LiDAR derinliği (yoksa 1.2 m) → ARKit dünyasında rakibin eli; kameradan ele yatay yön = arena +Y.
- Arena → ARKit: `f` yatay ileri, `up` (0,1,0), `r = f × up`; yön = x·r + y·f + z·up.
