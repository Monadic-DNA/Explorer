import XCTest
import CryptoKit
@testable import Explorer

// Explicit simulator test dependency; production never substitutes for Secure Enclave.
final class TestVaultProtector:VaultKeyProtector {
    let key=SymmetricKey(size:.bits256)
    var description:String{"Explicit test protector"}
    func authenticate() async throws{}
    func wrap(_ data:Data,id:String)throws->[String:Any]{
        ["data":try AES.GCM.seal(data,using:key,authenticating:Data(id.utf8)).combined!.base64EncodedString()]
    }
    func unwrap(_ value:[String:Any],id:String)throws->Data{
        try AES.GCM.open(AES.GCM.SealedBox(combined:Data(base64Encoded:value["data"] as! String)!),using:key,authenticating:Data(id.utf8))
    }
    func reset(){}
    func delete()throws{}
}
/// An in-memory stand-in for iCloud Keychain, shared by simulated devices.
final class TestSyncKeys:SyncKeyStore {
    var key:String?
    func get()throws->String?{key}
    func put(_ key:String)throws{self.key=key}
    func delete()throws{key=nil}
}
/// An in-memory stand-in for the user's iCloud private database.
final class TestSyncCloud:SyncCloud {
    var records:[String:(Int,String)]=[:]
    func list()async throws->[CloudRecord]{records.map{CloudRecord(record:$0.key,revision:$0.value.0)}}
    func read(_ names:[String])async throws->[CloudRecord]{names.compactMap{name in records[name].map{CloudRecord(record:name,revision:$0.0,ciphertext:$0.1)}}}
    func write(_ record:String,baseRevision:Int,ciphertext:String)async throws->Int{
        guard (records[record]?.0 ?? 0)==baseRevision else{throw SyncConflict()}
        records[record]=(baseRevision+1,ciphertext);return baseRevision+1
    }
    func authorize()async throws{}
    func deleteAll()async throws{records=[:]}
}
final class SecureDataVaultTests:XCTestCase {
    @MainActor func testDiscoveryUsesLocalEpochDaysAndSundayWeeks() throws {
        let calendar=Calendar(identifier:.gregorian)
        let epoch=try XCTUnwrap(calendar.date(from:DateComponents(year:1970,month:1,day:1,hour:23)))
        let sunday=try XCTUnwrap(calendar.date(from:DateComponents(year:1970,month:1,day:4)))
        XCTAssertEqual(TraitNotifications.shared.epochDay(epoch),0)
        XCTAssertEqual(TraitNotifications.shared.weekStart(epoch),-4)
        XCTAssertEqual(TraitNotifications.shared.weekStart(sunday),3)
    }

    func testStoryPDFUsesUniqueProtectedFiles() throws {
        let book=try StoryBook(["first":[],"chapters":[]])
        let first=try book.pdf(coverName:"")
        defer {try? FileManager.default.removeItem(at:first)}
        let second=try book.pdf(coverName:"")
        defer {try? FileManager.default.removeItem(at:second)}
        XCTAssertNotEqual(first,second)
        let attributes=try FileManager.default.attributesOfItem(atPath:first.path)
        XCTAssertEqual(attributes[.protectionKey] as? FileProtectionType,.complete)
    }

    @MainActor private func makeStore(at root:URL)->ExplorerStore{
        ExplorerStore(dataVault:SecureDataVault(protector:TestVaultProtector(),directory:root),syncKeys:TestSyncKeys(),cloud:TestSyncCloud())
    }

    @MainActor private func waitForLock(_ store:ExplorerStore) async {
        while store.locking{await Task.yield()}
    }

    @MainActor func testAIConsentPersistsAcrossProviderModelAndDestinationChangesUntilWithdrawn() {
        let root=FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        defer{try? FileManager.default.removeItem(at:root)}
        let store=makeStore(at:root)
        let original=(store.provider,store.model,store.ollamaAddress,store.ollamaPort)
        defer{store.revokeAISharing();store.selectProvider(original.0);store.model=original.1;store.ollamaAddress=original.2;store.ollamaPort=original.3}
        store.revokeAISharing()
        store.grantAISharing()
        XCTAssertEqual(DeviceStore.get("ai-sharing-consent"),"v1")
        store.selectProvider("ollama");store.ollamaAddress+=".local";store.ollamaPort="11435";store.model+="-changed"
        XCTAssertTrue(store.shareResultsWithLLM)
        store.revokeAISharing()
        XCTAssertFalse(store.shareResultsWithLLM)
        XCTAssertEqual(DeviceStore.get("ai-sharing-consent"),"")
    }

