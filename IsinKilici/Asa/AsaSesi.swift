import AVFoundation

/// Asa seslerini dosyasız sentezler; aynı motor mikrofonu da dinler (yankı giderme kendi sesimizi siler).
final class AsaSesi {
    let motor = AVAudioEngine()
    private var kaynak: AVAudioSourceNode?
    private(set) var calisiyor = false

    // Ana iş parçacığı yazar, ses iş parçacığı okur.
    private var hazirSayaci = 0, isinSayaci = 0, simsekSayaci = 0, lumosSayaci = 0
    private var noxSayaci = 0, accioSayaci = 0
    private var kalkanAcik = false

    // Yalnız ses iş parçacığının durumu
    private var sonHazir = 0, sonIsin = 0, sonSimsek = 0, sonLumos = 0, sonNox = 0, sonAccio = 0
    private var hazirZ: Float = 0, isinZ: Float = 0, patlamaZ: Float = 0, simsekZ: Float = 0
    private var lumosZ: Float = 0, noxZ: Float = 0, accioZ: Float = 0, kalkanZ: Float = 0
    private var fHazir: Float = 0, fHazir2: Float = 0, fPatlama: Float = 0, fSimsek: Float = 0
    private var fLumos1: Float = 0, fLumos2: Float = 0, fNox: Float = 0, fAccio: Float = 0
    private var fKalkan1: Float = 0, fKalkan2: Float = 0, fTremolo: Float = 0
    private var bant1: Float = 0, bant2: Float = 0, alcak: Float = 0
    private var tohum: UInt32 = 0x2545F491

    /// Mikrofon izni varsa `dinle` her ses tamponunu alır (konuşma tanıma).
    func baslat(dinle: ((AVAudioPCMBuffer) -> Void)?) {
        guard !calisiyor else { return }
        let oturum = AVAudioSession.sharedInstance()
        if dinle != nil {
            try? oturum.setCategory(.playAndRecord, mode: .default, options: [.defaultToSpeaker, .allowBluetoothA2DP])
        } else {
            try? oturum.setCategory(.playback, mode: .default)
        }
        try? oturum.setActive(true)

        if let dinle {
            let giris = motor.inputNode
            try? giris.setVoiceProcessingEnabled(true)
            giris.voiceProcessingOtherAudioDuckingConfiguration =
                .init(enableAdvancedDucking: false, duckingLevel: .min)
            let bicim = giris.outputFormat(forBus: 0)
            if bicim.sampleRate > 0 {
                giris.installTap(onBus: 0, bufferSize: 1024, format: bicim) { tampon, _ in dinle(tampon) }
            }
        }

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
        motor.prepare()
        calisiyor = (try? motor.start()) != nil
    }

    func durdur() {
        guard calisiyor else { return }
        calisiyor = false
        motor.inputNode.removeTap(onBus: 0)
        motor.stop()
        try? motor.inputNode.setVoiceProcessingEnabled(false)
        kalkanAcik = false
    }

    func hazir() { hazirSayaci &+= 1 }
    func isin() { isinSayaci &+= 1 }
    func simsek() { simsekSayaci &+= 1 }
    func lumos() { lumosSayaci &+= 1 }
    func nox() { noxSayaci &+= 1 }
    func accio() { accioSayaci &+= 1 }
    func kalkan(_ ac: Bool) { kalkanAcik = ac }

    private func gurultu() -> Float {
        tohum ^= tohum << 13; tohum ^= tohum >> 17; tohum ^= tohum << 5
        return Float(tohum) / Float(UInt32.max) * 2 - 1
    }

