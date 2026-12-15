package com.monadicdna.explorer

import androidx.compose.animation.core.*
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.window.Dialog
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

private val personal = listOf(
    Triple("Favorites", R.drawable.vault_dial_favorites, rose),
    Triple("Journal", R.drawable.vault_dial_journal, lilac),
    Triple("Notes", R.drawable.vault_dial_notes, sage),
    Triple("Interests", R.drawable.vault_dial_traits, peach)
)

private val topics = listOf(
    Triple("Nutrition", R.drawable.vault_home_nutrition, sage),
    Triple("Sleep", R.drawable.vault_home_sleep, lilac),
    Triple("Mind", R.drawable.vault_home_mind, peach),
    Triple("Appearance", R.drawable.vault_home_appearance, rose),
    Triple("Fitness", R.drawable.vault_dial_fitness, sage),
    Triple("Skin", R.drawable.vault_dial_skin, peach),
    Triple("Mood", R.drawable.vault_dial_mood, Color(0xFFFBEACF)),
    Triple("Aging", R.drawable.vault_dial_aging, lilac)
)

internal fun collectionArt(topic:String) = if(topic=="Weekly digest") R.drawable.vault_home_nucleotide_letter else (personal + topics).firstOrNull { it.first == topic }?.second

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
        CollectionGrid(personal, largeText, matches)
        Surface(onClick={matches("Weekly digest")},shape=RoundedCornerShape(18.dp),color=plum,contentColor=ivory) {
            Row(Modifier.fillMaxWidth().padding(horizontal=14.dp,vertical=6.dp),verticalAlignment=Alignment.CenterVertically) {
                NucleotideCompanion(Modifier.size(64.dp),R.drawable.vault_home_nucleotide_letter)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Weekly digest",fontFamily=Garamond,fontSize=23.sp)
                    Text("New picks every Sunday",style=MaterialTheme.typography.bodySmall,color=gold)
                }
                Text("→",fontSize=22.sp)
            }
        }
        Row(verticalAlignment=Alignment.CenterVertically) {
            Text("Explore your traits",Modifier.weight(1f),fontFamily=Garamond,fontSize=27.sp,lineHeight=30.sp,color=plum)
            TextButton(onClick={matches("")}){Text("View all  ↗")}
        }
        CollectionGrid(topics, largeText, matches)
        OutlinedButton(onClick=chat,modifier=Modifier.fillMaxWidth().heightIn(min=52.dp),border=BorderStroke(1.dp,plum)){
            Text("✧   Ask about my DNA",Modifier.weight(1f),fontSize=16.sp,fontWeight=FontWeight.Bold)
            Text("→",fontSize=21.sp)
        }
    }
}

