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
| CARPISMA | 0x10 | — | Adım 2 denemesi: karşı telefon da çarpışma oynatır |

Adım 3'te eklenecek: POZ (bıçak yönü, 60 Hz), KALIBRE, HAZIR, BASLA, ISABET, BITTI.
