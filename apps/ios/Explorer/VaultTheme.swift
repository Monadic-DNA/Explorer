import SwiftUI
import UIKit

// Colors and artwork come from the same checked-in sources as Android.
enum VaultStyle {
    static let ink = Color(red:0.157,green:0.098,blue:0.239)
    static let gold = Color(red:0.965,green:0.800,blue:0.565)
    static let sage = Color(red:0.875,green:0.925,blue:0.871)
    static let peach = Color(red:0.976,green:0.894,blue:0.847)
    static let rose = Color(red:0.965,green:0.871,blue:0.894)
    static let sky = Color(red:0.875,green:0.929,blue:0.969)
    static let accent = Color.accentColor
    static let canvas = Color(red:1,green:0.98,blue:0.953)
    static let lavender = Color(red:0.91,green:0.89,blue:0.97)
    static let purpleInk = Color(red:0.318,green:0.145,blue:0.408)
    static let outline = Color(red:0.502,green:0.435,blue:0.525)
    static let outlineVariant = Color(red:0.839,green:0.788,blue:0.847)
    static let purple900 = Color("vault_purple900")
    static func body(_ size: CGFloat = 17) -> Font { .custom("SpaceGrotesk-Regular", size: size, relativeTo: .body) }
    static func bodySmall() -> Font { .custom("SpaceGrotesk-Regular", size: 12, relativeTo: .footnote) }
    static func bodyMedium() -> Font { .custom("SpaceGrotesk-Regular", size: 14, relativeTo: .body) }
    static func titleMedium() -> Font { .custom("SpaceGrotesk-Regular", size: 16, relativeTo: .headline) }
    static func bold(_ size: CGFloat) -> Font { .custom("SpaceGrotesk-Bold", size: size, relativeTo: .body) }
    static func heading(_ size: CGFloat = 32) -> Font { .custom("EBGaramond-Medium", size: size, relativeTo: .title) }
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
        nav.backgroundColor = UIColor(canvas)
        nav.shadowColor = .clear
        nav.titleTextAttributes = [.foregroundColor:UIColor(ink)]
        nav.titleTextAttributes[.font] = UIFont(name: "SpaceGrotesk-Bold", size: 20) ?? UIFont.preferredFont(forTextStyle: .headline)
        nav.largeTitleTextAttributes = [.font: UIFont(name: "EBGaramond-Medium", size: 32) ?? UIFont.preferredFont(forTextStyle: .largeTitle)]
        UINavigationBar.appearance().standardAppearance = nav
        UINavigationBar.appearance().scrollEdgeAppearance = nav
        let tab = UITabBarAppearance()
        tab.configureWithOpaqueBackground()
        tab.backgroundColor = UIColor(canvas)
        let item = tab.stackedLayoutAppearance
        for state in [item.normal, item.selected] {
            state.titleTextAttributes = [.font: UIFont(name: "SpaceGrotesk-Regular", size: 11) ?? UIFont.preferredFont(forTextStyle: .caption2)]
        }
        UITabBar.appearance().standardAppearance = tab
        UITabBar.appearance().scrollEdgeAppearance = tab
    }
}

struct SectionCover: View {
    let label: String
    let title: String
    let art: String
    var compact = false

    var body: some View {
        HStack(spacing:10) {
            VStack(alignment:.leading, spacing:6) {
                Text(label.uppercased()).font(.caption2.bold()).tracking(1.4).foregroundStyle(VaultStyle.gold)
                Text(title).font(VaultStyle.heading(compact ? 26 : 32)).fixedSize(horizontal:false,vertical:true)
            }
            Spacer(minLength:0)
            if art == "vault_dial_notes" {
                NucleotideCompanion(holding:"pencil").frame(width:88)
            } else if art == "vault_home_nucleotide_letter" {
                NucleotideCompanion(holding:"letter").frame(width:88)
            } else if art == "vault_dial_journal" || art == "vault_dial_favorites" {
                NucleotideCompanion(holding:art == "vault_dial_journal" ? "journal" : "favorites").frame(width:88)
            } else {
                Image(art.hasPrefix("vault_") ? art : "vault_dial_" + art).resizable().scaledToFit()
                    .frame(width:compact ? 66 : 96).accessibilityHidden(true)
            }
        }
        .padding(.vertical,12).padding(.leading,20).padding(.trailing,14)
        .foregroundStyle(VaultStyle.canvas).background(VaultStyle.ink,in:RoundedRectangle(cornerRadius:compact ? 20 : 26))
        .listRowInsets(EdgeInsets(top:6,leading:0,bottom:8,trailing:0))
        .listRowBackground(Color.clear).listRowSeparator(.hidden)
    }
}

struct IllustratedLabel: View {
    let title: String
    let art: String
    var body: some View {
        HStack(spacing:12) {
            Image("vault_dial_" + art).resizable().scaledToFit().frame(width:50).accessibilityHidden(true)
            Text(title).font(VaultStyle.cardTitle).foregroundStyle(VaultStyle.ink)
        }.padding(.vertical,6)
    }
}

struct IllustratedLink: View {
    let title: String
    let art: String
    let background: Color
    let action: () -> Void

    var body: some View {
        Button(action:action) {
            HStack(spacing:12) {
                Image(art).resizable().scaledToFit().frame(width:50,height:50).accessibilityHidden(true)
                Text(title).font(VaultStyle.heading(23)).lineSpacing(2).foregroundStyle(VaultStyle.ink).frame(maxWidth:.infinity,alignment:.leading)
                Text("→").font(VaultStyle.body(20)).foregroundStyle(VaultStyle.ink)
            }
            .padding(.horizontal,14).padding(.vertical,10).frame(maxWidth:.infinity,minHeight:76)
            .background(background,in:RoundedRectangle(cornerRadius:20))
        }
        .buttonStyle(.plain)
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
