package com.monadicdna.explorer

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import kotlinx.coroutines.delay
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.util.concurrent.TimeUnit
import java.util.UUID

class StudyAnalysisTest {
    @get:Rule val activity=createAndroidComposeRule<MainActivity>()
    private fun newModel(name: String)=ExplorerModel(activity.activity.application,SecureDataVault(activity.activity,TestVaultProtector(),File(activity.activity.cacheDir,"$name-${UUID.randomUUID()}")),TestSyncKeys()).apply {
        authenticate={}
        store.put("sync-on","")
        revokeAISharing()
    }
    private fun matchingStudy()=json("id" to 123,"study_accession" to "GCST1","disease_trait" to "Test trait","study" to "Test study","snps" to "rs1 rs2","strongest_snp_risk_allele" to "rs1-A","or_or_beta" to "1.2","ci_text" to "[1.1-1.3]")
    private fun prepareMatch(model: ExplorerModel){
        model.run("Preparing test vault") {
            model.unlockData()
            model.metadata=Core.storeImportGenotype(model.storeHandle!!,"# 23andMe\nrs1 1 100 AG\n".toByteArray(),"test.txt")
        }
    }

    @Test fun singleStudyNoticeUsesCurrentMatchNotAnUnrelatedSavedRow() {
        lateinit var model:ExplorerModel
        activity.runOnUiThread {
            model=ExplorerModel(activity.activity.application,SecureDataVault(activity.activity,TestVaultProtector(),File(activity.activity.cacheDir,"study-${UUID.randomUUID()}")),TestSyncKeys())
            model.authenticate={}
            model.run("Preparing test vault") {
                model.unlockData()
                model.metadata=Core.storeImportGenotype(model.storeHandle!!,"# 23andMe\nrs1 1 100 AG\n".toByteArray(),"test.txt")
            }
        }
        activity.waitUntil(10_000){!model.busy}
        assertNull(model.error)
        fun study(accession:String, risk:String)=json("id" to 123,"study_accession" to accession,"disease_trait" to "Test trait","study" to "Test study","snps" to "rs1 rs2","strongest_snp_risk_allele" to risk,"or_or_beta" to "1.2","ci_text" to "[1.1-1.3]")
        val matching=study("GCST1","rs1-A")
        activity.runOnUiThread { model.analyze(matching) }
        activity.waitUntil(10_000){!model.busy}
        activity.runOnUiThread {
            assertNull(model.error)
            assertEquals("Match saved to Results.",model.notice)
            assertEquals("GCST1",model.resultFor(123)!!.getString("gwasId"))
            model.analyze(study("GCST2","rs2-G"))
        }
        activity.waitUntil(10_000){!model.busy}
        activity.runOnUiThread {
            assertNull(model.error)
            assertEquals("Your DNA has no called genotype for this study's risk variant.",model.notice)
            assertEquals("GCST1",model.resultFor(123)!!.getString("gwasId"))
            model.analyze(study("GCST1","rs2-G"))
        }
        activity.waitUntil(10_000){!model.busy}
        activity.runOnUiThread {
            assertNull(model.error)
            assertEquals("Your DNA has no called genotype for this study's risk variant.",model.notice)
            assertNull(model.resultFor(123))
            model.clear()
        }
        activity.waitUntil(10_000){!model.dataUnlocked && !model.locking}
    }

