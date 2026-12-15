import Foundation
import UIKit
import UserNotifications

extension Notification.Name {
    static let explorerTraitNotification = Notification.Name("explorerTraitNotification")
}

final class ExplorerAppDelegate: NSObject, UIApplicationDelegate, UNUserNotificationCenterDelegate {
    static let pendingDigestKey = "pending-weekly-digest"
    static let pendingStudyIdKey = "trait-notification-pending-study-id"

    func application(_ application: UIApplication, didFinishLaunchingWithOptions launchOptions: [UIApplication.LaunchOptionsKey: Any]? = nil) -> Bool {
        UNUserNotificationCenter.current().delegate = self
        return true
    }

    func userNotificationCenter(_ center: UNUserNotificationCenter, didReceive response: UNNotificationResponse, withCompletionHandler completionHandler: @escaping () -> Void) {
        let studyId = response.notification.request.content.userInfo["studyId"] as? Int ?? -1
        if response.actionIdentifier == UNNotificationDefaultActionIdentifier && response.notification.request.content.userInfo["weekly"] as? Bool == true {
            UserDefaults.standard.set(true, forKey:Self.pendingDigestKey)
            NotificationCenter.default.post(name:.explorerTraitNotification, object:nil,userInfo:["weekly":true])
        } else if response.actionIdentifier == UNNotificationDefaultActionIdentifier && studyId >= 0 {
            UserDefaults.standard.set(studyId, forKey: Self.pendingStudyIdKey)
            NotificationCenter.default.post(name: .explorerTraitNotification, object: nil, userInfo: ["studyId": studyId])
        }
        completionHandler()
    }
}

@MainActor final class TraitNotifications {
    static let shared = TraitNotifications()
    private let defaults = UserDefaults.standard
    private let center = UNUserNotificationCenter.current()
    private let enabledKey = "trait-notifications-enabled"
    private let queueKey = "trait-notification-queue"
    private let identifiersKey = "trait-notification-identifiers"

    private let testPositionKey = "trait-test-next-position"
    private init() {}

    var enabled: Bool { defaults.object(forKey: enabledKey) == nil ? true : defaults.bool(forKey: enabledKey) }

    var weeklyEnabled:Bool { defaults.object(forKey:"weekly-digest") as? Bool ?? true }
    func setWeekly(_ on:Bool) async {
        defaults.set(on,forKey:"weekly-digest")
        await schedule()
    }

    func setEnabled(_ on: Bool) async {
        defaults.set(on, forKey: enabledKey)
        if on { await schedule() }
        else { await clear() }
    }

    func epochDay(_ date:Date) -> Int {
        let calendar=Calendar(identifier:.gregorian)
        let epoch=calendar.date(from:DateComponents(year:1970,month:1,day:1))!
        return calendar.dateComponents([.day],from:epoch,to:calendar.startOfDay(for:date)).day!
    }

    func weekStart(_ date:Date) -> Int {
        epochDay(date) - Calendar(identifier:.gregorian).component(.weekday,from:date) + 1
    }

    func scheduledStudy(_ day:Int) -> Int? {
        guard enabled, let queue=loadQueue(), !queue.isEmpty else { return nil }
        return queue[day % queue.count]["studyId"] as? Int
    }

    func replaceQueue(_ candidates: [[String: Any]]) async {
        guard enabled else { return }
        defaults.set(try? JSONSerialization.data(withJSONObject: candidates), forKey: queueKey)
        await schedule()
    }