    @MainActor func testRevokingAIConsentCancelsCurrentWork() async {
        let root=FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        defer{try? FileManager.default.removeItem(at:root)}
        let store=makeStore(at:root)
        store.grantAISharing()
        store.work("Consent cancellation test",aiOperation:true){
            try await Task.sleep(nanoseconds:5_000_000_000)
            XCTFail("Revoked work should not continue")
        }
        store.revokeAISharing()
        let deadline=Date().addingTimeInterval(2)
        while store.busy && Date()<deadline{await Task.yield()}
        XCTAssertFalse(store.busy)
        XCTAssertFalse(store.shareResultsWithLLM)
        XCTAssertEqual(store.status,"Cancelled")
    }

    @MainActor func testConsentDestinationsHideCredentialsAndResolveModel() {
        let root=FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        defer{try? FileManager.default.removeItem(at:root)}
        let store=makeStore(at:root)
        store.provider="huggingface";store.apiKey="secret-api-key";store.model="example/model"
        store.backend="https://user:password@example.org?token=secret-token"
        XCTAssertEqual(store.backendDestination,"https://example.org")
        XCTAssertTrue(store.aiDestination.contains("example/model:together"))
        XCTAssertFalse(store.aiDestination.contains("secret-api-key"))
        store.model="secret-api-key";XCTAssertFalse(store.aiDestination.contains("secret-api-key"))
        store.provider="ollama";store.ollamaAddress="192.168.1.25";store.ollamaPort="12345"
        XCTAssertTrue(store.aiDestination.contains("http://192.168.1.25:12345"))
    }

    @MainActor func testRevokingAIConsentDoesNotCancelLocalWork() async {
        let root=FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        defer{try? FileManager.default.removeItem(at:root)}
        let store=makeStore(at:root)
        store.grantAISharing()
        store.work("Local work"){try await Task.sleep(nanoseconds:10_000_000)}
        store.revokeAISharing()
        let deadline=Date().addingTimeInterval(2)
        while store.busy && Date()<deadline{await Task.yield()}
        XCTAssertFalse(store.busy)
        XCTAssertEqual(store.status,"Complete")
    }

    @MainActor func testBackgroundingForFiveMinutesKeepsVaultUnlocked() async throws {
        let root=FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        defer{try? FileManager.default.removeItem(at:root)}
        let store=makeStore(at:root)
        try await store.unlockData()
        let start=ContinuousClock.now
        store.backgroundLock(at:start)
        store.foregroundLockCheck(at:start.advanced(by:.seconds(300)))
        XCTAssertTrue(store.dataUnlocked)
        store.lockData();await waitForLock(store)
    }

    @MainActor func testRepeatedBackgroundIntervalsDoNotAccumulate() async throws {
        let root=FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        defer{try? FileManager.default.removeItem(at:root)}
        let store=makeStore(at:root)
        try await store.unlockData()
        let start=ContinuousClock.now
        store.backgroundLock(at:start)
        store.foregroundLockCheck(at:start.advanced(by:.seconds(200)))
        store.backgroundLock(at:start.advanced(by:.seconds(201)))
        store.foregroundLockCheck(at:start.advanced(by:.seconds(400)))
        XCTAssertTrue(store.dataUnlocked)
        store.lockData();await waitForLock(store)
    }

    @MainActor func testBackgroundingForMoreThanFiveMinutesLocksVault() async throws {
        let root=FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        defer{try? FileManager.default.removeItem(at:root)}
        let store=makeStore(at:root)
        try await store.unlockData()
        let start=ContinuousClock.now
        store.backgroundLock(at:start)
        store.foregroundLockCheck(at:start.advanced(by:.seconds(301)))
        await waitForLock(store)
        XCTAssertFalse(store.dataUnlocked)
    }

