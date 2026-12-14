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
        for (label in listOf("See my result","Nutrition","Sleep","Mind","Appearance","View all","Ask about my DNA")) {
            ui.onNodeWithText(label,substring=true).performScrollTo().performClick()
        }
        ui.runOnIdle { assertEquals(listOf("42","Nutrition","Sleep","Mind","Appearance","","Chat"),links) }
    }
}