    func schedule() async {
        await removeScheduled()
        guard enabled, let queue = loadQueue(), !queue.isEmpty else { return }
        var settings = await center.notificationSettings()
        if settings.authorizationStatus == .notDetermined {
            _ = try? await center.requestAuthorization(options: [.alert, .sound])
            settings = await center.notificationSettings()
        }
        guard [.authorized, .provisional, .ephemeral].contains(settings.authorizationStatus) else { return }
        let calendar = Calendar.current
        guard let firstDay = calendar.nextDate(after:Date(),matching:DateComponents(hour:9,minute:0,second:0),matchingPolicy:.nextTime) else { return }
        let firstOrdinal = epochDay(firstDay)
        var identifiers: [String] = []
        for index in 0..<30 {
            guard let delivery = calendar.date(byAdding: .day, value: index, to: firstDay) else { continue }
            let candidate = queue[(firstOrdinal + index) % queue.count]
            guard let studyId = candidate["studyId"] as? Int, let trait = candidate["traitName"] as? String else { continue }
            let day = calendar.dateComponents([.year, .month], from: delivery)
            let identifier = "trait-\(day.year ?? 0)-\(day.month ?? 0)-\(calendar.component(.day, from: delivery))"
            let content = UNMutableNotificationContent()
            if weeklyEnabled && calendar.component(.weekday,from:delivery)==1 {
                content.title = "Your Sunday digest is here"
                content.body = "Open your weekly digest to explore this week’s discoveries."
                content.userInfo = ["weekly":true]
            } else {
                content.title = trait
                content.body = "Explore your matched \(trait) finding in Explorer."
                content.userInfo = ["studyId":studyId]
            }
            content.sound = .default
            let trigger = UNCalendarNotificationTrigger(dateMatching: calendar.dateComponents([.year, .month, .day, .hour, .minute], from: delivery), repeats: false)
            try? await center.add(UNNotificationRequest(identifier: identifier, content: content, trigger: trigger))
            identifiers.append(identifier)
        }
        defaults.set(identifiers, forKey: identifiersKey)
    }

    func scheduleTest() async -> Bool {
        guard enabled, let queue=loadQueue(), !queue.isEmpty else{return false}
        let calendar=Calendar.current
        let tomorrow=calendar.date(byAdding:.day,value:1,to:Date()) ?? Date()
        let firstPosition=epochDay(tomorrow)
        let position=(defaults.object(forKey:testPositionKey) == nil ? firstPosition : defaults.integer(forKey:testPositionKey)) % queue.count
        guard let studyId=queue[position]["studyId"] as? Int, let trait=queue[position]["traitName"] as? String else{return false}
        var settings=await center.notificationSettings()
        if settings.authorizationStatus == .notDetermined {
            _=try? await center.requestAuthorization(options:[.alert,.sound])
            settings=await center.notificationSettings()
        }
        guard [.authorized,.provisional,.ephemeral].contains(settings.authorizationStatus) else{return false}
        let content=UNMutableNotificationContent()
        content.title=trait;content.body="Explore your matched \(trait) finding in Explorer.";content.sound = .default;content.userInfo=["studyId":studyId]
        let identifier="trait-test";center.removePendingNotificationRequests(withIdentifiers:[identifier]);center.removeDeliveredNotifications(withIdentifiers:[identifier])
        do{
            try await center.add(UNNotificationRequest(identifier:identifier,content:content,trigger:UNTimeIntervalNotificationTrigger(timeInterval:15,repeats:false)))
            defaults.set((position+1) % queue.count,forKey:testPositionKey)
            return true
        }catch{return false}
    }

    func clear() async {
        center.removePendingNotificationRequests(withIdentifiers:["trait-test"]);center.removeDeliveredNotifications(withIdentifiers:["trait-test"])
        await removeScheduled(removeDelivered:true)
        defaults.removeObject(forKey: queueKey)
        defaults.removeObject(forKey: testPositionKey)
        defaults.removeObject(forKey: ExplorerAppDelegate.pendingDigestKey)
        defaults.removeObject(forKey: ExplorerAppDelegate.pendingStudyIdKey)
    }

    private func loadQueue() -> [[String: Any]]? {
        guard let data = defaults.data(forKey: queueKey) else { return nil }
        return try? JSONSerialization.jsonObject(with: data) as? [[String: Any]]
    }

    private func removeScheduled(removeDelivered: Bool = false) async {
        let identifiers = defaults.stringArray(forKey: identifiersKey) ?? []
        center.removePendingNotificationRequests(withIdentifiers: identifiers)
        if removeDelivered { center.removeDeliveredNotifications(withIdentifiers: identifiers) }
        defaults.removeObject(forKey: identifiersKey)
    }
}