    @Test fun notificationTapUnlocksMatchedTraitWithoutStartingAI(){
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setBody("""{"studies":[]}"""))
            server.enqueue(MockResponse().setBody("""{"message":{"content":"This is a research association."}}"""))
            server.start()
            val endpoint=server.url("/").toString().trimEnd('/')
            lateinit var model:ExplorerModel
            var originalBackend="";var originalProvider="";var originalModel="";var originalKey=""
            var originalAddress="";var originalPort=""
            activity.runOnUiThread {
                model=newModel("notification")
                originalBackend=model.backend;originalProvider=model.provider;originalModel=model.model;originalKey=model.apiKey
                originalAddress=model.ollamaAddress;originalPort=model.ollamaPort
                model.changeBackend(endpoint)
                model.selectProvider("ollama");model.changeOllamaAddress("127.0.0.1");model.changeOllamaPort(server.port.toString())
                prepareMatch(model)
            }
            try {
                activity.waitUntil(10_000){!model.busy}
                assertNull(model.error)
                activity.runOnUiThread { model.analyze(matchingStudy()) }
                activity.waitUntil(10_000){!model.busy}
                assertNull(model.error)
                activity.runOnUiThread {
                    model.grantAISharing()
                    model.lockData()
                }
                activity.waitUntil(10_000){!model.dataUnlocked&&!model.locking}
                activity.runOnUiThread { model.openTraitNotification(123) }
                try{activity.waitUntil(15_000){model.dataUnlocked&&model.selectedStudy!=null&&!model.busy}}
                catch(error:Throwable){throw AssertionError("Unlock=${model.dataUnlocked}, busy=${model.busy}, status=${model.status}, study=${model.selectedStudy?.optInt("id")}, error=${model.error}, notice=${model.notice}",error)}
                assertEquals("Test trait",model.selectedStudy!!.getString("disease_trait"))
                assertEquals(123,model.selectedStudy!!.getInt("id"))
                assertNotNull(model.resultFor(123))
                assertTrue(model.shareResultsWithLLM)
                assertEquals("",model.commentary)
                assertEquals(-1,model.commentaryStudyId)
                assertEquals(0,server.requestCount)
                // This is the explicit action performed by Explain with AI.
                activity.runOnUiThread { model.commentary(model.selectedStudy!!) }
                val retrieval=server.takeRequest(10,TimeUnit.SECONDS)
                val aiRequest=server.takeRequest(10,TimeUnit.SECONDS)
                assertEquals("/api/similar-studies",retrieval?.path)
                assertEquals("/api/chat",aiRequest?.path)
                activity.waitUntil(15_000){!model.busy&&model.commentary=="This is a research association."}
                assertEquals(123,model.commentaryStudyId)
                assertNull(model.error)
            } finally {
                activity.runOnUiThread {
                    model.revokeAISharing();model.changeBackend(originalBackend);model.selectProvider(originalProvider)
                    model.changeModel(originalModel);model.changeApiKey(originalKey);model.changeOllamaAddress(originalAddress);model.changeOllamaPort(originalPort)
                    model.clear()
                }
                activity.waitUntil(10_000){!model.dataUnlocked&&!model.locking}
            }
        }
    }

    @Test fun notificationAuthenticationFailureKeepsDataLocked(){
        lateinit var model:ExplorerModel
        var failAuthentication=false
        activity.runOnUiThread {
            model=newModel("notification-auth")
            model.authenticate={if(failAuthentication)throw IllegalStateException("Authentication cancelled.")}
            prepareMatch(model)
        }
        activity.waitUntil(10_000){!model.busy}
        activity.runOnUiThread { model.analyze(matchingStudy()) }
        activity.waitUntil(10_000){!model.busy}
        activity.runOnUiThread { model.lockData() }
        activity.waitUntil(10_000){!model.dataUnlocked&&!model.locking}
        activity.runOnUiThread { failAuthentication=true;model.openTraitNotification(123) }
        activity.waitUntil(10_000){!model.busy&&model.error!=null}
        assertFalse(model.dataUnlocked)
        assertNull(model.selectedStudy)
        assertTrue(model.error.orEmpty().contains("Authentication cancelled"))
        activity.runOnUiThread { model.revokeAISharing();model.clear() }
        activity.waitUntil(10_000){!model.dataUnlocked&&!model.locking}
    }

    @Test fun notificationWaitsForBusyTaskAndReportsMissingMatch(){
        lateinit var model:ExplorerModel
        activity.runOnUiThread {
            model=newModel("notification-stale")
            prepareMatch(model)
        }
        activity.waitUntil(10_000){!model.busy}
        activity.runOnUiThread {
            model.run("Existing operation"){delay(150)}
            model.openTraitNotification(999)
        }
        activity.waitUntil(10_000){!model.busy&&model.notice?.contains("no longer available")==true}
        assertNull(model.selectedStudy)
        assertFalse(model.shareResultsWithLLM)
        activity.runOnUiThread { model.clear() }
        activity.waitUntil(10_000){!model.dataUnlocked&&!model.locking}
    }
}