package com.monadicdna.explorer

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.filter
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.ViewModelProvider
import kotlinx.coroutines.awaitCancellation
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class ExplorerUiTest {
    @get:Rule val activity=createAndroidComposeRule<MainActivity>()
    @Test fun stablecoinPaymentsAreWebOnly() {
        activity.onNodeWithText("More").performClick()
        activity.onNodeWithText("Account and premium").performScrollTo().performClick()
        activity.onNodeWithText("Stablecoin payments are available only on Web. They are not available in the Android app.").performScrollTo().assertIsDisplayed()
        activity.onNodeWithText("Subscribe with card").assertDoesNotExist()
        activity.onNodeWithText("Manage subscription or pay with a connected wallet").assertDoesNotExist()
    }
    @Test fun nativeHomeAndResultsNavigation() {
        activity.onNodeWithText("New to DNA testing? Meet Batcher").assertIsDisplayed()
        activity.onNodeWithText("Join a DNA testing batch").assertIsDisplayed()
        // Chat and Reports are primary tabs; Results and Browse are secondary, under More.
        // Tab labels also appear elsewhere on screen (titles, list rows); the tab row entries are the clickable ones.
        for(tab in listOf("Home","Chat","Reports","You","More"))activity.onAllNodesWithText(tab).filter(hasClickAction()).onFirst().assertIsDisplayed()
        activity.onNodeWithText("More").performClick()
        activity.onNodeWithText("Browse research").assertIsDisplayed()
        activity.onNodeWithText("Your matches").performClick()
        activity.onNodeWithText("saved study matches",substring=true).assertIsDisplayed()
    }
    @Test fun reportsExplainScopeAccessAndLimitations() {
        val model=ViewModelProvider(activity.activity)[ExplorerModel::class.java]
        activity.activity.runOnUiThread { model.revokeAISharing() }
        activity.onNodeWithText("Reports").performClick()
        activity.onNodeWithText("Reports summarize your matches",substring=true).assertIsDisplayed()
        activity.onNodeWithText("Timing, passes and providers").performClick()
        activity.onNodeWithText("Health is free",substring=true).performScrollTo().assertIsDisplayed()
        activity.onNodeWithText("Generation can take a few minutes",substring=true).performScrollTo().assertIsDisplayed()
        activity.onNodeWithText("Educational research, not medical advice",substring=true).performScrollTo().assertIsDisplayed()
        activity.onNodeWithText("Review AI sharing").performScrollTo().performClick()
        activity.onNodeWithText("AI requests may include",substring=true).assertIsDisplayed()
    }
    @Test fun providerAndOllamaChangesKeepConsentAndCancelWork() {
        val model=ViewModelProvider(activity.activity)[ExplorerModel::class.java]
        val original=Triple(model.provider,model.model,model.ollamaAddress to model.ollamaPort)
        activity.activity.runOnUiThread {
            model.selectProvider("huggingface")
            model.grantAISharing()
            model.selectProvider("huggingface")
        }
        activity.waitForIdle()
        assertTrue(model.shareResultsWithLLM)
        activity.activity.runOnUiThread { model.selectProvider("ollama") }
        activity.waitForIdle()
        assertTrue(model.shareResultsWithLLM)
        activity.activity.runOnUiThread {
            model.grantAISharing()
            model.changeOllamaAddress(model.ollamaAddress+".local")
        }
        activity.waitForIdle()
        assertTrue(model.shareResultsWithLLM)
        activity.activity.runOnUiThread {
            model.grantAISharing()
            model.runScoped("Cancellation test",ExplorerModel.TaskKind.AI){awaitCancellation()}
        }
        activity.waitUntil(5_000){model.busy}
        activity.activity.runOnUiThread { model.revokeAISharing() }
        activity.waitUntil(5_000){!model.busy}
        assertEquals("Cancelled",model.status)
        activity.activity.runOnUiThread {
            model.selectProvider(original.first)
            model.changeModel(original.second)
            model.changeOllamaAddress(original.third.first)
            model.changeOllamaPort(original.third.second)
            model.revokeAISharing()
        }
    }
    @Test fun receivingNewDraftUpdatesAnAlreadyOpenChat() {
        val model=ViewModelProvider(activity.activity)[ExplorerModel::class.java]
        activity.activity.runOnUiThread {model.acceptTerms();model.grantAISharing()}
        activity.onNodeWithText("Chat").performClick()
        val draft="Follow-up question: how should I interpret the supplied study result?"
        activity.activity.runOnUiThread {model.chatDraft=draft}
        activity.waitUntil(5_000){model.chatDraft.isEmpty()}
        activity.onNodeWithText(draft,substring=true).assertIsDisplayed()
        activity.activity.runOnUiThread {model.revokeAISharing()}
    }

    @Test fun youScreenCanScrollToDataActions() {
        activity.onNodeWithText("You").performClick()
        activity.onNodeWithText("Your data").performScrollTo().assertIsDisplayed()
        activity.onNodeWithText("Vault and backups").performScrollTo().assertIsDisplayed()
    }
}
