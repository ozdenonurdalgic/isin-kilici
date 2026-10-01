import SwiftUI
import CoreMotion

/// Bas modu: telefonu salladıkça wobble bas çalar.
/// Eğim (asa ucu yukarı/aşağı) = süzgeç parlaklığı, bilek çevirme = nota, savurma hızı = ses + wobble hızı,
/// sert vuruş = drop. Titreşim wobble'la ve kick'le birlikte atar.
final class Bas: ObservableObject {
    @Published private(set) var notaSirasi = 0
    @Published var davulAcik = false { didSet { ses.davulAcik = davulAcik } }
    @Published private(set) var dropSayaci = 0

    // Ayar sabitleri: telefonda denerken buradan inceltilir.
    private let hizEsigi = 0.6          // rad/s; altı "durgun"
    private let hizAraligi = 7.0        // rad/s; eşik + bu = tam hız
    private let dropIvmesi = 2.0        // g
    private let dropAraligi = 0.1       // s; hızlı ritimde art arda vuruşlar kaçmasın
    private let cevirmeAraligi = 55.0   // derece; sola-sağa bu kadar çevirince notalar biter

    let ses = BasSesi()
    private let hareket = CMMotionManager()
    private let titresim = Titresim()
    private var sonDrop = Date.distantPast
    private var dropTepe = 0.0          // eşiği geçen vuruşun en yüksek ivmesi; 0 = beklemede, eksi = kurulmayı bekliyor
    private var sonKick = 0, sonSnare = 0
    private var acik = false

    init() { titresim.baslat() }

    var notaAdi: String { BasSesi.notalar[notaSirasi].ad }

    func baslat() {
        guard !acik else { return }
        acik = true
        ses.baslat()
        titresim.ugultuCal(true)
        titresim.ham(0, keskinlik: 0)
        UIApplication.shared.isIdleTimerDisabled = true
        guard hareket.isDeviceMotionAvailable else { return }
        hareket.deviceMotionUpdateInterval = 1.0 / 100
        hareket.startDeviceMotionUpdates(using: .xArbitraryZVertical, to: .main) { [weak self] veri, _ in
            if let veri { self?.isle(veri) }
        }
    }

    func durdur() {
        guard acik else { return }
        acik = false
        hareket.stopDeviceMotionUpdates()
        ses.hiz = 0
        ses.durdur()
        titresim.ugultuCal(false)
        UIApplication.shared.isIdleTimerDisabled = false
    }

    private func isle(_ veri: CMDeviceMotion) {
        let r = veri.rotationRate
        let w = (r.x * r.x + r.y * r.y + r.z * r.z).squareRoot()
        ses.hiz = Float(min(max((w - hizEsigi) / hizAraligi, 0), 1))

        // Yerçekimi aşağı yönlü: asa ucu (+Y) yukarı baktıkça -y artar; sağ kenar aşağı inince +x.
        let yer = veri.gravity
        ses.parlaklik = Float(min(max((-yer.y + 1) / 2, 0), 1))
        let cevirme = asin(min(max(yer.x, -1), 1)) * 180 / .pi
        let adim = 2 * cevirmeAraligi / Double(BasSesi.notalar.count)
        let sira = min(max(Int((cevirme + cevirmeAraligi) / adim), 0), BasSesi.notalar.count - 1)
        if sira != notaSirasi { notaSirasi = sira }
        ses.notaHz = BasSesi.notalar[sira].hz

        let a = veri.userAcceleration
        let g = (a.x * a.x + a.y * a.y + a.z * a.z).squareRoot()
        // Vuruş tepesinde bir kez: eşiği geçince tepe izlenir, ivme düşmeye başlayınca drop çalar;
        // ivme tepenin yarısının altına inince sıradaki vuruşa kurulur.
        if dropTepe >= 0, g > dropIvmesi { dropTepe = max(dropTepe, g) }
        if dropTepe > 0, g < dropTepe * 0.8 {
            if Date().timeIntervalSince(sonDrop) > dropAraligi {
                sonDrop = Date()
                ses.drop()
                dropSayaci += 1
                titresim.carp()
            }
            dropTepe = -dropTepe
        }
        if dropTepe < 0, g < max(1.0, -dropTepe * 0.5) { dropTepe = 0 }

        // Titreşim: sesin gücü × wobble; parlak süzgeçte keskin.
        let siddet = ses.sesSimdi * (0.25 + 0.75 * ses.lfoSimdi)
        titresim.ham(siddet, keskinlik: 0.15 + 0.6 * ses.parlaklik)
        if ses.kickSayaci != sonKick { sonKick = ses.kickSayaci; titresim.vurus(1) }
        if ses.snareSayaci != sonSnare { sonSnare = ses.snareSayaci; titresim.vurus(0.6) }
    }
}
