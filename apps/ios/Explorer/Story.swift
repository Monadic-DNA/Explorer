import SwiftUI
import UIKit

struct StoryBook {
    struct Finding:Decodable,Identifiable {
        let id:Int
        let name,scene,finding,fact,evidence,accession,p:String
    }
    struct Chapter:Decodable {
        let title,opening,bridge,question:String
        let items:[Finding]
    }
    let raw:[String:Any]
    let key:String
    let first:[Finding]
    let chapters:[Chapter]
    var enhanced:Bool { raw["enhanced"] as? Bool == true }

    init(_ input:[String:Any]) throws {
        raw=input
        key=input["key"] as? String ?? ""
        first=try JSONDecoder().decode([Finding].self,from:JSONSerialization.data(withJSONObject:input["first"] ?? []))
        chapters=try JSONDecoder().decode([Chapter].self,from:JSONSerialization.data(withJSONObject:input["chapters"] ?? []))
    }

    // Remove exports left by older versions or an interrupted share.
    static func removeAbandonedExports() {
        let files=FileManager.default
        guard let urls=try? files.contentsOfDirectory(at:files.temporaryDirectory,includingPropertiesForKeys:nil) else {return}
        for url in urls where url.pathExtension=="pdf" {
            let name=url.deletingPathExtension().lastPathComponent
            if name=="My-DNA-Story" || (name.hasPrefix("My-DNA-Story-") && UUID(uuidString:String(name.dropFirst("My-DNA-Story-".count))) != nil) {
                try? files.removeItem(at:url)
            }
        }
    }

    func pdf(coverName:String) throws -> URL {
        let paper=CGRect(x:0,y:0,width:595,height:842)
        let url=FileManager.default.temporaryDirectory.appendingPathComponent("My-DNA-Story-\(UUID().uuidString).pdf")
        let data=UIGraphicsPDFRenderer(bounds:paper).pdfData { renderer in
            var y:CGFloat=36
            func page() {
                renderer.beginPage()
                y=36
            }
            func line(_ string:String,_ size:CGFloat,_ bold:Bool=false) {
                let font=bold ? UIFont.boldSystemFont(ofSize:size) : UIFont.systemFont(ofSize:size)
                let text=NSAttributedString(string:string,attributes:[.font:font,.foregroundColor:UIColor(red:0.16,green:0.1,blue:0.24,alpha:1)])
                let bounds=text.boundingRect(with:CGSize(width:515,height:1000),options:[.usesLineFragmentOrigin,.usesFontLeading],context:nil)
                let height=ceil(bounds.height)
                if y+height>806 {page()}
                text.draw(in:CGRect(x:40,y:y,width:515,height:height))
                y+=height+6
            }
            func illustrate(_ scene:String,_ width:CGFloat) {
                guard let image=UIImage(named:"vault_story_"+scene) else {return}
                let height=width*image.size.height/image.size.width
                image.draw(in:CGRect(x:(595-width)/2,y:y,width:width,height:height))
                y+=height+12
            }
            page()
            line("MONADIC DNA",10,true)
            line("My DNA Story",32,true)
            if !coverName.isEmpty {line("For "+coverName,16)}
            illustrate("library",405)
            line("Personal research matches. These associations cannot predict your health or diagnose a condition.",12)
            if enhanced {line("Chapter openings and reflection questions written with AI.",11)}
            for (index,c) in chapters.enumerated() {line(String(index+1)+". "+c.title,14)}
            for (index,c) in chapters.enumerated() {
                page()
                line("CHAPTER "+String(index+1),10,true)
                line(c.title,24,true)
                illustrate(c.items.first?.scene ?? "library",185)
                line(c.opening,12)
                line(c.bridge,12)
                for item in c.items {
                    if y>712 {page()}
                    line(item.name,14,true)
                    line(item.finding,11)
                    line([item.evidence,item.accession,item.p.isEmpty ? "" : "p "+item.p].filter{!$0.isEmpty}.joined(separator:" · "),10)
                }
                line(c.question,13,true)
            }
        }
        try Task.checkCancellation()
        try data.write(to:url,options:[.atomic,.completeFileProtection])
        return url
    }

}

