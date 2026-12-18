import SwiftUI
import UIKit
import UniformTypeIdentifiers
import PhotosUI

/// Downscales a picked image for vision upload: 1024px on the long edge, JPEG 0.85.
func scaledImageData(_ image:UIImage)->Data?{
    let side=max(image.size.width,image.size.height)
    let scale=side>1024 ? 1024/side : 1
    let size=CGSize(width:image.size.width*scale,height:image.size.height*scale)
    let rendered=UIGraphicsImageRenderer(size:size).image{_ in image.draw(in:CGRect(origin:.zero,size:size))}
    return rendered.jpegData(compressionQuality:0.85)
}

@main struct ExplorerApp: App {
    @UIApplicationDelegateAdaptor(ExplorerAppDelegate.self) private var appDelegate
    @StateObject private var store=ExplorerStore()
    @Environment(\.scenePhase) private var scenePhase
    init() { VaultStyle.configure(); StoryBook.removeAbandonedExports() }
    var body: some Scene { WindowGroup { ExplorerView().font(VaultStyle.body()).tint(VaultStyle.purpleInk).preferredColorScheme(.light).environmentObject(store)
        // Brand plum for actions; ink stays on titles and the hero panels.
        .overlay { if scenePhase != .active || store.locking { ZStack { VaultStyle.canvas.ignoresSafeArea(); Label("Your data is protected",systemImage:"lock.shield").font(.headline) } } }
        .onChange(of:scenePhase) { _, phase in
            if phase == .background { store.backgroundLock() }
            else if phase == .active { store.foregroundLockCheck() }
        } } }
}

// Sheets cover the root view, so each presentation shows its own error and notice alerts.
struct ExplorerMessages: ViewModifier {
    @EnvironmentObject var store:ExplorerStore
    var active=true
    var openAccount:()->Void={}
    func body(content:Content)->some View {
        content
            // Access requirements get a button to Account instead of a bare error.
            .alert(store.accessNeeded != nil ? "Premium needed" : "Explorer",isPresented:Binding(get:{active && store.error != nil && store.chatRetryAction == nil},set:{if !$0{store.error=nil}})){
                if store.accessNeeded != nil{Button("See Premium options"){store.error=nil;store.accessNeeded=nil;openAccount()};Button("Not now",role:.cancel){store.error=nil;store.accessNeeded=nil}}
                else{Button("OK"){store.error=nil}}
            }message:{Text(store.error ?? "")}
            .alert("Done",isPresented:Binding(get:{active && store.notice != nil && store.error == nil},set:{if !$0{store.notice=nil}})){Button("OK"){store.notice=nil}}message:{Text(store.notice ?? "")}
    }
}

private func effectNumber(_ value:Double)->String{value.formatted(.number.precision(.significantDigits(1...3)))}

struct TextExport: FileDocument {
    static var readableContentTypes:[UTType] { [.data] }
    var data:Data
    init(_ text:String=""){data=Data(text.utf8)}
    init(configuration:ReadConfiguration)throws{data=configuration.file.regularFileContents ?? Data()}
    func fileWrapper(configuration:WriteConfiguration)throws->FileWrapper{FileWrapper(regularFileWithContents:data)}
}

struct ExplorerView: View {
    @EnvironmentObject var store:ExplorerStore
    @State private var selectedTab=0
    @State private var homeTopic:String?
    private func openDigest() {
        store.closeStory()
        UserDefaults.standard.removeObject(forKey:ExplorerAppDelegate.pendingDigestKey)
        store.selectedStudy=nil
        store.reportSheetOpen=false
        selectedTab=0
        homeTopic="Weekly digest"
        if store.vaultExists && !store.dataUnlocked && !store.busy { store.unlockSavedData() }
    }
    @State private var showAccount=false
    @State private var importing=false
    @State private var importKind="dna"
    @State private var exporting=false
    @State private var exportDocument=TextExport()
    @State private var exportName="monadic-results.tsv"
    func startImport(_ kind:String){importKind=kind;importing=true}
    func export(_ name:String,_ text:String){exportName=name;exportDocument=TextExport(text);exporting=true}
    private var storageStatus:some View { HStack { Text(store.storageMessage).font(VaultStyle.bodySmall()); Spacer();
                Button{store.lockData()}label:{Label("Lock data",systemImage:"lock")}.disabled(store.busy)
            }.padding(.horizontal).padding(.vertical,8) }
    private var vault:some View{VaultView(importDNA:{startImport("dna")})}
    var body: some View {
        VStack(spacing:0){
            // A first-time user has no vault yet, so there is nothing to lock or unlock.
            // Lock/unlock lives on Home and You; other tabs keep their whole top area for content.
            if store.dataUnlocked && selectedTab==0 && !(store.resultCount>0 && (store.personalized || store.personalizeSkipped)){storageStatus}
            // Determinate work shows a bar; open-ended work (reports, chat) gets the Vault star loader. Home and Chat render their own indicators, so they skip this bar.
            if store.busy && selectedTab != 0 && selectedTab != 1{
                if store.progress == nil{HStack{Spacer();VaultStarLoader();Spacer()}}
                HStack{if let progress=store.progress{ProgressView(value:progress).frame(width:60)};Text(store.status).font(.custom("SpaceGrotesk-Regular",size:12,relativeTo:.caption));Spacer();if store.cancellable{Button("Cancel",action:store.cancel)}}.padding()
            }
            TabView(selection:$selectedTab){
                NavigationStack{HomeView(topic:$homeTopic,importDNA:{startImport("dna")},go:{selectedTab=$0},results:{topic in ResultsView(export:export,importResults:{startImport("results")},initialTopic:topic)})}.tabItem{Label("Home",systemImage:"house")}.tag(0)
                NavigationStack{ChatView(personalize:{selectedTab=3})}.tabItem{Label("Chat",systemImage:"bubble.left.and.bubble.right")}.tag(1)
                NavigationStack{ReportsView(export:export)}.tabItem{Label("Reports",systemImage:"doc.text")}.tag(2)
                NavigationStack{YouView(done:{selectedTab=0;if store.personalized{store.notice="Saved. Chat and reports will use what you told us about yourself."}},vault:{vault})}.tabItem{Label("You",systemImage:"person")}.tag(3)
                NavigationStack{List{
                    SectionCover(label:"Monadic DNA",title:"Your library",art:"more")
                    NavigationLink { ResultsView(export:export,importResults:{startImport("results")}) } label: {
                        IllustratedLabel(title:"Your matches",art:"matches")
                    }.listRowBackground(VaultStyle.sage)
                    NavigationLink { BrowseView() } label: {
                        IllustratedLabel(title:"Browse research",art:"browse")
                    }.listRowBackground(VaultStyle.lavender)
                    NavigationLink { vault } label: {
                        IllustratedLabel(title:"Vault and backups",art:"vault")
                    }.listRowBackground(VaultStyle.peach)
                    NavigationLink { SettingsView() } label: {
                        IllustratedLabel(title:"AI settings",art:"settings")
                    }.listRowBackground(VaultStyle.sky)
                    NavigationLink(isActive:$showAccount) { AccountView(billing:store.billing) } label: {
                        IllustratedLabel(title:"Account and premium",art:"premium")
                    }.listRowBackground(VaultStyle.rose)
                }.vaultScreen().vaultTitle("More")}.tabItem{Label("More",systemImage:"ellipsis")}.tag(4)
            }
        }
        .fullScreenCover(isPresented:Binding(get:{store.story != nil && !store.locking},set:{if !$0 {store.closeStory()}})) {
            if let book=store.story {
                StoryReader(book:book,intro:store.storyIntro,account:{store.closeStory();selectedTab=4;showAccount=true},go:{store.closeStory();selectedTab=$0})
                    .environmentObject(store)
            }
        }
        .sheet(item:Binding<Record?>(get:{store.story==nil ? store.selectedStudy : nil},set:{store.selectedStudy=$0})){record in NavigationStack{StudyView(record:record,go:{selectedTab=$0}).toolbar{ToolbarItem(placement:.confirmationAction){Button("Done"){store.selectedStudy=nil}}}}.modifier(ExplorerMessages()).environmentObject(store)}
        // Fresh reports open full-screen; the inline copy on the Reports tab remains for revisiting.
        .fullScreenCover(isPresented:$store.reportSheetOpen){ReportSheet(go:{selectedTab=$0}).modifier(ExplorerMessages()).environmentObject(store)}
        .modifier(ExplorerMessages(active:store.story==nil && store.selectedStudy==nil && !store.reportSheetOpen,openAccount:{store.selectedStudy=nil;selectedTab=4;showAccount=true}))
        .onReceive(NotificationCenter.default.publisher(for:.explorerTraitNotification)){notification in
            if notification.userInfo?["weekly"] as? Bool == true { openDigest() }
            else if let studyId=notification.userInfo?["studyId"] as? Int{
                UserDefaults.standard.removeObject(forKey:ExplorerAppDelegate.pendingStudyIdKey)
                store.openTraitNotification(studyId)
            }
        }
        .onAppear {
            if UserDefaults.standard.bool(forKey:ExplorerAppDelegate.pendingDigestKey) { openDigest() }
            else if UserDefaults.standard.object(forKey:ExplorerAppDelegate.pendingStudyIdKey) != nil {
                let studyId=UserDefaults.standard.integer(forKey:ExplorerAppDelegate.pendingStudyIdKey)
                UserDefaults.standard.removeObject(forKey:ExplorerAppDelegate.pendingStudyIdKey)
                store.openTraitNotification(studyId)
            }
        }
        .fileImporter(isPresented:$importing,allowedContentTypes:[.data]){result in
            switch result{
            case .success(let url):
                if importKind=="results"{store.importResults(url)}else{store.importDNA(url)}
            case .failure(let error):store.error=error.localizedDescription
            }
        }
        .fileExporter(isPresented:$exporting,document:exportDocument,contentType:.data,defaultFilename:exportName){result in if case .failure(let error)=result{store.error=error.localizedDescription}}
    }
}

private let reportKinds=[("Health","Health findings with the strongest research evidence."),("Healthspan","What your matches suggest about healthy aging."),("Top traits","Your most notable trait associations."),("Overview","A summary across all of your matches.")]
private let chatSuggestions=["Which of my results have the strongest evidence?","What do my results say about heart health?","Is there anything I could discuss with my doctor?"]

