package com.monadicdna.explorer

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDateTime
import kotlinx.coroutines.delay
import org.json.JSONObject

private val plum = Color(0xFF28193D)
private val gold = Color(0xFFF6CC90)
private val topics = listOf(
    Triple("Nutrition", R.drawable.vault_home_nutrition, Color(0xFFDFECDE)),
    Triple("Sleep", R.drawable.vault_home_sleep, Color(0xFFE8E3F7)),
    Triple("Mind", R.drawable.vault_home_mind, Color(0xFFF9E4D8)),
    Triple("Appearance", R.drawable.vault_home_appearance, Color(0xFFF6DEE4))
)

@Composable internal fun DiscoveryHome(model: ExplorerModel, matches: (String)->Unit, chat: ()->Unit) {
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    LaunchedEffect(Unit) {
        while (true) { delay(60_000); now = LocalDateTime.now() }
    }
    val day = now.toLocalDate().toEpochDay()
    val locked = !model.dataUnlocked
    val daily by produceState<JSONObject?>(null, day, model.resultsVersion, locked) {
        if(locked) { value=null; return@produceState }
        value = model.dailyDiscovery(day)
    }
    fun afterUnlock(action: ()->Unit) {
        if (!locked) action() else model.run("Unlocking saved data") {
            model.unlockData()
            if (model.dataUnlocked) action()
        }
    }
    DiscoveryPanel(now.hour, daily, model::openTraitNotification,
        { topic -> afterUnlock { matches(topic) } }, { afterUnlock(chat) },
        unlock = if (locked) model::unlockSavedData else null)
}

@Composable internal fun DiscoveryPanel(hour: Int, daily: JSONObject?, open: (Int)->Unit, matches: (String)->Unit, chat: ()->Unit, unlock: (()->Unit)? = null) {
    Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(14.dp)) {
        Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)) {
            Text(when(hour){in 5..11 -> "Good morning"; in 12..17 -> "Good afternoon"; else -> "Good evening"},
                fontFamily=Garamond,fontSize=35.sp,lineHeight=39.sp,color=plum,modifier=Modifier.weight(1f,fill=false))
            Image(painterResource(if(hour in 5..17) R.drawable.vault_home_sunrise else R.drawable.vault_home_sleep),null,Modifier.size(36.dp))
        }
        val largeText = LocalDensity.current.fontScale > 1.22f
        if (unlock != null) {
            VaultHero("VAULT LOCKED", "Welcome back", "Unlock your saved data to see today’s discovery.", "Unlock saved data", unlock)
        } else if (daily != null) {
            VaultHero("DAILY DISCOVERY", daily.getString("title"), daily.getString("blurb"), "See my result  →") {
                open(daily.getInt("studyId"))
            }
        }
        Row(verticalAlignment=Alignment.CenterVertically) {
            Text("Explore your traits",Modifier.weight(1f),fontFamily=Garamond,fontSize=27.sp,lineHeight=30.sp,color=plum)
            TextButton(onClick={matches("")}){Text("View all  ↗")}
        }
        BoxWithConstraints {
            val columns = if(largeText || maxWidth < 330.dp) 1 else 2
            Column(verticalArrangement=Arrangement.spacedBy(10.dp)) {
                for(pair in topics.chunked(columns)) Row(horizontalArrangement=Arrangement.spacedBy(10.dp)){
                    for((name,image,background) in pair) {
                        Surface(onClick={matches(name)},modifier=Modifier.weight(1f),shape=RoundedCornerShape(18.dp),color=background,contentColor=plum) {
                            Row(Modifier.heightIn(min=80.dp).padding(horizontal=10.dp,vertical=10.dp),verticalAlignment=Alignment.CenterVertically) {
                                Text(name,Modifier.weight(1f),fontFamily=Garamond,fontSize=20.sp,lineHeight=23.sp)
                                Image(painterResource(image),null,Modifier.size(if(columns==2) 46.dp else 54.dp))
                            }
                        }
                    }
                }
            }
        }
        OutlinedButton(onClick=chat,modifier=Modifier.fillMaxWidth().heightIn(min=52.dp),border=BorderStroke(1.dp,plum)){
            Text("✧   Ask about my DNA",Modifier.weight(1f),fontSize=16.sp,fontWeight=FontWeight.Bold)
            Text("→",fontSize=21.sp)
        }
    }
}

@Composable internal fun VaultHero(
    label: String = "MONADIC DNA",
    title: String = "Your DNA. Your discoveries.",
    blurb: String = "Explore genetic research with your DNA stored on this device.",
    button: String = "",
    action: (()->Unit)? = null
) {
    val largeText = LocalDensity.current.fontScale > 1.22f
    Surface(shape=RoundedCornerShape(26.dp),color=plum,contentColor=Color(0xFFFFFAF3)) {
        BoxWithConstraints(Modifier.fillMaxWidth().padding(start=18.dp,end=8.dp,top=20.dp,bottom=20.dp)) {
            val art = if(largeText) 76.dp else maxWidth * 0.46f
            Image(painterResource(R.drawable.vault_home_owl),null,
                Modifier.align(if(largeText) Alignment.TopEnd else Alignment.CenterEnd).size(art))
            Column(Modifier.padding(end=if(largeText) 10.dp else art),verticalArrangement=Arrangement.spacedBy(12.dp)) {
                Text(label,color=gold,fontSize=11.sp,fontWeight=FontWeight.Bold,letterSpacing=1.4.sp,
                    modifier=if(largeText) Modifier.padding(end=art).heightIn(min=art) else Modifier)
                Text(title,fontFamily=Garamond,fontSize=32.sp,lineHeight=33.sp,maxLines=4,overflow=TextOverflow.Ellipsis)
                Text(blurb,style=MaterialTheme.typography.bodyMedium)
                if(action != null) Button(onClick=action,colors=ButtonDefaults.buttonColors(containerColor=gold,contentColor=plum),
                    contentPadding=PaddingValues(horizontal=16.dp,vertical=12.dp)){
                    Text(button,fontWeight=FontWeight.Bold)
                }
            }
        }
    }
}
