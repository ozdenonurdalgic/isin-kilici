import AVFoundation

/// Kılıç seslerini dosyasız, anlık sentezler: uğultu, savurma hışırtısı, çarpışma.
final class SesMotoru {
    private let motor = AVAudioEngine()

    // Ana iş parçacığı yazar, ses iş parçacığı okur.
    private var acik = false
    private var hizHedef: Float = 0
    private var carpismaSayaci = 0
    private var isabetSayaci = 0

    // Yalnız ses iş parçacığının durumu
    private var oncekiAcik = false
    private var uzunluk: Float = 0
    private var hiz: Float = 0
    private var carpisma: Float = 0
    private var sonCarpisma = 0
    private var isabetZarf: Float = 0
    private var sonIsabet = 0
    private var faz4: Float = 0
    private var isabetSuzgec: Float = 0
    private var faz1: Float = 0, faz2: Float = 0, faz3: Float = 0, lfoFaz: Float = 0
    private var suzgec1: Float = 0, suzgec2: Float = 0, carpismaSuzgec: Float = 0
    private var tohum: UInt32 = 0x9E3779B9

    func baslat() {
        let oturum = AVAudioSession.sharedInstance()
        try? oturum.setCategory(.playback, mode: .default)
        try? oturum.setActive(true)
        let orneklem = motor.outputNode.outputFormat(forBus: 0).sampleRate
        let sr = orneklem > 0 ? orneklem : 48000
        let bicim = AVAudioFormat(standardFormatWithSampleRate: sr, channels: 1)!
        let kaynak = AVAudioSourceNode(format: bicim) { [unowned self] _, _, kareSayisi, liste -> OSStatus in
            let tampon = UnsafeMutableAudioBufferListPointer(liste)
            guard let cikis = tampon[0].mData?.assumingMemoryBound(to: Float.self) else { return noErr }
            self.uret(cikis, Int(kareSayisi), Float(sr))
            return noErr
        }
        motor.attach(kaynak)
        motor.connect(kaynak, to: motor.mainMixerNode, format: bicim)
        try? motor.start()
    }

    /// Asa modu oturumu kayıt için değiştirmiş olabilir; kılıca dönünce çalma oturumu ve motor yeniden kurulur.
    func yenile() {
        let oturum = AVAudioSession.sharedInstance()
        try? oturum.setCategory(.playback, mode: .default)
        try? oturum.setActive(true)
        if !motor.isRunning { try? motor.start() }
    }

    func ac(_ deger: Bool) { acik = deger }
    func hizAyarla(_ deger: Float) { hizHedef = deger }
    func carp() { carpismaSayaci &+= 1 }
    func isabet() { isabetSayaci &+= 1 }

    private func gurultu() -> Float {
        tohum ^= tohum << 13; tohum ^= tohum >> 17; tohum ^= tohum << 5
        return Float(tohum) / Float(UInt32.max) * 2 - 1
    }

    private func uret(_ cikis: UnsafeMutablePointer<Float>, _ n: Int, _ sr: Float) {
        let acikSimdi = acik
        if acikSimdi && !oncekiAcik { carpisma = max(carpisma, 0.45) }  // ateşleme patlaması
        oncekiAcik = acikSimdi
        if carpismaSayaci != sonCarpisma { sonCarpisma = carpismaSayaci; carpisma = 1 }
        if isabetSayaci != sonIsabet { sonIsabet = isabetSayaci; isabetZarf = 1 }

        let hedefUzunluk: Float = acikSimdi ? 1 : 0
        let hizH = hizHedef
        let dt = 1 / sr
        let uzunlukAdim = dt / (acikSimdi ? 0.35 : 0.5)
        let hizKatsayi = 1 - exp(-dt / 0.04)
        let carpismaSonum = exp(-dt / 0.12)
        let isabetSonum = exp(-dt / 0.25)
        let ki = 1 - exp(-2 * Float.pi * 700 / sr)
        let ikiPi = 2 * Float.pi
        // Hışırtı bandı savurma hızıyla yukarı kayar.
        let kesim = 250 + 2600 * hizH
        let k1 = 1 - exp(-ikiPi * kesim / sr)
        let k2 = 1 - exp(-ikiPi * kesim * 0.3 / sr)
        let kc = 1 - exp(-ikiPi * 5000 / sr)

        for i in 0..<n {
            if uzunluk < hedefUzunluk { uzunluk = min(hedefUzunluk, uzunluk + uzunlukAdim) }
            else if uzunluk > hedefUzunluk { uzunluk = max(hedefUzunluk, uzunluk - uzunlukAdim) }
            hiz += (hizH - hiz) * hizKatsayi
            carpisma *= carpismaSonum
            isabetZarf *= isabetSonum
            if uzunluk <= 0 && carpisma < 0.001 && isabetZarf < 0.001 { cikis[i] = 0; continue }

            let f0 = 90 * (0.55 + 0.45 * uzunluk) * (1 + 0.22 * hiz)
            faz1 += f0 * dt; faz1 -= floor(faz1)
            faz2 += f0 * 1.008 * dt; faz2 -= floor(faz2)
            faz3 += f0 * 2.01 * dt; faz3 -= floor(faz3)
            lfoFaz += 0.6 * dt; lfoFaz -= floor(lfoFaz)

            let m1 = sin(ikiPi * faz1) + 0.5 * sin(2 * ikiPi * faz1) + 0.3 * sin(3 * ikiPi * faz1)
            let m2 = sin(ikiPi * faz2) + 0.4 * sin(2 * ikiPi * faz2)
            let vizilti = tanh(3 * sin(ikiPi * faz3))
            let titreme = 0.9 + 0.1 * sin(ikiPi * lfoFaz)
            let ugultu = (0.5 * m1 + 0.35 * m2 + 0.2 * vizilti) * titreme * uzunluk
                * (0.35 + 0.65 * hiz) * (1 + 1.5 * carpisma)

            let g = gurultu()
            suzgec1 += (g - suzgec1) * k1
            suzgec2 += (g - suzgec2) * k2
            let hisirti = (suzgec1 - suzgec2) * hiz * hiz * 1.8 * uzunluk

            carpismaSuzgec += (g - carpismaSuzgec) * kc
            let citirti: Float = abs(g) > 0.97 ? g : 0
            let carpma = (carpismaSuzgec * 1.2 + citirti) * carpisma

            // İsabet: boğuk, alçak bir gümleme + kısık cızırtı.
            faz4 += 55 * (1 + 0.5 * isabetZarf) * dt; faz4 -= floor(faz4)
            isabetSuzgec += (g - isabetSuzgec) * ki
            let darbe = (0.9 * sin(ikiPi * faz4) + 1.5 * isabetSuzgec) * isabetZarf

            cikis[i] = tanh((ugultu + hisirti + carpma + darbe) * 0.8) * 0.9
        }
    }
}
