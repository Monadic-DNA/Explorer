import SwiftUI
import UIKit

// Colors and artwork come from the same checked-in sources as Android.
enum VaultStyle {
    static let ink = Color("vault_darkMain")
    static let accent = Color.accentColor
    static let canvas = Color("vault_offTone")
    static let lavender = Color("vault_purple200")
    static let purpleInk = Color("vault_purple900")
    static func body(_ size: CGFloat = 17) -> Font { .custom("SpaceGrotesk-Light", size: size, relativeTo: .body) }
    static func heading(_ size: CGFloat = 32) -> Font { .custom("SpaceGrotesk-Bold", size: size, relativeTo: .title) }
    static let cardTitle = Font.custom("EBGaramond-Medium", size: 24, relativeTo: .title2)

    static func cardPalette(_ category: String) -> (background: Color, foreground: Color) {
        let name: String
        switch category {
        case "cardiometabolic", "immune", "medication": name = "green"
        case "sleep_energy": name = "yellow"
        case "body_composition": name = "blue"
        default: name = "purple"
        }
        return (Color("vault_" + name + "200"), Color("vault_" + name + "900"))
    }

    static func configure() {
        let nav = UINavigationBarAppearance()
        nav.configureWithOpaqueBackground()
        nav.backgroundColor = UIColor(named: "vault_offTone")
        nav.shadowColor = .clear
        nav.titleTextAttributes = [.font: UIFont(name: "SpaceGrotesk-Bold", size: 20) ?? UIFont.preferredFont(forTextStyle: .headline)]
        nav.largeTitleTextAttributes = [.font: UIFont(name: "SpaceGrotesk-Bold", size: 32) ?? UIFont.preferredFont(forTextStyle: .largeTitle)]
        UINavigationBar.appearance().standardAppearance = nav
        UINavigationBar.appearance().scrollEdgeAppearance = nav
        let tab = UITabBarAppearance()
        tab.configureWithOpaqueBackground()
        tab.backgroundColor = UIColor(named: "vault_offTone")
        let item = tab.stackedLayoutAppearance
        for state in [item.normal, item.selected] {
            state.titleTextAttributes = [.font: UIFont(name: "SpaceGrotesk-Regular", size: 11) ?? UIFont.preferredFont(forTextStyle: .caption2)]
        }
        UITabBar.appearance().standardAppearance = tab
        UITabBar.appearance().scrollEdgeAppearance = tab
    }
}

struct VaultArt: View {
    var name: String
    var body: some View {
        Image("vault_" + name).resizable().scaledToFit()
            .frame(maxWidth: .infinity).frame(height: 120)
            .accessibilityHidden(true)
    }
}

struct VaultScreenStyle: ViewModifier {
    func body(content: Content) -> some View {
        // iPad shows the same layouts at a readable content width instead of stretched full-width rows.
        ZStack{VaultStyle.canvas.ignoresSafeArea();content.scrollContentBackground(.hidden).frame(maxWidth:680).frame(maxWidth:.infinity)}
    }
}
extension View {
    func vaultScreen() -> some View { modifier(VaultScreenStyle()) }
}