@Composable private fun CollectionGrid(entries:List<Triple<String, Int, Color>>,largeText:Boolean,matches:(String)->Unit) {
    BoxWithConstraints {
        val columns = if(largeText || maxWidth < 330.dp) 1 else 2
        Column(verticalArrangement=Arrangement.spacedBy(10.dp)) {
            for(pair in entries.chunked(columns)) Row(horizontalArrangement=Arrangement.spacedBy(10.dp)){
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
}

@Composable internal fun NucleotideCompanion(modifier:Modifier = Modifier, holding:Int? = null) {
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    val hour = now.hour
    val season = when(now.monthValue) {
        in 3..5 -> R.drawable.vault_home_nucleotide_spring
        in 6..8 -> R.drawable.vault_home_nucleotide_summer
        in 9..11 -> R.drawable.vault_home_nucleotide_autumn
        else -> R.drawable.vault_home_nucleotide_winter
    }
    var blink by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000)
            now = LocalDateTime.now()
        }
    }
    val daylight = hour in 5..17
    LaunchedEffect(daylight) {
        while (daylight && android.animation.ValueAnimator.areAnimatorsEnabled()) {
            delay(4800)
            blink = true
            delay(160)
            blink = false
        }
    }
    val pose = when {
        !daylight -> R.drawable.vault_home_nucleotide
        blink -> R.drawable.vault_home_nucleotide_blink
        hour < 12 -> R.drawable.vault_home_nucleotide_morning
        else -> R.drawable.vault_home_nucleotide_afternoon
    }
    val lift = rememberInfiniteTransition(label="Nucleotide").animateFloat(
        initialValue=0f, targetValue=3f,
        animationSpec=infiniteRepeatable(tween(2300), RepeatMode.Reverse), label="Breathing")
    Box(modifier.graphicsLayer { translationY = -lift.value.dp.toPx() }) {
        Image(painterResource(pose),null,Modifier.fillMaxSize())
        Image(painterResource(season),null,Modifier.matchParentSize())
        val hands = holding ?: if (daylight) R.drawable.vault_home_nucleotide_wave else R.drawable.vault_home_nucleotide_rest
        Image(painterResource(hands), null, Modifier.matchParentSize())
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
    Surface(shape=RoundedCornerShape(26.dp),color=plum,contentColor=ivory) {
        BoxWithConstraints(Modifier.fillMaxWidth().padding(start=18.dp,end=8.dp,top=20.dp,bottom=20.dp)) {
            val art = if(largeText) 76.dp else maxWidth * 0.46f
            val position=Modifier.align(if(largeText) Alignment.TopEnd else Alignment.CenterEnd).size(art)
            if(label=="DAILY DISCOVERY") StoryScene(sceneName(title),position) else NucleotideCompanion(position)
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

@Composable internal fun InterestPicker(initial:Set<String>,busy:Boolean,save:(Set<String>)->Unit) {
    var picks by remember(initial) { mutableStateOf(initial) }
    Row(verticalAlignment=Alignment.CenterVertically) {
        Text("What fascinates you?",fontFamily=Garamond,fontSize=29.sp,lineHeight=32.sp,modifier=Modifier.weight(1f))
        NucleotideCompanion(Modifier.size(80.dp))
    }
    Text("Pick topics for daily discoveries and your weekly digest. You’ll also get a few surprises.")
    Text("Your choices stay in this device’s vault. Daily alerts may show trait names on your lock screen.",style=MaterialTheme.typography.bodySmall)
    val options=topics + listOf(Triple("Women",R.drawable.vault_dial_you,rose),Triple("Surprise",R.drawable.vault_dial_overview,lilac))
    for((key,image,color) in options) {
        val surprise=key=="Surprise"
        val selected=if(surprise) picks.isEmpty() else key in picks
        val label=when(key) {
            "Women" -> "Women’s health"
            "Surprise" -> "Surprise me"
            "Aging" -> "Healthy aging"
            "Nutrition" -> "Nutrition & caffeine"
            else -> key
        }
        Surface(color=if(selected) color else ivory,shape=RoundedCornerShape(18.dp)) {
            Row(Modifier.fillMaxWidth().toggleable(value=selected,role=Role.Checkbox) {
                picks=when { surprise -> emptySet(); selected -> picks-key; else -> picks+key }
            }.padding(8.dp),verticalAlignment=Alignment.CenterVertically) {
                Image(painterResource(image),null,Modifier.size(42.dp))
                Text(label,Modifier.weight(1f).padding(horizontal=10.dp),style=MaterialTheme.typography.titleMedium)
                Checkbox(checked=selected,onCheckedChange=null)
            }
        }
    }
    Button(onClick={save(picks)},enabled=!busy,modifier=Modifier.fillMaxWidth()) { Text("Save interests") }
}

@Composable internal fun TraitNote(saved:String,save:(String)->Boolean) {
    var open by remember { mutableStateOf(false) }
    var draft by remember { mutableStateOf(saved) }
    if(saved.isNotEmpty()) Text(saved,maxLines=3,overflow=TextOverflow.Ellipsis)
    OutlinedButton(onClick={draft=saved;open=true}) {
        Image(painterResource(R.drawable.vault_dial_notes),null,Modifier.size(26.dp))
        Spacer(Modifier.width(8.dp))
        Text(if(saved.isBlank()) "Add a note" else "Edit note")
    }
    if(open) Dialog(onDismissRequest={open=false}) {
        var deleting by remember { mutableStateOf(false) }
        Surface(shape=RoundedCornerShape(24.dp)) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(18.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment=Alignment.CenterVertically) {
                    Text("My note",Modifier.weight(1f),fontFamily=Garamond,fontSize=28.sp)
                    NucleotideCompanion(Modifier.size(76.dp),R.drawable.vault_home_nucleotide_pencil)
                }
                Text("Encrypted on this device. Notes stay out of AI requests and share cards.",style=MaterialTheme.typography.bodySmall)
                OutlinedTextField(value=draft,onValueChange={draft=it},minLines=3,maxLines=7,label={Text("What comes to mind?")})
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
                    TextButton(onClick={open=false}) { Text("Cancel") }
                    Button(enabled=draft.isNotBlank(),onClick={if(save(draft)) open=false}) { Text("Save note") }
                }
                if(saved.isNotEmpty()) TextButton(onClick={deleting=true}) { Text("Delete note",color=MaterialTheme.colorScheme.error) }
            }
        }
        if(deleting) AlertDialog(onDismissRequest={deleting=false},title={Text("Delete this note?")},
            confirmButton={TextButton(onClick={if(save("")) open=false}){Text("Delete")}},
            dismissButton={TextButton(onClick={deleting=false}){Text("Cancel")}})
    }
}
