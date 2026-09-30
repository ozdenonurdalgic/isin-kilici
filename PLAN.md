# Işın Kılıcı — İki telefonlu Düello modu

## Bağlam
Tek telefonlu ışın kılıcı (`IsinKilici/`) çalışıyor. Kullanıcı iki telefonla Bluetooth üzerinden
"gerçek savaş" hissi istiyor. Telefonlar: **iPhone 14 Pro Max** + **Android Tecno Camon 40 Pro**.
Kararlar: çarpışma önce **zamanlama** ile çözülür; düello **mevcut uygulamaya mod** olarak eklenir.

Sonuçları:
- MultipeerConnectivity yalnız Apple → taşıma katmanı **BLE (CoreBluetooth ↔ Android BLE)**.
- UWB fazı düşüyor: Tecno'da UWB yok, Apple Nearby Interaction Android telefonla konuşmuyor.
- Android'de kılıç uygulaması yok → iOS sürümünün **Kotlin/Compose portu** gerekiyor
  (kalıp: `/Users/kemal/islami ogrenme/kelime-meal-android`, JDK 21, `derle.sh`).

## Oyun kuralı (zamanlama)
- **Saldırı**: dönme hızı tepe değeri `saldiriEsigi`'ni (≈6 rad/s) geçen savuruş; 0.6 s bekleme.
- Saldıran telefon `SALDIRI` gönderir ve kendi tarafında savurma sesi çalar.
- **Savunan telefon hakemdir** (saat eşitlemeye gerek kalmaz): paketi aldığı andan
  −150 ms / +250 ms penceresinde kendi savuruşu (≥ `savusturmaEsigi` ≈4 rad/s) varsa
  `SAVUSTURULDU`, yoksa `ISABET` gönderir; canını kendisi tutar ve pakete koyar.
- Savuşturma: iki telefonda çarpışma sesi + sert titreşim + beyaz parlama.
  İsabet: yiyen tarafta uzun, boğuk titreşim + kırmızı parlama; can 5 → 0.
- Akış: Düello düğmesi → eşleşme → iki taraf "Hazır" → 3-2-1 → oyun → kazandı/kaybetti → rövanş.

## BLE protokolü (`PROTOKOL.md`, iki taraf bunu uygular)
- iPhone = GATT **çevre birimi** (reklam yayar), Android = **merkez** (tarar, bağlanır).
- Tek servis UUID; iki karakteristik: `iPhone→Android` (notify), `Android→iPhone` (write without response).
- Paket ≤ 20 bayt (varsayılan MTU): `[tür:1][sıra:1][veri…]`.
  Türler: `MERHABA`, `HAZIR`, `BASLA`, `SALDIRI(güç)`, `SAVUSTURULDU`, `ISABET(kalanCan)`,
  `BITTI`, `PING/PONG` (gecikme ölçümü).

## iOS değişiklikleri
- `IsinKilici/Kilic.swift`: savuruş tepe değerini ve çarpışmayı dışarı olay olarak ver
  (`savurmaOldu: ((Double) -> Void)?`); mevcut `isle(_:)` içinde tepe algılama. Ses/titreşim aynen.
- Yeni `IsinKilici/Duello/BleCevre.swift`: CBPeripheralManager, reklam, gönder/al.
- Yeni `IsinKilici/Duello/Duello.swift`: durum makinesi (bekliyor/hazır/geri sayım/oyun/bitti),
  hakem kuralı, can. `Titresim`/`SesMotoru`'na `isabet()` eklenir.
- Yeni `IsinKilici/Duello/DuelloEkrani.swift`: bağlantı durumu, canlar, gecikme (ms) satırı.
- `KilicEkrani.swift`: Düello düğmesi. `project.yml`: `INFOPLIST_KEY_NSBluetoothAlwaysUsageDescription`.

## Android (yeni: `ligthsaber/android/`, paket `com.ozden.isinkilici`)
- iOS dosyalarının birebir karşılıkları: `SesMotoru.kt` (AudioTrack, aynı sentez),
  `Titresim.kt` (VibrationEffect; `hasAmplitudeControl` yoksa aç/kapa darbe),
  `Kilic.kt` (SensorManager: jiroskop + doğrusal ivme, en hızlı örnekleme),
  `KilicEkrani.kt` (Compose), `BleMerkez.kt`, `Duello.kt`, `DuelloEkrani.kt`.
- İzinler: `BLUETOOTH_SCAN`, `BLUETOOTH_CONNECT` (Android 12+), çalışma anında istenir.
- `derle.sh`: JDK 21 ile derle + `~/Library/Android/sdk/platform-tools/adb install -r`.

## Sıra (her adım telefonda denenir, sonra sıradaki)
1. Android tek başına kılıç (port) — ses/titreşim Tecno'da nasıl, kontrol.
2. BLE bağlantısı + PING/PONG; ekranda tek teşhis satırı: gecikme ms.
3. Düello kuralı, canlar, geri sayım, sonuç ekranı.
4. Eşik ayarı (saldırı/savuşturma/pencere) iki telefonla.

## Doğrulama
- iOS: `bash derle.sh` → "Akşam'da çalışıyor."; Android: `bash android/derle.sh` → cihaza kurulum.
- Adım 2: gecikme satırı < 50 ms görülmeli; bağlantı kopup yeniden kurulmalı.
- Adım 3 senaryoları: A saldırır, B savurmaz → B can −1; B zamanında savurur → iki tarafta çarpışma;
  can 0 → iki ekranda doğru kazanan/kaybeden.
