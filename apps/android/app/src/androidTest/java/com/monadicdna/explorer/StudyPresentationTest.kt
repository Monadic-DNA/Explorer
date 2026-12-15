package com.monadicdna.explorer

import android.app.Application
import androidx.activity.compose.setContent
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.util.UUID

class StudyPresentationTest {
    @get:Rule val compose=createAndroidComposeRule<MainActivity>()

    @Test fun studyContextAndExplanationProgress(){
        val study = json("initial_sample_size" to "62,000 European ancestry participants",
            "p_value" to "1E-12", "date" to "2017-01-24")
        val loading = androidx.compose.runtime.mutableStateOf(true)
        compose.runOnIdle {
            compose.activity.setContent {
                VaultTheme {
                    androidx.compose.foundation.layout.Column {
                        if(loading.value) ExplanationProgress("Explaining with AI")
                        StudyQuality(study,null)
                    }
                }
            }
        }
        compose.onNodeWithText("Explaining with AI").assertIsDisplayed()
        compose.onNodeWithText("Large study").assertIsDisplayed()
        compose.onNodeWithText("Findings may differ across ancestry groups.").assertExists()
        compose.onNodeWithText("Not reported").assertExists()
        compose.onNodeWithText("Genome-wide significant").assertExists()
        compose.onNodeWithText("2017-01-24").assertExists()
        compose.runOnIdle { loading.value=false }
        compose.onNodeWithText("Explaining with AI").assertDoesNotExist()
    }

    @Test fun traitCardShowsNumbersAndExplainsTheStudyScale(){
        val result = json("traitName" to "Systolic blood pressure", "studyTitle" to "Sleep study",
            "userGenotype" to "TC", "matchedSnp" to "rs880315", "riskAllele" to "C",
            "riskLevel" to "increased", "effectType" to "beta", "riskScore" to 0.64,
            "sampleSize" to "12000", "pValue" to "1E-12")
        compose.runOnIdle { compose.activity.setContent { VaultTheme { ResultCard(result, showTrait=false) } } }
        for(label in listOf("Heart & metabolism","Linked to higher blood pressure","TC","β +0.64","Variant  rs880315","Stronger GWAS evidence")){
            compose.onNodeWithText(label).assertIsDisplayed()
        }
        val toggle = compose.onNodeWithText("What do these numbers mean?")
        toggle.performClick()
        compose.onNodeWithText("Beta (β)",substring=true).assertExists()
        compose.onNodeWithText("Reported effect allele  C").assertExists()
        toggle.performClick()
        compose.onNodeWithText("Beta (β)",substring=true).assertDoesNotExist()
    }

    @Test fun matchAndExplanationLeadTheStudyAndResearchCanBeExpanded(){
        val app=ApplicationProvider.getApplicationContext<Application>()
        lateinit var model:ExplorerModel
        val study=json("id" to 123,"study_accession" to "GCST1","disease_trait" to "Test trait","study" to "A longer research paper title for readers who want its source.","snps" to "rs1 rs2","strongest_snp_risk_allele" to "rs1-A","or_or_beta" to "1.2","ci_text" to "[1.1-1.3]")
        compose.runOnIdle {
            model=ExplorerModel(app,SecureDataVault(app,TestVaultProtector(),File(app.cacheDir,"study-presentation-${UUID.randomUUID()}")),TestSyncKeys()).apply{
                authenticate={};store.put("sync-on","");revokeAISharing()
                run("Preparing a sample result"){
                    unlockData();metadata=Core.storeImportGenotype(storeHandle!!,"# 23andMe\nrs1 1 100 AG\n".toByteArray(),"public-test.txt")
                }
            }
        }
        compose.waitUntil(10_000){!model.busy}
        compose.runOnIdle {model.analyze(study)}
        compose.waitUntil(10_000){!model.busy}
        assertNull(model.error)
        compose.runOnIdle {compose.activity.setContent{VaultTheme{StudyScreen(model,study,onContinueChat={model.continueInChat(study)})}}}
        compose.onNodeWithText("AG").assertIsDisplayed()
        compose.onNodeWithText("Explain with AI").assertExists()
        compose.onNodeWithText("Variant  rs1").assertIsDisplayed()
        compose.onNodeWithText("OR 1.2").assertIsDisplayed()
        compose.onNodeWithText("What do these numbers mean?").performScrollTo().performClick()
        compose.onNodeWithText("The odds ratio",substring=true).assertExists()
        compose.onNodeWithText("What do these numbers mean?").performClick()
        compose.onNodeWithText(study.getString("study")).assertDoesNotExist()
        compose.onNodeWithContentDescription("Show research details").performScrollTo().performClick()
        compose.onNodeWithText("Published study").assertExists()
        compose.onNodeWithText(study.getString("study")).assertExists()
        compose.onNodeWithContentDescription("Hide research details").performClick()
        compose.onNodeWithText(study.getString("study")).assertDoesNotExist()
        compose.runOnIdle {
            model.commentary="The supplied association describes a measured trait."
            model.commentaryStudyId=study.getInt("id")
        }
        compose.onNodeWithText("Continue in chat").performScrollTo().performClick()
        compose.runOnIdle {
            val draft=model.chatDraft
            assertTrue(draft.contains("Test trait"))
            assertTrue(draft.contains(study.getString("study")))
            assertTrue(draft.contains("I carry AG at rs1"))
            assertTrue(draft.contains("The supplied association describes a measured trait."))
            assertTrue(draft.endsWith("Follow-up question: "))
        }
        val uncertain=json("id" to 124,"disease_trait" to "Protein level","study" to "Protein measurement study.","snps" to "rs1","strongest_snp_risk_allele" to "rs1-A","or_or_beta" to "1.2")
        compose.runOnIdle {model.analyze(uncertain)}
        compose.waitUntil(10_000){!model.busy}
        assertNull(model.error)
        compose.runOnIdle {compose.activity.setContent{VaultTheme{StudyScreen(model,uncertain,onContinueChat={model.continueInChat(uncertain)})}}}
        compose.onNodeWithText("Association score 1.2").assertIsDisplayed()
        compose.onNodeWithText("Effect type unavailable in the catalog metadata.").assertExists()
        compose.onNodeWithText("Your OR 1.2").assertDoesNotExist()
        compose.runOnIdle {model.clear()}
        compose.waitUntil(10_000){!model.dataUnlocked&&!model.locking}
    }
}