func storySceneName(_ name:String) -> String {
    if name=="Are you a night owl?" { return "moon" }
    return (try? Core.string("story_scene",["name":name])) ?? "lab"
}

struct StoryScene:View {
    let name:String
    @Environment(\.accessibilityReduceMotion) private var reduced
    @State private var bright=false
    var body:some View {
        Image("vault_story_"+name).resizable().scaledToFit()
            .overlay(alignment:.topTrailing) {
                Text("✦").font(.title).foregroundStyle(VaultStyle.gold)
                    .opacity(bright || reduced ? 1 : 0.25).scaleEffect(bright || reduced ? 1 : 0.65)
                    .animation(reduced ? nil : .easeInOut(duration:1.7).repeatForever(autoreverses:true),value:bright)
                    .onAppear { bright=true }.padding(10)
            }.accessibilityHidden(true)
    }
}

struct StoryLinks:View {
    @EnvironmentObject var store:ExplorerStore
    var body:some View {
        Button { store.openStory() } label: {
            HStack {
                StoryScene(name:"library").frame(width:84)
                Text("My DNA Story").font(VaultStyle.heading(24))
                Spacer()
                Image(systemName:"arrow.right")
            }.padding(12).foregroundStyle(VaultStyle.ink).background(VaultStyle.lavender,in:RoundedRectangle(cornerRadius:18))
        }.buttonStyle(.plain).disabled(store.busy)
        Button("Replay my first discoveries"){store.openStory(intro:true)}.disabled(store.busy)
    }
}

private struct StoryFinding:View {
    @EnvironmentObject var store:ExplorerStore
    let item:StoryBook.Finding
    var large=false
    var body:some View {
        VStack(alignment:.leading,spacing:12) {
            Text(verbatim:item.name).font(VaultStyle.heading(large ? 32 : 24))
            if large { Text(verbatim:item.fact) }
            Text(verbatim:item.finding).font(.subheadline)
            Text([item.evidence,item.accession,item.p.isEmpty ? "" : "p "+item.p].filter{!$0.isEmpty}.joined(separator:"  ·  ")).font(.footnote)
            Button("Explore this match ↗"){store.openTraitNotification(item.id)}
        }
    }
}

struct StoryReader:View {
    @EnvironmentObject var store:ExplorerStore
    let book:StoryBook
    @State var intro:Bool
    let account:()->Void
    let go:(Int)->Void
    @State private var page=0
    @State private var chapter:Int?
    @State private var coverName=""

    var body:some View {
        NavigationStack {
            Group {
                if intro { introduction }
                else if let index=chapter,book.chapters.indices.contains(index),index==0 || store.premiumActive {
                    chapterPage(index).id(index)
                } else { contents }
            }.vaultScreen().navigationBarTitleDisplayMode(.inline)
                .toolbar {
                    ToolbarItem(placement:.navigationBarLeading) {
                        if chapter != nil { Button("← Contents"){chapter=nil} }
                        else { Text("MONADIC DNA").font(.caption.bold()).tracking(2) }
                    }
                    ToolbarItem(placement:.confirmationAction) {
                        Button(intro ? "Skip" : "Close"){store.closeStory()}
                    }
                }
        }
        .sheet(item:$store.selectedStudy) { record in
            NavigationStack {
                StudyView(record:record,go:go).toolbar {
                    ToolbarItem(placement:.confirmationAction){Button("Done"){store.selectedStudy=nil}}
                }
            }.modifier(ExplorerMessages()).environmentObject(store)
        }
        .sheet(isPresented:Binding(get:{store.storyPDF != nil},set:{if !$0 {store.removeStoryPDF()}})){
            if let url=store.storyPDF { DocumentExporter(url:url) }
        }
        .modifier(ExplorerMessages(openAccount:account))
    }

