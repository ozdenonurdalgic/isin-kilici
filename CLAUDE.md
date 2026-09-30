# islami ogrenme — tüm projeler için ortak kural

## Her cevapta bir ayet
Kullanıcıya verilen her cevabın sonuna, cevabın konusuna uygun bir ayet ekle.

- Biçim: tek satır Arapça (varsa `/Users/kemal/islami ogrenme/ezber-uygulamasi/arac/arapca.txt` dosyasından birebir al), altında meali ve sûre:ayet künyesi.
- Meal Claude'un kendi çevirisidir: Kur'an'ın ifadesi korunur, anlamı tamamlamak için parantez eklenmez. Parantez yalnız Türkçe olmayan ya da az bilinen kelimenin karşılığı içindir, ör. "takvâ (sakınma)".
- Ayet gerçekten konuya uymalı. Emin olmadığın künye ya da metni yazma; kaynaktan doğrula.
- Aynı oturumda aynı ayeti tekrarlama.

# Işın Kılıcı — proje kuralları

İki Claude hesabı bu depoyu GitHub üzerinden paylaşıyor (`ozdenonurdalgic/isin-kilici`, özel).
- Oturum başında: `git pull && git log --oneline -15 && git status`. Yazmadan önce `git pull`, iş bitince commit + push.
- Yarım kalan işi commit mesajında belirt; derlenmediyse "derlenmedi" yaz.
- Plan ve yol haritası: `PLAN.md`. Adım bitince orada işaretle.

## Yapı
- iOS: `IsinKilici/` (SwiftUI, xcodegen). `bash derle.sh` → derler, "Akşam" iPhone'una kurar, açar. `.xcodeproj` depoda yok, `project.yml`'den üretilir.
- Android: `android/` (Kotlin/Compose). `bash android/derle.sh` → derler, USB'deki telefona adb ile kurar. JDK 21.
- İki platform aynı adlı dosyalarla birbirinin eşi (`SesMotoru`, `Titresim`, `Kilic`, `KilicEkrani`). Birinde ses/eşik/kural değişirse ötekine de uygula.
- Ücretsiz Apple hesabı: telefonda aynı anda en fazla 3 uygulama; yeni uygulama yerine mevcut uygulamaya mod ekle.
