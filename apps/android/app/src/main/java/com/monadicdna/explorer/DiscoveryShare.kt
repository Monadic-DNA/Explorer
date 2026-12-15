package com.monadicdna.explorer

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import org.json.JSONObject
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.core.content.FileProvider
import androidx.core.content.res.ResourcesCompat
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val themes = mapOf("Plum" to 0xff28193d.toInt(),"Forest" to 0xff174b40.toInt(),"Berry" to 0xff782748.toInt())
private val illustrations = mapOf(
    "dial_coffee" to R.drawable.vault_dial_coffee,
    "home_sleep" to R.drawable.vault_home_sleep, "home_nutrition" to R.drawable.vault_home_nutrition,
    "home_appearance" to R.drawable.vault_home_appearance, "home_mind" to R.drawable.vault_home_mind,
    "dial_fitness" to R.drawable.vault_dial_fitness, "dial_health" to R.drawable.vault_dial_health,
    "dial_skin" to R.drawable.vault_dial_skin, "dial_you" to R.drawable.vault_dial_you,
    "dial_matches" to R.drawable.vault_dial_matches
)

internal fun discoveryBitmap(context:Context, card:JSONObject, theme:String, qr:Boolean):Bitmap {
    val bitmap = Bitmap.createBitmap(1080,1350,Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val ink = themes.getValue(theme)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color=ink }
    canvas.drawColor(0xfffffaf3.toInt())
    canvas.scale(3f,3f)
    fun image(id:Int,x:Int,y:Int,w:Int,h:Int=w) {
        val art=BitmapFactory.decodeResource(context.resources,id)
        canvas.drawBitmap(art,null,Rect(x,y,x+w,y+h),Paint(Paint.FILTER_BITMAP_FLAG))
    }
    canvas.drawRect(0f,0f,360f,75f,paint)
    if(card.has("fact")) {
        val key=Core.call("story_scene",json("name" to card.optString("title"))) as String
        image(scenes[key] ?: R.drawable.vault_story_lab,100,0,160,96)
    } else {
        image(R.drawable.vault_home_nucleotide_peek,60,0,240,103)
        image(illustrations[card.optString("art")] ?: R.drawable.vault_dial_traits,283,12,58)
    }
    fun centered(text:String,y:Float,size:Float,font:Int,lines:Int=1,x:Float=180f,width:Int=316) {
        val style=TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface=ResourcesCompat.getFont(context,font)
            textSize=size
            color=ink
        }
        val layout=StaticLayout.Builder.obtain(text,0,text.length,style,width)
            .setAlignment(Layout.Alignment.ALIGN_CENTER).setMaxLines(lines)
            .setEllipsize(TextUtils.TruncateAt.END).setIncludePad(false).build()
        canvas.save()
        canvas.translate(x-width/2f,y-layout.height/2f)
        layout.draw(canvas)
        canvas.restore()
    }
    val bold=R.font.space_grotesk_bold
    val regular=R.font.space_grotesk_regular
    val title=R.font.eb_garamond_medium
    val science=card.has("science")
    val full=card.has("fact")
    centered(if(science) "T H E   S C I E N C E" else "A   D N A   D I S C O V E R Y",110f,10f,bold)
    if(full) {
        centered(card.getString("title"),147f,23f,title,2)
        centered(card.getString("caption"),205f,15f,regular,3)
        centered("DID YOU KNOW?",if(science) 249f else 267f,10f,bold)
        centered(card.getString("fact"),if(science) 282f else 304f,13f,regular,3)
        if(science) {
            centered(card.getString("evidence"),326f,13f,bold)
            centered(card.getString("science"),352f,12f,regular,2)
        }
    } else {
        centered(card.getString("caption"),221f,26f,title,4)
        centered(card.optString("title"),325f,16f,bold,3)
    }
    canvas.drawRect(20f,374f,340f,375f,paint)
    val center=if(qr) 145f else 180f
    canvas.drawCircle(center-74,411f,17f,paint)
    image(R.drawable.vault_brand_mark,center.toInt()-86,399,24)
    centered("Monadic DNA",402f,17f,bold,x=center+15,width=150)
    centered("monadicdna.com",422f,12f,regular,x=center+15,width=150)
    if(qr) image(R.drawable.vault_share_qr,268,379,66)
    return bitmap
}

@Composable private fun CardChoices(options:List<String>,selected:String,onChange:(String)->Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(5.dp)) {
        options.forEach { name ->
            FilterChip(selected=selected==name,onClick={onChange(name)},label={Text(name)})
        }
    }
}

