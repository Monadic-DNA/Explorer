import SwiftUI


func collectionImage(_ topic:String) -> String {
    if topic=="Interests" { return "vault_dial_traits" }
    let prefix = ["Nutrition","Sleep","Mind","Appearance"].contains(topic) ? "vault_home_" : "vault_dial_"
    return prefix + topic.lowercased()
}

struct NucleotideCompanion: View {
    var holding:String? = nil
    @Environment(\.accessibilityReduceMotion) private var reduced
    @State private var blinking = false

    var body: some View {
        TimelineView(.everyMinute) { clock in
            let hour = Calendar.current.component(.hour,from:clock.date)
            let month = Calendar(identifier:.gregorian).component(.month,from:clock.date)
            let season = ["winter","spring","summer","autumn"][(month % 12)/3]
            let awake = (5..<18).contains(hour)
            let pose = !awake ? "" : blinking && !reduced ? "_blink" : hour < 12 ? "_morning" : "_afternoon"
            Image("vault_home_nucleotide" + pose).resizable().scaledToFit()
                .overlay {
                    Image("vault_home_nucleotide_" + season).resizable().scaledToFit()
                    let hands = holding ?? (awake ? "wave" : "rest")
                    Image("vault_home_nucleotide_" + hands).resizable().scaledToFit()
                }
                .accessibilityHidden(true)
                // The float animates only this offset, so layout moves (e.g. Home content loading above) never get caught in a repeating animation.
                .phaseAnimator(reduced ? [false] : [false,true]) { content, up in
                    content.offset(y:up ? -3 : 0)
                } animation: { _ in .easeInOut(duration:2.3) }
                .task(id:awake && !reduced) {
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
        let largeText = typeSize >= .xxLarge
        let columns = Array(repeating:GridItem(.flexible(),spacing:10),count:largeText ? 1 : 2)
        return LazyVGrid(columns:columns,spacing:10) {
            ForEach(topics.indices,id:\.self) { i in
                let (name,color) = topics[i]
                Button { results(name) } label: {
                    HStack(spacing:2) {
                        Text(name).font(.custom("EBGaramond-Medium",size:20,relativeTo:.headline))
                        Spacer(minLength:0)
                        Image(collectionImage(name)).resizable().scaledToFit().frame(width:largeText ? 54 : 46).accessibilityHidden(true)
                    }.padding(10).frame(minHeight:80).foregroundStyle(VaultStyle.ink).background(color,in:RoundedRectangle(cornerRadius:18))
                }.buttonStyle(.plain)
            }
        }
    }

    var body: some View {
        TimelineView(.everyMinute) { timeline in
            let hour = Calendar.current.component(.hour, from:timeline.date)
            let day = store.traitNotifications.epochDay(timeline.date)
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
        collectionGrid([("Favorites",VaultStyle.rose),("Journal",VaultStyle.lavender),("Notes",VaultStyle.sage),("Interests",VaultStyle.peach)])
        Button { results("Weekly digest") } label: {
            HStack(spacing:12) {
                NucleotideCompanion(holding:"letter").frame(width:64)
                VStack(alignment:.leading) {
                    Text("Weekly digest").font(VaultStyle.heading(23))
                    Text("New picks every Sunday").font(VaultStyle.bodySmall()).foregroundStyle(VaultStyle.gold)
                }
                Spacer()
                Text("→").font(VaultStyle.body(22))
            }.padding(.horizontal,14).padding(.vertical,6)
                .foregroundStyle(VaultStyle.canvas).background(VaultStyle.ink,in:RoundedRectangle(cornerRadius:18))
        }.buttonStyle(.plain)
        HStack {
            Text("Explore your traits").font(.custom("EBGaramond-Medium",size:27,relativeTo:.title2)).foregroundStyle(VaultStyle.ink)
            Spacer()
            Button("View all ↗") { results("") }.font(VaultStyle.body(14))
        }
        collectionGrid(topics)
        Button(action:chat) {
            HStack(spacing:0) {
                Text("✧   Ask about my DNA").font(VaultStyle.bold(16)).foregroundStyle(VaultStyle.purpleInk)
                Spacer()
                Text("→").font(VaultStyle.body(21)).foregroundStyle(VaultStyle.purpleInk)
            }.padding(.horizontal,24).padding(.vertical,16).overlay(Capsule().stroke(VaultStyle.ink,lineWidth:1))
        }.buttonStyle(.plain)
    }

}

struct VaultHero: View {
    @Environment(\.dynamicTypeSize) private var typeSize
    @State private var cardWidth: CGFloat = 0
    var label = "MONADIC DNA"
    var title = "Your DNA. Your discoveries."
    var blurb = "Explore genetic research with your DNA stored on this device."
    var button = ""
    var action: (() -> Void)? = nil

    var body: some View {
        let largeText = typeSize >= .xxLarge
        let artWidth = largeText ? 76 : (cardWidth > 0 ? (cardWidth - 26) * 0.46 : 155)
        let text = VStack(alignment:.leading,spacing:12) {
            Text(label).font(VaultStyle.bold(11)).tracking(1.4).foregroundStyle(VaultStyle.gold)
            Text(title).font(.custom("EBGaramond-Medium",size:32,relativeTo:.title)).lineLimit(4)
            Text(blurb).font(VaultStyle.bodyMedium())
            if let action {
                Button(button,action:action).font(VaultStyle.bold(14)).padding(.horizontal,16).padding(.vertical,12)
                    .foregroundStyle(VaultStyle.ink).background(VaultStyle.gold,in:Capsule())
            }
        }.frame(maxWidth:.infinity,alignment:.leading)
        let art = Group {
            if label=="DAILY DISCOVERY" { StoryScene(name:storySceneName(title)) }
            else { NucleotideCompanion() }
        }.frame(width:artWidth).accessibilityHidden(true)

        return Group {
            if largeText {
                HStack(alignment:.top,spacing:8) {
                    text
                    Spacer(minLength:0)
                    art
                }
            } else {
                HStack(spacing:4) {
                    text
                    art
                }
            }
        }
        .padding(.vertical,20).padding(.leading,18).padding(.trailing,8)
        .frame(maxWidth:.infinity,alignment:.leading).foregroundStyle(VaultStyle.canvas)
        .background(VaultStyle.ink,in:RoundedRectangle(cornerRadius:26))
        .background(GeometryReader { proxy in Color.clear.preference(key:VaultHeroWidthKey.self,value:proxy.size.width) })
        .onPreferenceChange(VaultHeroWidthKey.self) { cardWidth=$0 }
    }
}

private struct VaultHeroWidthKey:PreferenceKey {
    static var defaultValue: CGFloat = 0
    static func reduce(value:inout CGFloat,nextValue:()->CGFloat) { value=nextValue() }
}

struct DiscoveryShare: View {
    let result:Record
    let uncertain:Bool
    @State private var preview = false

    var body:some View {
        Button { preview=true } label: {
            Label("Share discovery card",systemImage:"square.and.arrow.up")
        }
        .sheet(isPresented:$preview) {
            DiscoverySharePreview(result:result,uncertain:uncertain)
        }
    }
}

private struct DiscoverySharePreview: View {
    let result:Record
    let uncertain:Bool
    @Environment(\.dismiss) private var dismiss
    @State private var format="My discovery"
    @State private var theme="Plum"
    @State private var consent=false
    @State private var qr=false

    @State private var preview:(key:String,card:[String:String],image:UIImage)?
    @State private var failed=false
    private var previewKey:String { "\(result.id)|\(format)|\(theme)|\(consent)|\(qr)" }
    private var permission:String {
        switch format {
        case "Just for fun": return "Include trait name"
        case "The science": return "Include my trait, finding and study details"
        default: return "Include my trait and personal finding"
        }
    }

    var body:some View {
        NavigationStack {
            ScrollView {
                VStack(alignment:.leading,spacing:12) {
                    Picker("Format",selection:Binding(get:{format},set:{value in
                        if value != format { consent=false;format=value }
                    })) {
                        ForEach(["My discovery","The science","Just for fun"],id:\.self){Text($0)}
                    }.pickerStyle(.segmented)
                    if let preview,preview.key==previewKey {
                        let card=preview.card
                        let image=Image(uiImage:preview.image)
                        image.resizable().scaledToFit().frame(maxHeight:360).frame(maxWidth:.infinity)
                            .accessibilityLabel(["title","caption","fact","evidence","science"].compactMap{card[$0]}.joined(separator:" "))
                        Picker("Theme",selection:$theme) {
                            ForEach(["Plum","Forest","Berry"],id:\.self){Text($0)}
                        }.pickerStyle(.segmented)
                        Toggle(permission,isOn:$consent)
                        Toggle("Add QR code for monadicdna.com",isOn:$qr)
                        if format == "Just for fun" || consent {
                            Text("Only this image is shared. Review it for personal details.").font(.footnote)
                            ShareLink(item:image,preview:SharePreview("My DNA discovery",image:image)) {
                                Label("Share image",systemImage:"square.and.arrow.up").frame(maxWidth:.infinity)
                            }.buttonStyle(.borderedProminent)
                        } else {
                            Text("Showing a playful preview until you opt in.").font(.footnote)
                        }
                    } else if failed {
                        Text("Couldn’t create the card. Please try again.")
                    } else { ProgressView() }
                }.padding().task(id:previewKey) {
                    failed=false
                    let key=previewKey
                    let input:[String:Any]=["result":result.raw,"uncertain":uncertain,"format":format,"includeName":consent,"consent":consent]
                    let card=await Task.detached { try? Core.call("discovery_card",input) as? [String:String] }.value
                    guard !Task.isCancelled else { return }
                    // SwiftUI ImageRenderer requires the main actor.
                    if let card,let image=DiscoveryPostcard.render(card:card,theme:theme,qr:qr) {
                        preview=(key,card,image)
                    } else { failed=true }
                }
            }.navigationTitle("Preview your card").navigationBarTitleDisplayMode(.inline)
                .toolbar { ToolbarItem(placement:.cancellationAction) { Button("Cancel"){dismiss()} } }
        }
    }
}

struct DiscoveryPostcard: View {
    let card:[String:String]
    let theme:String
    let qr:Bool
    private var ink:Color {
        switch theme {
        case "Forest": return Color(red:0.09,green:0.29,blue:0.25)
        case "Berry": return Color(red:0.47,green:0.15,blue:0.28)
        default: return VaultStyle.ink
        }
    }

    @MainActor static func render(card:[String:String],theme:String,qr:Bool) -> UIImage? {
        let renderer=ImageRenderer(content:DiscoveryPostcard(card:card,theme:theme,qr:qr))
        renderer.scale=3
        return renderer.uiImage
    }

    private func line(_ text:String,_ y:CGFloat,_ size:CGFloat,_ font:String="SpaceGrotesk-Regular",_ lines:Int=1) -> some View {
        Text(verbatim:text).font(.custom(font,fixedSize:size)).lineLimit(lines).minimumScaleFactor(0.85)
            .frame(width:316,height:size*1.3*CGFloat(lines)).position(x:180,y:y)
    }

    private var footer:some View {
        HStack(spacing:12) {
            ZStack {
                Circle().fill(ink).frame(width:34,height:34)
                Image("vault_brand_mark").resizable().frame(width:24,height:24)
            }
            VStack(spacing:2) {
                Text("Monadic DNA").font(.custom("SpaceGrotesk-Bold",fixedSize:17))
                Text(verbatim:"monadicdna.com").font(.custom("SpaceGrotesk-Regular",fixedSize:12))
            }
            if qr {
                Image("vault_share_qr").resizable().interpolation(.none).frame(width:66,height:66)
            }
        }.position(x:180,y:411)
    }

    var body:some View {
        let science=card["science"] != nil
        let bold="SpaceGrotesk-Bold"
        let serif="EBGaramond-Medium"
        ZStack(alignment:.top) {
            VaultStyle.canvas
            ink.frame(height:75)
            if card["fact"] != nil,let title=card["title"] {
                Image("vault_story_"+storySceneName(title)).resizable().scaledToFit().frame(width:160,height:96)
            } else {
                Image("vault_home_nucleotide_peek").resizable().frame(width:240,height:103)
                Image("vault_" + (card["art"] ?? "dial_traits")).resizable().scaledToFit()
                    .frame(width:58,height:58).position(x:312,y:41)
            }
            line(science ? "T H E   S C I E N C E" : "A   D N A   D I S C O V E R Y",110,10,bold)
            if let fact=card["fact"] {
                line(card["title"] ?? "",147,23,serif,2)
                line(card["caption"] ?? "",205,15,"SpaceGrotesk-Regular",3)
                line("DID YOU KNOW?",science ? 249 : 267,10,bold)
                line(fact,science ? 282 : 304,13,"SpaceGrotesk-Regular",3)
                if science {
                    line(card["evidence"] ?? "",326,13,bold)
                    line(card["science"] ?? "",352,12,"SpaceGrotesk-Regular",2)
                }
            } else {
                line(card["caption"] ?? "",221,26,serif,4)
                line(card["title"] ?? "",325,16,bold,3)
            }
            Rectangle().fill(ink).frame(width:320,height:1).position(x:180,y:374)
            footer
        }.frame(width:360,height:450).multilineTextAlignment(.center).foregroundStyle(ink)
    }
}

struct DiscoveryInterests:View {
    @EnvironmentObject private var store:ExplorerStore
    @State private var picks=Set<String>()
    @State private var loaded=false
    private let choices=[
        ("Nutrition","Nutrition & caffeine"),("Sleep","Sleep"),("Mind","Mind"),
        ("Appearance","Appearance"),("Fitness","Fitness"),("Skin","Skin"),
        ("Mood","Mood"),("Aging","Healthy aging"),("Women","Women’s health"),("Surprise","Surprise me")
    ]
    private func art(_ key:String) -> String {
        if key=="Women" { return "vault_dial_you" }
        if key=="Surprise" { return "vault_dial_overview" }
        return collectionImage(key)
    }
    var body:some View {
        List {
            if !store.dataUnlocked {
                Button("Unlock saved data",action:store.unlockSavedData)
            } else {
                HStack {
                    Text("What fascinates you?").font(VaultStyle.heading(29))
                    Spacer()
                    NucleotideCompanion().frame(width:80)
                }
                Text("Pick topics for daily discoveries and your weekly digest. You’ll also get a few surprises.")
                Text("Your choices stay in this device’s vault. Daily alerts may show trait names on your lock screen.").font(.footnote)
                ForEach(choices,id:\.0) { key,label in
                    let checked = key=="Surprise" ? picks.isEmpty : picks.contains(key)
                    Button {
                        if key=="Surprise" { picks.removeAll() }
                        else if checked { picks.remove(key) }
                        else { picks.insert(key) }
                    } label: {
                        HStack {
                            Image(art(key)).resizable().scaledToFit().frame(width:42).accessibilityHidden(true)
                            Text(label)
                            Spacer()
                            Image(systemName:checked ? "checkmark.circle.fill" : "circle")
                        }
                    }.accessibilityValue(checked ? "Selected" : "Unselected")
                        .listRowBackground(checked ? VaultStyle.lavender : VaultStyle.canvas)
                }
                Button("Save interests"){store.saveInterests(picks)}.buttonStyle(.borderedProminent).disabled(!loaded || store.busy)
            }
        }.vaultScreen().navigationTitle("Discovery interests")
        .task(id:store.dataUnlocked) {
            loaded=false
            picks.removeAll()
            guard store.dataUnlocked else { return }
            do { picks=try store.interests(); loaded=true }
            catch { store.error=error.localizedDescription }
        }
    }
}

struct TraitNote:View {
    @EnvironmentObject private var store:ExplorerStore
    let id:Int
    @State private var open=false
    @State private var draft=""
    @State private var deleting=false

    @State private var saved=""
    @State private var loaded=false
    var body:some View {
        if !saved.isEmpty { Text(verbatim:saved).lineLimit(3) }
        Button { draft=saved;open=true } label: {
            Label(saved.isEmpty ? "Add a note" : "Edit note",systemImage:"square.and.pencil")
        }.disabled(!loaded).task(id:[id,store.notesVersion]) {
            loaded=false
            guard let note=await store.note(id),!Task.isCancelled else { return }
            saved=note
            loaded=true
        }.sheet(isPresented:$open) {
            NavigationStack {
                Form {
                    HStack {
                        Text("My note").font(VaultStyle.heading(28))
                        Spacer()
                        NucleotideCompanion(holding:"pencil").frame(width:76)
                    }
                    Text("Encrypted on this device. Notes stay out of AI requests and share cards.").font(.footnote)
                    TextField("What comes to mind?",text:$draft,axis:.vertical).lineLimit(3...10)
                    if !saved.isEmpty {
                        Button("Delete note",role:.destructive){deleting=true}
                            .confirmationDialog("Delete this note?",isPresented:$deleting,titleVisibility:.visible) {
                                Button("Delete",role:.destructive){if store.saveNote(id,body:""){open=false}}
                            }
                    }
                }.vaultScreen().toolbar {
                    ToolbarItem(placement:.cancellationAction){Button("Cancel"){open=false}}
                    ToolbarItem(placement:.confirmationAction) {
                        Button("Save note"){if store.saveNote(id,body:draft){open=false}}
                            .disabled(draft.trimmingCharacters(in:.whitespacesAndNewlines).isEmpty)
                    }
                }
            }
        }
    }
}