    private var introduction:some View {
        VStack(alignment:.leading,spacing:10) {
            Text("Discovery \(page+1) of \(book.first.count)").font(.headline)
            ProgressView(value:Double(page+1),total:Double(book.first.count))
            TabView(selection:$page) {
                ForEach(book.first.indices,id:\.self) { i in
                    ScrollView {
                        VStack(alignment:.leading,spacing:16) {
                            StoryScene(name:book.first[i].scene)
                            StoryFinding(item:book.first[i],large:true)
                            Text("One variant can’t predict your health or personality.").font(.footnote)
                        }.padding(.horizontal,4)
                    }.tag(i)
                }
            }.tabViewStyle(.page(indexDisplayMode:.never))
            Button {
                if page+1==book.first.count {intro=false}
                else {withAnimation { page+=1 }}
            } label: {
                Text(page+1==book.first.count ? "Open My DNA Story" : "Next discovery →").frame(maxWidth:.infinity)
            }.buttonStyle(.borderedProminent).controlSize(.large)
        }.padding()
    }

    private var contents:some View {
        ScrollView {
            VStack(alignment:.leading,spacing:16) {
                Text("My DNA Story").font(VaultStyle.heading(39))
                StoryScene(name:"library")
                Text("Your illustrated collection of research matches. One association can’t predict your health.")
                ForEach(book.chapters.indices,id:\.self) { i in
                    let c=book.chapters[i]
                    let locked=i>0 && !store.premiumActive
                    Button {
                        if locked { account() } else { chapter=i }
                    } label: {
                        HStack {
                            Image("vault_story_"+(c.items.first?.scene ?? "lab")).resizable().scaledToFit().frame(width:72)
                            Text(c.title).font(VaultStyle.heading(22))
                            Spacer()
                            Text(locked ? "Premium" : "→").font(.footnote.bold())
                        }.padding(12).foregroundStyle(VaultStyle.ink)
                            .background(i.isMultiple(of:2) ? VaultStyle.lavender : VaultStyle.sage,in:RoundedRectangle(cornerRadius:18))
                    }.buttonStyle(.plain).disabled(store.busy)
                }
                if store.premiumActive {
                    Text("AI can write chapter openings and questions. Only chapter themes and selected trait names go into this prompt.")
                    ProviderConsent()
                    if store.busy { ProgressView(store.status) }
                    Button(book.enhanced ? "Refresh AI reflections" : "Add AI reflections",action:store.writeStory)
                        .buttonStyle(.borderedProminent).disabled(store.busy || !store.shareResultsWithLLM)
                    TextField("Name on PDF cover (optional)",text:$coverName).textFieldStyle(.roundedBorder).onChange(of:coverName){ value in coverName=String(value.prefix(48)) }
                    Button("Save illustrated PDF") {
                        store.exportStory(book,coverName:coverName)
                    }.buttonStyle(.bordered).disabled(store.busy)
                    Text("The PDF includes your personal findings. Save it somewhere private.").font(.footnote)
                } else {
                    Text("Read the first chapter free. Premium includes the full book, optional AI reflections and an illustrated PDF.")
                    Button("See Premium options",action:account).buttonStyle(.borderedProminent)
                }
            }.padding(20)
        }
    }

    private func chapterPage(_ index:Int)->some View {
        let c=book.chapters[index]
        return ScrollView {
            VStack(alignment:.leading,spacing:16) {
                Text("CHAPTER \(index+1)").font(.caption.bold()).tracking(2)
                Text(c.title).font(VaultStyle.heading(34))
                StoryScene(name:c.items.first?.scene ?? "lab")
                Text(verbatim:c.opening).font(VaultStyle.heading(23))
                Text(verbatim:c.bridge)
                ForEach(c.items) { item in
                    Divider()
                    StoryFinding(item:item)
                }
                Text(verbatim:c.question).font(VaultStyle.heading(24))
                if book.enhanced { Text("Opening and question written with AI.").font(.footnote) }
                if index+1<book.chapters.count {
                    Button(store.premiumActive ? "Next chapter →" : "Explore Premium") {
                        if store.premiumActive {chapter=index+1} else {account()}
                    }.buttonStyle(.borderedProminent)
                }
            }.padding(20)
        }
    }
}
