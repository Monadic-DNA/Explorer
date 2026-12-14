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
        for (label in listOf("See my result","Favorites","Journal","Nutrition","Sleep","Mind","Appearance","Fitness","Skin","Mood","Aging","View all","Ask about my DNA")) {
            ui.onNodeWithText(label,substring=true).performScrollTo().performClick()
        }
        ui.runOnIdle { assertEquals(listOf("42","Favorites","Journal","Nutrition","Sleep","Mind","Appearance","Fitness","Skin","Mood","Aging","","Chat"),links) }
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
}
