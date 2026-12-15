package com.monadicdna.explorer

import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class DiscoveryHomeTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    @Test fun lockedHomeHidesEvenAPreviouslyLoadedMatch() {
        var requested = false
        ui.runOnIdle {
            ui.activity.setContent {
                VaultTheme {
                    DiscoveryPanel(10,json("title" to "Private trait"),{},{},{},unlock={requested=true})
                }
            }
        }
        ui.onNodeWithText("Private trait").assertDoesNotExist()
        ui.onNodeWithText("Unlock saved data").assertIsDisplayed().performClick()
        ui.runOnIdle { assertEquals(true,requested) }
    }

    @Test fun longTraitsAndEmptyDaysKeepNavigationAvailable() {
        val match = androidx.compose.runtime.mutableStateOf<org.json.JSONObject?>(json(
            "studyId" to 9, "title" to "A long catalog trait description ".repeat(6),
            "blurb" to "See how your DNA matches this study."
        ))
        ui.runOnIdle {
            ui.activity.setContent {
                VaultTheme {
                    Column(Modifier.systemBarsPadding().width(300.dp).verticalScroll(rememberScrollState())) {
                        DiscoveryPanel(20,match.value,{match.value=null},{},{})
                    }
                }
            }
        }
        ui.onNodeWithText("Good evening").assertIsDisplayed()
        ui.onNodeWithText("See my result",substring=true).performScrollTo().performClick()
        ui.onNodeWithText("DAILY DISCOVERY").assertDoesNotExist()
        ui.onNodeWithText("Appearance").performScrollTo().assertIsDisplayed()
    }

    @Test fun dailyAndTopicsOpenTheirDestinations() {
        val links = mutableListOf<String>()
        val daily = json("studyId" to 42,"title" to "Are you a night owl?",
            "blurb" to "Explore the link between your DNA and sleep timing.")
        ui.runOnIdle {
            ui.activity.setContent {
                VaultTheme {
                    Column(Modifier.systemBarsPadding().verticalScroll(rememberScrollState()).padding(20.dp)) {
                        DiscoveryPanel(9,daily,{links.add(it.toString())},{links.add(it)},{links.add("Chat")})
                    }
                }
            }
        }
        ui.onNodeWithText("Good morning").assertIsDisplayed()
        for (label in listOf("See my result","Favorites","Journal","Notes","Interests","Weekly digest","Nutrition","Sleep","Mind","Appearance","Fitness","Skin","Mood","Aging","View all","Ask about my DNA")) {
            ui.onNodeWithText(label,substring=true).performScrollTo().performClick()
        }
        ui.runOnIdle { assertEquals(listOf("42","Favorites","Journal","Notes","Interests","Weekly digest","Nutrition","Sleep","Mind","Appearance","Fitness","Skin","Mood","Aging","","Chat"),links) }
    }

    @Test fun collectionsSurviveReopeningAnEncryptedVault() {
        val directory = java.io.File(ui.activity.cacheDir,"collections-${java.util.UUID.randomUUID()}")
        directory.mkdirs()
        val path = java.io.File(directory,"data.db").absolutePath
        val key = ByteArray(32) { (it+1).toByte() }
        fun open() = Core.storeOpen(path,key).getLong("handle")
        var handle = open()
        fun page(topic:String) = Core.obj("store_results_page",json("store" to handle,"topic" to topic))
        try {
            Core.storeImportGenotype(handle,"# 23andMe\nrs1 1 100 AG\n".toByteArray(),"sample.txt")
            val study=json("id" to 123,"study_accession" to "GCST1","disease_trait" to "Walking pace",
                "study" to "Sample","snps" to "rs1","strongest_snp_risk_allele" to "rs1-A",
                "or_or_beta" to "1.2","ci_text" to "[1.1-1.3]")
            Core.call("store_analyze",json("store" to handle,"studies" to org.json.JSONArray().put(study)))
            assertEquals(1,page("Fitness").getInt("total"))
            assertEquals(0,page("Skin").getInt("total"))
            Core.call("store_favorite",json("store" to handle,"studyId" to 123,"save" to true))
            repeat(2) { Core.call("store_daily_discovery",json("store" to handle,"day" to 42)) }
            Core.storeClose(handle)
            handle = open()
            assertEquals(1,page("Journal").getInt("total"))
            assertEquals(123,page("Favorites").getJSONArray("rows").getJSONObject(0).getInt("studyId"))
            Core.call("store_favorite",json("store" to handle,"studyId" to 123,"save" to false))
            assertEquals(0,page("Favorites").getInt("total"))
            assertEquals(1,page("Journal").getInt("total"))
        } finally {
            Core.storeClose(handle)
            directory.deleteRecursively()
        }
    }

    @Test fun discoveryPreviewRequiresExplicitTraitName() {
        val name="Coffee intake PRIVATE"
        val result=json("traitName" to name,"effectType" to "beta","riskLevel" to "increased",
            "effectSize" to "0.12","gwasId" to "GCST1234","pValue" to "1e-9","userGenotype" to "SECRET")
        val caption=Core.call("discovery_caption",json("traitName" to name)) as String
        ui.runOnIdle { ui.activity.setContent { VaultTheme { DiscoveryShare(result,false) } } }
        fun awaitPreview(text:String) {
            ui.waitUntil(5000) {
                ui.onAllNodesWithContentDescription(text,substring=true).fetchSemanticsNodes().isNotEmpty()
            }
        }
        ui.onNodeWithText("Share discovery card").performClick()
        awaitPreview(caption)
        ui.onNodeWithContentDescription(caption).assertIsDisplayed()
        ui.onNodeWithContentDescription("PRIVATE",substring=true).assertDoesNotExist()
        ui.onNodeWithText("Share image").assertIsNotEnabled()
        ui.onNodeWithText("Include my trait and personal finding").performScrollTo().performClick()
        awaitPreview(name)
        ui.onNodeWithContentDescription(name,substring=true).assertExists()
        ui.onNodeWithText("The science").performScrollTo().performClick()
        ui.onNodeWithContentDescription(name,substring=true).assertDoesNotExist()
        ui.onNodeWithText("Include my trait, finding and study details").performScrollTo().performClick()
        awaitPreview("GCST1234")
        ui.onNodeWithContentDescription("GCST1234",substring=true).assertExists()
        ui.onNodeWithContentDescription("SECRET",substring=true).assertDoesNotExist()
        ui.onNodeWithText("Berry").performScrollTo().performClick()
        ui.onNodeWithText("Add QR code for monadicdna.com").performScrollTo().performClick()
        ui.onNodeWithText("Just for fun").performScrollTo().performClick()
        ui.waitUntil(5000) {
            ui.onAllNodes(hasText("Share image") and isEnabled()).fetchSemanticsNodes().isNotEmpty()
        }
        ui.onNodeWithText("Share image").assertIsEnabled()
        ui.onNodeWithText("Cancel").performScrollTo().performClick()
        ui.onNodeWithText("Share discovery card").performClick()
        awaitPreview(caption)
        ui.onNodeWithContentDescription(caption).assertExists()
        for((format,theme) in listOf("Just for fun" to "Plum","My discovery" to "Forest","The science" to "Berry")) {
            val card=Core.obj("discovery_card",json("result" to result.put("traitName","Coffee intake"),"format" to format,"consent" to true))
            val image=discoveryBitmap(ui.activity,card,theme,true)
            assertEquals(1080,image.width)
            assertEquals(1350,image.height)
        }
    }

    @Test fun canChooseTopicsAndReturnToSurpriseMe() {
        var selected=setOf<String>()
        ui.runOnIdle {
            ui.activity.setContent {
                VaultTheme {
                    Column(Modifier.systemBarsPadding().verticalScroll(rememberScrollState())) {
                        InterestPicker(emptySet(),false) { selected=it }
                    }
                }
            }
        }
        for(label in listOf("Sleep","Women’s health","Save interests")) {
            ui.onNodeWithText(label).performScrollTo().performClick()
        }
        ui.runOnIdle { assertEquals(setOf("Sleep","Women"),selected) }
        ui.onNodeWithText("Surprise me").performScrollTo().performClick()
        ui.onNodeWithText("Save interests").performScrollTo().performClick()
        ui.runOnIdle { assertEquals(emptySet<String>(),selected) }
    }

    @Test fun notesCanBeSavedAndDeleted() {
        val saved=androidx.compose.runtime.mutableStateOf("")
        ui.runOnIdle {
            ui.activity.setContent {
                VaultTheme {
                    Column(Modifier.systemBarsPadding()) {
                        TraitNote(saved.value) { saved.value=it;true }
                    }
                }
            }
        }
        ui.onNodeWithText("Add a note").performClick()
        ui.onNode(hasSetTextAction()).performTextInput("My observation")
        ui.onNodeWithText("Save note").performScrollTo().performClick()
        ui.onNodeWithText("My observation").assertExists()
        ui.onNodeWithText("Edit note").performClick()
        ui.onNodeWithText("Delete note").performScrollTo().performClick()
        ui.onNodeWithText("Delete").performClick()
        ui.onNodeWithText("Add a note").assertExists()
    }

    @Test fun shortIntroductionOpensMatchesAndLeadsToBook() {
        var selected=0
        var read=false
        val pages=listOf("Coffee intake" to "coffee","Chronotype" to "moon").mapIndexed { index,(name,scene) ->
            json("name" to name,"scene" to scene,"id" to index+1,"finding" to "A sample match.",
                "fact" to "A sample fact.","evidence" to "Moderate GWAS evidence")
        }
        ui.runOnIdle {
            ui.activity.setContent { VaultTheme {
                Column(Modifier.systemBarsPadding().padding(20.dp)) {
                    FirstDiscoveries(pages,{selected=it}){read=true}
                }
            }}
        }
        ui.onNodeWithText("Discovery 1 of 2").assertIsDisplayed()
        ui.onAllNodesWithText("Explore this match",substring=true).onFirst().performScrollTo().performClick()
        ui.runOnIdle { assertEquals(1,selected) }
        ui.onNodeWithText("Next discovery",substring=true).performClick()
        ui.onNodeWithText("Discovery 2 of 2").assertIsDisplayed()
        ui.onNodeWithText("Open My DNA Story").performClick()
        ui.runOnIdle { assertEquals(true,read) }
    }
}
