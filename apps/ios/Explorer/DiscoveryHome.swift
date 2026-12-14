import SwiftUI


func collectionImage(_ topic:String) -> String {
    let prefix = ["Nutrition","Sleep","Mind","Appearance"].contains(topic) ? "vault_home_" : "vault_dial_"
    return prefix + topic.lowercased()
}

struct CompanionOwl: View {
    var holding:String? = nil
    @Environment(\.accessibilityReduceMotion) private var reduced
    @State private var blinking = false
    @State private var floating = false

    var body: some View {
        TimelineView(.everyMinute) { clock in
            let hour = Calendar.current.component(.hour,from:clock.date)
            let awake = (5..<18).contains(hour)
            let pose = !awake ? "" : blinking && !reduced ? "_blink" : hour < 12 ? "_morning" : "_afternoon"
            Image("vault_home_owl" + pose).resizable().scaledToFit()
                .overlay {
                    if let holding { Image("vault_home_owl_" + holding).resizable().scaledToFit() }
                }
                .accessibilityHidden(true)
                .offset(y:floating && !reduced ? -3 : 0)
                .animation(reduced ? nil : .easeInOut(duration:2.3).repeatForever(autoreverses:true),value:floating)
                .task(id:awake && !reduced) {
                    floating = !reduced
                    blinking = false
                    guard awake && !reduced else { return }
                    while !Task.isCancelled {
                        try? await Task.sleep(nanoseconds:4_800_000_000)
                        if Task.isCancelled { return }
                        blinking = true
                        try? await Task.sleep(nanoseconds:160_000_000)
                        blinking = false
                    }
                }
        }
    }
}

struct DiscoveryHome: View {
    @EnvironmentObject private var store: ExplorerStore
    @Environment(\.dynamicTypeSize) private var typeSize
    @State private var daily: Record?
    let results: (String) -> Void
    let chat: () -> Void

    private let topics: [(String,Color)] = [
        ("Nutrition", VaultStyle.sage),
        ("Sleep", VaultStyle.lavender),
        ("Mind", VaultStyle.peach),
        ("Appearance", VaultStyle.rose),
        ("Fitness", VaultStyle.sage),
        ("Skin", VaultStyle.peach),
        ("Mood", Color(red:0.98,green:0.92,blue:0.81)),
        ("Aging", VaultStyle.lavender)
    ]

    private func collectionGrid(_ topics:[(String,Color)]) -> some View {
        LazyVGrid(columns:[GridItem(.adaptive(minimum:typeSize >= .xxLarge ? 280 : 155),spacing:10)],spacing:10) {
            ForEach(topics.indices,id:\.self) { i in
                let (name,color) = topics[i]
                Button { results(name) } label: {
                    HStack(spacing:2) {
                        Text(name).font(.custom("EBGaramond-Medium",size:20,relativeTo:.headline)).minimumScaleFactor(0.9)
                        Spacer(minLength:0)
                        Image(collectionImage(name)).resizable().scaledToFit().frame(width:45).accessibilityHidden(true)
                    }.padding(10).frame(minHeight:80).foregroundStyle(VaultStyle.ink).background(color,in:RoundedRectangle(cornerRadius:18))
                }.buttonStyle(.plain)
            }
        }
    }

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
            .foregroundStyle(VaultStyle.ink)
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
        collectionGrid([("Favorites",VaultStyle.rose),("Journal",VaultStyle.lavender)])
        HStack {
            Text("Explore your traits").font(.custom("EBGaramond-Medium",size:27,relativeTo:.title2)).foregroundStyle(VaultStyle.ink)
            Spacer()
            Button("View all ↗") { results("") }.font(.subheadline.bold())
        }
        collectionGrid(topics)
        Button(action:chat) {
            HStack {
                Image("vault_star").resizable().scaledToFit().frame(width:18).accessibilityHidden(true)
                Text("Ask about my DNA").font(.headline)
                Spacer()
                Image(systemName:"arrow.right")
            }.padding(.horizontal,20).frame(minHeight:52).overlay(Capsule().stroke(VaultStyle.ink))
        }.tint(VaultStyle.ink)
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
                Text(label).font(.caption2.bold()).tracking(1.3).foregroundStyle(VaultStyle.gold)
                Text(title).font(.custom("EBGaramond-Medium",size:32,relativeTo:.title)).lineLimit(4)
                Text(blurb).font(.subheadline)
                if let action { Button(button,action:action)
                    .font(.subheadline.bold()).padding(.horizontal,14).padding(.vertical,12)
                    .foregroundStyle(VaultStyle.ink).background(VaultStyle.gold,in:Capsule()) }
            }.frame(maxWidth:.infinity,alignment:.leading)
            CompanionOwl().frame(maxWidth:typeSize >= .xxLarge ? 100 : 155)
                .accessibilityHidden(true)
        }.padding(.vertical,20).padding(.leading,18).padding(.trailing,8)
            .frame(maxWidth:.infinity,alignment:.leading).foregroundStyle(.white).background(VaultStyle.ink,in:RoundedRectangle(cornerRadius:26))
    }
}
