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
    static func body(_ size: CGFloat = 17) -> Font { .custom("SpaceGrotesk-Regular", size: size, relativeTo: .body) }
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

struct VaultScreenStyle: ViewModifier {
    func body(content: Content) -> some View {
        // iPad shows the same layouts at a readable content width instead of stretched full-width rows.
        ZStack{VaultStyle.canvas.ignoresSafeArea();content.scrollContentBackground(.hidden).frame(maxWidth:680).frame(maxWidth:.infinity)}
    }
}
extension View {
    func vaultScreen() -> some View { modifier(VaultScreenStyle()) }
}
