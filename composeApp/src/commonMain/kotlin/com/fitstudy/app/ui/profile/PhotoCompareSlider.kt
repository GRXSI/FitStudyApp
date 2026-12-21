package com.fitstudy.app.ui.profile

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

expect fun decodeProgressPhotoBitmap(bytes: ByteArray): ImageBitmap?

@Composable
fun PhotoCompareSlider(
    beforeBytes: ByteArray?,
    afterBytes: ByteArray?,
    beforeLabel: String,
    afterLabel: String,
    modifier: Modifier = Modifier
) {
    val beforeBitmap = remember(beforeBytes) { beforeBytes?.let(::decodeProgressPhotoBitmap) }
    val afterBitmap = remember(afterBytes) { afterBytes?.let(::decodeProgressPhotoBitmap) }
    var splitFraction by remember { mutableFloatStateOf(0.5f) }
    var sideBySide by remember { mutableStateOf(false) }

    if (beforeBitmap == null || afterBitmap == null) {
        Text(
            text = "Mindestens zwei Fortschrittsfotos dieser Pose erforderlich, um einen Vorher/Nachher-Vergleich zu zeigen.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = modifier
        )
        return
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = !sideBySide,
                onClick = { sideBySide = false },
                label = { Text("Schieberegler") }
            )
            FilterChip(
                selected = sideBySide,
                onClick = { sideBySide = true },
                label = { Text("Nebeneinander") }
            )
        }

        if (sideBySide) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(220.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    Image(
                        bitmap = beforeBitmap,
                        contentDescription = "Vorher ($beforeLabel)",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    Text(
                        text = beforeLabel.ifBlank { "Vorher" },
                        color = Color.White,
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .background(Color.Black.copy(alpha = 0.55f))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    Image(
                        bitmap = afterBitmap,
                        contentDescription = "Nachher ($afterLabel)",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    Text(
                        text = afterLabel.ifBlank { "Nachher" },
                        color = Color.White,
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .background(Color.Black.copy(alpha = 0.55f))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }
        } else {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(3f / 4f)
                    .background(Color.Black)
                    .clipToBounds()
            ) {
                val totalWidth = maxWidth
                Image(
                    bitmap = afterBitmap,
                    contentDescription = "Nachher ($afterLabel)",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .width(totalWidth * splitFraction)
                        .clipToBounds()
                ) {
                    Image(
                        bitmap = beforeBitmap,
                        contentDescription = "Vorher ($beforeLabel)",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxHeight()
                            .width(totalWidth)
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .width(2.dp)
                        .offset(x = totalWidth * splitFraction)
                        .background(Color.White)
                )
                Text(
                    text = beforeLabel.ifBlank { "Vorher" },
                    color = Color.White,
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp)
                        .background(Color.Black.copy(alpha = 0.55f))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                )
                Text(
                    text = afterLabel.ifBlank { "Nachher" },
                    color = Color.White,
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                        .background(Color.Black.copy(alpha = 0.55f))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Vorher", style = MaterialTheme.typography.labelMedium)
                Text("${(splitFraction * 100f).roundToInt()} %", style = MaterialTheme.typography.labelMedium)
                Text("Nachher", style = MaterialTheme.typography.labelMedium)
            }
            Slider(
                value = splitFraction,
                onValueChange = { splitFraction = it.coerceIn(0f, 1f) },
                valueRange = 0f..1f
            )
        }
    }
}
