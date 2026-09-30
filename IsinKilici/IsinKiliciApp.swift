import SwiftUI

@main
struct IsinKiliciApp: App {
    var body: some Scene {
        WindowGroup {
            KilicEkrani()
                .preferredColorScheme(.dark)
                .statusBarHidden()
        }
    }
}