// Steps on Home: import DNA (Run all follows automatically), personalize, then Chat and Reports.
struct HomeView<Results:View>:View{
    @Binding var topic:String?
    @EnvironmentObject var store:ExplorerStore
    var importDNA:()->Void
    var go:(Int)->Void
    @ViewBuilder var results:(String)->Results
    @State private var question=""
    private func afterUnlock(_ action: @escaping () -> Void) {
        if store.dataUnlocked { action(); return }
        store.work("Unlocking saved data") {
            try await store.unlockData()
            if store.dataUnlocked { action() }
        }
    }
    private var discovery: some View {
        DiscoveryHome(results:{ name in afterUnlock { topic = name } },chat:{ afterUnlock { go(1) } })
    }
    private var ready:Bool{store.resultCount>0 && (store.personalized||store.personalizeSkipped)}
    var body:some View{ScrollView{VStack(alignment:.leading,spacing:14){
        if store.busy {
            // While a run is on, Home is the processing screen: animation, status, progress. The global busy bar is suppressed on Home so this is the single indicator.
            VStack(spacing:12){
                VaultStarLoader()
                Text(store.status).font(.headline)
                if let progress=store.progress{ProgressView(value:progress).frame(maxWidth:220)}
                Text("DNA import and matching run on this device. AI requests, study-search text and optional sync are sent as described in Privacy Policy.").font(.footnote).foregroundStyle(.secondary)
                if store.cancellable{Button("Cancel",action:store.cancel)}
            }.frame(maxWidth:.infinity).padding(.vertical,48)
        } else {
        if !store.dataUnlocked && store.vaultExists {
            discovery
        } else if ready {
            discovery
            StoryLinks()
            Text("\(store.variantCount.formatted()) variants • \(store.resultCount.formatted()) matches • \(store.storageMessage)").font(VaultStyle.bodySmall())
            Button("Get my free Health report"){go(2)}.buttonStyle(.borderedProminent).buttonBorderShape(.capsule).disabled(store.busy)
            // Results at a glance, as on the web's /explore dashboard.
            ResultsAtAGlance(results:{results("")})
            Text("Ask about your DNA").font(VaultStyle.heading(28)).foregroundStyle(VaultStyle.ink)
            Text("Chat answers questions using your \(store.resultCount.formatted()) research matches\(store.personalized ? " and what you told us about yourself" : "").").font(VaultStyle.bodyMedium())
            TextField("What would you like to know?",text:$question,axis:.vertical).lineLimit(1...4)
                .padding(12).background(VaultStyle.canvas,in:RoundedRectangle(cornerRadius:10))
                .overlay(RoundedRectangle(cornerRadius:10).stroke(VaultStyle.outline,lineWidth:1))
            Button("Ask"){store.chatDraft=question;go(1)}.buttonStyle(.borderedProminent).buttonBorderShape(.capsule).disabled(question.trimmingCharacters(in:.whitespacesAndNewlines).isEmpty)
            ScrollView(.horizontal,showsIndicators:false){HStack(spacing:8){ForEach(chatSuggestions,id:\.self){suggestion in
                Button(suggestion){store.chatDraft=suggestion;go(1)}
                    .font(VaultStyle.body(14)).foregroundStyle(VaultStyle.purple900).fixedSize()
                    .padding(.horizontal,14).padding(.vertical,8)
                    .background(VaultStyle.canvas,in:RoundedRectangle(cornerRadius:16))
                    .overlay(RoundedRectangle(cornerRadius:16).stroke(VaultStyle.purple900.opacity(0.5),lineWidth:1))
                    .buttonStyle(.plain)
            }}}
            if !store.personalized{Button{go(3)}label:{VStack(alignment:.leading,spacing:4){Text("Make answers about you").font(VaultStyle.titleMedium());Text("Add your age, ancestry and health history. It stays encrypted on this device.").font(VaultStyle.bodySmall())}.frame(maxWidth:.infinity,alignment:.leading).padding(16).background(VaultStyle.canvas,in:RoundedRectangle(cornerRadius:24)).overlay(RoundedRectangle(cornerRadius:24).stroke(VaultStyle.outlineVariant,lineWidth:1))}.buttonStyle(.plain).foregroundStyle(VaultStyle.ink)}
            Text("Reports").font(VaultStyle.heading(28)).foregroundStyle(VaultStyle.ink).padding(.top,8)
            ReportCards{_ in go(2)}
            // The backup offer is secondary: it sits below the product content, not above the hero.
            if store.syncOffered {
                VStack(alignment:.leading,spacing:8){
                    Text("Keep your data on a new iPhone").font(.headline)
                    Text("Encrypted sync records are stored in your iCloud account, not on the Monadic DNA backend. Apple handles cloud storage and account access; other app features can separately send prompts or search text to configured services.").font(.footnote)
                    HStack{Button("Turn on"){store.setSync(true)}.buttonStyle(.borderedProminent).buttonBorderShape(.capsule).disabled(store.busy);Button("Not now",action:store.declineSync)}
                }.frame(maxWidth:.infinity,alignment:.leading).padding().overlay(RoundedRectangle(cornerRadius:24).stroke(VaultStyle.outlineVariant))
            }
            HStack{Text("\(store.variantCount.formatted()) variants • \(store.resultCount.formatted()) matches").font(VaultStyle.bodySmall());Spacer();NavigationLink("Matches"){results("")};NavigationLink("Browse"){BrowseView()}}
        } else {
            if store.syncing && store.variantCount==0{Text("Restoring your data from your other device…").font(.headline)}
            if !store.syncing {
                if store.restorable {
                    VaultHero(label:"ENCRYPTED BACKUP",title:"Welcome back",blurb:"An encrypted copy of your data is in your iCloud. Restore it, or add a new DNA file below.",button:"Restore my data",action:store.unlockSavedData)
                } else {
                    VaultHero()
                }
            }
            // Untested users should see this path before the import and consent step.
            if store.variantCount==0{
                VStack(alignment:.leading,spacing:8){
                    Text("New to DNA testing? Meet Batcher").font(.headline)
                    Text("Monadic DNA Batcher brings a group together to make DNA testing more private and anonymous. You can join without providing personal information. When your group is ready, a third-party lab processes your sample using a kit ID instead of your name. Results are analyzed on your own device.").font(.footnote)
                    Link("Join a DNA testing batch",destination:URL(string:"https://docs.google.com/forms/d/e/1FAIpQLSdHFDpsyU0t6PlaXEkbHX-pwF_y7icuPJeOHyGHMDpe11XigQ/viewform?usp=dialog")!).buttonStyle(.borderedProminent).buttonBorderShape(.capsule)
                }.frame(maxWidth:.infinity,alignment:.leading).padding().overlay(RoundedRectangle(cornerRadius:20).stroke(.secondary.opacity(0.5)))
            }
            Text("Understand what your DNA says about you").font(VaultStyle.heading(28))
            if store.variantCount==0{Text("Explorer compares your raw DNA file with published genetic research on this device. Then you can ask questions about your results and read reports.")}
            Step(number:1,title:"Add your DNA file",done:store.variantCount>0,enabled:true){
                if store.variantCount>0 {
                    Text("\(store.variantCount.formatted()) variants • \(store.resultCount.formatted()) research matches").font(.footnote)
                    // Matching normally follows the import; this covers a cancelled or failed run.
                    if store.resultCount==0 && !store.busy{Button("Find research matches",action:store.runAll).buttonStyle(.borderedProminent).buttonBorderShape(.capsule)}
                } else {
                    Text("Raw data from 23andMe, AncestryDNA, MyHeritage, FTDNA, LivingDNA, Mapmygenome or Monadic DNA is imported and analyzed on this device. AI sharing, attachments, and optional encrypted sync are separate.").font(.footnote)
                    if !store.acceptedDisclaimer{TermsAgreement(onAgree:store.acceptTerms)}
                    else{Button("Choose DNA file",action:importDNA).buttonStyle(.borderedProminent).buttonBorderShape(.capsule).disabled(store.busy)}
                }
            }
            // Right after the match count lands, offer the fastest payoff before asking for profile details.
            if store.variantCount>0 && !ready && store.reportTitle != "Health report" {
                VStack(alignment:.leading,spacing:8){
                    Text("See your results in under a minute").font(.headline)
                    Text("Your free Health report reads your \(store.resultCount.formatted()) research matches and summarizes the findings with the strongest evidence.").font(.footnote)
                    Button("Get my free Health report"){go(2)}.buttonStyle(.borderedProminent).buttonBorderShape(.capsule).disabled(store.busy)
                }.frame(maxWidth:.infinity,alignment:.leading).padding().overlay(RoundedRectangle(cornerRadius:20).stroke(.secondary.opacity(0.5)))
            }
            Step(number:2,title:"Tell us about you",done:store.personalized,enabled:store.variantCount>0){
                Text("Chat and Reports can use your optional age, ancestry and health history. Details are encrypted on this device, included in optional sync, and sent to your AI provider only when sharing is allowed.").font(.footnote)
                if store.variantCount>0 && !store.personalized{HStack{Button("Personalize"){go(3)}.buttonStyle(.borderedProminent).buttonBorderShape(.capsule);Button("Skip for now",action:store.skipPersonalization)}}
            }
            // Home switches to Chat and Reports once steps 1 and 2 are done, so step 3 is a preview here.
            Step(number:3,title:"Ask and read",done:false,enabled:false){Text("Read your free Health report, usually in under a minute, or chat about your matches.").font(.footnote)}
            NavigationLink("Browse research without your DNA"){BrowseView()}
        }
        }
        Text("Genetic associations are educational research findings, not a diagnosis. Odds ratios are relative, not absolute risk; beta values describe trait changes.").font(VaultStyle.bodySmall()).foregroundStyle(VaultStyle.ink)
    }.font(VaultStyle.body(16)).padding(.horizontal,20).padding(.top,20).padding(.bottom,32)}.vaultScreen().vaultTitle("Monadic DNA").navigationDestination(item:$topic) { name in
        if name=="Interests" { DiscoveryInterests() } else { results(name) }
    }.toolbar{ToolbarItem(placement:.topBarTrailing){if store.dataUnlocked && ready{Button(action:store.lockData){Image(systemName:"lock.fill")}.accessibilityLabel("Lock data").disabled(store.busy)}}}}
}

/// A finished report presented as a document, with native share and the system print/PDF flow.
struct ReportSheet:View{
    @EnvironmentObject var store:ExplorerStore
    var go:(Int)->Void={_ in}
    @State private var exportURL:URL?=nil
    var body:some View{
        NavigationStack{ScrollView{VStack(alignment:.leading,spacing:16){
            SectionCover(label:"Monadic DNA",title:store.reportTitle,art:reportArt(store.reportTitle).name)
            MarkdownText(store.report).font(.body).textSelection(.enabled)
            if !store.reportQuestions.isEmpty{
                Text("Ask a follow-up").font(.headline)
                ForEach(store.reportQuestions,id:\.self){question in Button(question){store.chatDraft=question;store.reportSheetOpen=false;go(1)}.buttonStyle(.bordered).tint(VaultStyle.accent)}
            }
            HStack(spacing:12){
                Button{sharePdf(store.reportTitle,reportHtml(store.reportTitle,store.report,logo:pdfLogo()))}label:{Label("Share PDF",systemImage:"square.and.arrow.up")}.buttonStyle(.borderedProminent)
                Button{exportURL=writePdf(store.reportTitle,reportHtml(store.reportTitle,store.report,logo:pdfLogo()))}label:{Label("Save as PDF",systemImage:"square.and.arrow.down")}.buttonStyle(.bordered)
            }
        }.padding()}.vaultScreen().navigationTitle("Report").navigationBarTitleDisplayMode(.inline).toolbar{ToolbarItem(placement:.confirmationAction){Button("Close"){store.reportSheetOpen=false}}}
        .sheet(isPresented:Binding(get:{exportURL != nil},set:{if !$0{exportURL=nil}})){if let url=exportURL{DocumentExporter(url:url)}}}
    }
}

