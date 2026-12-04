package com.monadicdna.explorer

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.ViewModelProvider
import kotlinx.coroutines.awaitCancellation
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.util.concurrent.TimeUnit
import java.util.UUID

class AIConsentTest {
    @get:Rule val activity=createAndroidComposeRule<MainActivity>()
    private val model get()=ViewModelProvider(activity.activity)[ExplorerModel::class.java]

    @Test fun settingsChangesKeepConsentUntilWithdrawn() {
        val m=model
        activity.runOnUiThread {
            val provider=m.provider;val modelName=m.model;val key=m.apiKey
            val address=m.ollamaAddress;val port=m.ollamaPort;val backend=m.backend;val health=m.healthEnabled
            m.grantAISharing()
            m.selectProvider(provider);m.changeModel(modelName);m.changeApiKey(key)
            m.changeOllamaAddress(address);m.changeOllamaPort(port);m.changeBackend(backend);m.changeHealthEnabled(health)
            assertTrue(m.shareResultsWithLLM)
            val changes=listOf<()->Unit>(
                {m.selectProvider(if(provider=="ollama")"nilai" else "ollama")},
                {m.changeModel(modelName+"-other")}, {m.changeApiKey(key+"x")},
                {m.changeOllamaAddress(address+".local")}, {m.changeOllamaPort(port+"1")},
                {m.changeBackend(backend+"/other")}, {m.changeHealthEnabled(!health)}
            )
            changes.forEach{change->m.grantAISharing();change();assertTrue(m.shareResultsWithLLM)}
            m.selectProvider(provider);m.changeModel(modelName);m.changeApiKey(key)
            m.changeOllamaAddress(address);m.changeOllamaPort(port);m.changeBackend(backend);m.changeHealthEnabled(health)
            m.revokeAISharing();assertFalse(m.shareResultsWithLLM)
        }
    }

    @Test fun consentPersistsUntilExplicitlyWithdrawn() {
        val m=model
        activity.runOnUiThread {
            m.revokeAISharing()
            m.grantAISharing()
            assertTrue(m.shareResultsWithLLM)
            assertEquals("v1",DeviceStore(activity.activity).get("ai-sharing-consent"))
            m.revokeAISharing()
            assertFalse(m.shareResultsWithLLM)
            assertEquals("",DeviceStore(activity.activity).get("ai-sharing-consent"))
        }
    }

    @Test fun aiSettingsCanWithdrawPersistentConsent() {
        val m=model
        activity.runOnUiThread { m.revokeAISharing();m.grantAISharing() }
        activity.onNodeWithText("More").performClick()
        activity.onNodeWithText("AI settings").performClick()
        activity.onNodeWithText("Withdraw consent").performScrollTo().performClick()
        activity.waitForIdle()
        assertFalse(m.shareResultsWithLLM)
        activity.onNodeWithText("Review AI sharing").assertExists()
    }

    @Test fun revokeAndSettingsChangesCancelOnlyAITasks() {
        val m=model
        activity.runOnUiThread { m.grantAISharing();m.run("Local operation"){awaitCancellation()} }
        activity.waitUntil(5_000){m.busy}
        activity.runOnUiThread { m.revokeAISharing();m.changeModel(m.model+"-other") }
        activity.runOnUiThread { assertTrue(m.busy);m.cancel() }
        activity.waitUntil(5_000){!m.busy}
        activity.runOnUiThread { m.grantAISharing();m.runScoped("AI operation",ExplorerModel.TaskKind.AI){awaitCancellation()} }
        activity.waitUntil(5_000){m.busy}
        activity.runOnUiThread { m.selectProvider(if(m.provider=="ollama")"nilai" else "ollama") }
        activity.waitUntil(5_000){!m.busy}
        assertEquals("Cancelled",m.status)
        activity.runOnUiThread { m.grantAISharing();m.runScoped("AI operation",ExplorerModel.TaskKind.AI){awaitCancellation()} }
        activity.waitUntil(5_000){m.busy}
        activity.runOnUiThread { m.revokeAISharing() }
        activity.waitUntil(5_000){!m.busy}
        assertEquals("Cancelled",m.status)
    }