    private func uret(_ cikis: UnsafeMutablePointer<Float>, _ n: Int, _ sr: Float) {
        if hazirSayaci != sonHazir { sonHazir = hazirSayaci; hazirZ = 1 }
        if isinSayaci != sonIsin { sonIsin = isinSayaci; isinZ = 1; patlamaZ = 1 }
        if simsekSayaci != sonSimsek { sonSimsek = simsekSayaci; simsekZ = 1; isinZ = 0.7; patlamaZ = 0.8 }
        if lumosSayaci != sonLumos { sonLumos = lumosSayaci; lumosZ = 1 }
        if noxSayaci != sonNox { sonNox = noxSayaci; noxZ = 1 }
        if accioSayaci != sonAccio { sonAccio = accioSayaci; accioZ = 1 }
        let kalkanHedef: Float = kalkanAcik ? 1 : 0

        let dt = 1 / sr
        let ikiPi = 2 * Float.pi
        let hazirS = exp(-dt / 0.35), isinS = exp(-dt / 0.3), patlamaS = exp(-dt / 0.22)
        let simsekS = exp(-dt / 0.45), lumosS = exp(-dt / 0.9), noxS = exp(-dt / 0.35)
        let accioS = exp(-dt / 0.7), kalkanK = 1 - exp(-dt / 0.15)
        let ka = 1 - exp(-ikiPi * 400 / sr)

        for i in 0..<n {
            hazirZ *= hazirS; isinZ *= isinS; patlamaZ *= patlamaS; simsekZ *= simsekS
            lumosZ *= lumosS; noxZ *= noxS; accioZ *= accioS
            kalkanZ += (kalkanHedef - kalkanZ) * kalkanK
            if hazirZ + isinZ + patlamaZ + simsekZ + lumosZ + noxZ + accioZ + kalkanZ < 0.002 {
                cikis[i] = 0; continue
            }
            let g = gurultu()
            var toplam: Float = 0

            // Hazır: yukarı kayan parlak "şing" + ince parıltı.
            if hazirZ > 0.001 {
                let f = 1100 + 900 * (1 - hazirZ)
                fHazir += f * dt; fHazir -= floor(fHazir)
                fHazir2 += f * 2.76 * dt; fHazir2 -= floor(fHazir2)
                let parilti: Float = abs(g) > 0.985 ? g : 0
                toplam += (0.35 * sin(ikiPi * fHazir) + 0.15 * sin(ikiPi * fHazir2) + 0.8 * parilti) * hazirZ
            }

            // Işın: kesimi süpürülen hışırtı (fıı-uu) ve alçak patlama.
            if isinZ > 0.001 || patlamaZ > 0.001 {
                let kesim = 300 + 3200 * isinZ
                let k1 = 1 - exp(-ikiPi * kesim / sr)
                let k2 = 1 - exp(-ikiPi * kesim * 0.35 / sr)
                bant1 += (g - bant1) * k1
                bant2 += (g - bant2) * k2
                toplam += (bant1 - bant2) * 2.2 * isinZ
                fPatlama += 58 * (1 + patlamaZ) * dt; fPatlama -= floor(fPatlama)
                alcak += (g - alcak) * ka
                toplam += (0.9 * sin(ikiPi * fPatlama) + 1.6 * alcak) * patlamaZ * patlamaZ
            }

            // Şimşek (Stupefy): vızıltılı testere + çatırtı.
            if simsekZ > 0.001 {
                fSimsek += 110 * dt; fSimsek -= floor(fSimsek)
                let testere = 2 * fSimsek - 1
                let catirti: Float = abs(g) > 0.93 ? g * 1.5 : 0
                toplam += (0.25 * tanh(4 * testere) + catirti) * simsekZ
            }

            // Lumos: yumuşak çan.
            if lumosZ > 0.001 {
                fLumos1 += 1320 * dt; fLumos1 -= floor(fLumos1)
                fLumos2 += 1980 * dt; fLumos2 -= floor(fLumos2)
                toplam += (0.3 * sin(ikiPi * fLumos1) + 0.15 * sin(ikiPi * fLumos2)) * lumosZ
            }

            // Nox: aşağı inen ton.
            if noxZ > 0.001 {
                fNox += (330 + 330 * noxZ) * dt; fNox -= floor(fNox)
                toplam += 0.35 * sin(ikiPi * fNox) * noxZ
            }

            // Accio: yükselen "vınn".
            if accioZ > 0.001 {
                fAccio += (180 + 800 * (1 - accioZ)) * dt; fAccio -= floor(fAccio)
                toplam += 0.35 * tanh(2 * sin(ikiPi * fAccio)) * accioZ * (1 - accioZ) * 3
            }

            // Protego: dalgalanan uğultu.
            if kalkanZ > 0.001 {
                fKalkan1 += 220 * dt; fKalkan1 -= floor(fKalkan1)
                fKalkan2 += 331 * dt; fKalkan2 -= floor(fKalkan2)
                fTremolo += 5 * dt; fTremolo -= floor(fTremolo)
                let tremolo = 0.75 + 0.25 * sin(ikiPi * fTremolo)
                toplam += (0.3 * sin(ikiPi * fKalkan1) + 0.2 * sin(ikiPi * fKalkan2)) * tremolo * kalkanZ
            }

            cikis[i] = tanh(toplam * 0.9) * 0.9
        }
    }
}
