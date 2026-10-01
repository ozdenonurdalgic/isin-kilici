import SwiftUI

@main
struct IsinKiliciApp: App {
    var body: some Scene {
        WindowGroup {
            AnaEkran()
                .preferredColorScheme(.dark)
                .statusBarHidden()
        }
    }
}

enum Mod: String, CaseIterable, Identifiable {
    case kilic, asa, bas, ney, org
    var id: Self { self }
    var ad: String {
        switch self {
        case .kilic: "Kılıç"
        case .asa: "Asa"
        case .bas: "Bas"
        case .ney: "Ney"
        case .org: "Org"
        }
    }
}

/// Üstte mod seçici; her modun nesnesi mod değişince de yaşar (ses motorları bir kez kurulur).
struct AnaEkran: View {
    @StateObject private var kilic = Kilic()
    @StateObject private var asa = Asa()
    @StateObject private var bas = Bas()
    @StateObject private var ney = Ney()
    @StateObject private var org = Org()
    @AppStorage("mod") private var mod: Mod = .kilic

    var body: some View {
        ZStack(alignment: .top) {
            switch mod {
            case .kilic: KilicEkrani(kilic: kilic)
            case .asa: AsaEkrani(asa: asa)
            case .bas: BasEkrani(bas: bas)
            case .ney: NeyEkrani(ney: ney)
            case .org: OrgEkrani(org: org)
            }
            HStack(spacing: 0) {
                ForEach(Mod.allCases) { m in
                    Button { mod = m } label: {
                        Text(m.ad)
                            .font(.subheadline.bold())
                            .frame(width: 58)
                            .padding(.vertical, 6)
                            .background(Capsule().fill(Color.white.opacity(mod == m ? 0.22 : 0)))
                            .foregroundStyle(.white.opacity(mod == m ? 1 : 0.55))
                    }
                }
            }
            .padding(3)
            .background(Capsule().stroke(Color.white.opacity(0.3)))
            .padding(.top, 8)
            .opacity(kilic.acik ? 0.3 : 1)
        }
    }
}
