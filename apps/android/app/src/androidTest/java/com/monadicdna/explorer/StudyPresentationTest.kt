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
        compose.onNodeWithText("Your match").assertIsDisplayed()
        compose.onNodeWithText("AI explanation").assertExists()
        compose.onNodeWithText("rs1: AG").assertIsDisplayed()
        compose.onNodeWithText(study.getString("study")).assertDoesNotExist()
        compose.onNodeWithContentDescription("Show research details").performClick()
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