    @Test fun backendChangeCancelsRealBrowseButRevocationDoesNot() {
        val m=model
        MockWebServer().use { server->
            server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE));server.start()
            val original=m.backend;val url=server.url("/").toString().trimEnd('/')
            activity.runOnUiThread { m.changeBackend(url);m.grantAISharing();m.browse("sleep","",false) }
            assertNotNull(server.takeRequest(5,TimeUnit.SECONDS))
            activity.runOnUiThread { m.changeBackend(url);m.revokeAISharing();assertTrue(m.busy);m.changeBackend(original) }
            activity.waitUntil(5_000){!m.busy}
            assertEquals("Cancelled",m.status)
            assertTrue(m.studies.isEmpty())
        }
    }

    @Test fun revokingConsentCancelsChatWhileBackendRetrievalIsInFlight() {
        val m=model
        MockWebServer().use { server->
            server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE));server.start()
            val original=m.backend;val url=server.url("/").toString().trimEnd('/')
            activity.runOnUiThread { m.changeBackend(url);m.grantAISharing();m.sendChat("sleep") }
            val request=server.takeRequest(5,TimeUnit.SECONDS)
            assertNotNull(request)
            assertEquals("/api/similar-studies",request!!.path)
            activity.runOnUiThread { m.revokeAISharing() }
            activity.waitUntil(5_000){!m.busy}
            assertEquals("Cancelled",m.status)
            assertEquals(1,server.requestCount)
            activity.runOnUiThread { m.changeBackend(original) }
        }
    }

    @Test fun revocationCancelsBlockedOllamaStreamWithoutFallback() {
        MockWebServer().use { server->
            server.enqueue(MockResponse().setBody("{\"message\":{\"content\":\"waiting\"}}\n").setBodyDelay(5,TimeUnit.SECONDS));server.start()
            lateinit var m:ExplorerModel
            activity.runOnUiThread {
                m=ExplorerModel(activity.activity.application,SecureDataVault(activity.activity,TestVaultProtector(),File(activity.activity.cacheDir,"consent-${UUID.randomUUID()}")),TestSyncKeys())
                m.authenticate={}
                m.changeHealthEnabled(false)
                m.selectProvider("ollama");m.changeOllamaAddress("127.0.0.1");m.changeOllamaPort(server.port.toString())
                m.run("Unlocking test vault"){m.unlockData()}
            }
            activity.waitUntil(10_000){!m.busy}
            assertNull(m.error)
            activity.runOnUiThread { m.messages.add("user" to "Earlier question");m.messages.add("assistant" to "Earlier answer");m.grantAISharing();m.sendChat("Next question") }
            val request=server.takeRequest(10,TimeUnit.SECONDS)
            assertNotNull("Chat status: ${m.status}; error: ${m.error}",request)
            assertEquals("/api/chat",request!!.path)
            Thread.sleep(500)
            activity.runOnUiThread { m.revokeAISharing() }
            activity.waitUntil(5_000){!m.busy}
            assertEquals("Cancelled",m.status)
            assertEquals(1,server.requestCount)
            activity.runOnUiThread { m.clear() }
        }
    }

    @Test fun consentShowsResolvedProviderAndDestinations() {
        val m=model
        val provider=m.provider;val modelName=m.model;val backend=m.backend
        val address=m.ollamaAddress;val port=m.ollamaPort
        var huggingFaceKey=""
        activity.runOnUiThread { m.selectProvider("huggingface");huggingFaceKey=m.apiKey }
        activity.runOnUiThread { m.selectProvider("huggingface");m.changeApiKey("secret-api-key");m.changeModel("example/model");m.changeBackend("https://user:password@example.org?token=secret-token");m.revokeAISharing() }
        activity.onNodeWithText("Reports").performClick()
        activity.onNodeWithText("Review AI sharing").performClick()
        activity.onNodeWithText("https://router.huggingface.co/v1",substring=true).assertExists()
        activity.onNodeWithText("example/model:together",substring=true).assertExists()
        activity.onNodeWithText("https://example.org",substring=true).assertExists()
        activity.onNodeWithText("third-party providers",substring=true).assertExists()
        activity.onNodeWithText("secret-api-key",substring=true).assertDoesNotExist()
        activity.onNodeWithText("password",substring=true).assertDoesNotExist()
        activity.onNodeWithText("secret-token",substring=true).assertDoesNotExist()
        activity.onNodeWithText("Share with HuggingFace").performClick()
        activity.runOnUiThread { assertTrue(m.shareResultsWithLLM);m.revokeAISharing() }
        activity.runOnUiThread { m.selectProvider("ollama");m.changeOllamaAddress("192.168.1.25");m.changeOllamaPort("12345") }
        activity.onNodeWithText("Review AI sharing").performClick()
        activity.onNodeWithText("http://192.168.1.25:12345",substring=true).assertExists()
        activity.onNodeWithText("server operator may access requests",substring=true).assertExists()
        activity.onNodeWithText("Cancel").performClick()
        activity.runOnUiThread { m.selectProvider("huggingface");m.changeModel("example/model:other-provider") }
        activity.onNodeWithText("Review AI sharing").performClick()
        activity.onNodeWithText("example/model:other-provider",substring=true).assertExists()
        activity.onNodeWithText("Cancel").performClick()
        activity.runOnUiThread { m.selectProvider("nilai");m.changeModel("") }
        activity.onNodeWithText("Review AI sharing").performClick()
        activity.onNodeWithText("https://api.nilai.nillion.network/nuc/v1/",substring=true).assertExists()
        activity.onNodeWithText("google/gemma-4-26B-A4B-it",substring=true).assertExists()
        activity.runOnUiThread { m.selectProvider("huggingface");m.changeApiKey(huggingFaceKey);m.selectProvider(provider);m.changeModel(modelName);m.changeBackend(backend);m.changeOllamaAddress(address);m.changeOllamaPort(port);m.revokeAISharing() }
    }
}
