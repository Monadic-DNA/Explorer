package com.monadicdna.explorer

import android.animation.ValueAnimator
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import org.json.JSONObject
import java.time.Year
import kotlin.math.sin

@Composable internal fun ExplanationProgress(status: String) {
    val phase = if (ValueAnimator.areAnimatorsEnabled()) {
        rememberInfiniteTransition(label="DNA").animateFloat(
            0f, (2 * Math.PI).toFloat(),
            infiniteRepeatable(tween(2200, easing=LinearEasing)), label="Helix rotation"
        )
    } else null
    Row(Modifier.fillMaxWidth().background(
        Brush.horizontalGradient(listOf(Color(0xFF390863), Color(0xFF633593))), RoundedCornerShape(22.dp)
    ).padding(horizontal=18.dp, vertical=14.dp), verticalAlignment=Alignment.CenterVertically,
        horizontalArrangement=Arrangement.spacedBy(16.dp)) {
        Canvas(Modifier.size(76.dp,32.dp)) {
            val angle = phase?.value ?: 0f
            for (i in 0..12) {
                val x = 2.dp.toPx() + (size.width - 4.dp.toPx()) * i / 12
                val wave = sin(angle + i * 0.52f)
                val a = Offset(x, center.y + wave * size.height * 0.38f)
                val b = Offset(x, size.height - a.y)
                drawLine(Color.White.copy(alpha=0.32f),a,b,1.dp.toPx())
                drawCircle(Color(0xFF88F1ED),2.dp.toPx(),a)
                drawCircle(Color(0xFFFFCEE5),2.dp.toPx(),b)
            }
        }
        Text(status,Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
            color=Color.White,style=MaterialTheme.typography.labelLarge)
    }
}

@Composable internal fun StudyQuality(study: JSONObject, result: JSONObject?) {
    val rows = remember(study,result) {
        Core.arr("study_quality",json("study" to study,"result" to result,"year" to Year.now().value)).objects()
    }
    Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface, RoundedCornerShape(22.dp))
        .padding(18.dp), verticalArrangement=Arrangement.spacedBy(12.dp)) {
        Text("Study quality & context",style=MaterialTheme.typography.titleMedium)
        for (row in rows) {
            val (icon, tint) = when(row.getString("tone")) {
                "strong" -> Icons.Default.CheckCircle to Color(0xFF137568)
                "caution" -> Icons.Default.WarningAmber to Color(0xFFA35414)
                else -> Icons.Default.Info to MaterialTheme.colorScheme.primary
            }
            HorizontalDivider(color=MaterialTheme.colorScheme.outlineVariant.copy(alpha=0.5f))
            Row(horizontalArrangement=Arrangement.spacedBy(10.dp)){
                Icon(icon,contentDescription=null,Modifier.size(19.dp),tint=tint)
                Column(verticalArrangement=Arrangement.spacedBy(3.dp)){
                    Text(row.getString("title"),style=MaterialTheme.typography.labelLarge)
                    Text(row.getString("value"),style=MaterialTheme.typography.bodyMedium)
                    val note = row.getString("note")
                    if(note.isNotEmpty()) Text(note,style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}
