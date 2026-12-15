package com.monadicdna.explorer

import android.content.Context
import android.util.Base64
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

internal val scenes=mapOf(
    "coffee" to R.drawable.vault_story_coffee, "garden" to R.drawable.vault_story_garden,
    "heart" to R.drawable.vault_story_heart, "lab" to R.drawable.vault_story_lab,
    "library" to R.drawable.vault_story_library, "measure" to R.drawable.vault_story_measure,
    "mirror" to R.drawable.vault_story_mirror, "moon" to R.drawable.vault_story_moon,
    "mountain" to R.drawable.vault_story_mountain, "music" to R.drawable.vault_story_music,
    "taste" to R.drawable.vault_story_taste, "tree" to R.drawable.vault_story_tree
)

@Composable internal fun sceneName(name:String)=remember(name) {
    if(name=="Are you a night owl?") "moon" else Core.call("story_scene",json("name" to name)) as String
}

@Composable internal fun StoryScene(scene:String,modifier:Modifier=Modifier) {
    val shimmer=rememberInfiniteTransition(label="Starlight").animateFloat(
        initialValue=0.25f,targetValue=1f,animationSpec=infiniteRepeatable(tween(1700),RepeatMode.Reverse),label="Star")
    Box(modifier,contentAlignment=Alignment.Center) {
        Image(painterResource(scenes[scene] ?: R.drawable.vault_story_lab),null,Modifier.fillMaxSize())
        Text("✦",color=gold,fontSize=24.sp,modifier=Modifier.align(Alignment.TopEnd).padding(12.dp).graphicsLayer {
            alpha=shimmer.value;scaleX=0.6f+alpha*0.5f;scaleY=scaleX
        })
    }
}

@Composable internal fun StoryLinks(model:ExplorerModel) {
    IllustratedLink("My DNA Story",R.drawable.vault_story_library,lilac){model.openStory()}
    TextButton(onClick={model.openStory(true)},enabled=!model.busy){Text("Replay my first discoveries")}
}

private fun printableStory(context:Context,book:JSONObject,coverName:String):String {
    val keys=book.getJSONArray("chapters").objects().map { it.getJSONArray("items").getJSONObject(0).getString("scene") } + "library"
    val art=JSONObject()
    for(key in keys.distinct()) {
        context.resources.openRawResource(scenes[key] ?: R.drawable.vault_story_lab).use {
            art.put(key,Base64.encodeToString(it.readBytes(),Base64.NO_WRAP))
        }
    }
    return Core.call("story_html",json("book" to book,"art" to art,"coverName" to coverName)) as String
}

@Composable private fun Finding(item:JSONObject,open:(Int)->Unit,large:Boolean) {
    Text(item.getString("name"),fontFamily=Garamond,fontSize=if(large) 32.sp else 24.sp,lineHeight=if(large) 35.sp else 27.sp,color=plum)
    if(large) Text(item.getString("fact"))
    Text(item.getString("finding"),style=MaterialTheme.typography.bodyMedium)
    Text(listOf(item.getString("evidence"),item.optString("accession"),item.optString("p").takeIf{it.isNotBlank()}?.let{"p $it"}.orEmpty())
        .filter{it.isNotBlank()}.joinToString("  ·  "),style=MaterialTheme.typography.bodySmall)
    TextButton(onClick={open(item.getInt("id"))}){Text("Explore this match ↗")}
}

@Composable internal fun FirstDiscoveries(items:List<JSONObject>,open:(Int)->Unit,read:()->Unit) {
    val pager=rememberPagerState(pageCount={items.size})
    val scope=rememberCoroutineScope()
    Column(Modifier.fillMaxSize()) {
        Text("Discovery ${pager.currentPage+1} of ${items.size}",style=MaterialTheme.typography.labelLarge)
        LinearProgressIndicator(progress={(pager.currentPage+1f)/items.size},modifier=Modifier.fillMaxWidth().padding(vertical=10.dp))
        HorizontalPager(state=pager,modifier=Modifier.weight(1f),verticalAlignment=Alignment.Top) { page ->
            val item=items[page]
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal=4.dp),
                verticalArrangement=Arrangement.spacedBy(12.dp)) {
                StoryScene(item.getString("scene"),Modifier.fillMaxWidth().aspectRatio(5f/3))
                Finding(item,open,true)
                Text("One variant can’t predict your health or personality.",style=MaterialTheme.typography.bodySmall)
            }
        }
        val last=pager.currentPage==items.lastIndex
        Button(onClick={if(last) read() else scope.launch {pager.animateScrollToPage(pager.currentPage+1)}},
            modifier=Modifier.fillMaxWidth().heightIn(min=52.dp)) {
            Text(if(last) "Open My DNA Story" else "Next discovery →")
        }
    }
}