private enum MarkdownBlock{
    case heading(String,Int)
    case paragraph(String)
    case unorderedList([String])
    case orderedList([String])
    case code(String)
    case rule
}

private func markdownBlocks(_ markdown:String)->[MarkdownBlock]{
    enum ListKind:Equatable{case unordered,ordered}
    var blocks:[MarkdownBlock]=[]
    var paragraph:[String]=[]
    var list:[String]=[]
    var listKind:ListKind?
    var code:[String]?
    func flushParagraph(){if !paragraph.isEmpty{blocks.append(.paragraph(paragraph.joined(separator:" ")));paragraph=[]}}
    func flushList(){
        guard let kind=listKind else{return}
        blocks.append(kind == .unordered ? .unorderedList(list) : .orderedList(list))
        list=[];listKind=nil
    }
    for line in markdown.components(separatedBy:"\n"){
        let trimmed=line.trimmingCharacters(in:.whitespaces)
        if code != nil{
            if trimmed.hasPrefix("```"){blocks.append(.code(code!.joined(separator:"\n")));code=nil}
            else{code!.append(line)}
            continue
        }
        if trimmed.hasPrefix("```"){flushParagraph();flushList();code=[];continue}
        if trimmed.isEmpty{flushParagraph();flushList();continue}
        let rule=trimmed.filter{ !$0.isWhitespace }
        if rule.count>=3 && (rule.allSatisfy{$0=="-"} || rule.allSatisfy{$0=="*"} || rule.allSatisfy{$0=="_"}){
            flushParagraph();flushList();blocks.append(.rule);continue
        }
        if let heading=(1...4).first(where:{trimmed.hasPrefix(String(repeating:"#",count:$0)+" ")}){
            flushParagraph();flushList();blocks.append(.heading(String(trimmed.dropFirst(heading+1)),heading));continue
        }
        let bulletMarker=["- ","* ","• "]
        if let marker=bulletMarker.first(where:{trimmed.hasPrefix($0)}){
            flushParagraph()
            if listKind != .unordered{flushList();listKind = .unordered}
            list.append(String(trimmed.dropFirst(marker.count)));continue
        }
        if let range=trimmed.range(of:#"^\d+[.)]\s+"#,options:.regularExpression){
            flushParagraph()
            if listKind != .ordered{flushList();listKind = .ordered}
            list.append(String(trimmed[range.upperBound...]));continue
        }
        flushList();paragraph.append(trimmed)
    }
    flushParagraph();flushList()
    if let code{blocks.append(.code(code.joined(separator:"\n")))}
    return blocks
}

private struct MarkdownText:View{
    let markdown:String
    init(_ markdown:String){self.markdown=markdown}
    private func inline(_ text:String)->Text{
        let attributed=(try? AttributedString(markdown:text,options:.init(interpretedSyntax:.inlineOnlyPreservingWhitespace))) ?? AttributedString(text)
        return Text(attributed)
    }
    var body:some View{VStack(alignment:.leading,spacing:10){
        ForEach(Array(markdownBlocks(markdown).enumerated()),id:\.offset){_,block in
            switch block{
            case .heading(let text,let level):
                inline(text).font(VaultStyle.heading(level==1 ? 26 : level==2 ? 22 : level==3 ? 19 : 17)).fixedSize(horizontal:false,vertical:true)
            case .paragraph(let text):
                inline(text).fixedSize(horizontal:false,vertical:true)
            case .unorderedList(let items):
                VStack(alignment:.leading,spacing:6){ForEach(Array(items.enumerated()),id:\.offset){_,item in
                    HStack(alignment:.firstTextBaseline,spacing:8){Text("•").foregroundStyle(VaultStyle.accent);inline(item).fixedSize(horizontal:false,vertical:true)}
                }}.padding(.leading,4)
            case .orderedList(let items):
                VStack(alignment:.leading,spacing:6){ForEach(Array(items.enumerated()),id:\.offset){index,item in
                    HStack(alignment:.firstTextBaseline,spacing:8){Text("\(index+1).").font(.body.monospacedDigit()).frame(width:24,alignment:.trailing);inline(item).fixedSize(horizontal:false,vertical:true)}
                }}.padding(.leading,4)
            case .code(let text):
                Text(text).font(.system(.body,design:.monospaced)).textSelection(.enabled).frame(maxWidth:.infinity,alignment:.leading).padding(10).background(VaultStyle.canvas,in:RoundedRectangle(cornerRadius:10))
            case .rule:
                Rectangle().fill(Color.secondary.opacity(0.35)).frame(height:1).padding(.vertical,4)
            }
        }
    }.frame(maxWidth:.infinity,alignment:.leading)}
}

/// The conversation as markdown, labeled by speaker, for share and PDF export.
// The speaker label gets its own line so a reply starting with a heading still parses as one.
@MainActor func chatTranscript(_ store:ExplorerStore)->String{store.messages.map{($0.0=="user" ? "**You:**\n" : "**Explorer:**\n")+$0.1}.joined(separator:"\n\n")}

/// Renders the print HTML into a real PDF file in the temp directory, no print dialog.
func writePdf(_ title:String,_ html:String)->URL?{
    let formatter=UIMarkupTextPrintFormatter(markupText:html)
    let renderer=UIPrintPageRenderer();renderer.addPrintFormatter(formatter,startingAtPageAt:0)
    let paper=CGRect(x:0,y:0,width:595,height:842) // A4 at 72dpi
    renderer.setValue(paper,forKey:"paperRect")
    renderer.setValue(paper.insetBy(dx:36,dy:36),forKey:"printableRect")
    let data=NSMutableData()
    UIGraphicsBeginPDFContextToData(data,paper,nil)
    for page in 0..<renderer.numberOfPages{UIGraphicsBeginPDFPage();renderer.drawPage(at:page,in:paper)}
    UIGraphicsEndPDFContext()
    let name=title.replacingOccurrences(of:"[^A-Za-z0-9]+",with:"-",options:.regularExpression).trimmingCharacters(in:CharacterSet(charactersIn:"-"))
    let url=FileManager.default.temporaryDirectory.appendingPathComponent((name.isEmpty ? "monadic-report" : name)+".pdf")
    do{try data.write(to:url);return url}catch{return nil}
}

/// Shares the actual PDF file through the native sheet, presented from whatever screen is up.
func sharePdf(_ title:String,_ html:String){
    guard let url=writePdf(title,html) else{return}
    let sheet=UIActivityViewController(activityItems:[url],applicationActivities:nil)
    var top=UIApplication.shared.connectedScenes.compactMap{($0 as? UIWindowScene)?.keyWindow}.first?.rootViewController
    while let next=top?.presentedViewController{top=next}
    top?.present(sheet,animated:true)
}

/// The system save-to-files picker for an already-generated file.
struct DocumentExporter:UIViewControllerRepresentable{
    let url:URL
    func makeUIViewController(context:Context)->UIDocumentPickerViewController{UIDocumentPickerViewController(forExporting:[url],asCopy:true)}
    func updateUIViewController(_ controller:UIDocumentPickerViewController,context:Context){}
}

/// Small markdown-to-HTML pass for the print view: headings, bold, bullets, paragraphs. The logo is a base64 data URI, empty to omit.
func reportHtml(_ title:String,_ markdown:String,logo:String="")->String{
    func esc(_ s:String)->String{s.replacingOccurrences(of:"&",with:"&amp;").replacingOccurrences(of:"<",with:"&lt;").replacingOccurrences(of:">",with:"&gt;")}
    func inline(_ s:String)->String{esc(s).replacingOccurrences(of:"\\*\\*([^*]+)\\*\\*",with:"<strong>$1</strong>",options:.regularExpression)}
    var body="";var inList=false
    for line in markdown.components(separatedBy:"\n"){
        let trimmed=line.trimmingCharacters(in:.whitespaces)
        if trimmed.hasPrefix("- ")||trimmed.hasPrefix("• "){if !inList{body+="<ul>";inList=true};body+="<li>\(inline(String(trimmed.dropFirst(2))))</li>"}
        else{if inList{body+="</ul>";inList=false}
            if trimmed.hasPrefix("#### "){body+="<h4>\(inline(String(trimmed.dropFirst(5))))</h4>"}
            else if trimmed.hasPrefix("### "){body+="<h3>\(inline(String(trimmed.dropFirst(4))))</h3>"}
            else if trimmed.hasPrefix("## "){body+="<h2>\(inline(String(trimmed.dropFirst(3))))</h2>"}
            else if trimmed.hasPrefix("# "){body+="<h2>\(inline(String(trimmed.dropFirst(2))))</h2>"}
            else if !trimmed.isEmpty{body+="<p>\(inline(trimmed))</p>"}}
    }
    if inList{body+="</ul>"}
    let mark=logo.isEmpty ? "" : "<div style=\"text-align:center;margin-bottom:4px\"><img src=\"data:image/png;base64,\(logo)\" width=\"64\"></div>"
    return "<html><head><meta charset=\"utf-8\"><style>body{font-family:-apple-system,sans-serif;margin:32px;color:#222;line-height:1.55}h1{font-family:Georgia,serif;font-weight:500}h2{margin-top:24px}h3{margin-top:18px}.brand{text-align:center;color:#666;font-size:12px;margin-top:40px}</style></head><body>\(mark)<h1>\(esc(title))</h1>\(body)<p class=\"brand\">Monadic DNA Explorer &middot; educational research findings, not a diagnosis</p></body></html>"
}

/// The dark star as a data URI for the print HTML; the brand mark asset is white-on-dark and disappears on the light page.
func pdfLogo()->String{UIImage(named:"vault_star")?.pngData()?.base64EncodedString() ?? ""}

/// One-time explicit agreement with tappable full policy documents; agreeing covers the educational-use note.
struct TermsAgreement:View{
    var onAgree:()->Void
    var body:some View{
        VStack(alignment:.leading,spacing:10){
            Text("This app shares educational research findings, not medical advice.").font(.footnote)
            Text(.init("By continuing you agree to the [Terms of Service](https://github.com/Monadic-DNA/Explorer/blob/main/terms_and_conditions.md) and [Privacy Policy](https://github.com/Monadic-DNA/Explorer/blob/main/privacy_policy.md).")).font(.footnote).tint(VaultStyle.accent)
            Button("Agree and continue",action:onAgree).buttonStyle(.borderedProminent).buttonBorderShape(.capsule)
        }
    }
}

/// Vault's StarLoaderView: colored stars spin and pulse around the brand mark while the app works.
/// The brand mark is white-on-dark art, so the dark star anchors the loader on the light canvas.
struct VaultStarLoader:View{
    @State private var rotation:Double=0
    @State private var scale:CGFloat=1
    let size:CGFloat
    private let stars=["vault_star_orange","vault_star_blue","vault_star_purple","vault_star_yellow"]
    init(size:CGFloat=120){self.size=size}
    var body:some View{
        ZStack{
            Image("vault_star").resizable().scaledToFit().frame(width:size * 56 / 120,height:size * 56 / 120)
            ForEach(0..<stars.count,id:\.self){index in
                Image(stars[index]).resizable().scaledToFit().frame(width:size / 6,height:size / 6)
                    .offset(offset(for:index))
                    .rotationEffect(.degrees(rotation))
                    .animation(.linear(duration:4).repeatForever(autoreverses:false),value:rotation)
                    .scaleEffect(scale)
                    .animation(.spring(response:0.6,dampingFraction:0.4,blendDuration:0.5).repeatForever(autoreverses:true).delay(Double(index)*0.2),value:scale)
            }
        }.frame(width:size,height:size)
        .onAppear{rotation=360;scale=0.8}
    }
    private func offset(for index:Int)->CGSize{let angle=CGFloat(index) * .pi / 2;return CGSize(width:size * 50 / 120 * cos(angle),height:size * 50 / 120 * sin(angle))}
}

