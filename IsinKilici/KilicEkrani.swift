import SwiftUI

struct KilicEkrani: View {
    @ObservedObject var kilic: Kilic
    @AppStorage("renk") private var renk: KilicRengi = .mavi
    @Environment(\.scenePhase) private var sahne

    var body: some View {
        GeometryReader { g in
            ZStack(alignment: .bottom) {
                Color.black.ignoresSafeArea()
                RadialGradient(colors: [renk.renk.opacity(kilic.acik ? 0.22 + 0.2 * kilic.hiz : 0), .clear],
                               center: .center, startRadius: 0, endRadius: g.size.height * 0.6)
                    .ignoresSafeArea()
                    .animation(.easeOut(duration: 0.3), value: kilic.acik)

                VStack(spacing: 0) {
                    Bicak(renk: renk.renk, hiz: kilic.hiz, parlama: kilic.parlama)
                        .frame(width: 26, height: kilic.acik ? g.size.height * 0.62 : 0)
                    Kabza()
                        .onTapGesture {
                            withAnimation(.easeOut(duration: kilic.acik ? 0.45 : 0.35)) { kilic.degistir() }
                        }
                }
                .padding(.bottom, 24)

                Color.red.opacity(0.45 * kilic.kirmizi)
                    .ignoresSafeArea()
                    .allowsHitTesting(false)

                VStack(spacing: 14) {
                    RenkSecici(secili: $renk)
                        .opacity(kilic.acik ? 0.35 : 1)
                    DuelloCubugu(kilic: kilic, duello: kilic.duello)
                }
                .frame(maxHeight: .infinity, alignment: .top)
                .padding(.top, 60)
            }
        }
        .persistentSystemOverlays(.hidden)
        // Yalnız arka plana geçince: izin uyarıları da sahneyi "inactive" yapar, düello orada kopmasın.
        .onChange(of: sahne) { _, yeni in
            if yeni == .background { kilic.kapat(); kilic.duello.durdur() }
        }
        .onAppear { kilic.sesYenile() }
        .onDisappear { kilic.kapat(); kilic.duello.durdur() }
        .onAppear { kilic.duello.renkSirasi = KilicRengi.allCases.firstIndex(of: renk) ?? 0 }
        .onChange(of: renk) { _, yeni in kilic.duello.renkSirasi = KilicRengi.allCases.firstIndex(of: yeni) ?? 0 }
    }
}

private struct Bicak: View {
    let renk: Color
    let hiz: Double
    let parlama: Double

    var body: some View {
        TimelineView(.animation) { zaman in
            let t = zaman.date.timeIntervalSinceReferenceDate
            let titreme = 0.93 + 0.04 * sin(t * 37) + 0.03 * sin(t * 13)
            ZStack {
                Capsule().fill(renk).blur(radius: 22 + 14 * hiz).opacity(0.9)
                Capsule().fill(renk).blur(radius: 7)
                Capsule().fill(Color.white).padding(.horizontal, 7).blur(radius: 1.5)
                Capsule().fill(Color.white).blur(radius: 18).opacity(parlama)
            }
            .opacity(titreme)
        }
    }
}

private struct Kabza: View {
    private let metal = LinearGradient(colors: [Color(white: 0.35), Color(white: 0.85), Color(white: 0.4)],
                                       startPoint: .leading, endPoint: .trailing)
    private let koyu = LinearGradient(colors: [Color(white: 0.08), Color(white: 0.3), Color(white: 0.1)],
                                      startPoint: .leading, endPoint: .trailing)

    var body: some View {
        VStack(spacing: 0) {
            RoundedRectangle(cornerRadius: 3).fill(metal).frame(width: 50, height: 22)
            Rectangle().fill(metal).frame(width: 40, height: 18)
            ZStack {
                Rectangle().fill(koyu)
                VStack(spacing: 7) {
                    ForEach(0..<8, id: \.self) { _ in
                        Rectangle().fill(Color(white: 0.02)).frame(height: 3)
                    }
                }
            }
            .frame(width: 42, height: 110)
            Rectangle().fill(metal).frame(width: 44, height: 30)
            RoundedRectangle(cornerRadius: 6).fill(metal).frame(width: 36, height: 14)
        }
        .contentShape(Rectangle())
    }
}

