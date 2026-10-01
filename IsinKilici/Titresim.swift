import CoreHaptics

/// Core Haptics: sürekli uğultu titreşimi, ateşleme/söndürme rampası, çarpışma darbesi.
final class Titresim {
    private var motor: CHHapticEngine?
    private var ugultu: CHHapticAdvancedPatternPlayer?
    private var ugultuCaliyor = false
    private var sonSiddet: Float = -1
    /// Sistem motoru durdurdu mu (arka plan, ses oturumu değişimi, başka modun motoru). Bir sonraki çalışta yeniden kurulur.
    private var durdu = false

    func baslat() {
        guard CHHapticEngine.capabilitiesForHardware().supportsHaptics,
              let m = try? CHHapticEngine() else { return }
        m.playsHapticsOnly = true
        m.isAutoShutdownEnabled = false
        m.resetHandler = { [weak self] in
            guard let self else { return }
            try? self.motor?.start()
            self.ugultuHazirla()
            if self.ugultuCaliyor { try? self.ugultu?.start(atTime: CHHapticTimeImmediate) }
        }
        // Arka plana geçince ya da ses oturumu değişince sistem motoru durdurur; eskiden bu yakalanmıyordu,
        // mod değişip geri gelince titreşim hiç dönmüyordu.
        m.stoppedHandler = { [weak self] _ in DispatchQueue.main.async { self?.durdu = true } }
        try? m.start()
        motor = m
        ugultuHazirla()
    }

    private func ugultuHazirla() {
        let olay = CHHapticEvent(eventType: .hapticContinuous, parameters: [
            CHHapticEventParameter(parameterID: .hapticIntensity, value: 1),
            CHHapticEventParameter(parameterID: .hapticSharpness, value: 0.1),
        ], relativeTime: 0, duration: 30)
        guard let desen = try? CHHapticPattern(events: [olay], parameters: []),
              let oynatici = try? motor?.makeAdvancedPlayer(with: desen) else { return }
        oynatici.loopEnabled = true
        ugultu = oynatici
        sonSiddet = -1
    }

    /// Motor durdurulduysa yeniden başlatır, uğultu oynatıcısını yeniden kurar.
    private func canlandir() {
        guard let motor, durdu else { return }
        guard (try? motor.start()) != nil else { return }
        durdu = false
        ugultuHazirla()
        if ugultuCaliyor { try? ugultu?.start(atTime: CHHapticTimeImmediate) }
    }

    /// Parametre gönderilemediyse motor durmuştur: işaretle, bir sonraki çağrıda canlansın.
    private func gonder(_ parametreler: [CHHapticDynamicParameter]) {
        canlandir()
        do { try ugultu?.sendParameters(parametreler, atTime: CHHapticTimeImmediate) } catch { durdu = true }
    }

    func ugultuCal(_ ac: Bool) {
        ugultuCaliyor = ac
        if ac {
            durdu = true  // her açılışta motoru ve oynatıcıyı tazele (mod geçişi, arka plandan dönüş)
            canlandir()
            guncelle(0)
            try? ugultu?.start(atTime: CHHapticTimeImmediate)
        } else {
            try? ugultu?.stop(atTime: CHHapticTimeImmediate)
        }
    }

    /// Savurma hızı (0–1) arttıkça titreşim güçlenir ve sertleşir.
    func guncelle(_ hiz: Float) {
        let siddet = 0.12 + 0.88 * hiz
        guard ugultuCaliyor, abs(siddet - sonSiddet) > 0.02 else { return }
        sonSiddet = siddet
        gonder([
            CHHapticDynamicParameter(parameterID: .hapticIntensityControl, value: siddet, relativeTime: 0),
            CHHapticDynamicParameter(parameterID: .hapticSharpnessControl, value: 0.5 * hiz, relativeTime: 0),
        ])
    }

