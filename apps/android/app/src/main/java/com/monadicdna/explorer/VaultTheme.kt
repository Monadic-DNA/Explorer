package com.monadicdna.explorer

import androidx.compose.animation.core.animateFloat
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal val plum = Color(0xFF28193D)
internal val gold = Color(0xFFF6CC90)
internal val ivory = Color(0xFFFFFAF3)
internal val lilac = Color(0xFFE8E3F7)
internal val sage = Color(0xFFDFECDE)
internal val peach = Color(0xFFF9E4D8)
internal val rose = Color(0xFFF6DEE4)

val SpaceGrotesk = FontFamily(Font(R.font.space_grotesk_light, FontWeight.Light), Font(R.font.space_grotesk_regular), Font(R.font.space_grotesk_bold, FontWeight.Bold))
val Garamond = FontFamily(Font(R.font.eb_garamond_medium, FontWeight.Medium))

@Composable fun VaultTheme(content: @Composable () -> Unit) {
    val base = Typography()
    fun TextStyle.brand() = copy(fontFamily = SpaceGrotesk)
    MaterialTheme(
        colorScheme = lightColorScheme(
            primary = Color(0xFF512568), onPrimary = Color.White,
            secondary = Color(0xFF512568), onSecondary = Color.White,
            primaryContainer = lilac, onPrimaryContainer = Color(0xFF512568),
            secondaryContainer = VaultColors.purple100, onSecondaryContainer = Color(0xFF512568),
            background = ivory, onBackground = plum,
            surface = ivory, onSurface = plum,
            surfaceVariant = VaultColors.purple100, onSurfaceVariant = plum,
            surfaceContainer = Color.White, surfaceContainerHighest = lilac, surfaceContainerHigh = VaultColors.purple100,
            outline = Color(0xFF806F86), outlineVariant = Color(0xFFD6C9D8)
        ),
        typography = Typography(
            displayLarge=base.displayLarge.brand(), displayMedium=base.displayMedium.brand(), displaySmall=base.displaySmall.brand(),
            headlineLarge=base.headlineLarge.brand().copy(fontWeight=FontWeight.Bold), headlineMedium=base.headlineMedium.copy(fontFamily=Garamond), headlineSmall=base.headlineSmall.brand(),
            titleLarge=base.titleLarge.copy(fontFamily=Garamond,fontSize=25.sp,lineHeight=29.sp), titleMedium=base.titleMedium.brand(), titleSmall=base.titleSmall.brand(),
            // Long passages use regular weight; Light is reserved for the display hero.
            bodyLarge=base.bodyLarge.brand().copy(fontWeight=FontWeight.Normal), bodyMedium=base.bodyMedium.brand(), bodySmall=base.bodySmall.brand(),
            labelLarge=base.labelLarge.brand(), labelMedium=base.labelMedium.brand(), labelSmall=base.labelSmall.brand()
        ),
        shapes = Shapes(extraSmall=RoundedCornerShape(10.dp), small=RoundedCornerShape(16.dp), medium=RoundedCornerShape(24.dp), large=RoundedCornerShape(32.dp), extraLarge=RoundedCornerShape(40.dp)),
        content=content
    )
}

@Composable internal fun SectionCover(label: String, title: String, art: Int, compact: Boolean = false) {
    Surface(color=plum, contentColor=ivory, shape=RoundedCornerShape(if(compact) 20.dp else 26.dp)) {
        Row(Modifier.fillMaxWidth().padding(start=20.dp,end=14.dp,top=12.dp,bottom=12.dp),
            verticalAlignment=Alignment.CenterVertically, horizontalArrangement=Arrangement.spacedBy(10.dp)) {
            Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(6.dp)) {
                Text(label.uppercase(), color=gold, style=MaterialTheme.typography.labelSmall,
                    fontWeight=FontWeight.Bold,letterSpacing=1.5.sp)
                Text(title,fontFamily=Garamond,fontSize=if(compact) 26.sp else 32.sp,
                    lineHeight=if(compact) 28.sp else 34.sp)
            }
            when(art) {
                R.drawable.vault_home_nucleotide_letter -> NucleotideCompanion(Modifier.size(88.dp),art)
                R.drawable.vault_dial_notes -> NucleotideCompanion(Modifier.size(88.dp),R.drawable.vault_home_nucleotide_pencil)
                R.drawable.vault_dial_favorites -> NucleotideCompanion(Modifier.size(88.dp),R.drawable.vault_home_nucleotide_favorites)
                R.drawable.vault_dial_journal -> NucleotideCompanion(Modifier.size(88.dp),R.drawable.vault_home_nucleotide_journal)
                else -> Image(painterResource(art),null,Modifier.size(if(compact) 66.dp else 96.dp))
            }
        }
    }
}

@Composable internal fun IllustratedLink(title:String, art:Int, background:Color, action:()->Unit) {
    Surface(onClick=action, color=background, contentColor=plum, shape=RoundedCornerShape(20.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min=76.dp).padding(horizontal=14.dp,vertical=10.dp),
            verticalAlignment=Alignment.CenterVertically, horizontalArrangement=Arrangement.spacedBy(12.dp)) {
            Image(painterResource(art),null,Modifier.size(50.dp))
            Text(title,Modifier.weight(1f),fontFamily=Garamond,fontSize=23.sp,lineHeight=25.sp)
            Text("→",fontSize=20.sp)
        }
    }
}

// Vault's StarLoaderView: colored stars spin and pulse around the brand mark while the app works.
// The brand mark is white-on-dark art, so the dark star anchors the loader on the light canvas.
@Composable fun VaultStarLoader(modifier: Modifier = Modifier, central: Int = R.drawable.vault_star) {
    val infinite = androidx.compose.animation.core.rememberInfiniteTransition(label="vault-stars")
    val spin by infinite.animateFloat(0f, 360f, androidx.compose.animation.core.infiniteRepeatable(androidx.compose.animation.core.tween(4000, easing=androidx.compose.animation.core.LinearEasing)), label="spin")
    val stars = listOf(R.drawable.vault_star_orange, R.drawable.vault_star_blue, R.drawable.vault_star_purple, R.drawable.vault_star_yellow)
    Box(modifier.size(120.dp), contentAlignment=Alignment.Center) {
        Image(painterResource(central), contentDescription=null, modifier=Modifier.size(56.dp))
        stars.forEachIndexed { index, resource ->
            val pulse by infinite.animateFloat(1f, 0.8f, androidx.compose.animation.core.infiniteRepeatable(androidx.compose.animation.core.tween(1200), androidx.compose.animation.core.RepeatMode.Reverse, initialStartOffset=androidx.compose.animation.core.StartOffset(index*200)), label="pulse$index")
            val angle = index * Math.PI / 2
            Image(painterResource(resource), contentDescription=null, modifier=Modifier
                .offset(x=(kotlin.math.cos(angle)*50).dp, y=(kotlin.math.sin(angle)*50).dp)
                .size(20.dp)
                .rotate(spin)
                .graphicsLayer { scaleX=pulse; scaleY=pulse })
        }
    }
}

// The shared Rust core classifies traits; native views choose the corresponding Vault palette.
fun vaultCardPalette(category: String): Pair<Color, Color> = when(category) {
    "cardiometabolic", "immune", "medication" -> VaultColors.green200 to VaultColors.green900
    "sleep_energy" -> VaultColors.yellow200 to VaultColors.yellow900
    "body_composition" -> VaultColors.blue200 to VaultColors.blue900
    else -> lilac to Color(0xFF512568)
}