/// The Home dashboard: category cards plus the strongest-signal highlight, loaded from the store.
struct ResultsAtAGlance<Results:View>:View{
    @EnvironmentObject var store:ExplorerStore
    @ViewBuilder var results:()->Results
    @State private var preview:[String:Any]=[:]
    private var insight:[String:Any]{preview["insight"] as? [String:Any] ?? [:]}
    var body:some View{VStack(alignment:.leading,spacing:14){
        if !preview.isEmpty{
            Text("Your results at a glance").font(VaultStyle.heading(26)).foregroundStyle(VaultStyle.ink)
            Text("\((insight["elevatedCount"] as? Int ?? 0).formatted()) elevated • \((insight["protectiveCount"] as? Int ?? 0).formatted()) protective").font(VaultStyle.bodySmall())
            if let categories=preview["categories"] as? [[String:Any]],!categories.isEmpty{
                ScrollView(.horizontal,showsIndicators:false){HStack(spacing:8){ForEach(Array(categories.prefix(8).enumerated()),id:\.offset){_,category in
                    let palette=VaultStyle.cardPalette(category["id"] as? String ?? "other")
                    NavigationLink{results()}label:{VStack(alignment:.leading,spacing:2){Text(category["label"] as? String ?? "").font(VaultStyle.titleMedium());Text("\((category["count"] as? Int ?? 0).formatted()) matches").font(VaultStyle.bodySmall())}.padding(.horizontal,16).padding(.vertical,12).background(palette.background,in:RoundedRectangle(cornerRadius:24)).foregroundStyle(palette.foreground)}
                // The trailing pad lets the last card clear the screen edge when the carousel is scrolled fully.
                }.padding(.vertical,2).padding(.trailing,16)}}
            }
            if let standout=insight["standout"] as? [String:Any]{
                let record=Record(raw:standout)
                Text("Strongest signal").font(VaultStyle.titleMedium())
                Button{store.loadStudy(record.id)}label:{ResultView(record:record)}.buttonStyle(.plain)
            }
        }
    // Reloads whenever the stored results change.
    }.task(id:store.resultsVersion){preview=(try? await store.preview()) ?? [:]}}
}
extension View{
    /// The brand star rides next to the screen title so it stays visible past onboarding.
    func vaultTitle(_ title:String)->some View{
        navigationTitle(title).navigationBarTitleDisplayMode(.inline).toolbar{ToolbarItem(placement:.principal){HStack(spacing:8){Image("vault_star").resizable().scaledToFit().frame(width:20,height:20);Text(title).font(VaultStyle.bold(19)).foregroundStyle(VaultStyle.ink)}}}
    }
}

struct Step<Content:View>:View{
    let number:Int;let title:String;let done:Bool;let enabled:Bool
    @ViewBuilder var content:()->Content
    // Done steps are tinted, the current step is outlined, and later steps are dimmed.
    var body:some View{VStack(alignment:.leading,spacing:8){
        HStack(spacing:10){
            // The step marker is a brand disc, not an emoji numeral, so it sits inside the type system.
            ZStack{Circle().fill(Color.accentColor).frame(width:28,height:28);Text(done ? "✓" : "\(number)").font(.callout.bold()).foregroundStyle(.white)}
            Text(title).font(.headline)
        }
        // Completed steps collapse to their checked title, as on Android.
        if enabled || !done{content()}
    }.frame(maxWidth:.infinity,alignment:.leading).padding()
    // Done steps rest in mint, the live step in lavender: the rail reads as progress, not paperwork.
    .background(done ? Color("vault_green100") : enabled ? Color("vault_purple100") : Color.clear,in:RoundedRectangle(cornerRadius:24))
    .overlay(RoundedRectangle(cornerRadius:24).stroke(enabled && !done ? VaultStyle.purpleInk : Color.secondary.opacity(0.4),lineWidth:enabled && !done ? 2 : 1))
    .opacity(enabled || done ? 1 : 0.45)}
}

private func reportArt(_ title:String) -> (color:Color,name:String) {
    switch title {
    case "Health","Health report": return (VaultStyle.sage,"health")
    case "Healthspan","Healthspan report": return (VaultStyle.peach,"time")
    case "Top traits","Top traits report": return (VaultStyle.lavender,"traits")
    default: return (VaultStyle.sky,"overview")
    }
}

struct ReportCards:View{
    @EnvironmentObject var store:ExplorerStore
    var open:(String)->Void
    private var premium:Bool{store.premiumActive}
    var body:some View{ForEach(reportKinds,id:\.0){kind,description in
        let (bg,art)=reportArt(kind)
        let generated=store.reportTitle=="\(kind) report" && !store.report.isEmpty
        Button{if generated {store.reportSheetOpen=true} else {open(kind)}}label:{HStack(spacing:12){
            Image("vault_dial_" + art).resizable().scaledToFit().frame(width:48,height:48).accessibilityHidden(true)
            VStack(alignment:.leading,spacing:4){Text("\(kind) report").font(VaultStyle.heading(21));Text(description).font(.footnote).opacity(0.8)};Spacer();
            // One plum Premium pill across cards; Free stays green; a generated report shows Open.
            let tier=generated ? "Open" : kind=="Health" ? "Free" : premium ? "" : "Premium"
            let pill=generated ? VaultStyle.ink : kind=="Health" ? Color("vault_green900") : VaultStyle.purpleInk
            if !tier.isEmpty{Text(tier).font(.caption).foregroundStyle(kind=="Health" && !generated ? pill : Color.white).padding(.horizontal,10).padding(.vertical,4).background(kind=="Health" && !generated ? pill.opacity(0.12) : pill,in:Capsule())}
        }.padding().background(bg,in:RoundedRectangle(cornerRadius:24))}.foregroundStyle(VaultStyle.ink).buttonStyle(.plain).listRowBackground(Color.clear)
    }}
}