private struct DuelloCubugu: View {
    let kilic: Kilic
    @ObservedObject var duello: Duello
    @AppStorage("duelloKamera") private var kamera = true

    /// Nişanda her zaman; düelloda (sayım/oyun/sonuç) kamera açıksa.
    private var kameraGorunur: Bool {
        switch duello.evre {
        case .nisanIzliyor: return true
        case .sayim, .oyun, .bitti: return kamera
        default: return false
        }
    }

    var body: some View {
        VStack(spacing: 6) {
            if duello.aktif, duello.bagli { oyun }
            if duello.evre != .oyun {
                dugme(duello.aktif ? "Düelloyu bitir" : "Düello") { duello.degistir() }
            }
            if duello.aktif {
                Text(duello.durumMetni)
                    .font(.caption.monospacedDigit())
                    .foregroundStyle(duello.bagli ? .green : .white.opacity(0.7))
            }
            if !duello.teshis.isEmpty {
                Text(duello.teshis).font(.caption2.monospacedDigit()).foregroundStyle(.white.opacity(0.5))
            }
        }
        .fullScreenCover(isPresented: Binding(get: { kameraGorunur }, set: { _ in })) {
            ArEkrani(kilic: kilic, duello: duello)
        }
    }

    @ViewBuilder private var oyun: some View {
        switch duello.evre {
        case .bekliyor:
            HStack(spacing: 14) {
                dugme("Başla") { duello.basla() }
                dugme("Nişan") {
                    kilic.kapat()  // nişanda bu telefon kılıç değil, gözdür
                    duello.nisanBaslat()
                }
            }
            dugme(kamera ? "Düelloda kamera: açık" : "Düelloda kamera: kapalı") { kamera.toggle() }
        case .nisanIzliyor:
            EmptyView()
        case .nisanKilic(let kilitli):
            Text(kilitli ? "Rakip seni görüyor" : "Kılıcını rakibine doğrult ve bekle")
                .font(.headline).foregroundStyle(.white)
        case .sayim(let n):
            Text("\(n)").font(.system(size: 64, weight: .bold)).foregroundStyle(.white)
            Text("Kılıcını rakibine doğrult").font(.footnote).foregroundStyle(.white.opacity(0.8))
        case .oyun:
            canlar
        case .bitti(let kazandim):
            canlar
            Text(kazandim ? "Kazandın!" : "Kaybettin").font(.title.bold()).foregroundStyle(kazandim ? .green : .red)
            dugme("Rövanş") { duello.basla() }
        }
    }

    private var canlar: some View {
        HStack(spacing: 24) {
            Text("Sen " + String(repeating: "♥", count: duello.benimCan))
            Text("Rakip " + String(repeating: "♥", count: duello.rakipCan))
        }
        .font(.headline.monospacedDigit())
        .foregroundStyle(.white)
    }

    private func dugme(_ baslik: String, _ eylem: @escaping () -> Void) -> some View {
        Button(baslik, action: eylem)
            .font(.subheadline.bold())
            .padding(.horizontal, 16).padding(.vertical, 6)
            .background(Capsule().stroke(Color.white.opacity(0.6)))
            .foregroundStyle(.white)
    }
}

private struct RenkSecici: View {
    @Binding var secili: KilicRengi

    var body: some View {
        HStack(spacing: 18) {
            ForEach(KilicRengi.allCases) { r in
                Button { secili = r } label: {
                    Circle().fill(r.renk)
                        .frame(width: 30, height: 30)
                        .shadow(color: r.renk, radius: secili == r ? 10 : 0)
                        .overlay(Circle().stroke(Color.white, lineWidth: secili == r ? 2 : 0))
                }
            }
        }
    }
}