    @MainActor func testManualLockStillLocksVaultImmediately() async throws {
        let root=FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        defer{try? FileManager.default.removeItem(at:root)}
        let store=makeStore(at:root)
        try await store.unlockData()
        let book=try StoryBook(["first":[],"chapters":[]])
        let dismissed=try book.pdf(coverName:"")
        store.presentStoryPDF(dismissed)
        store.removeStoryPDF()
        XCTAssertFalse(FileManager.default.fileExists(atPath:dismissed.path))
        let locked=try book.pdf(coverName:"")
        store.presentStoryPDF(locked)
        store.lockData()
        await waitForLock(store)
        XCTAssertFalse(store.dataUnlocked)
        XCTAssertFalse(FileManager.default.fileExists(atPath:locked.path))
    }

    func testStorePersistsIsEncryptedRejectsOtherKeysAndDeletes() async throws {
        let root=FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        defer{try? FileManager.default.removeItem(at:root)}
        let protector=TestVaultProtector()
        let vault=SecureDataVault(protector:protector,directory:root)
        let missing=await vault.exists;XCTAssertFalse(missing)
        let opened=try await vault.unlock()
        var handle=try XCTUnwrap(opened["handle"] as? Int)
        _=try Core.importToStore(handle,Data("# 23andMe\nrs1 1 100 AG\n".utf8),"private.txt")
        _=try Core.call("store_set_customization",["store":handle,"customization":["fields":["age":"42"],"context":"private context"]])
        await vault.lock(handle)
        // Nothing private is readable on disk.
        let raw=String(decoding:try Data(contentsOf:root.appendingPathComponent("explorer.db")),as:UTF8.self)
        for secret in ["private context","private.txt","SQLite format"]{XCTAssertFalse(raw.contains(secret),secret)}
        // A restarted app opens the same data with the same device key.
        let restarted=SecureDataVault(protector:protector,directory:root)
        let reopened=try await restarted.unlock()
        handle=try XCTUnwrap(reopened["handle"] as? Int)
        XCTAssertEqual(try Core.object("store_metadata",["store":handle])["count"] as? Int,1)
        XCTAssertEqual((try Core.object("store_customization",["store":handle])["fields"] as? [String:String])?["age"],"42")
        XCTAssertEqual(try Core.call("store_result_count",["store":handle]) as? Int,0)
        let candidates=try XCTUnwrap(try Core.call("store_notification_candidates",["store":handle]) as? [[String:Any]])
        XCTAssertTrue(candidates.isEmpty)
        await restarted.lock(handle)
        // Another device's key cannot open it.
        do{_=try await SecureDataVault(protector:TestVaultProtector(),directory:root).unlock();XCTFail("Another device key opened the store")}catch{}
        try await restarted.delete()
        let deleted=await restarted.exists;XCTAssertFalse(deleted)
    }

    @MainActor func testNotificationTapUnlocksAndShowsMatchedTraitBeforeAIConsent() async throws {
        let root=FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        defer{try? FileManager.default.removeItem(at:root)}
        UserDefaults.standard.set(false,forKey:"trait-notifications-enabled")
        let store=makeStore(at:root);store.revokeAISharing()
        try await store.unlockData()
        let handle=try XCTUnwrap(store.storeHandle)
        let imported=try Core.importToStore(handle,Data("# 23andMe\nrs1 1 100 AG\n".utf8),"public-test.txt")
        store.metadata=imported
        store.analyze(Record(raw:["id":123,"study_accession":"GCST1","disease_trait":"Test trait","study":"Test study","snps":"rs1 rs2","strongest_snp_risk_allele":"rs1-A","or_or_beta":"1.2","ci_text":"[1.1-1.3]"]))
        while store.busy{await Task.yield()}
        XCTAssertNotNil(store.resultFor(123))
        store.lockData();await waitForLock(store)
        XCTAssertFalse(store.dataUnlocked)
        store.openTraitNotification(123)
        let deadline=Date().addingTimeInterval(10)
        while (store.busy || store.selectedStudy == nil) && Date()<deadline{await Task.yield()}
        XCTAssertTrue(store.dataUnlocked)
        XCTAssertNil(store.error)
        XCTAssertEqual(store.selectedStudy?.text("disease_trait"),"Test trait")
        XCTAssertEqual(store.selectedStudy?.id,123)
        XCTAssertFalse(store.shareResultsWithLLM)
        store.lockData();await waitForLock(store)
    }
}
