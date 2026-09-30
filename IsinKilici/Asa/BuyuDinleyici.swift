import AVFoundation
import Speech

/// Mikrofonu sürekli dinler, büyü adı duyunca `duyuldu` çağrılır. Tanıma cihaz üstünde (destekleniyorsa).
final class BuyuDinleyici {
    var duyuldu: ((Buyu) -> Void)?
    /// Teşhis: tanıyıcının son yazdığı metin.
    var metinGeldi: ((String) -> Void)?

    private let tanici = SFSpeechRecognizer(locale: Locale(identifier: "en-US"))
    private var istek: SFSpeechAudioBufferRecognitionRequest?
    private var gorev: SFSpeechRecognitionTask?
    private let kilit = NSLock()
    private var yenileZamanlayici: Timer?
    private var calisiyor = false

    /// İki izin de verildiyse true döner (ana iş parçacığında).
    static func izinIste(_ bitti: @escaping (Bool) -> Void) {
        SFSpeechRecognizer.requestAuthorization { durum in
            guard durum == .authorized else { DispatchQueue.main.async { bitti(false) }; return }
            AVAudioApplication.requestRecordPermission { mikrofon in
                DispatchQueue.main.async { bitti(mikrofon) }
            }
        }
    }

    var kullanilabilir: Bool { tanici?.isAvailable == true }

    /// Ses motoru her tamponu buraya verir (ses iş parçacığından).
    func ekle(_ tampon: AVAudioPCMBuffer) {
        kilit.lock(); let i = istek; kilit.unlock()
        i?.append(tampon)
    }

    func baslat() {
        guard !calisiyor else { return }
        calisiyor = true
        yeniGorev()
        // Tanıma görevi yaklaşık bir dakikada kendiliğinden biter; önceden tazelenir.
        yenileZamanlayici = Timer.scheduledTimer(withTimeInterval: 45, repeats: true) { [weak self] _ in
            self?.yeniGorev()
        }
    }

    func durdur() {
        calisiyor = false
        yenileZamanlayici?.invalidate()
        yenileZamanlayici = nil
        bitir()
    }

    private func bitir() {
        kilit.lock(); let eski = istek; istek = nil; kilit.unlock()
        eski?.endAudio()
        gorev?.cancel()
        gorev = nil
    }

    private func yeniGorev() {
        bitir()
        guard calisiyor, let tanici, tanici.isAvailable else { return }
        let yeni = SFSpeechAudioBufferRecognitionRequest()
        yeni.shouldReportPartialResults = true
        yeni.taskHint = .confirmation
        yeni.contextualStrings = Buyu.allCases.map(\.ad) + ["Wingardium", "Leviosa"]
        if tanici.supportsOnDeviceRecognition { yeni.requiresOnDeviceRecognition = true }
        kilit.lock(); istek = yeni; kilit.unlock()

        gorev = tanici.recognitionTask(with: yeni) { [weak self] sonuc, hata in
            DispatchQueue.main.async {
                guard let self, self.calisiyor, self.istek === yeni else { return }
                if let sonuc {
                    let metin = sonuc.bestTranscription.formattedString
                    self.metinGeldi?(metin)
                    if let b = Buyu.eslestir(metin) {
                        self.duyuldu?(b)
                        self.yeniGorev()  // aynı sözcük bir daha tetiklemesin
                        return
                    }
                    if sonuc.isFinal { self.yeniGorev() }
                } else if hata != nil {
                    // Sessizlikte ya da kesintide biter; biraz bekleyip yeniden dinle.
                    DispatchQueue.main.asyncAfter(deadline: .now() + 0.5) {
                        if self.calisiyor, self.istek === yeni { self.yeniGorev() }
                    }
                }
            }
        }
    }
}