    /// Bas modu: uğultu titreşimini doğrudan sürer (wobble'la birlikte nabız gibi atar).
    func ham(_ siddet: Float, keskinlik: Float) {
        guard ugultuCaliyor, abs(siddet - sonSiddet) > 0.02 else { return }
        sonSiddet = siddet
        gonder([
            CHHapticDynamicParameter(parameterID: .hapticIntensityControl, value: siddet, relativeTime: 0),
            CHHapticDynamicParameter(parameterID: .hapticSharpnessControl, value: keskinlik, relativeTime: 0),
        ])
    }

    /// Davul vuruşu: kısa tık; keskinlik düşükse dolgun (düm), yüksekse çıtır (tek).
    func vurus(_ siddet: Float, keskinlik: Float = 0.35) {
        cal([CHHapticEvent(eventType: .hapticTransient, parameters: [
            CHHapticEventParameter(parameterID: .hapticIntensity, value: siddet),
            CHHapticEventParameter(parameterID: .hapticSharpness, value: keskinlik),
        ], relativeTime: 0)], [])
    }

    func atesle() { rampa(bas: 0.2, son: 1, sure: 0.35) }
    func sondur() { rampa(bas: 0.8, son: 0, sure: 0.45) }

    func carp() {
        cal([
            CHHapticEvent(eventType: .hapticTransient, parameters: [
                CHHapticEventParameter(parameterID: .hapticIntensity, value: 1),
                CHHapticEventParameter(parameterID: .hapticSharpness, value: 1),
            ], relativeTime: 0),
            CHHapticEvent(eventType: .hapticContinuous, parameters: [
                CHHapticEventParameter(parameterID: .hapticIntensity, value: 1),
                CHHapticEventParameter(parameterID: .hapticSharpness, value: 0.8),
            ], relativeTime: 0, duration: 0.15),
        ], [])
    }

    /// Darbe yiyen: ağır, uzun, boğuk.
    func isabet() {
        cal([
            CHHapticEvent(eventType: .hapticTransient, parameters: [
                CHHapticEventParameter(parameterID: .hapticIntensity, value: 1),
                CHHapticEventParameter(parameterID: .hapticSharpness, value: 0.3),
            ], relativeTime: 0),
            CHHapticEvent(eventType: .hapticContinuous, parameters: [
                CHHapticEventParameter(parameterID: .hapticIntensity, value: 1),
                CHHapticEventParameter(parameterID: .hapticSharpness, value: 0.05),
            ], relativeTime: 0, duration: 0.45),
        ], [])
    }

    /// Darbe vuran: kısa bir onay tıkı.
    func hafif() {
        cal([CHHapticEvent(eventType: .hapticTransient, parameters: [
            CHHapticEventParameter(parameterID: .hapticIntensity, value: 0.6),
            CHHapticEventParameter(parameterID: .hapticSharpness, value: 0.9),
        ], relativeTime: 0)], [])
    }

    /// Asa, Protego: yumuşak açılan, sönen kalkan titreşimi.
    func kalkan() {
        rampa(bas: 0.9, son: 0.1, sure: 0.8)
    }

    private func rampa(bas: Float, son: Float, sure: TimeInterval) {
        let olay = CHHapticEvent(eventType: .hapticContinuous, parameters: [
            CHHapticEventParameter(parameterID: .hapticIntensity, value: 1),
            CHHapticEventParameter(parameterID: .hapticSharpness, value: 0.5),
        ], relativeTime: 0, duration: sure)
        let egri = CHHapticParameterCurve(parameterID: .hapticIntensityControl, controlPoints: [
            .init(relativeTime: 0, value: bas),
            .init(relativeTime: sure, value: son),
        ], relativeTime: 0)
        cal([olay], [egri])
    }

    private func cal(_ olaylar: [CHHapticEvent], _ egriler: [CHHapticParameterCurve]) {
        canlandir()
        guard let motor,
              let desen = try? CHHapticPattern(events: olaylar, parameterCurves: egriler),
              let oynatici = try? motor.makePlayer(with: desen) else { durdu = true; return }
        do { try oynatici.start(atTime: CHHapticTimeImmediate) } catch { durdu = true }
    }
}
