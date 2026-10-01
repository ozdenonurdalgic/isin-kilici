import AVFoundation

/// Riddim/dubstep "wobble" bas + isteğe bağlı davul döngüsü; dosyasız, anlık sentez.
/// Ses: alt bas (nota/2, sinüs) + iki saw ve kare → sürüş (tanh) → rezonanslı süzgeç (TPT SVF) → hırıltı.
/// Süzgeç kesimi = eğim (parlaklık) + LFO; LFO hızı savurma hızından, davul açıkken tempoya kilitli.
final class BasSesi {
    static let tempo: Double = 150          // BPM; dubstep yarım tempo: kick 1'de, snare 3'te
    static let notalar: [(ad: String, hz: Float)] = [  // C minör pentatonik, 2. oktav
        ("C", 65.41), ("D#", 77.78), ("F", 87.31), ("G", 98.0), ("A#", 116.54),
    ]

    /// LFO hızı (Hz). Davul açıkken tempoya oturur: 1/4, 1/8, 1/8 triole, 1/16.
    static func lfoHizi(_ hiz: Float, davul: Bool) -> Float {
        guard davul else { return 1.5 + 10 * hiz }
        let vurus = Float(tempo / 60)
        switch hiz {
        case ..<0.25: return vurus
        case ..<0.5: return vurus * 2
        case ..<0.75: return vurus * 3
        default: return vurus * 4
        }
    }

    private let motor = AVAudioEngine()
    private var kaynak: AVAudioSourceNode?
    private(set) var calisiyor = false

    // Ana iş parçacığı yazar, ses iş parçacığı okur.
    var notaHz: Float = 65.41
    var parlaklik: Float = 0.5   // 0–1, eğimden
    var hiz: Float = 0           // 0–1, savurma hızından
    var davulAcik = false
    private var dropSayaci = 0

    // Ses iş parçacığı yazar, ana iş parçacığı okur (titreşim ve görüntü için).
    private(set) var lfoSimdi: Float = 0
    private(set) var sesSimdi: Float = 0
    private(set) var kesimSimdi: Float = 200
    private(set) var frekansSimdi: Float = 65.41
    private(set) var kickSayaci = 0
    private(set) var snareSayaci = 0

    // Yalnız ses iş parçacığının durumu
    private var f: Float = 65.41, genlik: Float = 0
    private var fz1: Float = 0, fz2: Float = 0, fzKare: Float = 0, fzAlt: Float = 0, lfoFaz: Float = 0
    private var s1: Float = 0, s2: Float = 0, g: Float = 0.01, r2: Float = 0.3
    private var sonDrop = 0, dropZ: Float = 0, dropFaz: Float = 0
    private var ornek: Int64 = 0, sonAdim = -1
    private var kickZ: Float = 0, kickP: Float = 0, kickFaz: Float = 0
    private var snareZ: Float = 0, snareFaz: Float = 0, hatZ: Float = 0
    private var snareSuz: Float = 0, hatSuz: Float = 0
    private var tohum: UInt32 = 0x7F4A7C15

    func baslat() {
        let oturum = AVAudioSession.sharedInstance()
        try? oturum.setCategory(.playback, mode: .default)
        try? oturum.setActive(true)
        if kaynak == nil {
            let orneklem = motor.outputNode.outputFormat(forBus: 0).sampleRate
            let sr = orneklem > 0 ? orneklem : 48000
            let bicim = AVAudioFormat(standardFormatWithSampleRate: sr, channels: 1)!
            let k = AVAudioSourceNode(format: bicim) { [unowned self] _, _, kareSayisi, liste -> OSStatus in
                let tampon = UnsafeMutableAudioBufferListPointer(liste)
                guard let cikis = tampon[0].mData?.assumingMemoryBound(to: Float.self) else { return noErr }
                self.uret(cikis, Int(kareSayisi), Float(sr))
                return noErr
            }
            motor.attach(k)
            motor.connect(k, to: motor.mainMixerNode, format: bicim)
            kaynak = k
        }
        calisiyor = (try? motor.start()) != nil
    }

    func durdur() {
        motor.stop()
        calisiyor = false
    }

    func drop() { dropSayaci &+= 1 }

    private func gurultu() -> Float {
        tohum ^= tohum << 13; tohum ^= tohum >> 17; tohum ^= tohum << 5
        return Float(tohum) / Float(UInt32.max) * 2 - 1
    }

    /// Saw'ın köşesindeki aliasing'i yumuşatır (polyBLEP).
    private func blep(_ t: Float, _ dt: Float) -> Float {
        if t < dt { let x = t / dt; return x + x - x * x - 1 }
        if t > 1 - dt { let x = (t - 1) / dt; return x * x + x + x + 1 }
        return 0
    }

