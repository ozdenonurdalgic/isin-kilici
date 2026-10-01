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

## Karar değişikliği (2026-09-30)
- Taşıma: **BLE yerine aynı Wi-Fi üzerinden UDP**. iPhone `_isinkilici._udp` Bonjour servisi yayınlar,
  Android NsdManager ile bulur. Gecikme 5–15 ms; poz akışı (60 Hz) için gerekli. Ayrıntı: `PROTOKOL.md`.
- Çarpışma: zamanlama yerine **açı modeli** (kullanıcı gerçekçilik istedi):
  - Başta iki oyuncu karşılıklı durup kılıçları çaprazlar → iki telefonun "ileri" yönü eşitlenir.
  - Eller ~1,5 m arayla sabit varsayılır; her telefon 1 m'lik sanal bıçağını 3B hesaplar, yönünü 60 Hz gönderir.
  - Bıçak doğru parçaları arası mesafe < ~8 cm → çarpışma; bıçak ucu rakibin gövde bölgesine girerse → isabet.
- AR (kamerayla gerçek konum) sonraki seçenek; önce Tecno'nun ARCore desteği kontrol edilecek.
- UWB yok (Tecno'da donanım yok).

## Sıra (güncel)
1. ✅ Android tek başına kılıç.
2. ✅ Wi-Fi bağlantısı + PING/PONG gecikme satırı + çarpışma aynalama.
3. Poz akışı + kalibrasyon + açı modeli çarpışma/isabet, canlar. (Yazıldı, iki telefonla denenmedi.)
3b. Kamera görünümü (yazıldı, iki telefonla denenmedi):
    - Nişan iki yönlü: iPhone (ARKit + LiDAR) ya da Tecno (ARCore + OpenGL kamera + Compose izdüşüm) izler.
    - Düelloda da kamera açık (ayar, varsayılan açık): sayım sıfırında rakibin eli 1 m ileriye sabitlenir, rakibin bıçağı çizilir.
4. Eşik ayarı iki telefonla; gerekirse düelloda AR konum.

## Asa modu (Harry Potter) — 2026-09-30
Aynı uygulamada `Kılıç | Asa` mod seçici. Büyü = ses + hareket: adı söylenir (cihaz üstü konuşma tanıma,
en-US + bulanık eşleme `Buyu.eslestir`) ya da çipe dokunulur → asa ucu hazır (3 s) → hareketle çıkar.
Büyüler: Lumos (el feneri) / Nox, Expelliarmus / Stupefy (ışın), Protego (kalkan), Wingardium Leviosa (tüy, eğimle), Accio.
Dosyalar: `IsinKilici/Asa/`, `android/.../asa/` (Buyu, BuyuDinleyici, Asa, AsaSesi, AsaEkrani).
1. ◐ iOS tek telefon: yazıldı, derlendi, telefona kuruldu; büyüler/eşikler denenmedi.
2. ◐ Android eşi: yazıldı, derlendi; telefona kurulmadı.
3. Eşik + yazım ayarı telefonda (teşhis satırındaki duyulan metinden `yazimlar`a ekle; dürt/çek yönü doğru mu).
4. Büyücü düellosu: `BUYU(tür)` paketi, asa yönü rakibe ~15° içindeyse isabet, Protego engeller,
   Stupefy −1 can, Expelliarmus rakibi 3 s büyüsüz bırakır.

## Bas modu (wobble / riddim) — 2026-10-01
Örnek: Instagram reels (fletchmusicc) — 32 Hz alt bas + 65 Hz harmonik bas, süzgeç ~11 Hz'de açılıp kapanıyor.
Serbest çalış: savurma hızı = ses + wobble hızı/derinliği, eğim = süzgeç parlaklığı, bilek çevirme = nota
(C minör pentatonik: C D# F G A#), sert vuruş = drop. Davul döngüsü (150 BPM yarım tempo) aç/kapa;
davul açıkken wobble tempoya oturur (1/4, 1/8, 1/8T, 1/16). Titreşim wobble'la ve kick/snare'le atar.
Dosyalar: `IsinKilici/Bas/`, `android/.../bas/` (BasSesi, Bas, BasEkrani).
1. ◐ iOS + Android yazıldı, ikisi de derlendi; sentez Mac'te çevrimdışı denendi (NaN yok, spektrum örneğe benziyor).
   iPhone'da denendi, beğenildi; drop hızlı ritimde kaçıyordu → tepe algılama + 0,1 s (düzeltildi).
2. Telefonda ayar: eşikler, nota çevirme açısı, titreşim gücü, ses tınısı (gerekirse kullanıcıdan örnek dosya).

## Ney modu (sakin) — 2026-10-01
Hafif salınım = nefes (parmağı basılı tutmak da üfler), eğim = perde; makam Rast/Uşşak/Hicaz (53 koma),
perdeler arası kayış + tutuldukça derinleşen vibrato + nefes gürültüsü + yankı. Bendir ekranda: orta düm, kenar tek;
usûl döngüsü Sofyan/Düyek/Semâî (66 BPM). Titreşim nefesle yumuşak akar, vuruşta düm/tek tıkı.
Dosyalar: `IsinKilici/Ney/`, `android/.../ney/` (NeySesi, Ney, NeyEkrani).
1. ◐ iOS kuruldu, Android derlendi (kurulmadı); telefonda ayar bekliyor (nefes eşiği, perde eğim aralığı, ses tınısı).
2. Ney sesi önce fiziksel model oldu, sonra gerçek kayda geçti: Freesound CC0 "ney-01.wav" (avnonsen, 440816)
   önizlemesinden 1,65 s döngü (`IsinKilici/Sesler/`, Android `res/raw/`), taban 620,4 Hz; ahenk Rast Sol4, Uşşak/Hicaz La4.
   Mac'te 72 perde ölçümü doğru. Daha iyi kalite için özgün WAV (Freesound girişi gerekir) indirilebilir.
3. ◐ Yalnız iOS: nefes kaynağı seçici Üfle | Bas | Salla. Üfle = mikrofonun 200 Hz altı seviyesi (-52…-22 dB),
   Bas = dokunulan yerden yukarı kaydırma (0…220 pt, her dokunuş sıfırdan), Salla = eski davranış. Ekranda seviye çubuğu + ham değer.
   Kuruldu, eşikler denenmedi. Android'de de var (ortak/Nefes.kt: AudioRecord VOICE_RECOGNITION), kurulmadı.

## Org modu (Interstellar havası) — 2026-10-01
Kilise orgu: eğim akor seçer (Am F C G Em Dm, EgimSecici, akor başına ≈16°), nefes (Üfle/Bas/Salla, ortak Nefes) kabartır.
Borular: pedal 16'+8', elde 8'+4'+2' (principal dalga tablosu), akorlar arası 0,6 s geçiş, uzun katedral yankısı.
Arpej (96 BPM sekizlik, flüt borusu) ve saat tiki (1,25 s) aç/kapa. Ekranda Gargantua: orgla parlar, tik/akorda nabız.
Ortak parçalar: `IsinKilici/Ortak/` (Nefes, MikrofonSeviyesi, SesOturumu, EgimSecici, Efektler, NefesGorunumleri).
1. ◐ iOS yazıldı, kuruldu; Mac'te sentez denendi (NaN yok, gerçek zamanın %1,2'si). Telefonda denenmedi.
2. ◐ Android eşi yazıldı ve derlendi (OrgSesi/Org/OrgEkrani, ortak Nefes/EgimSecici); telefona kurulmadı.

---
Aşağısı ilk plan (BLE + zamanlama); yukarıdaki kararlar geçerlidir.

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