struct BrowseView:View{
    @EnvironmentObject var store:ExplorerStore
    @State private var query=""
    @State private var trait=""
    @State private var semantic=true
    @State private var offset=0
    @State private var showTrait=false
    var body:some View{VStack{
        if store.studies.isEmpty && query.isEmpty {
            SectionCover(label:"Research catalog",title:"Find a study",art:"browse",compact:true).padding(.horizontal)
        }
        Form{
            TextField("Trait, study, gene or SNP",text:$query).autocorrectionDisabled()
            if showTrait{TextField("Trait filter (optional)",text:$trait)}
            else{Button("Add a trait filter"){showTrait=true}}
            Toggle("Search by meaning, not just keywords",isOn:$semantic)
            Button("Search"){UIApplication.shared.sendAction(#selector(UIResponder.resignFirstResponder),to:nil,from:nil,for:nil);offset=0;store.browse(query,trait,semantic:semantic)}.disabled(store.busy)
        }.frame(height:showTrait ? 230 : 190)
        // Example searches make the empty state useful.
        if store.studies.isEmpty{HStack{Text("Try:").font(.footnote);ForEach(["Type 2 diabetes","APOE"],id:\.self){example in Button(example){query=example;offset=0;store.browse(example,trait,semantic:semantic)}.buttonStyle(.bordered).buttonBorderShape(.capsule)}}.padding(.horizontal)}
        // One card per study: UKB-style traits have many variant rows with the same title and abstract, which read as duplicates.
        List(Array(Dictionary(grouping:store.studies,by:{$0.text("study_accession")}).map{($0.value.first!,$0.value.count)}.sorted{$0.0.text("study_accession")<$1.0.text("study_accession")}),id:\.0.id){study,variants in Button{store.selectedStudy=study}label:{VStack(alignment:.leading,spacing:6){Text(study.text("disease_trait")).font(VaultStyle.cardTitle);Text(study.text("study")).font(.custom("SpaceGrotesk-Regular",size:15,relativeTo:.subheadline)).foregroundStyle(.secondary);Text([variants>1 ? "\(variants) variants analyzed" : study.text("strongest_snp_risk_allele"),study.text("study_accession"),study.text("confidenceBand","Research finding")].filter{!$0.isEmpty}.joined(separator:" • ")).font(.custom("SpaceGrotesk-Regular",size:12,relativeTo:.caption))}}.tint(.primary)}
        // Page 1 has no Previous; hiding it beats a faint disabled button.
        if !store.studies.isEmpty{HStack{if offset>0{Button("Previous"){offset=max(0,offset-50);store.browse(query,trait,semantic:semantic,offset:offset)}.disabled(store.busy)};Spacer();Button("Next"){offset+=50;store.browse(query,trait,semantic:semantic,offset:offset)}.disabled(store.busy)}.padding()}
    }.vaultScreen().navigationTitle("Browse research")}
}

private func uncertainEffectType(_ record:Record)->Bool{
    if record.text("effectType").lowercased()=="beta"{return false}
    let interval=record.text("confidenceInterval").isEmpty ? record.text("ci_text") : record.text("confidenceInterval")
    return ["","na","n/a","nr","null","none","not reported","not available","-"].contains(interval.trimmingCharacters(in:.whitespacesAndNewlines).lowercased())
}
private func reportedEffectLabel(_ record:Record)->String{
    let kind=record.text("effectType").lowercased()
    if kind=="beta" || (kind.isEmpty && ((try? Core.object("effect",["value":record.text("or_or_beta"),"ci":record.text("ci_text")]))?["effectType"] as? String)=="beta"){return "Reported Beta (per allele)"}
    if uncertainEffectType(record){return "Reported effect (type unknown)"}
    return "Reported OR (per allele)"
}

private struct ExplanationProgress: View {
    let status: String
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    var body: some View {
        HStack(spacing:16) {
            TimelineView(.animation(minimumInterval:1.0/30, paused:reduceMotion)) { timeline in
                Canvas { context, size in
                    let seconds = timeline.date.timeIntervalSinceReferenceDate.truncatingRemainder(dividingBy:2.2)
                    let phase = reduceMotion ? 0 : seconds * 2 * Double.pi / 2.2
                    for i in 0...12 {
                        let x = 2 + (size.width - 4) * CGFloat(i) / 12
                        let y = size.height * (0.5 + 0.38 * CGFloat(sin(phase + Double(i) * 0.52)))
                        let other = size.height - y
                        var line = Path()
                        line.move(to:CGPoint(x:x,y:y))
                        line.addLine(to:CGPoint(x:x,y:other))
                        context.stroke(line,with:.color(.white.opacity(0.32)),lineWidth:1)
                        context.fill(Path(ellipseIn:CGRect(x:x-2,y:y-2,width:4,height:4)),with:.color(Color(red:0.53,green:0.95,blue:0.93)))
                        context.fill(Path(ellipseIn:CGRect(x:x-2,y:other-2,width:4,height:4)),with:.color(Color(red:1,green:0.81,blue:0.90)))
                    }
                }
            }.frame(width:76,height:32).accessibilityHidden(true)
            Text(status).font(.subheadline.weight(.medium)).foregroundStyle(.white)
                .fixedSize(horizontal:false,vertical:true)
        }
        .padding(14).frame(maxWidth:.infinity,alignment:.leading)
        .background(LinearGradient(colors:[Color(red:0.22,green:0.03,blue:0.39),Color(red:0.39,green:0.21,blue:0.58)],startPoint:.leading,endPoint:.trailing),in:RoundedRectangle(cornerRadius:22))
    }
}

private struct StudyQuality: View {
    let rows: [[String:Any]]

    init(study:Record, result:Record?) {
        let year = Calendar(identifier:.gregorian).component(.year,from:Date())
        let input: [String:Any] = ["study":study.raw,"result":result?.raw ?? [:],"year":year]
        rows = (try? Core.array("study_quality",input)) ?? []
    }

    var body: some View {
        if !rows.isEmpty {
            Section("Study quality & context") {
                ForEach(rows.indices,id:\.self) { index in
                    let row = rows[index]
                    let tone = row["tone"] as? String
                    HStack(alignment:.top,spacing:10) {
                        Image(systemName:tone == "strong" ? "checkmark.circle.fill" : tone == "caution" ? "exclamationmark.triangle" : "info.circle.fill")
                            .foregroundStyle(tone == "strong" ? Color.teal : tone == "caution" ? Color.orange : VaultStyle.accent)
                            .accessibilityHidden(true)
                        VStack(alignment:.leading,spacing:4) {
                            Text(row["title"] as? String ?? "").font(.subheadline.weight(.semibold))
                            Text(row["value"] as? String ?? "").font(.subheadline)
                            if let note = row["note"] as? String, !note.isEmpty {
                                Text(note).font(.footnote).foregroundStyle(.secondary)
                            }
                        }
                    }.accessibilityElement(children:.combine)
                }
            }
        }
    }
}

struct StudyView:View{
    @EnvironmentObject var store:ExplorerStore
    let record:Record
    var go:(Int)->Void={_ in}
    @State private var researchOpen=false
    @State private var match:Record?
    @State private var saved=false
    private var hasDNA:Bool{store.dataUnlocked && store.variantCount>0}
    private var hasCommentary:Bool{store.commentaryStudyId==record.id && !store.commentary.isEmpty}
    private var effectLabel:String{reportedEffectLabel(record)}
    var body:some View{List{
        Section{IllustratedLabel(title:record.text("disease_trait"),art:"browse")}.listRowBackground(Color.clear)
        if let result=match{
            Section {
                ResultView(record:result,showTrait:false)
                TraitNote(id:record.id)
                DiscoveryShare(result:result,uncertain:uncertainEffectType(result))
                Button { store.setFavorite(record.id,save:!saved) } label: {
                    Label(saved ? "Remove from Favorites" : "Add to Favorites",systemImage:saved ? "heart.fill" : "heart")
                }.tint(Color(red:0.60,green:0.22,blue:0.33))
            }
            Section{
                if !store.shareResultsWithLLM{ProviderConsent()}
                if store.explainingStudyId == record.id {
                    ExplanationProgress(status:store.status)
                } else {
                    Button(hasCommentary ? "Refresh AI explanation" : "Explain with AI"){store.commentary(record)}.disabled(store.busy || !store.shareResultsWithLLM)
                    if store.busy{Text(store.status).font(.footnote).foregroundStyle(.secondary)}
                }
                if hasCommentary{
                    MarkdownText(store.commentary).textSelection(.enabled)
                    Button("Continue in chat"){store.continueInChat(record);store.selectedStudy=nil;go(1)}.disabled(store.busy).tint(VaultStyle.accent)
                }
            }
        }else{
            Section{
                Text("Compare this research finding with your DNA on this device.")
                Button("Match my DNA on device"){store.analyze(record)}.disabled(store.busy || !hasDNA)
                if !hasDNA{Text(store.dataUnlocked ? "Add your DNA file on Home to match this study." : "Unlock your saved data to match this study.").font(.footnote).foregroundStyle(.secondary)}
                Text("An association does not establish causation or predict an individual's health outcome.").font(.footnote).foregroundStyle(.secondary)
            }
        }
        StudyQuality(study:record,result:match)
        Section{DisclosureGroup(isExpanded:$researchOpen){
            Text("Published study").font(.caption).foregroundStyle(.secondary)
            Text(record.text("study"))
            Text("OR: odds per allele copy. Beta: trait units per allele. GWAS: genome-wide association study. Your match is genotype-adjusted; the published values below are per-allele estimates.").font(.footnote).foregroundStyle(.secondary)
            ForEach([("study_accession","Accession"),("mapped_gene","Genes"),("snps","Variants"),("strongest_snp_risk_allele","Reported risk allele"),("or_or_beta",effectLabel),("ci_text","Effect interval"),("p_value","P-value"),("initial_sample_size","Discovery sample"),("replication_sample_size","Replication sample"),("first_author","Author"),("journal","Journal"),("date","Publication date")],id:\.0){key,label in
                let value=record.text(key)
                if !value.isEmpty && value != "null"{VStack(alignment:.leading,spacing:4){Text(label).font(.caption).foregroundStyle(.secondary);Text(value)}}
            }
        }label:{
            VStack(alignment:.leading,spacing:4){Text("Research details");Text("Publication, variants, and study statistics").font(.caption).foregroundStyle(.secondary)}
        }}
        if let pmid=Int(record.text("pubmedid")),let url=URL(string:"https://pubmed.ncbi.nlm.nih.gov/\(pmid)/"){Section{Link("Read original publication",destination:url)}}
    }.vaultScreen().navigationTitle("Study")
        .task(id:[record.id,store.resultsVersion,store.favoritesVersion]) {
            let details=await store.studyDetails(record.id)
            guard !Task.isCancelled else {return}
            (match,saved)=details
        }
    }
}

struct ResultView:View {
    let record: Record
    var showTrait = true
    @State private var expanded = false

    private func theme(_ category: String) -> (symbol: String, tint: Color) {
        switch category {
        case "cardiometabolic": return ("heart", Color(red:0.67,green:0.20,blue:0.34))
        case "sleep_energy": return ("moon.stars", Color(red:0.22,green:0.31,blue:0.60))
        case "appearance": return ("eye", Color(red:0.60,green:0.27,blue:0.11))
        case "immune": return ("shield", Color(red:0,green:0.42,blue:0.40))
        case "brain_behavior": return ("brain.head.profile", Color(red:0.40,green:0.26,blue:0.61))
        case "body_composition": return ("figure.arms.open", Color(red:0.13,green:0.38,blue:0.56))
        case "nutrition": return ("leaf", Color(red:0.22,green:0.40,blue:0.22))
        case "medication": return ("pills", Color(red:0.09,green:0.41,blue:0.47))
        case "reproductive": return ("figure.2", Color(red:0.58,green:0.23,blue:0.47))
        default: return ("sparkles", Color(red:0.36,green:0.20,blue:0.54))
        }
    }

    @State private var info:[String:Any]=[:]
    var body: some View {
        let uncertain = uncertainEffectType(record)
        let style = theme(info["category"] as? String ?? "other")
        let score = record.number("riskScore")
        let beta = record.text("effectType").lowercased() == "beta"
        let prefix = uncertain ? "Association score " : (beta ? (score > 0 ? "β +" : "β ") : "OR ")
        VStack(alignment:.leading, spacing:12) {
            Label(info["label"] as? String ?? "Genetic trait", systemImage:style.symbol)
                .font(.subheadline.weight(.semibold)).foregroundStyle(style.tint)
            if showTrait { Text(record.text("traitName")).font(VaultStyle.cardTitle) }
            Text(info["headline"] as? String ?? "Genetic association").font(.title3.weight(.semibold))
            Divider().overlay(style.tint.opacity(0.18))
            ViewThatFits(in:.horizontal) {
                HStack(spacing:24) { metrics(prefix, score) }.fixedSize(horizontal:true, vertical:false)
                VStack(alignment:.leading,spacing:10) { metrics(prefix, score) }
            }
            Text("Variant  " + record.text("matchedSnp")).font(.subheadline)
            if uncertain { Text("Effect type unavailable in the catalog metadata.").font(.caption) }
            Label(info["evidence"] as? String ?? "Research finding", systemImage:"checklist")
                .font(.subheadline.weight(.medium))
            if !showTrait {
                Divider()
                DisclosureGroup("What do these numbers mean?", isExpanded:$expanded) {
                    VStack(alignment:.leading, spacing:12) {
                        let allele = record.text("riskAllele")
                        if !allele.isEmpty && allele != "null" { Text("Reported effect allele  " + allele).bold() }
                        Text(info["explanation"] as? String ?? "")
                        Text(info["guide"] as? String ?? "")
                    }.font(.subheadline).padding(.top,8)
                }.font(.subheadline.weight(.semibold)).tint(style.tint)
            }
        }
        .task(id:record.id) {
            let input:[String:Any]=["result":record.raw,"uncertain":uncertain]
            let card=await Task.detached { try? Core.object("trait_card",input) }.value
            if !Task.isCancelled { info=card ?? [:] }
        }
        .padding(20).frame(maxWidth:.infinity,alignment:.leading)
        .foregroundStyle(Color(red:0.16,green:0.14,blue:0.20))
        .background(style.tint.opacity(0.10),in:RoundedRectangle(cornerRadius:24))
        .background(Color.white,in:RoundedRectangle(cornerRadius:24))
        .listRowBackground(Color.clear).listRowSeparator(.hidden)
    }

    @ViewBuilder private func metrics(_ prefix:String, _ score:Double) -> some View {
        VStack(alignment:.leading,spacing:4) {
            Text("Genotype").font(.caption)
            Text(record.text("userGenotype")).font(.system(.title3,design:.monospaced))
        }
        VStack(alignment:.leading,spacing:4) {
            Text("Estimated effect").font(.caption)
            Text(prefix + effectNumber(score)).font(.title3).monospacedDigit()
        }
    }
}

private extension Record {
    var journalDay:Int { raw["journalDay"] as? Int ?? 0 }
}

struct ResultsView:View{
    @EnvironmentObject var store:ExplorerStore
    var export:(String,String)->Void
    var importResults:()->Void
    var initialTopic = ""
    @State private var topicCleared = false
    private var topic:String { topicCleared ? "" : initialTopic }
    @State private var filter=""
    @State private var direction="All"
    @State private var sort="Catalog order"
    // Pages come from the Rust session, which filters and sorts; only loaded pages are held here.
    @State private var rows:[Record]=[]
    @State private var previews:[String:String]=[:]
    @State private var total = -1
    private var sortKey:String{["Catalog order":"catalog","Effect size":"effect","P-value":"pvalue"][sort] ?? "catalog"}
    private var weekly:Bool { topic == "Weekly digest" }
    private var journal:Bool { topic == "Journal" }
    private var notes:Bool { topic=="Notes" }
    private var favorites:Bool { topic == "Favorites" }
    private var query:String { "\(topic)|\(filter)|\(direction)|\(sort)|\(store.resultsVersion)|\(favorites ? store.favoritesVersion : notes ? store.notesVersion : 0)" }
    private var groupedRows:[(Record,Int)] {
        if favorites || notes { return rows.map { ($0,1) } }
        var counts = Dictionary(grouping:rows,by:{$0.text("traitName")}).mapValues { $0.count }
        return rows.compactMap { record in
            counts.removeValue(forKey:record.text("traitName")).map { (record,$0) }
        }
    }
    private func load(reset:Bool) async {
        if reset { rows=[];previews=[:];total = -1 }
        guard let page=try? await store.resultsPage(filter:filter,direction:direction.lowercased(),sort:sortKey,offset:rows.count,topic:topic),
              !Task.isCancelled else{return}
        previews.merge(page.notes){_,new in new}
        rows.append(contentsOf:page.rows)
        total=page.total
    }
    private func matchButton(_ record:Record) -> some View {
        Button {
            if topic.isEmpty { store.loadStudy(record.id) }
            else { store.openTraitNotification(record.id) }
        } label: { ResultView(record:record) }
        .buttonStyle(.plain).listRowBackground(Color.clear).listRowSeparator(.hidden)
    }

    @ViewBuilder private var entries:some View {
        if journal {
            ForEach(rows,id:\.journalDay) { record in
                let today = Date()
                // Older versions stored Gregorian ordinals instead of epoch days.
                let day = record.journalDay > 700000 ? record.journalDay - 719163 : record.journalDay
                let offset = day - store.traitNotifications.epochDay(today)
                if let date = Calendar.current.date(byAdding:.day,value:offset,to:today) {
                    Text(date,format:.dateTime.year().month(.wide).day()).font(.headline)
                }
                matchButton(record)
            }
        } else {
            ForEach(groupedRows,id:\.0.id) { record,variants in
                if weekly { StoryScene(name:storySceneName(record.text("traitName"))).frame(height:145) }
                if notes { Text(verbatim:previews[String(record.id)] ?? "").lineLimit(3) }
                matchButton(record)
                if variants>1{Text("+ \(variants-1) more \(variants==2 ? "variant" : "variants") for this trait").font(.footnote).foregroundStyle(.secondary)}
            }
        }
    }

    var body:some View{List{
        Section{
            if !topic.isEmpty && store.dataUnlocked {
                SectionCover(label:weekly ? "Sunday delivery" : journal || favorites || notes ? "My discoveries" : "Explore your traits",
                             title:journal ? "Discovery Journal" : topic,art:weekly ? "vault_home_nucleotide_letter" : collectionImage(topic),compact:true)
            } else {
                if store.vaultExists && !store.dataUnlocked {
                    SectionCover(label:"Vault locked",title:"Your matches",art:"matches",compact:true)
                    Button("Unlock saved data",action:store.unlockSavedData).disabled(store.busy)
                } else {
                    IllustratedLabel(title:"\(store.resultCount.formatted()) saved study matches",art:"matches")
                }
                Button("Run all studies",action:store.runAll).buttonStyle(.borderedProminent).buttonBorderShape(.capsule).disabled(store.busy||store.variantCount==0)
                Button("Export results as TSV"){do{export("monadic-results.tsv",try store.exportResults())}catch{store.error=error.localizedDescription}}.disabled(store.resultCount==0)
                Button("Import saved results",action:importResults)
                // The version carries a build hash after the date; users need the date only.
                if let info=store.catalogInfo{Text("Research catalog \(String((info["version"] as? String ?? "").prefix(10))) • \((info["rows"] as? Int ?? 0).formatted()) studies • bundled with this app").font(.footnote)}
            }
            if store.resultCount==0 {
                Text(!store.dataUnlocked ? "Unlock your saved data to see saved matches." : store.variantCount==0 ? "Add your DNA file on Home first. Then Run all studies compares it with the research catalog on this device." : "Choose Run all studies to compare your DNA with the research catalog bundled with this app. Matching runs on this device and takes under a minute.").foregroundStyle(.secondary)
            } else {
                if !topic.isEmpty {
                    Button { topicCleared=true } label: { Label("\(topic)  ·  Show all topics",systemImage:"xmark.circle") }
                }
                if weekly && total<0 { ProgressView() }
                if !journal && !weekly {
                    TextField("Filter saved traits",text:$filter)
                    Picker("Direction",selection:$direction){ForEach(["All","Increased","Decreased"],id:\.self){Text($0)}}.pickerStyle(.segmented)
                    Picker("Sort by",selection:$sort){ForEach(["Catalog order","Effect size","P-value"],id:\.self){Text($0)}}
                }
                if total == 0 && filter.isEmpty && direction=="All" && !topic.isEmpty {
                    if !notes && !weekly && !favorites && !journal { NucleotideCompanion().frame(height:92).frame(maxWidth:.infinity) }
                    Text(notes ? "Open a matched trait and tap Add a note to keep your thoughts here." :
                         weekly ? "No eligible discoveries this week. You can still explore all your saved matches." :
                         journal ? "Visit Home to add your daily discovery to this journal." :
                         favorites ? "Open a matched trait and tap Add to Favorites to save it here." :
                         "No matches in this collection yet. Try another topic.")
                } else if total == 0 {Text("No saved matches fit these filters.").font(.footnote)}
                else if !weekly && !journal && total > 0 && total != store.resultCount{Text("Showing \(total.formatted()) of \(store.resultCount.formatted())").font(.footnote)}
            }
        }
        if store.dataUnlocked { entries }
        if rows.count < total {
            ProgressView().task(id:rows.count){await load(reset:false)}
        }
    }.vaultScreen().navigationTitle("Your results")
    .task(id:query){await load(reset:true)}}
}

struct ProviderConsent:View{
    @EnvironmentObject var store:ExplorerStore
    @State private var reviewing=false
    private var providerName:String{["nilai":"nilAI","huggingface":"HuggingFace","ollama":"Ollama"][store.provider] ?? store.provider}
    var body:some View{
        if !store.shareResultsWithLLM{
            // Consent is the gate to the feature, so it is a real button, not a checkbox under legal copy.
            VStack(alignment:.leading,spacing:6){
                Button("Review AI sharing"){reviewing=true}.buttonStyle(.borderedProminent).buttonBorderShape(.capsule)
                Text("Review what is shared with \(providerName) and the Explorer backend before continuing. Approval applies across Explorer until you withdraw it in AI settings.").font(.footnote).foregroundStyle(.secondary)
            }
            .sheet(isPresented:$reviewing){NavigationStack{ScrollView{VStack(alignment:.leading,spacing:12){
                Text("AI destination: \(store.aiDestination)\nStudy-search backend: \(store.backendDestination)")
                Text("To \(providerName), AI requests may include matched SNPs and results, questions and chat history, profile details, and attached text or images. Study retrieval also sends your question, text attachments, or generated terms to the configured Explorer backend. Health summaries are included only when enabled. Raw DNA imports are processed on-device; optional sync separately uploads encrypted vault records. This approval applies across Explorer, including after AI settings change, until you withdraw it in AI settings. Revoking stops further work where possible but cannot recall data already sent.")
                if store.provider=="huggingface"{Text("Hugging Face may route requests to a third-party inference provider; check its current privacy terms.")}
                if store.provider=="ollama"{Text("The configured Ollama server operator may access requests; its connection may not be encrypted.")}
                Button("Share with \(providerName)"){store.grantAISharing();reviewing=false}.buttonStyle(.borderedProminent).buttonBorderShape(.capsule)
            }.padding()}.navigationTitle("Review AI sharing").toolbar{ToolbarItem(placement:.cancellationAction){Button("Cancel"){reviewing=false}}}}}
        } else {
            HStack{Text("AI sharing allowed with \(providerName)").font(.footnote);Spacer();Button("Withdraw consent"){store.revokeAISharing()}.font(.footnote)}
                .padding(.horizontal,12).padding(.vertical,8)
                .overlay(RoundedRectangle(cornerRadius:16).stroke(Color.secondary.opacity(0.4),lineWidth:1))
        }
    }
}
struct ChatView:View{
    @EnvironmentObject var store:ExplorerStore
    var personalize:()->Void
    @State private var message=""
    @State private var chatExportURL:URL?=nil
    @State private var pickedPhotos:[PhotosPickerItem]=[]
    @State private var showDocPicker=false
    @State private var confirmNewChat=false
    @State private var moreQuestions=false
    private var providerName:String{["nilai":"nilAI","huggingface":"HuggingFace","ollama":"Ollama"][store.provider] ?? store.provider}
    var body:some View{VStack(alignment:.leading){
        let ongoing = !store.messages.isEmpty && store.shareResultsWithLLM
        Group{
        if ongoing{
            // Once a conversation exists, a single actions row owns the header; provider and sharing controls move into the menu.
            HStack{
                Button("New chat"){confirmNewChat=true}.font(.footnote).disabled(store.busy)
                Button("Share"){sharePdf("Chat with Monadic DNA Explorer",reportHtml("Chat with Monadic DNA Explorer",chatTranscript(store),logo:pdfLogo()))}.font(.footnote)
                Button("Save"){chatExportURL=writePdf("Chat with Monadic DNA Explorer",reportHtml("Chat with Monadic DNA Explorer",chatTranscript(store),logo:pdfLogo()))}.font(.footnote)
                Spacer()
                Menu{
                    Button(store.premiumActive ? "Research this in depth" : "Research this in depth • Premium"){store.research(message){message=""}}.disabled(store.busy||store.resultCount==0||message.trimmingCharacters(in:.whitespacesAndNewlines).isEmpty)
                    NavigationLink("Provider: \(providerName)"){SettingsView()}
                    Button("Revoke sharing"){store.revokeAISharing()}
                }label:{Image(systemName:"ellipsis.circle")}
            }.padding(.horizontal)
        } else {
            HStack{
                Text("Provider: \(providerName)").font(.footnote)
                NavigationLink("Change"){SettingsView()}.font(.footnote)
                Spacer()
            }.padding(.horizontal)
            if store.shareResultsWithLLM{HStack{Text("AI sharing allowed with \(providerName)").font(.footnote);Spacer();Button("Withdraw consent"){store.revokeAISharing()}.font(.footnote)}.padding(.horizontal)}
            else{ProviderConsent().padding(.horizontal)}
        }
        }
        .confirmationDialog("Start a new chat? The current conversation is cleared. Save it as a PDF first if you want to keep it.",isPresented:$confirmNewChat,titleVisibility:.visible){
            Button("Clear and start new",role:.destructive){store.newChat()}
            Button("Cancel",role:.cancel){}
        }
        .sheet(isPresented:Binding(get:{chatExportURL != nil},set:{if !$0{chatExportURL=nil}})){if let url=chatExportURL{DocumentExporter(url:url)}}
        // The intro and suggestions live inside the list so everything scrolls on small screens and the composer plus Send stay pinned below.
        ScrollViewReader{proxy in List{
            if let action=store.chatRetryAction,let error=store.error,store.accessNeeded==nil{
                VStack(alignment:.leading,spacing:8){
                    Text(error).foregroundStyle(.red)
                    Text("Your message is still in the composer. Check your connection or provider settings, then retry.").font(.footnote).foregroundStyle(.secondary)
                    Button("Retry"){
                        if action=="research"{store.research(message){message=""}}
                        else{store.sendChat(message){message=""}}
                    }.disabled(store.busy || !store.shareResultsWithLLM||(action=="research" && store.resultCount==0)||(action=="research" ? message.trimmingCharacters(in:.whitespacesAndNewlines).isEmpty : message.trimmingCharacters(in:.whitespacesAndNewlines).isEmpty && store.chatAttachments.isEmpty))
                }.padding().background(VaultStyle.canvas,in:RoundedRectangle(cornerRadius:12)).listRowSeparator(.hidden)
            }
            if store.messages.isEmpty{
                SectionCover(label:"DNA chat",title:"Ask about your results",art:"chat",compact:true)
                if store.vaultExists && !store.dataUnlocked {
                    Button("Unlock your matches",action:store.unlockSavedData).disabled(store.busy)
                } else {
                Text(store.resultCount==0 ? "Chat answers questions about your research matches. Add your DNA file on Home first." : !store.shareResultsWithLLM ? "Tap Share my matches above to begin. Your matches go only to the provider shown." : "Ask anything about your results, or start with a suggestion. Research looks at a question from 10 angles for a detailed answer.").foregroundStyle(.secondary)
                }
                if store.resultCount>0{
                    // Two short suggestions plus an expander, instead of a wall of chips.
                    ForEach(chatSuggestions.prefix(moreQuestions ? chatSuggestions.count : 2),id:\.self){suggestion in Button(suggestion){message=suggestion}.buttonStyle(.bordered).buttonBorderShape(.capsule).tint(VaultStyle.purpleInk).overlay(Capsule().stroke(VaultStyle.purpleInk.opacity(0.5),lineWidth:1))}
                    Button(moreQuestions ? "Fewer questions" : "More questions"){moreQuestions.toggle()}.font(.footnote)
                }
                if store.resultCount>0 && !store.personalized{Button("Personalize answers",action:personalize)}
            }
            // Flat conversation: user questions are compact right-aligned bubbles, answers are full-width text with no card or speaker label.
            ForEach(Array(store.messages.enumerated()),id:\.offset){item in
                if item.element.0=="user"{
                    HStack{Spacer(minLength:40)
                        Text(item.element.1).font(.body).padding(.horizontal,14).padding(.vertical,10)
                            .background(VaultStyle.lavender,in:RoundedRectangle(cornerRadius:18))
                    }.listRowSeparator(.hidden).foregroundStyle(VaultStyle.purpleInk)
                } else {
                    VStack(alignment:.leading,spacing:8){
                        MarkdownText(item.element.1).font(.body).textSelection(.enabled)
                        if let angles=store.researchAngles[item.offset]{DisclosureGroup("Researched \(angles.count) angles"){ForEach(angles,id:\.0){Text("• \($0.0) (\($0.1.formatted()) \($0.1==1 ? "study" : "studies"))").font(.footnote)}}.font(.footnote)}
                        if let sources=store.chatSources[item.offset],!sources.isEmpty{
                            DisclosureGroup("\(sources.count) studies used"){
                                ForEach(Array(sources.enumerated()),id:\.offset){_,source in VStack(alignment:.leading,spacing:2){
                                    Text("• \(source["traitName"] as? String ?? "") (\(source["gwasId"] as? String ?? ""))").font(.footnote)
                                    Text("\(source["matchedSnp"] as? String ?? ""): \(source["userGenotype"] as? String ?? "") • \((source["riskLevel"] as? String ?? "").capitalized) risk • \((source["effectType"] as? String)=="beta" ? "Beta" : "OR") \(String(format:"%.2f",source["riskScore"] as? Double ?? 0))").font(.system(.footnote,design:.monospaced)).monospacedDigit().foregroundStyle(.secondary)
                                }}
                            }.font(.footnote)
                            DisclosureGroup("Personalization and health data used"){
                                Text(store.chatContextUsed.isEmpty ? "None. You have not filled in About you and health data sharing is off, so this answer used only your research matches." : store.chatContextUsed).font(.footnote)
                            }.font(.footnote)
                        }
                    }
                }
            }
            if !store.busy{ForEach(store.chatFollowups,id:\.self){question in Button(question){message=question}.buttonStyle(.bordered).buttonBorderShape(.capsule).tint(VaultStyle.purpleInk).overlay(Capsule().stroke(VaultStyle.purpleInk.opacity(0.5),lineWidth:1))}}
            // Keep the animated status visible while Chat is generating or streaming, including after a prior answer.
            if store.busy{HStack(spacing:8){
                VaultStarLoader(size:36)
                VStack(alignment:.leading,spacing:4){
                    Text(store.status).font(.caption).foregroundStyle(.secondary)
                    if let progress=store.progress{ProgressView(value:progress).frame(maxWidth:160)}
                }
                Spacer(minLength:8)
                Button("Stop"){store.cancel()}.font(.caption)
            }.padding(.vertical,4)}
            Color.clear.frame(height:1).id("chat-bottom").listRowSeparator(.hidden)
        }.scrollDismissesKeyboard(.interactively)
        .onChange(of:store.busy){_,busy in if busy{withAnimation{proxy.scrollTo("chat-bottom",anchor:.bottom)}}}
        .onChange(of:store.messages.count){_,_ in withAnimation{proxy.scrollTo("chat-bottom",anchor:.bottom)}}
        .onChange(of:store.messages.last?.1.count){_,_ in withAnimation{proxy.scrollTo("chat-bottom",anchor:.bottom)}}
        }
        // Attachments: images go to the provider as vision content; text documents are inlined into the question.
        if !store.chatAttachments.isEmpty{ScrollView(.horizontal){HStack(spacing:8){ForEach(store.chatAttachments){attachment in Button{store.chatAttachments.removeAll{$0.id==attachment.id}}label:{Label(attachment.name,systemImage:attachment.isImage ? "photo" : "doc.text").font(.footnote)}.buttonStyle(.bordered).buttonBorderShape(.capsule)}}}.padding(.horizontal)}
        HStack(spacing:4){
            PhotosPicker(selection:$pickedPhotos,maxSelectionCount:6,matching:.images){Image(systemName:"photo")}.disabled(!store.shareResultsWithLLM || store.busy)
            Button{showDocPicker=true}label:{Image(systemName:"paperclip")}.disabled(!store.shareResultsWithLLM || store.busy)
            TextField("Ask about your findings",text:$message,axis:.vertical).lineLimit(1...5).padding(12).background(Color.white,in:RoundedRectangle(cornerRadius:18)).overlay(RoundedRectangle(cornerRadius:18).stroke(VaultStyle.purpleInk.opacity(0.35))).layoutPriority(1).disabled(!store.shareResultsWithLLM || store.busy)
            Button{store.sendChat(message){message=""}}label:{Image(systemName:"paperplane.fill")}.disabled(store.busy || !store.shareResultsWithLLM||(message.trimmingCharacters(in:.whitespacesAndNewlines).isEmpty && store.chatAttachments.isEmpty))
        }.padding(.horizontal)
        .onChange(of:pickedPhotos){_,items in for item in items{Task{if let data=try? await item.loadTransferable(type:Data.self){
            // Downscale for vision upload: 1024px on the long edge, JPEG 0.85.
            if let image=UIImage(data:data),let scaled=scaledImageData(image){try? store.attachChat(item.itemIdentifier ?? "image","image/jpeg",scaled)}
        }}};pickedPhotos=[]}
        .fileImporter(isPresented:$showDocPicker,allowedContentTypes:[.plainText,.json,.commaSeparatedText,.text],allowsMultipleSelection:true){result in if case .success(let urls)=result{for url in urls{
            let accessing=url.startAccessingSecurityScopedResource();defer{if accessing{url.stopAccessingSecurityScopedResource()}}
            let mime=UTType(filenameExtension:url.pathExtension)?.preferredMIMEType ?? "text/plain"
            if let data=try? Data(contentsOf:url){try? store.attachChat(url.lastPathComponent,mime,data)}
        }}}
        // The one persistent disclaimer, so answers themselves do not repeat boilerplate.
        Text("Educational research, not medical advice.").font(.footnote).foregroundStyle(.secondary).frame(maxWidth:.infinity)
        // Before a conversation starts, Research keeps its quiet link; during one, it lives in the menu so the answer area keeps the space.
        if store.messages.isEmpty{HStack{Spacer();Button(store.premiumActive ? "Research this in depth" : "Research this in depth • Premium"){store.research(message){message=""}}.font(.footnote).disabled(store.busy || !store.shareResultsWithLLM||store.resultCount==0||message.trimmingCharacters(in:.whitespacesAndNewlines).isEmpty)}.padding(.horizontal).padding(.bottom,4)}
    }.vaultScreen().toolbar(.hidden,for:.navigationBar)
    // A question started on Home arrives as a draft.
    .onAppear{if !store.chatDraft.isEmpty{message=store.chatDraft;store.chatDraft=""}}
    .onChange(of:store.chatDraft){_,draft in if !draft.isEmpty{message=draft;store.chatDraft=""}}}
}
struct ReportsView:View{
    @EnvironmentObject var store:ExplorerStore
    var export:(String,String)->Void
    var body: some View {
        List {
            SectionCover(label:"Monadic DNA",title:"Your reports",art:"reports")
            if store.vaultExists && !store.dataUnlocked {
                Button("Unlock your matches",action:store.unlockSavedData).disabled(store.busy)
            } else {
            Text(store.resultCount==0 ? "Reports summarize your research matches. Add your DNA file on Home first." : "Each report reads your \(store.resultCount.formatted()) research matches (studies that match your DNA)\(store.personalized ? " and what you told us about yourself" : "").")
            }
            ProviderConsent()
            Text("Reports summarize your matches and may suggest follow-up questions.")
            // Timing, passes and provider details live behind one help row, not three paragraphs.
            DisclosureGroup("Timing, passes and providers"){
                Text("Health is free. Premium unlocks Healthspan, Top traits, and Overview; one report pass generates one report.").font(.footnote)
                Text("Generation can take a few minutes, depending on your provider and the report. Educational research, not medical advice.").font(.footnote)
            }.font(.footnote)
            if store.resultCount>0 || store.vaultExists { StoryLinks() }
            ReportCards{kind in if !store.busy && store.resultCount>0{store.generateReport(kind)}}.listRowSeparator(.hidden)
            if !store.report.isEmpty {
                Button("Export Markdown report") { export("monadic-report.md", store.report) }
                if let kind=reportKinds.first(where:{store.reportTitle=="\($0.0) report"})?.0 {
                    Button("Regenerate \(kind) report"){store.generateReport(kind)}
                        .disabled(store.busy || store.resultCount==0)
                }
            }
        }.vaultScreen().vaultTitle("Reports")
    }
}

struct YouView<Vault:View>:View{
    @EnvironmentObject var store:ExplorerStore
    var done:()->Void
    @ViewBuilder var vault:()->Vault
    // Personalization is collapsed by default, so Health and Your data are visible without scrolling.
    @State private var aboutOpen=false
    var body:some View{Form{
        SectionCover(label:"Personalization",title:"About you",art:"you")
        Section{Text("Optional details make Chat and Reports specific to you. They are encrypted on this device, included in optional iCloud sync, and shared with your selected AI provider only when you allow it.")}
        if !store.dataUnlocked{Button("Unlock to edit",action:store.unlockSavedData).disabled(store.busy)}
        else {
            NavigationLink { DiscoveryInterests() } label: {
                IllustratedLabel(title:"Discovery interests",art:"traits")
            }.listRowBackground(VaultStyle.peach)
            DisclosureGroup(isExpanded:$aboutOpen,content:{
                ForEach(store.profileSchema){field in
                    let value=Binding<String>(get:{store.profileFields[field.key] ?? ""},set:{store.profileFields[field.key]=$0})
                    // Schema labels carry the input hint; the section footer says it once instead.
                    let short=field.label.replacingOccurrences(of:" (comma separated)",with:"")
                    if let options=field.options{Picker(short,selection:value){ForEach(options){Text($0.label).tag($0.value)}}.disabled(store.syncing || store.locking)}
                    else{TextField(short,text:value,axis:.vertical).disabled(store.syncing || store.locking)}
                }
                TextField("Anything else for your reports (optional)",text:$store.profile,axis:.vertical).disabled(store.syncing || store.locking)
                Text("Saved automatically.").font(.footnote)
            },label:{VStack(alignment:.leading,spacing:2){
                Text("Personalization").font(.title3.bold()).foregroundStyle(VaultStyle.purpleInk)
                Text(store.personalized ? "Saved. Tap to review your details." : "Age, ancestry, health history and more, all optional").font(.footnote).foregroundStyle(.secondary)
            }})
            if aboutOpen{Text("Separate multiple entries with commas.").font(.footnote).foregroundStyle(.secondary)}
        }
        if store.health.available{
            Section(content:{
                Toggle("Include Apple Health data",isOn:Binding(get:{store.healthEnabled},set:{on in
                    if on{Task{if await store.health.authorize(){store.setHealthEnabled(true)}}}
                    else{store.setHealthEnabled(false)}
                }))
            },footer:{Text("Optional. When enabled with AI sharing, prompt summaries may include 30-day averages and latest blood pressure or weight. Raw Health records stay on this device.")})
        }
        Section("Your data"){
            NavigationLink { vault() } label: { IllustratedLabel(title:"Vault and backups",art:"vault") }.listRowBackground(VaultStyle.sage)
            if store.dataUnlocked{Button("Lock data",action:store.lockData).disabled(store.busy)}
        }
        if store.dataUnlocked{Text("Changes save automatically.").font(.footnote).foregroundStyle(.secondary)}
    }.vaultScreen().vaultTitle("You")}
}

struct VaultView:View{
    @EnvironmentObject var store:ExplorerStore
    var importDNA:()->Void
    @State private var confirmDelete=false
    private var syncBinding:Binding<Bool>{Binding(get:{store.syncEnabled},set:{store.setSync($0)})}
    var body:some View{Form{
        SectionCover(label:"Vault",title:"Private on-device data",art:"vault")
        Section("On-device genetic data"){
            Text("Your DNA, results and personalization are kept in an encrypted database on this device. Unlocking needs your device authentication, and locking closes it.")
            Text(store.dataUnlocked ? "Key protection: \(store.protection)" : "Locked. Your data stays encrypted until you unlock it.").font(.footnote)
            if !store.acceptedDisclaimer{TermsAgreement(onAgree:store.acceptTerms)}
            else{Button("Import DNA (.txt, .tsv, .csv, .gz)",action:importDNA).disabled(store.busy)}
            Text("23andMe, AncestryDNA, MyHeritage, FTDNA, LivingDNA, Mapmygenome and Monadic DNA exports. Raw data is processed on this device.").font(.footnote).foregroundStyle(.secondary)
            Button(store.dataUnlocked ? "Lock data" : "Unlock saved data"){if store.dataUnlocked{store.lockData()}else{store.unlockSavedData()}}.disabled(store.busy)
        }
        Section("Sync across your devices"){
            Text("Encrypted sync records are stored in your iCloud account and the sync key is shared through iCloud Keychain; Apple handles cloud storage and account access. Monadic DNA does not operate this sync storage. Other app features can separately send prompts or search text to configured services.")
            Toggle("Sync",isOn:syncBinding).disabled(!store.dataUnlocked||store.busy)
            Text(!store.dataUnlocked ? "Unlock to change sync." : store.syncing ? "Syncing…" : !store.syncMessage.isEmpty ? store.syncMessage : store.syncEnabled ? "Up to date." : "Off. Previous cloud backups or copies on other devices may remain.").font(.footnote)
        }
        Section("Daily trait insights"){
            Text("A daily notification highlights one matched trait around 9 AM and opens its full result. Trait names can appear on your lock screen.")
            Toggle("Notifications",isOn:Binding(get:{store.notificationsEnabled},set:{store.setNotificationsEnabled($0)})).disabled(store.busy)
            Toggle("Sunday digest",isOn:Binding(get:{store.weeklyEnabled},set:{store.setWeeklyDigest($0)}))
                .disabled(store.busy || !store.notificationsEnabled)
            Text("On Sundays, replace the daily alert with an invitation to explore up to three traits. The digest notification hides trait names.").font(.footnote)
            Button("Send test notification in 15 seconds",action:store.testTraitNotification).disabled(store.busy || !store.notificationsEnabled)
        }
        Button("Delete data from this device",role:.destructive){confirmDelete=true}.disabled(store.busy||(!store.dataUnlocked && !store.vaultExists))
    }.vaultScreen().navigationTitle("Private vault")
    .confirmationDialog(store.syncEnabled ? "Delete your data from this device? The encrypted cloud copy stays, so you can restore it later." : "Delete your data from this device? It does not remove previously synced copies from iCloud, other devices, or exported files. Turn sync on, then off to request cloud-record deletion.",isPresented:$confirmDelete,titleVisibility:.visible){Button("Delete",role:.destructive,action:store.deleteVault)}
    }
}

struct SettingsView:View{
    @EnvironmentObject var store:ExplorerStore
    var body:some View{Form{
        SectionCover(label:"AI settings",title:"Your AI provider",art:"settings")
        Section("Research and account backend"){
            TextField("HTTPS origin",text:$store.backend).keyboardType(.URL).autocorrectionDisabled().textInputAutocapitalization(.never)
            Text("DNA imports are processed on this device. Chat study retrieval also sends your question and text attachments, or generated research terms, to this backend. AI prompts go to the provider below; optional sync uploads encrypted vault records to iCloud.").font(.custom("SpaceGrotesk-Regular",size:13,relativeTo:.footnote))
        }
        Section("LLM provider"){
            Picker("Provider",selection:Binding(get:{store.provider},set:{store.selectProvider($0)})){Text("HuggingFace").tag("huggingface");Text("Ollama").tag("ollama");Text("nilAI").tag("nilai")}
            TextField("Model",text:$store.model).autocorrectionDisabled().textInputAutocapitalization(.never)
            SecureField("Your provider API key",text:$store.apiKey)
            if store.provider=="ollama"{TextField("Ollama hostname",text:$store.ollamaAddress).autocorrectionDisabled().textInputAutocapitalization(.never);TextField("Ollama port",text:$store.ollamaPort).keyboardType(.numberPad)}
            if store.provider=="nilai"{Text("Leave the key blank for one-use backend delegation. Prompts go directly to nilAI; only your public key visits the backend for delegation. Study retrieval separately sends question text or generated terms to the configured backend.").font(.custom("SpaceGrotesk-Regular",size:13,relativeTo:.footnote))}
            if store.provider=="ollama"{Text("Requests use the configured Ollama endpoint; remote server operators may access their contents, and the connection may not be encrypted.").font(.custom("SpaceGrotesk-Regular",size:13,relativeTo:.footnote))}
        }
        Section("AI sharing"){
            Text("Approval covers all AI features and provider changes until you withdraw it here. It does not authorize sending raw DNA files.").font(.footnote)
            ProviderConsent()
        }
        Button("Save securely in Keychain"){do{try store.saveSettings()}catch{store.error=error.localizedDescription}}
        #if DEBUG
        // Debug builds only: lets developers test premium features without an App Store purchase.
        Section("Developer"){
            Toggle("Treat this device as Premium",isOn:Binding(get:{store.debugPremium},set:{store.setDebugPremium($0)}))
            Text("Debug builds only. Unlocks Research and premium reports without a purchase.").font(.footnote)
        }
        #endif
    }.vaultScreen().navigationTitle("Settings")}
}

struct AccountView: View {
    @EnvironmentObject var store: ExplorerStore
    @ObservedObject var billing: StoreBilling
    private let names=["overview":"Overview","healthspan":"Healthspan","top_traits":"Top traits"]
    var body: some View {
        Form {
            SectionCover(label:"Your account",title:"Premium",art:"premium")
            Section {
                Text(store.premiumActive ? "Premium is active." : "Research in Chat and the Healthspan, Top traits and Overview reports are part of Premium. Chat and the Health report are free.")
                if !billing.passes.isEmpty{Text("Unused report passes: "+billing.passes.map{"\(names[$0.key] ?? $0.key) (\($0.value))"}.sorted().joined(separator:", "))}
                Text("Purchases are handled by the App Store and tied to your Apple ID. Monadic DNA does not keep customer or purchase records, and no sign-in is needed.").font(.footnote)
            }
            Section("App Store purchases") {
                ForEach(billing.products) { product in
                    VStack(alignment:.leading, spacing:8) {
                        Text(product.displayName).font(.headline)
                        Text(product.description).font(.subheadline)
                        let subscription=product.type == .autoRenewable
                        Button(subscription ? (billing.premium ? "Subscribed" : "Subscribe for \(product.displayPrice) / month") : "Buy for \(product.displayPrice)") {
                            Task { await billing.purchase(product) }
                        }.disabled(billing.loading || (subscription && billing.premium))
                    }
                }
                if !billing.loading && billing.products.isEmpty{Text("Purchases need the App Store on this device. You can still chat and read the free Health report.").font(.footnote).foregroundStyle(.secondary)}
                if !billing.loading && billing.products.isEmpty{Button("Retry loading purchases"){Task{await billing.load()}}}
                Button("Restore purchases") { Task { await billing.restore() } }.disabled(billing.loading)
                Button("Manage Apple subscriptions") { Task { await billing.manage() } }
                if !billing.message.isEmpty { Text(billing.message).font(.footnote) }
                if billing.loading { ProgressView() }
                Text("The monthly subscription renews automatically unless cancelled in your App Store subscription settings. Each report pass generates one report of that type. Unused passes sync to your other devices with your data.").font(.footnote)
                Link("Privacy policy", destination:URL(string:"https://github.com/Monadic-DNA/Explorer/blob/main/privacy_policy.md")!)
                Link("Terms of use", destination:URL(string:"https://www.apple.com/legal/internet-services/itunes/dev/stdeula/")!)
            }
            Section("Stablecoin payments") {
                Text("Stablecoin payments are available only on Web. They are not available in the iOS app.")
            }
        }
        .vaultScreen().navigationTitle("Premium")
        .task { await billing.load() }
    }
}