    private func uret(_ cikis: UnsafeMutablePointer<Float>, _ n: Int, _ sr: Float) {
        let hedefF = notaHz, parlak = parlaklik, h = hiz, davul = davulAcik
        if dropSayaci != sonDrop { sonDrop = dropSayaci; dropZ = 1 }
        let hedefGenlik = min(1, h * 1.8)
        let dt = 1 / sr
        let ikiPi = 2 * Float.pi
        let glide = 1 - exp(-dt / 0.05)
        let atak = 1 - exp(-dt / 0.02), birakma = 1 - exp(-dt / 0.35)
        let lfoHz = Self.lfoHizi(h, davul: davul)
        let derinlik = 0.35 + 0.65 * h
        let dropS = exp(-dt / 0.45), kickS = exp(-dt / 0.28), kickPS = exp(-dt / 0.035)
        let snareS = exp(-dt / 0.14), hatS = exp(-dt / 0.03)
        let ornekBasinaVurus = Double(Self.tempo / 60) / Double(sr)
        var lfo: Float = 0

        for i in 0..<n {
            f += (hedefF - f) * glide
            genlik += (hedefGenlik - genlik) * (hedefGenlik > genlik ? atak : birakma)

            // LFO: davulda vuruş saatinden (tempoya oturur), değilse serbest.
            if davul {
                let vurus = Double(ornek) * ornekBasinaVurus
                let bolum = Double(lfoHz) / (Self.tempo / 60)
                lfoFaz = Float((vurus * bolum).truncatingRemainder(dividingBy: 1))
            } else {
                lfoFaz += lfoHz * dt; lfoFaz -= floor(lfoFaz)
            }
            // Riddim'in "vav"ı: her devirde hızla açılıp sönen testere + yumuşak sinüs.
            let dus = 1 - lfoFaz
            lfo = 0.6 * dus * dus + 0.4 * (0.5 + 0.5 * cos(ikiPi * lfoFaz))

            // Süzgeç katsayıları 16 örnekte bir.
            if i & 15 == 0 {
                let oktav = parlak * 4.5 + derinlik * lfo * 3.5 + dropZ * 1.5
                let kesim = min(80 * pow(2, oktav), sr * 0.42)
                kesimSimdi = kesim
                g = tan(Float.pi * kesim / sr)
                r2 = 1 / (2.2 + 2.5 * h)  // 2R = 1/Q; hızlı savuruşta rezonans artar
            }

            // Osilatörler
            let ad1 = f * dt, ad2 = f * 1.007 * dt
            fz1 += ad1; fz1 -= floor(fz1)
            fz2 += ad2; fz2 -= floor(fz2)
            fzKare += f * 0.5 * dt; fzKare -= floor(fzKare)
            fzAlt += f * 0.5 * dt; fzAlt -= floor(fzAlt)
            let saw1 = 2 * fz1 - 1 - blep(fz1, ad1)
            let saw2 = 2 * fz2 - 1 - blep(fz2, ad2)
            let kare: Float = fzKare < 0.5 ? 1 : -1
            let alt = sin(ikiPi * fzAlt)

            let surus = tanh(2.4 * (0.5 * (saw1 + saw2) + 0.25 * kare))
            let yuksek = (surus - (r2 + g) * s1 - s2) / (1 + r2 * g + g * g)
            let bant = g * yuksek + s1; s1 = g * yuksek + bant
            let alcak = g * bant + s2; s2 = g * bant + alcak
            let hirilti = tanh(1.8 * (alcak + 0.55 * bant))
            var toplam = (0.55 * hirilti + 0.5 * alt) * genlik

            // Drop: 160→35 Hz düşen sinüs gümlemesi + kısa gürültü patlaması.
            if dropZ > 0.001 {
                dropZ *= dropS
                dropFaz += (35 + 125 * dropZ * dropZ * dropZ) * dt; dropFaz -= floor(dropFaz)
                toplam += 0.9 * sin(ikiPi * dropFaz) * dropZ + 0.5 * gurultu() * dropZ * dropZ * dropZ * dropZ
            }

            // Davul: 16 adımlık ölçü; kick 0 ve 10, snare 8, hi-hat sekizlikler.
            if davul {
                let adim = Int(Double(ornek) * ornekBasinaVurus * 4) % 16
                if adim != sonAdim {
                    sonAdim = adim
                    if adim == 0 || adim == 10 { kickZ = 1; kickP = 1; kickSayaci &+= 1 }
                    if adim == 8 { snareZ = 1; snareSayaci &+= 1 }
                    if adim % 2 == 0 { hatZ = adim == 6 || adim == 14 ? 0.7 : 0.4 }
                }
            }
            if kickZ > 0.001 || snareZ > 0.001 || hatZ > 0.001 {
                kickZ *= kickS; kickP *= kickPS; snareZ *= snareS; hatZ *= hatS
                kickFaz += (45 + 120 * kickP) * dt; kickFaz -= floor(kickFaz)
                let gr = gurultu()
                snareSuz += (gr - snareSuz) * 0.35
                snareFaz += 190 * dt; snareFaz -= floor(snareFaz)
                hatSuz += (gr - hatSuz) * 0.5
                toplam += 0.9 * sin(ikiPi * kickFaz) * kickZ
                toplam += (0.45 * snareSuz + 0.3 * sin(ikiPi * snareFaz)) * snareZ
                toplam += 0.35 * (gr - hatSuz) * hatZ
            }

            ornek &+= 1
            cikis[i] = tanh(toplam * 0.9) * 0.9
        }
        lfoSimdi = lfo * derinlik
        sesSimdi = genlik
        frekansSimdi = f
    }
}
