package com.monadicdna.explorer

import androidx.activity.compose.setContent
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runner.notification.RunNotifier
import org.junit.runners.BlockJUnit4ClassRunner
import java.io.File
import java.util.UUID

/** Opt-in real-provider check using anonymous backend delegation and a synthetic fixture. */
@RunWith(LiveProviderRunner::class)
class LiveStudyAnalysisTest {
    @get:Rule val activity=createAndroidComposeRule<MainActivity>()

    @Test fun biologicalAssociationIncludesEverydayMeaningAndMetadataLimits(){
        val endpoint="https://explorer.monadicdna.com"
        lateinit var model:ExplorerModel
            var originalBackend="";var originalProvider="";var originalModel=""
            var originalAddress="";var originalPort=""
            try{
                val studyId=90248470
                // Public study: GCST90248470/PMC9904207. The genotype below is synthetic test input, not a person's data.
                val study=json("id" to studyId,"study_accession" to "GCST90248470","disease_trait" to "MICOS complex subunit MIC10 levels","study" to "Mapping the proteo-genomic convergence of human diseases.","snps" to "rs704","strongest_snp_risk_allele" to "rs704-A","or_or_beta" to "1.203","initial_sample_size" to "10,708 European ancestry individuals","mapped_gene" to "SARM1, VTN")
                activity.runOnUiThread {
                    val app=activity.activity.application
                    model=ExplorerModel(app,SecureDataVault(app,TestVaultProtector(),File(app.cacheDir,"live-prompt-${UUID.randomUUID()}")),TestSyncKeys()).apply{
                        authenticate={};store.put("sync-on","");revokeAISharing()
                    }
                    originalBackend=model.backend;originalProvider=model.provider;originalModel=model.model
                    originalAddress=model.ollamaAddress;originalPort=model.ollamaPort
                    model.changeBackend(endpoint);model.selectProvider("nilai")
                    model.run("Preparing public test fixture"){
                        model.unlockData()
                        model.metadata=Core.storeImportGenotype(model.storeHandle!!,"# 23andMe\nrs704 17 23718988 AG\n".toByteArray(),"synthetic-public-study.txt")
                    }
                }
                activity.waitUntil(15_000){model.dataUnlocked&&!model.busy}
                assertNull(model.error)
                activity.runOnUiThread {model.analyze(study)}
                activity.waitUntil(15_000){!model.busy}
                assertNull(model.error)
                val result=model.resultFor(studyId)
                assertNotNull("Public study must match the synthetic genotype",result)
                assertEquals("AG",result!!.optString("userGenotype"))
                assertEquals("OR",result.optString("effectType"))
                assertEquals(1.203,result.optDouble("riskScore"),0.001)
                activity.runOnUiThread {
                    model.grantAISharing()
                    activity.activity.setContent{VaultTheme{StudyScreen(model,study,onContinueChat={model.continueInChat(study)})}}
                }
                activity.onNodeWithText("Explain with AI").performScrollTo().performClick()
                activity.waitUntil(150_000){model.commentary.isNotBlank()||model.error!=null}
                assertNull(model.error)
                val response=model.commentary.trim()
                println("LIVE NILAI RESPONSE:\n$response")
                assertTrue("No model answer was returned",response.isNotBlank())
                val lower=response.lowercase()
                assertTrue("The response needs a health or everyday implication section.\n$response",("health" in lower||"practical" in lower)&&("diet" in lower||"exercise" in lower||"lifestyle" in lower))
                assertTrue("The response must address the lack of actionable behavior guidance.\n$response",listOf("no specific","no established","no evidence","not supported","does not support","does not justify","not justified").any{it in lower})
                assertTrue("The model leaked LaTeX into the mobile reading view.\n$response",!response.contains("$")&&!response.contains("\\beta"))
                activity.onNodeWithText("Health and everyday implications",ignoreCase=true).performScrollTo().assertIsDisplayed()
                activity.onNodeWithText("Association score 1.2").assertExists()
                activity.onNodeWithText("Effect type unavailable in the catalog metadata.").assertExists()
            }finally{
                activity.runOnUiThread {
                    model.revokeAISharing();model.changeBackend(originalBackend);model.selectProvider(originalProvider)
                    model.changeModel(originalModel);model.changeOllamaAddress(originalAddress);model.changeOllamaPort(originalPort)
                    model.clear()
                }
                activity.waitUntil(10_000){!model.dataUnlocked&&!model.locking}
            }
    }
}

class LiveProviderRunner(testClass:Class<*>): BlockJUnit4ClassRunner(testClass){
    override fun run(notifier:RunNotifier){
        if(InstrumentationRegistry.getArguments().getString("live_ai")!="1"){
            description.children.forEach{notifier.fireTestIgnored(it)}
        }else super.run(notifier)
    }
}
