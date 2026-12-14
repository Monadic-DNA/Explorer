import SwiftUI

private let plum = Color(red:0.157,green:0.098,blue:0.239)
private let gold = Color(red:0.965,green:0.800,blue:0.565)

struct DiscoveryHome: View {
    @EnvironmentObject private var store: ExplorerStore
    @Environment(\.dynamicTypeSize) private var typeSize
    @State private var daily: Record?
    let results: (String) -> Void
    let chat: () -> Void

    private let topics: [(String,Color)] = [
        ("Nutrition", Color(red:0.875,green:0.925,blue:0.871)),
        ("Sleep", Color(red:0.91,green:0.89,blue:0.97)),
        ("Mind", Color(red:0.976,green:0.894,blue:0.847)),
        ("Appearance", Color(red:0.965,green:0.871,blue:0.894))
    ]

    var body: some View {
        TimelineView(.everyMinute) { timeline in
            let hour = Calendar.current.component(.hour, from:timeline.date)
            let day = store.traitNotifications.ordinal(timeline.date)
            HStack(spacing:10) {
                Text((5..<12).contains(hour) ? "Good morning" : (12..<18).contains(hour) ? "Good afternoon" : "Good evening")
                    .font(.custom("EBGaramond-Medium",size:35,relativeTo:.largeTitle))
                Image((5..<18).contains(hour) ? "vault_home_sunrise" : "vault_home_sleep")
                    .resizable().scaledToFit().frame(width:36).accessibilityHidden(true)
            }
            .foregroundStyle(plum)
            .task(id:"\(day)-\(store.resultsVersion)") {
                let match = try? await store.dailyDiscovery(day:day)
                if !Task.isCancelled { daily = match }
            }
        }
        if !store.dataUnlocked {
            VaultHero(label:"VAULT LOCKED",title:"Welcome back",blurb:"Unlock your saved data to see today’s discovery.",button:"Unlock saved data",action:store.unlockSavedData)
        } else if let daily {
            VaultHero(label:"DAILY DISCOVERY",title:daily.text("title"),blurb:daily.text("blurb"),button:"See my result  →") {
                store.openTraitNotification(daily.id)
            }
        }
        HStack {
            Text("Explore your traits").font(.custom("EBGaramond-Medium",size:27,relativeTo:.title2)).foregroundStyle(plum)
            Spacer()
            Button("View all ↗") { results("") }.font(.subheadline.bold())
        }
        LazyVGrid(columns:[GridItem(.adaptive(minimum:typeSize >= .xxLarge ? 280 : 155),spacing:10)],spacing:10) {
            ForEach(topics.indices,id:\.self) { i in
                let (name,color) = topics[i]
                Button { results(name) } label: {
                    HStack(spacing:2) {
                        Text(name).font(.custom("EBGaramond-Medium",size:20,relativeTo:.headline)).minimumScaleFactor(0.9)
                        Spacer(minLength:0)
                        Image("vault_home_" + name.lowercased()).resizable().scaledToFit().frame(width:45).accessibilityHidden(true)
                    }.padding(10).frame(minHeight:80).foregroundStyle(plum).background(color,in:RoundedRectangle(cornerRadius:18))
                }.buttonStyle(.plain)
            }
        }
        Button(action:chat) {
            HStack {
                Image("vault_star").resizable().scaledToFit().frame(width:18).accessibilityHidden(true)
                Text("Ask about my DNA").font(.headline)
                Spacer()
                Image(systemName:"arrow.right")
            }.padding(.horizontal,20).frame(minHeight:52).overlay(Capsule().stroke(plum))
        }.tint(plum)
    }

}

struct VaultHero: View {
    @Environment(\.dynamicTypeSize) private var typeSize
    var label = "MONADIC DNA"
    var title = "Your DNA. Your discoveries."
    var blurb = "Explore genetic research with your DNA stored on this device."
    var button = ""
    var action: (() -> Void)? = nil

    var body: some View {
        let layout = typeSize >= .xxLarge ? AnyLayout(VStackLayout(alignment:.leading)) : AnyLayout(HStackLayout(spacing:4))
        return layout {
            VStack(alignment:.leading,spacing:12) {
                Text(label).font(.caption2.bold()).tracking(1.3).foregroundStyle(gold)
                Text(title).font(.custom("EBGaramond-Medium",size:32,relativeTo:.title)).lineLimit(4)
                Text(blurb).font(.subheadline)
                if let action { Button(button,action:action)
                    .font(.subheadline.bold()).padding(.horizontal,14).padding(.vertical,12)
                    .foregroundStyle(plum).background(gold,in:Capsule()) }
            }.frame(maxWidth:.infinity,alignment:.leading)
            Image("vault_home_owl").resizable().scaledToFit().frame(maxWidth:typeSize >= .xxLarge ? 100 : 155)
                .accessibilityHidden(true)
        }.padding(.vertical,20).padding(.leading,18).padding(.trailing,8)
            .frame(maxWidth:.infinity,alignment:.leading).foregroundStyle(.white).background(plum,in:RoundedRectangle(cornerRadius:26))
    }
}