@Composable private fun CardOption(label:String,selected:Boolean,change:(Boolean)->Unit) {
    Row(Modifier.fillMaxWidth().toggleable(value=selected,role=androidx.compose.ui.semantics.Role.Checkbox,onValueChange=change)
        .heightIn(min=44.dp),verticalAlignment=Alignment.CenterVertically) {
        Checkbox(checked=selected,onCheckedChange=null)
        Spacer(Modifier.width(10.dp))
        Text(label)
    }
}

internal fun clearDiscoveryShares(cache: File) {
    File(cache,"discoveries").listFiles()?.filter {
        it.name.startsWith("discovery-") && it.extension == "png"
    }?.forEach { it.delete() }
}

private suspend fun shareDiscovery(context:Context, bitmap:Bitmap) {
    val uri = withContext(Dispatchers.IO) {
        val directory = File(context.cacheDir,"discoveries").apply { mkdirs() }
        directory.listFiles()?.filter { it.lastModified()<System.currentTimeMillis()-86_400_000 }?.forEach { it.delete() }
        val file = File.createTempFile("discovery-", ".png",directory)
        file.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG,100,it)) }
        FileProvider.getUriForFile(context,context.packageName+".fileprovider",file)
    }
    val send = Intent(Intent.ACTION_SEND).apply {
        type="image/png"
        putExtra(Intent.EXTRA_STREAM,uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(send,"Share discovery"))
}

@Composable internal fun DiscoveryShare(result:JSONObject, uncertain:Boolean) {
    var preview by remember(result) { mutableStateOf(false) }
    TextButton(onClick={preview=true}) {
        Icon(Icons.Default.Share,null,Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text("Share discovery card")
    }
    if(!preview) return
    val context=LocalContext.current
    val scope=rememberCoroutineScope()
    var format by remember { mutableStateOf("My discovery") }
    var theme by remember { mutableStateOf("Plum") }
    var qr by remember { mutableStateOf(false) }
    var consent by remember(format) { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var sharing by remember { mutableStateOf(false) }
    val funOnly=format=="Just for fun"
    val card=remember(result,format,consent) {
        Core.obj("discovery_card",json("result" to result,"uncertain" to uncertain,"format" to format,
            "includeName" to consent,"consent" to consent))
    }
    val bitmap = key(card,theme,qr) {
        produceState<Bitmap?>(null) {
            value = withContext(Dispatchers.Default) { discoveryBitmap(context,card,theme,qr) }
        }.value
    }
    val description=listOf("title","caption","fact","evidence","science").mapNotNull {
        card.optString(it).takeIf(String::isNotBlank)
    }.joinToString(" ")
    Dialog(onDismissRequest={preview=false},properties=androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth=false)) {
        Surface(Modifier.padding(10.dp).widthIn(max=500.dp),shape=MaterialTheme.shapes.large) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(14.dp)) {
                Text("Preview your card",style=MaterialTheme.typography.titleLarge)
                CardChoices(listOf("My discovery","The science","Just for fun"),format){format=it}
                if (bitmap == null) CircularProgressIndicator()
                else Image(bitmap.asImageBitmap(),description,Modifier.fillMaxWidth().heightIn(max=345.dp))
                CardChoices(themes.keys.toList(),theme){theme=it}
                CardOption(when(format) {
                    "Just for fun" -> "Include trait name"
                    "The science" -> "Include my trait, finding and study details"
                    else -> "Include my trait and personal finding"
                },consent){consent=it}
                CardOption("Add QR code for monadicdna.com",qr){qr=it}
                Text(if(!funOnly && !consent) "Showing a playful preview until you opt in." else "Only this image is shared. Review it for personal details.",style=MaterialTheme.typography.bodySmall)
                if(failed) Text("Couldn’t open sharing. Please try again.")
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
                    TextButton(onClick={preview=false}) { Text("Cancel") }
                    Button(enabled=bitmap != null && !sharing && (funOnly || consent),onClick={
                        if (bitmap == null) return@Button
                        sharing=true
                        scope.launch {
                            try { shareDiscovery(context,bitmap) }
                            catch(e:kotlinx.coroutines.CancellationException) { throw e }
                            catch(_:Exception) { failed=true }
                            finally { sharing=false }
                        }
                    }) { Text("Share image") }
                }
            }
        }
    }
}