@Composable internal fun StoryReader(model:ExplorerModel,book:JSONObject,account:()->Unit,save:(String)->Unit) {
    var intro by remember {mutableStateOf(model.storyIntro)}
    var chapter by remember {mutableIntStateOf(-1)}
    val chapters=book.getJSONArray("chapters").objects()
    val context=LocalContext.current
    val scope=rememberCoroutineScope()
    var coverName by remember { mutableStateOf("") }
    var printing by remember {mutableStateOf(false)}
    fun close(){model.closeStory()}
    if(model.selectedStudy!=null) return
    Dialog(onDismissRequest={if(chapter>=0)chapter=-1 else close()},properties=DialogProperties(usePlatformDefaultWidth=false)) {
        Surface(color=ivory,contentColor=plum,modifier=Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().systemBarsPadding().padding(horizontal=22.dp,vertical=12.dp)) {
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                    if(chapter>=0) TextButton(onClick={chapter=-1}){Text("← Contents")}
                    else Text("MONADIC DNA",style=MaterialTheme.typography.labelLarge,letterSpacing=2.sp)
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick={close()}){Text(if(intro) "Skip" else "Close")}
                }
                if(intro) FirstDiscoveries(book.getJSONArray("first").objects(),model::openTraitNotification){intro=false}
                else key(chapter) {
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(14.dp)) {
                        if(chapter<0) {
                            Text("My DNA Story",fontFamily=Garamond,fontSize=39.sp,lineHeight=43.sp)
                            StoryScene("library",Modifier.fillMaxWidth().aspectRatio(5f/3))
                            Text("Your illustrated collection of research matches. One association can’t predict your health.",style=MaterialTheme.typography.bodyMedium)
                            for((index,c) in chapters.withIndex()) {
                                val locked=index>0 && !model.premiumActive
                                val scene=c.getJSONArray("items").getJSONObject(0).getString("scene")
                                Surface(onClick={if(locked) account() else chapter=index},color=if(index%2==0) lilac else sage,
                                    shape=RoundedCornerShape(18.dp),enabled=!model.busy) {
                                    Row(Modifier.fillMaxWidth().padding(12.dp),verticalAlignment=Alignment.CenterVertically) {
                                        Image(painterResource(scenes[scene] ?: R.drawable.vault_story_lab),null,Modifier.width(72.dp).height(46.dp))
                                        Text(c.getString("title"),Modifier.weight(1f).padding(horizontal=8.dp),fontFamily=Garamond,fontSize=22.sp)
                                        Text(if(locked) "Premium" else "→",style=MaterialTheme.typography.labelLarge)
                                    }
                                }
                            }
                            if(!model.premiumActive) {
                                Text("Read the first chapter free. Premium includes the full book, optional AI reflections and an illustrated PDF.")
                                Button(onClick=account){Text("See Premium options")}
                            } else {
                                Text("AI can write chapter openings and questions. Only chapter themes and selected trait names go into this prompt.")
                                Consent(model)
                                if(model.busy) {LinearProgressIndicator(Modifier.fillMaxWidth());Text(model.status)}
                                model.error?.let { Text(it,color=MaterialTheme.colorScheme.error) }
                                Button(enabled=model.shareResultsWithLLM && !model.busy,onClick={model.writeStory()}) {
                                    Text(if(book.optBoolean("enhanced")) "Refresh AI reflections" else "Add AI reflections")
                                }
                                OutlinedTextField(value=coverName,onValueChange={coverName=it.take(48)},label={Text("Name on PDF cover (optional)")},singleLine=true)
                                OutlinedButton(enabled=!printing && !model.busy,onClick={
                                    printing=true
                                    scope.launch {
                                        try {
                                            val html=withContext(Dispatchers.Default){printableStory(context,book,coverName)}
                                            if(model.dataUnlocked && model.premiumActive) save(html)
                                        } finally {printing=false}
                                    }
                                }) {Text(if(printing) "Preparing your book…" else "Save illustrated PDF")}
                                Text("The PDF includes your personal findings. Save it somewhere private.",style=MaterialTheme.typography.bodySmall)
                            }
                        } else if(chapter==0 || model.premiumActive) {
                            val c=chapters[chapter]
                            val items=c.getJSONArray("items").objects()
                            Text("CHAPTER ${chapter+1}",style=MaterialTheme.typography.labelLarge)
                            Text(c.getString("title"),fontFamily=Garamond,fontSize=34.sp,lineHeight=38.sp)
                            StoryScene(items.first().getString("scene"),Modifier.fillMaxWidth().aspectRatio(5f/3))
                            Text(c.getString("opening"),fontFamily=Garamond,fontSize=23.sp,lineHeight=28.sp)
                            Text(c.getString("bridge"))
                            for(item in items){ HorizontalDivider();Finding(item,model::openTraitNotification,false) }
                            Text(c.getString("question"),fontFamily=Garamond,fontSize=24.sp,lineHeight=28.sp)
                            if(book.optBoolean("enhanced")) Text("Opening and question written with AI.",style=MaterialTheme.typography.bodySmall)
                            if(chapter<chapters.lastIndex) Button(onClick={if(model.premiumActive) chapter++ else account()}) {
                                Text(if(model.premiumActive) "Next chapter →" else "Explore Premium")
                            }
                        } else { Button(onClick=account){Text("See Premium options")} }
                    }
                }
            }
        }
    }
}
