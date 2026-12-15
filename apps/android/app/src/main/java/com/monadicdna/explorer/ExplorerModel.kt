package com.monadicdna.explorer

import android.app.Application
import android.net.Uri
import android.util.Base64
import androidx.compose.runtime.*
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.*
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.util.concurrent.TimeUnit
import java.io.IOException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class ExplorerModel @JvmOverloads constructor(app: Application, val dataVault:SecureDataVault=SecureDataVault(app), private val syncKeys:SyncKeyStore=BlockStoreSyncKeys(app), cloud:SyncCloud?=null) : AndroidViewModel(app) {
    /** Returns a Google Drive app-data access token, asking the user once; set by the activity. */
    var driveToken:(suspend()->String)?=null
    // Encrypted sync records live in the user's own Google Drive, never on the Monadic DNA backend.
    private val cloud:SyncCloud=cloud ?: DriveSyncCloud{requireNotNull(driveToken){"Open the app to sync."}.invoke()}
    val store = DeviceStore(app)
    val traitNotifications = TraitNotifications(app)
    var digestRequested by mutableStateOf(false)
    var weeklyEnabled by mutableStateOf(traitNotifications.weeklyEnabled)
        private set
    fun setWeeklyDigest(on:Boolean) {
        weeklyEnabled=on
        traitNotifications.weeklyEnabled=on
    }
    var notificationsEnabled by mutableStateOf(traitNotifications.enabled)
        private set
    private val pendingNotificationStudyIds = ArrayDeque<Int>()
    private var notificationJob: Job? = null
    /** Handle of the open encrypted store (docs/native-data-store.md); null while locked. */
    var storeHandle: Long? = null
        private set
    var backend by mutableStateOf(store.get("backend").ifBlank { "https://explorer.monadicdna.com" })
        private set
    var provider by mutableStateOf(store.get("provider").ifBlank { "nilai" })
        private set
    var model by mutableStateOf(store.get("model").ifBlank { "gemma-4-26B-A4B-it" })
        private set
    var apiKey by mutableStateOf(store.get("api-key-$provider"))
        private set
    var ollamaAddress by mutableStateOf(store.get("ollama-address").ifBlank { "localhost" })
        private set
    var ollamaPort by mutableStateOf(store.get("ollama-port").ifBlank { "11434" })
        private set
    var profile by mutableStateOf("")
    val profileSchema = Core.arr("profile_schema").objects()
    val profileFields = mutableStateMapOf<String,String>().apply {
        profileSchema.forEach { put(it.getString("key"),"") }
    }
    private fun profileData() = Core.obj("parse_profile",JSONObject(profileFields.toMap()))
    var metadata by mutableStateOf(JSONObject())
    var studies by mutableStateOf(emptyList<JSONObject>())
    var traits by mutableStateOf(emptyList<String>())
    // Results stay in the encrypted store; screens page through them with resultsPage.
    var resultCount by mutableIntStateOf(0)
        private set
    /** Changes whenever the stored results change, so screens reload their pages. */
    var resultsVersion by mutableIntStateOf(0)
        private set
    var selectedStudy by mutableStateOf<JSONObject?>(null)
    var busy by mutableStateOf(false)
    var status by mutableStateOf("")
    var error by mutableStateOf<String?>(null)
    var notice by mutableStateOf<String?>(null)
    var progress by mutableStateOf<Float?>(null)
        private set
    // Set while an in-app document picker is open so its activity does not lock the vault.
    var pickingFile=false
    var report by mutableStateOf("")
    var reportTitle by mutableStateOf("")
    var reportQuestions by mutableStateOf<List<String>>(emptyList())
    /** Set when a fresh report completes, so the app presents it in the report sheet. */
    var reportSheetOpen by mutableStateOf(false)
    var shareResultsWithLLM by mutableStateOf(store.get("ai-sharing-consent")=="v1")
        private set
    fun grantAISharing(){store.put("ai-sharing-consent","v1");shareResultsWithLLM=true;processPendingNotifications()}
    fun revokeAISharing(){store.put("ai-sharing-consent","");shareResultsWithLLM=false;pendingNotificationStudyIds.clear();if(taskKind==TaskKind.AI)task?.cancel()}
    private fun cancelAIForSettingsChange(){if(taskKind==TaskKind.AI)task?.cancel()}
    /** On-device health metrics (Health Connect) enrich prompts with summaries, only with sharing consent. */
    val health=HealthData(app)
    var healthEnabled by mutableStateOf(store.get("healthEnabled")=="1")
        private set
    fun changeHealthEnabled(on: Boolean){if(healthEnabled!=on)cancelAIForSettingsChange();healthEnabled=on;store.put("healthEnabled",if(on)"1" else "")}
    /** The health prompt block for a topic, empty when disabled, unavailable, or without data. */
    private suspend fun healthBlock(topic: String=""): String{
        if(!healthEnabled||!shareResultsWithLLM)return ""
        return try{health.promptBlock(healthCategories(topic))}catch(e:CancellationException){throw e}catch(_:Exception){""}.let{if(it.isEmpty())"" else "\n\n$it"}
    }
    /** Maps a chat query, study trait, or report kind onto the metric categories it speaks to. */
    private fun healthCategories(topic: String): Set<String>{
        if(topic.isBlank())return setOf("cardiovascular","sleep","activity","metabolic")
        val t=topic.lowercase();val out=mutableSetOf<String>()
        if(Regex("heart|cardio|cholesterol|blood pressure|hypertension|hrv|vascular").containsMatchIn(t))out+="cardiovascular"
        if(Regex("sleep|insomnia|apnea|apnoea|circadian").containsMatchIn(t))out+="sleep"
        if(Regex("exercise|fitness|activity|steps|endurance|vo2|training").containsMatchIn(t))out+="activity"
        if(Regex("weight|bmi|metabolic|diabetes|glucose|insulin|obesity").containsMatchIn(t))out+="metabolic"
        return out.ifEmpty{setOf("cardiovascular","sleep","activity","metabolic")}
    }
    /** Set to "premium" when Chat or a report needs Premium or a pass. Cleared by the next operation. */
    var accessNeeded by mutableStateOf<String?>(null)
        private set
    fun dismissAccessNeeded(){accessNeeded=null}
    /** A question started on Home that the Chat tab picks up. */
    var chatDraft by mutableStateOf("")
    /** The Chat action that can be retried after its latest request fails. */
    var chatRetryAction by mutableStateOf<String?>(null)
        private set
    var personalizeSkipped by mutableStateOf(store.get("personalize-skipped")=="true")
        private set
    fun skipPersonalization(){store.put("personalize-skipped","true");personalizeSkipped=true}
    val personalized get()=profile.isNotBlank()||profileFields.values.any{it.isNotBlank()}
    /** Agreeing to the Terms of Service and Privacy Policy (which cover educational use) enables import. Persisted so it is asked once. */
    var acceptedDisclaimer by mutableStateOf(store.get("terms-accepted")=="v2")
        private set
    fun acceptTerms(){store.put("terms-accepted","v2");acceptedDisclaimer=true}
    val messages = mutableStateListOf<Pair<String, String>>()
    /** For Research replies, keyed by message index: each angle researched and how many results it used. */
    val researchAngles = mutableStateMapOf<Int, List<Pair<String,Int>>>()
    /** For the first Chat answer, keyed by message index: the matched studies it was built from, as on the web's "studies used". */
    val chatSources = mutableStateMapOf<Int, List<JSONObject>>()
    /** The personalization and Health Connect text shared for the current conversation's first answer; empty when none was shared. */
    var chatContextUsed by mutableStateOf("")
        private set
    /** Follow-up questions suggested by the latest Research reply. */
    var chatFollowups by mutableStateOf(emptyList<String>())
        private set
    private val http = OkHttpClient.Builder().connectTimeout(20,TimeUnit.SECONDS).readTimeout(180,TimeUnit.SECONDS).build()
    private var task: Job? = null
    internal enum class TaskKind { OTHER, AI, BACKEND_SEARCH }
    private var taskKind=TaskKind.OTHER
    var authenticate:(suspend()->Unit)?=null
    var dataUnlocked by mutableStateOf(false)
        private set
    var storageMessage by mutableStateOf("Your saved data is locked.")
        private set
    var syncEnabled by mutableStateOf(false)
        private set
    var syncing by mutableStateOf(false)
        private set
    var syncMessage by mutableStateOf("")
        private set
    /** Why a new device couldn't restore this user's data yet, for example no Google account. Separate from sync errors. */
    var restoreWarning by mutableStateOf("")
        private set
    /** This device has no saved data, but Block Store holds this user's sync key: their data can be restored. */
    var restorable by mutableStateOf(false)
        private set
    private var lockJob:Job?=null
    private var syncJob:Job?=null
    private var syncAgain=false
    private var customizationJob:Job?=null
    private var loadingCustomization=false
    var locking by mutableStateOf(false)
        private set
    init {
        clearDiscoveryShares(app.cacheDir)
        viewModelScope.launch {
            snapshotFlow { profile to profileFields.toMap() }.collect { if(dataUnlocked && !loadingCustomization) saveCustomizationSoon() }
        }
        viewModelScope.launch { if(!dataVault.exists) restorable=runCatching{syncKeys.get()!=null}.getOrDefault(false) }
    }
    private fun handle()=requireNotNull(storeHandle){"Unlock your saved data first."}
    /** The last report and conversation survive background locks and restarts, in the encrypted store. */
    private suspend fun persistWork() {
        if(storeHandle==null)return
        val input=storeInput("key" to "last_work","value" to workSnapshot(report,reportTitle,reportQuestions))
        withContext(Dispatchers.Default){Core.call("store_set_value",input)}
    }
    private fun workSnapshot(report:String,title:String,questions:List<String>):String {
        val work=JSONObject()
        work.put("report",report);work.put("reportTitle",title);work.put("reportQuestions",JSONArray(questions))
        work.put("messages",JSONArray(messages.map{json("role" to it.first,"text" to it.second)}))
        work.put("sources",JSONObject(chatSources.mapKeys{it.key.toString()}.mapValues{JSONArray(it.value)}))
        work.put("angles",JSONObject(researchAngles.mapKeys{it.key.toString()}.mapValues{entry->JSONArray(entry.value.map{json("keyword" to it.first,"count" to it.second)})}))
        work.put("followups",JSONArray(chatFollowups));work.put("contextUsed",chatContextUsed)
        return work.toString()
    }
    private suspend fun finishReport(kind:String,content:String,questions:List<String>,token:String?) {
        ensureActiveTask()
        val title="$kind report"
        val snapshot=workSnapshot(content,title,questions)
        val final=storeInput("key" to "last_work","value" to snapshot)
        withContext(NonCancellable) {
            if(token!=null){
                val pending=json("token" to token,"kind" to kind,"report" to content,"questions" to JSONArray(questions))
                Core.call("store_set_value",storeInput("key" to "pending_report:$kind","value" to pending.toString()))
                billing.consumePass(token)
            }
            Core.call("store_set_value",final)
            if(token!=null)Core.call("store_set_value",storeInput("key" to "pending_report:$kind","value" to ""))
        }
        ensureActiveTask()
        reportTitle=title;report=content;reportQuestions=questions;reportSheetOpen=true
    }
    private suspend fun restoreWork() {
        val raw=withContext(Dispatchers.Default){Core.call("store_get_value",storeInput("key" to "last_work")) as String?} ?: return
        val work=runCatching{JSONObject(raw)}.getOrNull() ?: return
        report=work.optString("report");reportTitle=work.optString("reportTitle")
        work.optJSONArray("reportQuestions")?.let{qs->reportQuestions=(0 until qs.length()).map{qs.getString(it)}}
        work.optJSONArray("messages")?.let{list->
            messages.clear()
            for(i in 0 until list.length()){val m=list.getJSONObject(i);messages.add(m.getString("role") to m.getString("text"))}
        }
        work.optJSONObject("sources")?.let{sources->
            chatSources.clear()
            for(key in sources.keys()){val list=sources.getJSONArray(key);chatSources[key.toInt()]=(0 until list.length()).map{list.getJSONObject(it)}}
        }
        work.optJSONObject("angles")?.let{angles->
            researchAngles.clear()
            for(key in angles.keys()){val list=angles.getJSONArray(key);researchAngles[key.toInt()]=(0 until list.length()).map{val a=list.getJSONObject(it);a.getString("keyword") to a.getInt("count")}}
        }
        work.optJSONArray("followups")?.let{qs->chatFollowups=(0 until qs.length()).map{qs.getString(it)}}
        chatContextUsed=work.optString("contextUsed")
    }
    private fun storeInput(vararg values: Pair<String,Any?>)=json("store" to handle(),*values)
    private fun restoreCustomization(value:JSONObject) {
        loadingCustomization=true
        profile=value.optString("context")
        val fields=value.optJSONObject("fields") ?: JSONObject()
        profileFields.clear();profileSchema.forEach{field->profileFields[field.getString("key")]=fields.optString(field.getString("key"))}
        loadingCustomization=false
    }
    // Personalization edits are written shortly after typing stops; only changed fields are stamped for sync.
    private fun saveCustomizationSoon() {
        customizationJob?.cancel()
        customizationJob=viewModelScope.launch { delay(500); saveCustomization() }
    }
    private suspend fun saveCustomization() {
        if(!dataUnlocked)return
        val changed=withContext(Dispatchers.Default){Core.call("store_set_customization",storeInput("customization" to json("fields" to JSONObject(profileFields.toMap()),"context" to profile)))}==true
        if(changed)queueSync()
    }
    suspend fun unlockData() {
        lockJob?.join()
        if(dataUnlocked)return
        // Tapping "Restore my data" on a new device is the user's choice to sync.
        if(restorable)store.put("sync-on","true")
        val opened=dataVault.unlock{requireNotNull(authenticate){"Open the app to unlock your saved data."}.invoke()}
        storeHandle=opened.getLong("handle");metadata=opened.getJSONObject("metadata")
        restoreCustomization(Core.obj("store_customization",storeInput()))
        restoreWork()
        refreshResults();refreshDashboard()
        dataUnlocked=true;restorable=false;storageMessage="Saved on this device"
        setUpSync()
    }
    fun unlockSavedData()=run("Unlocking saved data"){unlockData()}
    private fun wipeMemory() {
        clearDiscoveryShares(getApplication<Application>().cacheDir)
        story=null
        storeHandle=null
        metadata=JSONObject();resultCount=0;resultsVersion++;messages.clear();report="";reportQuestions=emptyList();selectedStudy=null;dashboard=null
        restoreCustomization(JSONObject());dataUnlocked=false;syncEnabled=false
    }
    fun lockData() {
        if(lockJob?.isActive==true)return
        pendingNotificationStudyIds.clear()
        notificationJob?.cancel();notificationJob=null
        val running=task
        locking=true
        lockJob=viewModelScope.launch {
            running?.cancelAndJoin();syncJob?.cancelAndJoin()
            customizationJob?.cancelAndJoin();runCatching{saveCustomization()}
            storeHandle?.let{dataVault.lock(it)};wipeMemory();storageMessage="Your saved data is locked.";locking=false
        }
    }
    fun backgroundLock(){if(dataUnlocked&&!pickingFile)lockData()}

    // Sync (docs/native-data-store.md): on by default, end-to-end encrypted, same-platform for now.
    /** Home offers sync once after the first import; Google's consent screen appears only if the user accepts. */
    private var syncDecided by mutableStateOf(store.get("sync-decided")=="true")
    val syncOffered get()=dataUnlocked && !syncEnabled && resultCount>0 && !syncDecided
    fun declineSync(){store.put("sync-decided","true");syncDecided=true}
    // Android sync is opt-in: Google Drive access needs the user's consent, so it is never requested unprompted.
    private suspend fun setUpSync() {
        if(Core.obj("store_sync_status",storeInput()).optBoolean("enabled")){syncEnabled=true;queueSync();return}
        if(store.get("sync-on")!="true")return
        // Reuse this user's key from Block Store (a new device restoring) or create one for this account.
        val existing=runCatching{syncKeys.get()}.getOrNull()
        val enabled=Core.obj("store_sync_enable",storeInput("syncKey" to existing))
        restoreWarning=if(existing==null)runCatching{syncKeys.put(enabled.getString("syncKey"))}.exceptionOrNull()?.let{"A new phone can't restore your data yet. ${it.message}"}.orEmpty() else ""
        syncEnabled=true;queueSync()
    }
    fun setSync(on: Boolean)=run(if(on)"Turning on sync" else "Turning off sync and deleting the cloud copy"){
        unlockData()
        store.put("sync-decided","true");syncDecided=true
        if(on){
            try{cloud.authorize()}catch(e:CancellationException){throw e}catch(e:Exception){error("Sync needs a Google account with access to its hidden Explorer folder in Google Drive. Add a Google account in your device settings and try again.")}
            store.put("sync-on","true");setUpSync()
            notice="Sync is on. An end-to-end encrypted copy is kept in your own Google Drive so a new phone fills in automatically."
            return@run
        }
        syncJob?.cancelAndJoin()
        if(syncEnabled)cloud.deleteAll()
        Core.call("store_sync_disable",storeInput());runCatching{syncKeys.delete()}
        store.put("sync-on","false");syncEnabled=false;syncMessage="";notice="Sync is off and the app deleted its live cloud records. Provider backups or copies on other devices may remain; your local data stays on this device."
    }
    private fun queueSync() {
        if(!syncEnabled || !dataUnlocked || locking)return
        if(syncJob?.isActive==true){syncAgain=true;return}
        syncJob=viewModelScope.launch {
            var delayMs=2000L
            while(isActive) {
                while(busy)delay(200)
                syncing=true
                try{do{syncAgain=false;syncOnce()}while(syncAgain);syncMessage="";break}
                catch(e:CancellationException){throw e}
                catch(e:Exception){
                    val reason=e.message ?: "connection problem"
                    if(reason.startsWith("Sync paused.")) {
                        syncMessage=reason
                        notice=reason
                        return@launch
                    }
                    syncMessage="Sync will retry: $reason"
                }
                finally{syncing=false}
                delay(delayMs);delayMs=(delayMs*2).coerceAtMost(300000)
            }
            // Synced results that don't match this device's catalog are recomputed here.
            if(dataUnlocked && !busy && Core.call("store_needs_match",storeInput("catalogVersion" to catalogInfo?.optString("version")))==true)runAll()
        }
    }
    private suspend fun syncOnce() {
        val catalogVersion=catalogInfo?.optString("version")
        repeat(3) {
            // Pull first: a write must be based on the cloud's current revision.
            val list=JSONArray(cloud.list().map{json("record" to it.record,"revision" to it.revision)})
            val wanted=Core.arr("store_sync_wanted",storeInput("records" to list))
            if(wanted.length()>0){
                var changed=false
                for(record in cloud.read((0 until wanted.length()).map{wanted.getString(it)})){
                    val applied=withContext(Dispatchers.Default){Core.obj("store_sync_apply",storeInput("record" to record.record,"revision" to record.revision,"ciphertext" to record.ciphertext,"catalogVersion" to catalogVersion))}
                    if(applied.optBoolean("changed"))changed=true
                    if(applied.optBoolean("replacedLocal"))notice="Your DNA file was replaced by one imported on another device."
                }
                if(changed){metadata=Core.obj("store_metadata",storeInput());restoreCustomization(Core.obj("store_customization",storeInput()));refreshResults();refreshDashboard()}
            }
            var conflict=false
            for(out in withContext(Dispatchers.Default){Core.arr("store_sync_outgoing",storeInput())}.objects()){
                try {
                    val revision=cloud.write(out.getString("record"),out.getLong("baseRevision"),out.getString("ciphertext"))
                    Core.call("store_sync_pushed",storeInput("record" to out.getString("record"),"revision" to revision,"version" to out.getLong("version"),"hash" to out.getString("hash")))
                } catch(_:SyncConflict){conflict=true}
            }
            if(!conflict)return
        }
        error("Another device keeps changing your data; sync will retry")
    }

    fun run(label: String, chatActionOnFailure: String? = null, block: suspend () -> Unit) = runScoped(label,TaskKind.OTHER,chatActionOnFailure,block)
    internal fun runScoped(label: String, kind: TaskKind, chatActionOnFailure: String? = null, block: suspend () -> Unit) {
        if (busy) return
        taskKind=kind
        task = viewModelScope.launch {
            busy=true; status=label; error=null; notice=null; progress=null; accessNeeded=null;chatRetryAction=null
            // Every change is already written to the encrypted store, so nothing remains to save afterwards.
            try { block(); status="Complete" }
            catch (cancelled: CancellationException) { status="Cancelled"; throw cancelled }
            catch (e: Exception) { error=e.message ?: "Operation failed";chatRetryAction=chatActionOnFailure }
            finally { busy=false; progress=null;taskKind=TaskKind.OTHER }
        }
    }
    fun cancel() { task?.cancel() }
    val cancellable get()=task?.isActive==true&&!status.startsWith("Cancelled")
    private fun checkedBackend(): String {
        val uri=Uri.parse(backend)
        require(uri.scheme=="https" || (BuildConfig.DEBUG && uri.scheme=="http" && uri.host in listOf("localhost","127.0.0.1","10.0.2.2"))) { "Use an HTTPS backend (debug builds also allow the local emulator host)." }
        require(uri.userInfo==null && uri.query==null && uri.fragment==null) { "Backend must be an origin without credentials, query or fragment." }
        return backend.trimEnd('/')
    }
    suspend fun api(path: String, body: JSONObject? = null): JSONObject {
        val origin=checkedBackend()
        return request(origin+path,body)
    }
    private suspend fun request(url: String, body: JSONObject?, bearer: String = "", origin: String? = null): JSONObject = suspendCancellableCoroutine { continuation ->
        val builder=Request.Builder().url(url).header("Accept","application/json")
        if (bearer.isNotEmpty()) builder.header("Authorization","Bearer $bearer")
        if (origin!=null) builder.header("Origin",origin)
        if (body!=null) builder.post(body.toString().toRequestBody("application/json".toMediaType()))
        val call=http.newCall(builder.build())
        continuation.invokeOnCancellation { call.cancel() }
        call.enqueue(object: Callback {
            override fun onFailure(call: Call, exception: IOException) { if(continuation.isActive) continuation.resumeWithException(exception) }
            override fun onResponse(call: Call, response: Response) {
                try {
                    val data=response.use {
                        if(it.code==429) throw RateLimited()
                        if(!it.isSuccessful) throw IllegalStateException("Request failed (HTTP ${it.code}). Check your connection and AI provider settings.")
                        JSONObject(it.body?.string().orEmpty())
                    }
                    if(continuation.isActive) continuation.resume(data)
                } catch(exception: Exception) { if(continuation.isActive) continuation.resumeWithException(exception) }
            }
        })
    }
    fun settingsSaved() {
        checkedBackend()
        profileData()
        listOf("backend" to backend,"provider" to provider,"model" to model,"api-key-$provider" to apiKey,"ollama-address" to ollamaAddress,"ollama-port" to ollamaPort).forEach{store.put(it.first,it.second)}
    }
    fun selectProvider(next: String) { try { store.put("api-key-$provider",apiKey);if(provider!=next){cancelAIForSettingsChange();provider=next};apiKey=store.get("api-key-$next") } catch(e:Exception){error="Unable to switch secure provider settings"} }
    fun changeBackend(next: String){if(backend!=next){cancelAIForSettingsChange();if(taskKind==TaskKind.BACKEND_SEARCH)task?.cancel();backend=next}}
    fun changeApiKey(next: String){if(apiKey!=next){cancelAIForSettingsChange();apiKey=next}}
    fun changeModel(next: String){if(model!=next){cancelAIForSettingsChange();model=next}}
    fun changeOllamaAddress(next: String){if(ollamaAddress!=next){cancelAIForSettingsChange();ollamaAddress=next}}
    fun changeOllamaPort(next: String){if(ollamaPort!=next){cancelAIForSettingsChange();ollamaPort=next}}
    fun browse(query: String, trait: String, semantic: Boolean, offset: Int = 0) = runScoped("Loading studies",TaskKind.BACKEND_SEARCH) {
        val params=Uri.Builder().appendQueryParameter("search",query).appendQueryParameter("searchMode",if(semantic)"similarity" else "exact").appendQueryParameter("trait",trait).appendQueryParameter("offset",offset.toString()).appendQueryParameter("limit","50").build().encodedQuery
        val response=api("/api/studies?$params")
        studies=response.getJSONArray("data").objects()
        if(traits.isEmpty()) { val list=api("/api/traits").getJSONArray("traits");traits=(0 until list.length()).map(list::getString) }
    }
    fun showStudy(study: JSONObject) { selectedStudy=study }
    fun loadStudy(id: Int) = runScoped("Loading study",TaskKind.BACKEND_SEARCH) { selectedStudy=api("/api/studies?id=$id").getJSONArray("data").objects().firstOrNull() }
    fun importGenotype(bytes: ByteArray, name: String) = run("Reading DNA locally") { importGenotypeData(bytes, name) }
    suspend fun importGenotypeData(bytes: ByteArray, name: String) {
        require(acceptedDisclaimer) { "Accept the educational-use disclaimer before importing DNA." }
        unlockData()
        val opened=handle()
        metadata=withContext(Dispatchers.Default) { Core.storeImportGenotype(opened,bytes,name) }
        resultCount=0;resultsVersion++;traitNotifications.clear()
        val format=formatNames[metadata.optString("detectedFormat")]?.let{" from $it"}.orEmpty()
        // Matching the bundled catalog takes seconds, so it follows the import directly.
        val matches=runAllData()
        if(matches>0) presentStory(true,true)
        notice="Imported ${metadata.optInt("count").grouped()} variants$format and found ${matches.grouped()} research matches."
    }
    suspend fun refreshResults() {
        resultCount=(Core.call("store_result_count",storeInput()) as Number).toInt();resultsVersion++
        refreshTraitNotifications()
    }
    suspend fun refreshTraitNotifications() {
        if(storeHandle==null){traitNotifications.schedule();return}
        if(!traitNotifications.enabled) { traitNotifications.schedule(); return }
        val day=java.time.LocalDate.now().toEpochDay()
        val candidates=withContext(Dispatchers.Default) { Core.arr("store_notification_candidates",
            storeInput("day" to day,"todayId" to traitNotifications.scheduledStudy(day))) }
        traitNotifications.replaceQueue(candidates)
    }
    fun changeNotificationsEnabled(on: Boolean) {
        notificationsEnabled=on;traitNotifications.setEnabled(on)
        if(on)viewModelScope.launch{runCatching{if(storeHandle!=null)refreshTraitNotifications()}}
    }
    fun testTraitNotification() {
        notice=if(traitNotifications.scheduleTest())"Test notification scheduled in 15 seconds. Leave Explorer to see it; your normal morning schedule is unchanged."
        else "Enable notifications in system settings and have at least one matched trait before testing."
    }
    fun openTraitNotification(studyId: Int) {
        if(studyId<0)return
        pendingNotificationStudyIds.addLast(studyId)
        processPendingNotifications()
    }
    /** Notification taps unlock and reveal matches. Explain with AI is always a separate user action. */
    private fun processPendingNotifications() {
        if(notificationJob?.isActive==true)return
        if(pendingNotificationStudyIds.isEmpty())return
        notificationJob=viewModelScope.launch {
            try {
                while(pendingNotificationStudyIds.isNotEmpty()){
                    waitForCurrentTask()
                    if(!dataUnlocked){
                        if(!dataVault.exists&&!restorable){notice="Your saved data is not available on this device.";pendingNotificationStudyIds.clear();return@launch}
                        unlockSavedData()
                        waitForCurrentTask()
                        if(!dataUnlocked){pendingNotificationStudyIds.clear();return@launch}
                    }
                    if(pendingNotificationStudyIds.isEmpty())return@launch
                    val id=pendingNotificationStudyIds.removeFirst()
                    val result=resultFor(id)
                    if(result==null){notice="That matched result is no longer available. Run all studies to refresh your matches.";continue}
                    val study=notificationStudy(result,id)
                    selectedStudy=study;commentary="";commentaryStudyId=-1
                }
            } finally {
                notificationJob=null
                if(pendingNotificationStudyIds.isNotEmpty())processPendingNotifications()
            }
        }
    }
    private suspend fun waitForCurrentTask(){
        while(busy||task?.isActive==true){
            val current=task
            if(current?.isActive==true)current.join() else delay(25)
        }
    }
    private fun notificationStudy(result: JSONObject,id: Int)=JSONObject(result.toString()).apply {
        put("id",id);put("disease_trait",optString("traitName"));put("study",optString("studyTitle"))
        put("study_accession",optString("gwasId"));put("strongest_snp_risk_allele",optString("riskAllele"))
        put("or_or_beta",optString("effectSize"));put("p_value",optString("pValue"));put("pvalue_mlog",optString("pValueMlog"))
        put("mapped_gene",optString("mappedGene"));put("initial_sample_size",optString("sampleSize"))
        put("replication_sample_size",optString("replicationSampleSize"));put("snps",optString("matchedSnp"))
    }
    /** Home dashboard payload from the store: per-category match counts and the highlight insight. */
    var dashboard by mutableStateOf<JSONObject?>(null)
        private set
    /** Called after result set changes settle; recomputing mid-run would parse the full result set for nothing. */
    suspend fun refreshDashboard() { dashboard=withContext(Dispatchers.Default) {
        if(storeHandle==null||resultCount==0) null else runCatching{Core.obj("store_preview",storeInput())}.getOrNull()
    } }
    /** AI commentary on one matched result, as in the web's LLMCommentaryModal. */
    var commentary by mutableStateOf("")
    var commentaryStudyId by mutableIntStateOf(-1)
    var explainingStudyId by mutableStateOf<Int?>(null)
        private set
    fun commentary(study: JSONObject) = runScoped("Explaining with AI",TaskKind.AI) {
        explainingStudyId=study.optInt("id")
        try {
            require(shareResultsWithLLM){"Confirm sharing matched results with the selected provider first."}
            requireAccess("Chat")
            val accessions=similarStudies(study.optString("disease_trait"),5000)
            val prompt=withContext(Dispatchers.Default){Core.obj("store_commentary_prompt",storeInput("studyId" to study.optInt("id"),"customization" to ((Core.call("user_context",profileData()) as String)+healthBlock(study.optString("disease_trait"))),"accessions" to accessions))}
            commentaryStudyId=study.optInt("id");commentary=complete(prompt)
        } finally {
            explainingStudyId=null
        }
    }
    /** Prepare a follow-up draft containing this study and its current explanation. */
    fun continueInChat(study: JSONObject){
        val id=study.optInt("id")
        if(commentaryStudyId!=id||commentary.isBlank())return
        val saved=resultFor(id)?:study
        val trait=study.optString("disease_trait").ifBlank{saved.optString("traitName")}
        val title=study.optString("study").ifBlank{saved.optString("studyTitle")}
        val genotype=saved.optString("userGenotype")
        val snp=saved.optString("matchedSnp").ifBlank{saved.optString("snps")}
        val allele=saved.optString("riskAllele").substringAfterLast('-')
        val genotypeContext=if(genotype.isBlank()||snp.isBlank())"" else "I carry $genotype at $snp with reported risk allele $allele. "
        chatDraft="I've just read the AI interpretation of my result for \"$trait\" (study: \"$title\"). $genotypeContext I'd like to discuss this result and ask follow-up questions.\n\nHere is that interpretation:\n\n$commentary\n\nFollow-up question: "
    }

    suspend fun dailyDiscovery(day: Long): JSONObject? = withContext(Dispatchers.Default) {
        if(storeHandle==null) null else runCatching {
            Core.call("store_daily_discovery",storeInput("day" to day,"todayId" to traitNotifications.scheduledStudy(day))) as? JSONObject
        }.getOrNull()
    }

    suspend fun resultsPage(filter: String, direction: String, sort: String, offset: Int, limit: Int=100, topic:String=""): JSONObject=withContext(Dispatchers.Default){
        // Screens can ask while locked; there is nothing to show until the store is open.
        if(storeHandle==null) json("total" to 0,"count" to 0,"rows" to JSONArray())
        else {
            val input=storeInput("topic" to topic,"filter" to filter,"direction" to direction,"sort" to sort,"offset" to offset,"limit" to limit)
            if(topic=="Weekly digest") {
                val sunday=java.time.temporal.TemporalAdjusters.previousOrSame(java.time.DayOfWeek.SUNDAY)
                input.put("week",java.time.LocalDate.now().with(sunday).toEpochDay())
            }
            if (topic == "Notes") input.put("includeNotePreviews",true)
            Core.obj("store_results_page",input)
        }
    }
    var notesVersion by mutableIntStateOf(0)
        private set
    fun note(id:Int):String = if(!dataUnlocked) "" else
        Core.call("store_trait_note",storeInput("studyId" to id)) as String

    fun saveNote(id:Int,body:String):Boolean {
        if(!dataUnlocked) return false
        return try {
            Core.call("store_trait_note",storeInput("studyId" to id,"body" to body))
            notesVersion++
            true
        } catch(e:Exception) { error=e.message; false }
    }

    fun interests():Set<String> {
        val names=Core.arr("store_interests",storeInput())
        return (0 until names.length()).map { names.getString(it) }.toSet()
    }

    fun saveInterests(names:Set<String>) = run("Updating discoveries") {
        Core.call("store_interests",storeInput("topics" to JSONArray(names.toList())))
        resultsVersion++
        refreshTraitNotifications()
        notice="Discovery interests saved on this device."
    }

    var favoritesVersion by mutableIntStateOf(0)
        private set

    fun isFavorite(id:Int) = dataUnlocked && Core.call("store_favorite", storeInput("studyId" to id)) == true

    fun setFavorite(id:Int, save:Boolean) {
        if (!dataUnlocked) return
        try {
            Core.call("store_favorite",storeInput("studyId" to id,"save" to save))
            favoritesVersion++
        } catch (e:Exception) { error=e.message }
    }

    fun resultFor(studyId: Int): JSONObject?=storeHandle?.let{Core.call("store_result",storeInput("studyId" to studyId)) as JSONObject?}
    fun analyze(study: JSONObject) = run("Analyzing on device") {
        require(dataUnlocked && metadata.optInt("count")>0) { "Unlock or import your DNA first." }
        val matches=withContext(Dispatchers.Default) { Core.arr("store_analyze",storeInput("studies" to JSONArray().put(study),"now" to Instant.now().toString())) }
        refreshResults();refreshDashboard();queueSync()
        notice=if(matches.length()==0) "Your DNA has no called genotype for this study's risk variant." else "Match saved to Results."
    }
    /** The catalog snapshot bundled with this release, from assets/catalog.json. */
    val catalogInfo: JSONObject? = runCatching{JSONObject(app.assets.open("catalog.json").bufferedReader().use{it.readText()})}.getOrNull()
    fun runAll() = run("Opening the research catalog") {
        val started=System.currentTimeMillis()
        val matches=runAllData()
        val elapsed=(System.currentTimeMillis()-started)/1000
        notice="Run all finished in ${elapsed/60}:${"%02d".format(elapsed%60)} and saved ${matches.grouped()} matches from research catalog ${catalogInfo?.optString("version").orEmpty()}."
    }
    /** Matches the bundled catalog into the store and returns the number of saved matches. */
    private suspend fun runAllData(): Int {
        require(dataUnlocked && metadata.optInt("count")>0) { "Unlock or import your DNA first." }
        val now=Instant.now().toString()
        val started=System.currentTimeMillis();var refreshed=started
        val timing=RunTiming()
        val opened=handle()
        val catalog=withContext(Dispatchers.Default){Core.catalogOpen(catalogFile().path)}
        val catalogHandle=catalog.getLong("handle");val total=catalog.getInt("rows")
        var processed=0
        try {
            while(true) {
                ensureActiveTask()
                val mark=System.nanoTime()
                val chunk=withContext(Dispatchers.Default){Core.catalogAnalyzeNext(catalogHandle,opened,CATALOG_CHUNK,now)}
                timing.core+=System.nanoTime()-mark
                processed+=chunk.getInt("rows");resultCount=chunk.getInt("saved")
                val elapsed=(System.currentTimeMillis()-started)/1000
                progress=if(total>0)processed.toFloat()/total else null
                status="Analyzed ${processed.grouped()} of ${total.grouped()} studies (${if(total>0)processed*100/total else 0}%) • ${chunk.getInt("saved").grouped()} matches • ${elapsed/60}:${"%02d".format(elapsed%60)} elapsed"
                if(BuildConfig.DEBUG)android.util.Log.d("RunAll",timing.line(processed,System.currentTimeMillis()-started))
                // Matches appear while the run continues; the core drops stale results when a run completes.
                if(System.currentTimeMillis()-refreshed>3000){resultsVersion++;refreshed=System.currentTimeMillis()}
                if(chunk.getBoolean("done"))break
            }
        } finally { Core.catalogClose(catalogHandle) }
        refreshResults();refreshDashboard();queueSync()
        return resultCount
    }
    private suspend fun ensureActiveTask() { currentCoroutineContext().ensureActive() }
    private suspend fun ensureAISharing(){ensureActiveTask();check(shareResultsWithLLM){"Confirm sharing with the selected AI provider first."}}
    // Rust streams the snapshot from a real file, so the asset is copied out of the APK once per catalog version.
    private suspend fun catalogFile()=withContext(Dispatchers.IO){
        val app=getApplication<Application>()
        val dir=java.io.File(app.noBackupFilesDir,"catalog").apply{mkdirs()}
        val file=java.io.File(dir,"${catalogInfo?.optString("version")?:"bundled"}.zst")
        if(!file.exists()){
            val part=java.io.File(dir,file.name+".part")
            app.assets.open("catalog.zst").use{input->part.outputStream().use{input.copyTo(it)}}
            check(part.renameTo(file)){"Unable to prepare the research catalog."}
        }
        dir.listFiles()?.filter{it!=file}?.forEach{it.delete()}
        file
    }
    fun clear(){lockData()}
    fun exportResults(): String = Core.call("store_export",storeInput()) as String
    fun importResults(content: String, name: String) = run("Importing results") { importResultsData(content, name) }
    suspend fun importResultsData(content: String, name: String) {
        unlockData()
        withContext(Dispatchers.Default){Core.call("store_import_results",storeInput("content" to content,"fileName" to name,"now" to Instant.now().toString()))}
        refreshResults();refreshDashboard();queueSync()
        if(resultCount>0) presentStory(true,true)
    }
    /** Deletes this device's data. The cloud copy stays, so this device or another can restore it. */
    fun deleteVault()=run("Deleting saved data"){
        lockJob?.join();syncJob?.cancelAndJoin();customizationJob?.cancelAndJoin()
        storeHandle?.let{dataVault.lock(it)};traitNotifications.clear();dataVault.delete();wipeMemory();storageMessage="Local saved data deleted."
        restorable=syncEnabled||runCatching{syncKeys.get()!=null}.getOrDefault(false)
    }
    val billing = PlayBilling(app, viewModelScope)
    /** Debug builds only: treat this device as Premium to test premium features without a purchase. */
    var debugPremium by mutableStateOf(BuildConfig.DEBUG && store.get("debug-premium")=="true")
        private set
    fun changeDebugPremium(on: Boolean){ if(!BuildConfig.DEBUG)return; store.put("debug-premium",on.toString());debugPremium=on }
    /** Premium from Google Play, or the debug override. Release builds always use Google Play alone. */
    val premiumActive get()=billing.premium || (BuildConfig.DEBUG && debugPremium)
    override fun onCleared() { syncJob?.cancel();billing.close(); storeHandle?.let{Core.storeClose(it)}; super.onCleared() }
    /** Premium status and report passes come from Google Play; Monadic DNA keeps no purchase records. Returns the pass to use, if any. */
    private suspend fun requireAccess(kind: String): String? {
        if(Core.obj("feature_access",json("kind" to kind)).getBoolean("allowed"))return null
        // If Google Play can't be reached, fall back to the last status read from it.
        runCatching{billing.current()}
        val access=Core.obj("feature_access",json("kind" to kind,"activeSubscription" to premiumActive))
        if(access.getBoolean("allowed"))return null
        if(access.isNull("reportType")){accessNeeded="premium";error("Research is part of Premium. It looks at your question from 10 angles and writes a detailed answer. Regular chat is free.")}
        val type=access.getString("reportType")
        if(billing.passes[type]==null){accessNeeded="premium";error("The $kind report is part of Premium. Subscribe, or buy a pass for this report, in Account.")}
        return type
    }
    private fun llmConfig()=json("provider" to provider,"model" to model,"huggingfaceApiKey" to apiKey,"ollamaAddress" to ollamaAddress,"ollamaPort" to (ollamaPort.toIntOrNull()?:11434))
    fun resolvedAIConfig()=Core.obj("llm_config",llmConfig())
    private suspend fun nilaiAuthorization(endpoint: String): String {
        val serverKey=suspendCancellableCoroutine<String>{continuation->
            val call=http.newCall(Request.Builder().url("$endpoint/public_key").build())
            continuation.invokeOnCancellation{call.cancel()}
            call.enqueue(object: Callback {
                override fun onFailure(call: Call, exception: IOException) { if(continuation.isActive)continuation.resumeWithException(exception) }
                override fun onResponse(call: Call, response: Response) {
                    try {
                        val key=response.use{check(it.isSuccessful){"Unable to retrieve nilAI public key"};it.body!!.string().trim()}
                        if(continuation.isActive)continuation.resume(key)
                    } catch(exception: Exception) { if(continuation.isActive)continuation.resumeWithException(exception) }
                }
            })
        }
        val pair=if(apiKey.isNotBlank())json("privateKey" to apiKey)else Core.obj("nilai_keypair",json("entropy" to DeviceStore.entropy(32)))
        val input=json("privateKey" to pair.getString("privateKey"),"serverKey" to serverKey,"nonce" to DeviceStore.entropy(16),"rootNonce" to DeviceStore.entropy(16),"now" to (System.currentTimeMillis()/1000))
        if(apiKey.isBlank()){
            // As on the web, the backend delegates one use to a fresh device key.
            // Only the public key visits the backend; genetic prompts go directly to nilAI.
            val response=api("/api/nilai-delegation",json("delegationRequest" to json("public_key" to pair.getString("publicKey"))))
            input.put("delegation",response.getJSONObject("delegationToken").getString("delegation_token"))
        }
        return Core.call("nilai_invocation",input) as String
    }
    /** Runs a prompt built by the core, which carries its own token and temperature limits. */
    private suspend fun complete(prompt: JSONObject): String=complete(prompt.getJSONArray("messages"),json("max_tokens" to prompt.optInt("maxTokens"),"temperature" to prompt.optDouble("temperature")).also{o->prompt.optString("reasoningEffort").takeIf{it.isNotEmpty()}?.let{o.put("reasoning_effort",it)}})
    private class RateLimited: Exception("The AI provider is busy. Please wait a moment, then try again.")
    /** Each provider call, including rate-limit retries, has a deadline beyond measured nilAI and local-model latencies. */
    private suspend fun complete(messages: JSONArray, options: JSONObject=JSONObject()): String =
        withTimeoutOrNull(120_000L) {
            for(wait in listOf(2_000L,5_000L,10_000L)) {
                try { return@withTimeoutOrNull completeOnce(messages,options) } catch(_:RateLimited) { status="The AI provider is busy; retrying shortly…";delay(wait) }
            }
            completeOnce(messages,options)
        } ?: throw IllegalStateException("The AI provider did not respond within two minutes. Check your connection or provider settings, then try again.")
    /** Streaming completion, as on the web: OpenAI SSE for nilAI/HuggingFace, NDJSON for Ollama. Each delta is handed to the UI. */
    private suspend fun streamComplete(prompt: JSONObject, onDelta: (String)->Unit): String =
        streamComplete(prompt.getJSONArray("messages"),json("max_tokens" to prompt.optInt("maxTokens"),"temperature" to prompt.optDouble("temperature")).also{o->prompt.optString("reasoningEffort").takeIf{it.isNotEmpty()}?.let{o.put("reasoning_effort",it)}},onDelta)
    private suspend fun streamComplete(messages: JSONArray, options: JSONObject, onDelta: (String)->Unit): String {
        val answer=StringBuilder()
        withTimeoutOrNull(120_000L) {
            for(wait in listOf(2_000L,5_000L,10_000L)) {
                try { streamOnce(messages,options){d->answer.append(d);onDelta(d)};return@withTimeoutOrNull } catch(_:RateLimited) { status="The AI provider is busy; retrying shortly…";delay(wait) }
            }
            streamOnce(messages,options){d->answer.append(d);onDelta(d)}
        } ?: throw IllegalStateException("The AI provider did not respond within two minutes. Check your connection or provider settings, then try again.")
        return answer.toString()
    }
    private suspend fun streamOnce(messages: JSONArray, options: JSONObject, onDelta: (String)->Unit) = withContext(Dispatchers.IO) {
        ensureAISharing()
        val config=Core.obj("llm_config",llmConfig());val endpoint=config.getString("endpoint").trimEnd('/')
        val resolvedProvider=config.getString("provider");val ollama=resolvedProvider=="ollama"
        if(resolvedProvider=="huggingface")require(apiKey.isNotBlank()){"Enter your provider API key in Settings. Keys stay on this device."}
        var msgs=messages
        val body=if(ollama){
            val ollamaMessages=JSONArray()
            for(i in 0 until messages.length()){
                val msg=messages.getJSONObject(i);val content=msg.opt("content")
                if(content is JSONArray){
                    val parts=(0 until content.length()).map{content.getJSONObject(it)}
                    ollamaMessages.put(json("role" to msg.getString("role"),
                        "content" to parts.filter{it.optString("type")=="text"}.joinToString("\n"){it.getString("text")},
                        "images" to JSONArray(parts.filter{it.optString("type")=="image_url"}.map{it.getJSONObject("image_url").getString("url").substringAfter("base64,")})))
                } else ollamaMessages.put(msg)
            }
            json("model" to config.getString("identifier"),"messages" to ollamaMessages,"stream" to true,"options" to json("temperature" to options.opt("temperature"),"num_predict" to options.opt("max_tokens")))
        } else json("model" to config.getString("identifier"),"messages" to msgs,"stream" to true).also{b->for(key in options.keys())b.put(key,options.get(key))}
        val bearer=if(resolvedProvider=="nilai")nilaiAuthorization(endpoint)else apiKey
        ensureAISharing()
        val builder=Request.Builder().url(if(ollama)"$endpoint/api/chat" else "$endpoint/chat/completions").header("Accept","text/event-stream").post(body.toString().toRequestBody("application/json".toMediaType()))
        if(bearer.isNotEmpty())builder.header("Authorization","Bearer $bearer")
        val call=http.newCall(builder.build())
        suspendCancellableCoroutine<Unit>{continuation->
            continuation.invokeOnCancellation{call.cancel()}
            call.enqueue(object: Callback {
                override fun onFailure(call: Call, exception: IOException) { if(continuation.isActive)continuation.resumeWithException(exception) }
                override fun onResponse(call: Call, response: Response) {
                    try {
                        response.use {
                            if(it.code==429)throw RateLimited()
                            if(!it.isSuccessful)throw IllegalStateException("Request failed (HTTP ${it.code}). Check your connection and AI provider settings.")
                            val source=it.body?.source()
                            while(source!=null && continuation.isActive && !source.exhausted()){
                                val line=source.readUtf8Line()?:break
                                val payload=if(line.startsWith("data:"))line.removePrefix("data:").trim()else if(ollama)line else continue
                                if(payload.isEmpty()||payload=="[DONE]")continue
                                val chunk=runCatching{JSONObject(payload)}.getOrNull()?:continue
                                val delta=if(ollama)chunk.optJSONObject("message")?.optString("content").orEmpty()
                                    else chunk.optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("delta")?.optString("content").orEmpty()
                                if(delta.isNotEmpty() && continuation.isActive)onDelta(delta)
                            }
                        }
                        if(continuation.isActive)continuation.resume(Unit)
                    } catch(exception: Exception) { if(continuation.isActive)continuation.resumeWithException(exception) }
                }
            }
            )
        }
    }
    private suspend fun completeOnce(messages: JSONArray, options: JSONObject): String {
        ensureAISharing()
        val config=Core.obj("llm_config",llmConfig());val endpoint=config.getString("endpoint").trimEnd('/')
        val resolvedProvider=config.getString("provider")
        if(resolvedProvider=="huggingface")require(apiKey.isNotBlank()){"Enter your provider API key in Settings. Keys stay on this device."}
        if(resolvedProvider=="ollama"){
            // Ollama takes images as a per-message base64 array rather than OpenAI content parts.
            val ollamaMessages=JSONArray()
            for(i in 0 until messages.length()){
                val msg=messages.getJSONObject(i);val content=msg.opt("content")
                if(content is JSONArray){
                    val parts=(0 until content.length()).map{content.getJSONObject(it)}
                    ollamaMessages.put(json("role" to msg.getString("role"),
                        "content" to parts.filter{it.optString("type")=="text"}.joinToString("\n"){it.getString("text")},
                        "images" to JSONArray(parts.filter{it.optString("type")=="image_url"}.map{it.getJSONObject("image_url").getString("url").substringAfter("base64,")})))
                } else ollamaMessages.put(msg)
            }
            val data=request("$endpoint/api/chat",json("model" to config.getString("identifier"),"messages" to ollamaMessages,"stream" to false,"options" to json("temperature" to options.opt("temperature"),"num_predict" to options.opt("max_tokens"))))
            return data.getJSONObject("message").getString("content")
        }
        val bearer=if(resolvedProvider=="nilai")nilaiAuthorization(endpoint)else apiKey
        ensureAISharing()
        val body=json("model" to config.getString("identifier"),"messages" to messages,"stream" to false)
        for(key in options.keys())body.put(key,options.get(key))
        val response=request("$endpoint/chat/completions",body,bearer)
        return response.getJSONArray("choices").getJSONObject(0).getJSONObject("message").getString("content")
    }
    private suspend fun reportPrompt(kind: String)=withContext(Dispatchers.Default){
        Core.obj("store_report_prompt",storeInput("kind" to kind,"customization" to profileData(),"context" to (profile+healthBlock(kind)))).getJSONArray("messages")
    }
    /** A chat attachment: images go to the provider as vision content; text documents are inlined into the question. */
    data class ChatAttachment(val name: String, val mime: String, val data: ByteArray){val isImage get()=mime.startsWith("image/")}
    val chatAttachments=mutableStateListOf<ChatAttachment>()
    fun attachChat(name: String, mime: String, data: ByteArray){
        require(chatAttachments.size<6){"Up to 6 attachments per question."}
        require(data.size<=8*1024*1024){"Attachments are limited to 8 MB."}
        chatAttachments.add(ChatAttachment(name,mime,data))
    }

    /** Clears the current conversation so the user can start a new one. Saved transcripts are untouched. */
    fun newChat(){
        messages.clear();researchAngles.clear();chatSources.clear();chatContextUsed="";chatFollowups=emptyList();chatAttachments.clear()
        chatRetryAction=null;accessNeeded=null;error=null
        viewModelScope.launch{persistWork()}
    }
    /** `onSent` runs once a reply has arrived, so a failed send keeps the user's question. */
    fun sendChat(message: String, onSent: ()->Unit={}) = runScoped("Asking selected provider",TaskKind.AI,chatActionOnFailure="chat") {
        require(shareResultsWithLLM){"Confirm sharing matched results with the selected provider first."}
        require(message.isNotBlank()||chatAttachments.isNotEmpty()){"Enter a message"}
        requireAccess("Chat")
        val images=chatAttachments.filter{it.isImage};val docs=chatAttachments.filter{!it.isImage}
        var question=message
        docs.forEach{doc->question+="\n\nAttached document \"${doc.name}\":\n```\n${String(doc.data).take(20000)}\n```"}
        val first=messages.isEmpty()
        // As on the web, the first question includes the user's 500 most relevant results; follow-ups use the conversation.
        // Attachment text guides retrieval too, so a lipid report pulls lipid studies rather than generic question words.
        val accessions=if(first){status="Finding your most relevant results…";similarStudies(question,5000)}else JSONArray()
        status="Asking ${resolvedAIConfig().getString("displayName")}…"
        val history=JSONArray(messages.map{json("role" to it.first,"content" to it.second)})
        val summaryText=(Core.call("user_context",profileData()) as String)+healthBlock(message)
        val prompt=withContext(Dispatchers.Default){Core.obj("store_chat_prompt",storeInput("query" to question,"llmDescription" to Core.call("llm_description",llmConfig()),"summary" to summaryText,"accessions" to accessions,"history" to history))}
        if(first){chatContextUsed=summaryText.trim();chatSources[1]=(0 until (prompt.optJSONArray("usedResults")?.length()?:0)).map{prompt.getJSONArray("usedResults").getJSONObject(it)}}
        // Vision content: the last user message becomes an OpenAI-style parts array, which nilAI's multimodal model accepts.
        if(images.isNotEmpty()){
            val arr=prompt.getJSONArray("messages")
            for(i in arr.length()-1 downTo 0){
                val msg=arr.getJSONObject(i)
                if(msg.getString("role")=="user"){
                    val parts=JSONArray().put(json("type" to "text","text" to msg.getString("content")))
                    images.forEach{img->parts.put(json("type" to "image_url","image_url" to json("url" to "data:${img.mime};base64,${android.util.Base64.encodeToString(img.data,android.util.Base64.NO_WRAP)}")))}
                    msg.put("content",parts);break
                }
            }
        }
        val names=chatAttachments.map{it.name}
        val shown=if(names.isEmpty())message else (message+"\nAttached: "+names.joinToString(", ")).trim()
        chatAttachments.clear()
        messages.add("user" to shown)
        // Stream the answer in place, as on the web; fall back to a single response if the provider returns nothing streamed.
        messages.add("assistant" to "")
        val answerIndex=messages.lastIndex
        var content=try {
            streamComplete(prompt){delta->messages[answerIndex]="assistant" to (messages[answerIndex].second+delta)}
        } catch(e:CancellationException){throw e} catch(e:Exception){
            if(messages[answerIndex].second.isEmpty())"" else throw e
        }
        if(content.isBlank())content=complete(prompt)
        val reply=Core.obj("research_extract",json("content" to content))
        // The core strips the trailing follow-up questions from the answer; they render as chips only.
        messages[answerIndex]="assistant" to reply.getString("answer")
        chatFollowups=(0 until reply.getJSONArray("questions").length()).map{reply.getJSONArray("questions").getString(it)}
        persistWork()
        onSent()
    }
    /**
     * Research in Chat (premium): the shared core's multi-angle pipeline, identical to the web. For each angle,
     * the stateless /api/similar-studies search ranks studies; matching the user's results happens on device.
     */
    /** Studies most similar to the text, from the stateless semantic search; empty when unavailable. */
    private suspend fun similarStudies(text: String, limit: Int): JSONArray {
        ensureAISharing()
        val found=try{api("/api/similar-studies",json("query" to text,"limit" to limit)).getJSONArray("studies")}
            catch(e:CancellationException){throw e}
            catch(_:Exception){JSONArray()}
        ensureAISharing()
        return JSONArray((0 until found.length()).map{found.getJSONObject(it).optString("study_accession")})
    }
    fun research(question: String, onSent: ()->Unit={}) = runScoped("Researching",TaskKind.AI,chatActionOnFailure="research") {
        require(shareResultsWithLLM){"Confirm sharing matched results with the selected provider first."}
        require(question.isNotBlank()){"Enter a question"}
        require(resultCount>0){"Add your DNA file first so there are matches to research."}
        requireAccess("Research")
        val customization=(Core.call("user_context",profileData()) as String)+healthBlock(question)
        val description=Core.call("llm_description",llmConfig()) as String
        status="Finding research angles…"
        val keywordPrompt=Core.obj("research_keywords_prompt",json("query" to question,"customization" to customization))
        val keywords=Core.arr("research_parse_keywords",json("content" to complete(keywordPrompt),"query" to question))
        val analyses=JSONArray();val angles=mutableListOf<Pair<String,Int>>()
        for(i in 0 until keywords.length()){
            ensureActiveTask()
            val keyword=keywords.getString(i)
            status="Angle ${i+1} of ${keywords.length()}: $keyword"
            progress=i.toFloat()/(keywords.length()+1)
            val accessions=similarStudies(keyword,1000)
            val prompt=withContext(Dispatchers.Default){Core.obj("store_research_angle_prompt",storeInput("query" to question,"keyword" to keyword,"customization" to customization,"llmDescription" to description,"accessions" to accessions))}
            val count=prompt.getInt("resultsCount")
            // Sequential, as on the web, to stay within nilAI's rate limits.
            val analysis=if(count==0)"No relevant findings for this angle." else complete(prompt)
            analyses.put(json("keyword" to keyword,"analysis" to analysis,"resultsCount" to count));angles.add(keyword to count)
        }
        status="Writing your answer…";progress=keywords.length().toFloat()/(keywords.length()+1)
        val reply=Core.obj("research_extract",json("content" to complete(Core.obj("research_synthesis_prompt",json("query" to question,"customization" to customization,"llmDescription" to description,"totalResults" to resultCount,"analyses" to analyses)))))
        messages.add("user" to question);messages.add("assistant" to reply.getString("answer"))
        researchAngles[messages.size-1]=angles
        chatFollowups=(0 until reply.getJSONArray("questions").length()).map{reply.getJSONArray("questions").getString(it)}
        persistWork()
        onSent()
    }
    var story by mutableStateOf<JSONObject?>(null)
    var storyIntro by mutableStateOf(false)
        private set

    private suspend fun presentStory(intro:Boolean,automatic:Boolean=false) {
        val input=storeInput()
        val key=storeInput("key" to "intro_seen")
        val identity=metadata.optString("fileHash").ifBlank { "imported" }
        if(automatic && Core.call("store_get_value",key)==identity) return
        val book=withContext(Dispatchers.Default){Core.obj("store_story",input)}
        if(book.getJSONArray("first").length()==0) {
            if(!automatic) notice="There aren’t enough well-supported matches for an illustrated story yet."
            return
        }
        if(automatic) Core.call("store_set_value",key.put("value",identity))
        storyIntro=intro
        story=book
    }

    fun openStory(intro:Boolean=false)=run("Gathering your discoveries") {
        if(!dataUnlocked) unlockData()
        presentStory(intro)
    }

    private var storyTask:Job?=null
    fun closeStory() {
        storyTask?.cancel()
        storyTask=null
        story=null
    }

    fun writeStory() {
        if (busy) return
        runScoped("Writing chapter openings",TaskKind.AI) {
            val book=story ?: return@runScoped
            check(premiumActive && shareResultsWithLLM){"Premium and AI sharing are required."}
            val response=complete(Core.obj("story_prompt",book))
            ensureActiveTask()
            if(story!==book || !shareResultsWithLLM || !premiumActive) return@runScoped
            story=Core.obj("store_story_save",storeInput("key" to book.getString("key"),"response" to response))
        }
        storyTask=task
    }

    fun generateReport(kind: String) = runScoped("Generating $kind report",TaskKind.AI) {
        require(shareResultsWithLLM){"Confirm sharing matched results with the selected provider first."}
        require(resultCount>0){ "Add your DNA file first so there are matches to report on." }
        val token=requireAccess(kind)?.let{type->
            checkNotNull(billing.passes[type]){"No report pass is available"}.purchaseToken
        }
        if(token!=null){
            val raw=Core.call("store_get_value",storeInput("key" to "pending_report:$kind")) as? String
            val pending=raw?.takeIf{it.isNotEmpty()}?.let{JSONObject(it)}
            if(pending!=null && pending.optString("token")==token && pending.optString("kind")==kind){
                val questions=pending.getJSONArray("questions")
                finishReport(kind,pending.getString("report"),(0 until questions.length()).map{questions.getString(it)},token)
                return@runScoped
            }
        }
        if(kind!="Overview") {
            val prompt=reportPrompt(kind)
            val parsed=Core.obj("extract_report",complete(prompt))
            val questions=(0 until parsed.getJSONArray("questions").length()).map{parsed.getJSONArray("questions").getString(it)}
            finishReport(kind,parsed.getString("report"),questions,token)
            return@runScoped
        }
        // Groups arrive formatted from the store, so the full result set never reaches Kotlin.
        val groups=withContext(Dispatchers.Default){Core.arr("store_report_groups",storeInput("groups" to ((resultCount+249)/250)))}
        val summaries=mutableListOf<String>()
        val userContext=(Core.call("user_context",profileData()) as String)+"\n"+profile+healthBlock("Overview")
        for(i in 0 until groups.length()){
            ensureActiveTask();status="Analyzing report group ${i+1}/${groups.length()}"
            val batch=groups.getJSONObject(i)
            val prompt=Core.call("render_prompt",json("name" to "generateMapPrompt","values" to json("groupNumber" to (i+1),"totalGroups" to groups.length(),"resultsInGroup" to batch.getInt("count"),"totalResults" to resultCount,"compactResults" to batch.getString("text"),"userContext" to userContext))) as String
            summaries.add(complete(JSONArray().put(json("role" to "user","content" to prompt))))
        }
        val reduce=Core.call("render_prompt",json("name" to "generateReducePrompt","values" to json("groupSummaries" to JSONArray(summaries),"userContext" to userContext))) as String
        finishReport(kind,complete(JSONArray().put(json("role" to "user","content" to reduce))),emptyList(),token)
    }

}

fun Int.grouped():String=String.format(java.util.Locale.getDefault(),"%,d",this)

private val formatNames=mapOf("23andme" to "23andMe","ancestrydna" to "AncestryDNA","myheritage" to "MyHeritage","ftdna" to "FamilyTreeDNA","livingdna" to "LivingDNA","mapmygenome" to "Mapmygenome","monadic" to "Monadic DNA")

// Debug instrumentation for Run All: cumulative nanoseconds spent matching in Rust.
private class RunTiming { var core=0L
    fun line(processed:Int,elapsed:Long)="studies=$processed elapsed=${elapsed}ms rust=${core/1_000_000}ms"
}

// Rows per Run all chunk: large enough to use the Rust thread pool, small enough for prompt progress and Cancel.
private const val CATALOG_CHUNK=50000
