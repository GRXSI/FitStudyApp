package com.fitstudy.app.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp
import kotlinx.datetime.LocalDate
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Lightweight bundled Material-style vector icons so we stay zero-dependency and avoid
 * bloating the APK with material-icons-extended.
 */
object FitStudyIcons {
    val Today: ImageVector by lazy {
        simpleIcon("Today") {
            moveTo(4f, 6f); lineTo(20f, 6f); lineTo(20f, 20f); lineTo(4f, 20f); close()
            moveTo(4f, 10f); lineTo(20f, 10f)
            moveTo(8f, 3f); lineTo(8f, 7f)
            moveTo(16f, 3f); lineTo(16f, 7f)
            moveTo(8f, 14f); lineTo(12f, 14f)
        }
    }

    val Nutrition: ImageVector by lazy {
        simpleIcon("Nutrition") {
            moveTo(7f, 3f); lineTo(7f, 11f)
            moveTo(5f, 3f); lineTo(5f, 8f); lineTo(9f, 8f); lineTo(9f, 3f)
            moveTo(7f, 11f); lineTo(7f, 21f)
            moveTo(16f, 3f); lineTo(16f, 21f)
            moveTo(16f, 3f); lineTo(19f, 8f); lineTo(19f, 13f); lineTo(16f, 13f)
        }
    }

    val Training: ImageVector by lazy {
        simpleIcon("Training") {
            moveTo(3f, 9f); lineTo(3f, 15f)
            moveTo(6f, 7f); lineTo(6f, 17f)
            moveTo(6f, 12f); lineTo(18f, 12f)
            moveTo(18f, 7f); lineTo(18f, 17f)
            moveTo(21f, 9f); lineTo(21f, 15f)
        }
    }

    val Study: ImageVector by lazy {
        simpleIcon("Study") {
            moveTo(3f, 6f); lineTo(12f, 9f); lineTo(21f, 6f); lineTo(21f, 18f); lineTo(12f, 21f); lineTo(3f, 18f); close()
            moveTo(12f, 9f); lineTo(12f, 21f)
        }
    }

    val Profile: ImageVector by lazy {
        simpleIcon("Profile") {
            moveTo(12f, 5f)
            lineTo(15f, 8f); lineTo(12f, 11f); lineTo(9f, 8f); close()
            moveTo(5f, 20f); lineTo(7f, 15f); lineTo(17f, 15f); lineTo(19f, 20f)
        }
    }

    val Lock: ImageVector by lazy {
        simpleIcon("Lock") {
            moveTo(6f, 11f); lineTo(18f, 11f); lineTo(18f, 20f); lineTo(6f, 20f); close()
            moveTo(8f, 11f); lineTo(8f, 7f); lineTo(12f, 4f); lineTo(16f, 7f); lineTo(16f, 11f)
            moveTo(12f, 14f); lineTo(12f, 17f)
        }
    }

    val Sparkle: ImageVector by lazy {
        simpleIcon("Sparkle") {
            moveTo(12f, 3f); lineTo(14f, 10f); lineTo(21f, 12f); lineTo(14f, 14f)
            lineTo(12f, 21f); lineTo(10f, 14f); lineTo(3f, 12f); lineTo(10f, 10f); close()
        }
    }

    val Flame: ImageVector by lazy {
        simpleIcon("Flame") {
            moveTo(12f, 3f); lineTo(16f, 9f); lineTo(18f, 14f); lineTo(15f, 19f)
            lineTo(12f, 21f); lineTo(9f, 19f); lineTo(6f, 14f); lineTo(9f, 9f); close()
        }
    }

    val WaterDrop: ImageVector by lazy {
        simpleIcon("WaterDrop") {
            moveTo(12f, 3f); lineTo(18f, 13f); lineTo(16f, 19f); lineTo(12f, 21f)
            lineTo(8f, 19f); lineTo(6f, 13f); close()
        }
    }

    val Moon: ImageVector by lazy {
        simpleIcon("Moon") {
            moveTo(15f, 4f); lineTo(10f, 6f); lineTo(7f, 11f); lineTo(9f, 17f)
            lineTo(15f, 20f); lineTo(19f, 17f); lineTo(14f, 15f); lineTo(13f, 9f); close()
        }
    }

    val Scanner: ImageVector by lazy {
        simpleIcon("Scanner") {
            moveTo(4f, 8f); lineTo(4f, 4f); lineTo(8f, 4f)
            moveTo(16f, 4f); lineTo(20f, 4f); lineTo(20f, 8f)
            moveTo(4f, 16f); lineTo(4f, 20f); lineTo(8f, 20f)
            moveTo(16f, 20f); lineTo(20f, 20f); lineTo(20f, 16f)
            moveTo(6f, 12f); lineTo(18f, 12f)
        }
    }

    val PoseAi: ImageVector by lazy {
        simpleIcon("PoseAi") {
            moveTo(12f, 4f); lineTo(14f, 6f); lineTo(12f, 8f); lineTo(10f, 6f); close()
            moveTo(12f, 8f); lineTo(12f, 14f)
            moveTo(6f, 10f); lineTo(18f, 10f)
            moveTo(12f, 14f); lineTo(8f, 20f)
            moveTo(12f, 14f); lineTo(16f, 20f)
        }
    }

    val ShoppingCart: ImageVector by lazy {
        simpleIcon("ShoppingCart") {
            moveTo(3f, 5f); lineTo(6f, 5f); lineTo(8f, 15f); lineTo(19f, 15f); lineTo(21f, 8f); lineTo(7f, 8f)
            moveTo(9f, 19f); lineTo(10f, 19f)
            moveTo(17f, 19f); lineTo(18f, 19f)
        }
    }

    val Play: ImageVector by lazy {
        simpleIcon("Play") {
            moveTo(7f, 5f); lineTo(19f, 12f); lineTo(7f, 19f); close()
        }
    }

    val Analytics: ImageVector by lazy {
        simpleIcon("Analytics") {
            moveTo(4f, 19f); lineTo(20f, 19f)
            moveTo(7f, 16f); lineTo(7f, 11f)
            moveTo(12f, 16f); lineTo(12f, 7f)
            moveTo(17f, 16f); lineTo(17f, 4f)
        }
    }

    val CameraAi: ImageVector by lazy {
        simpleIcon("CameraAi") {
            moveTo(4f, 8f); lineTo(7f, 8f); lineTo(9f, 5f); lineTo(15f, 5f); lineTo(17f, 8f); lineTo(20f, 8f)
            lineTo(20f, 19f); lineTo(4f, 19f); close()
            moveTo(12f, 10f); lineTo(14.5f, 12.5f); lineTo(12f, 15f); lineTo(9.5f, 12.5f); close()
        }
    }

    val ChefHat: ImageVector by lazy {
        simpleIcon("ChefHat") {
            moveTo(6f, 13f); lineTo(6f, 19f); lineTo(18f, 19f); lineTo(18f, 13f)
            moveTo(6f, 13f); lineTo(4f, 10f); lineTo(7f, 7f); lineTo(10f, 5f); lineTo(14f, 5f); lineTo(17f, 7f); lineTo(20f, 10f); lineTo(18f, 13f)
            moveTo(6f, 16f); lineTo(18f, 16f)
        }
    }

    val Swap: ImageVector by lazy {
        simpleIcon("Swap") {
            moveTo(4f, 9f); lineTo(20f, 9f); lineTo(16f, 5f)
            moveTo(20f, 15f); lineTo(4f, 15f); lineTo(8f, 19f)
        }
    }

    val Chat: ImageVector by lazy {
        simpleIcon("Chat") {
            moveTo(4f, 5f); lineTo(20f, 5f); lineTo(20f, 16f); lineTo(10f, 16f); lineTo(5f, 20f); lineTo(5f, 16f); lineTo(4f, 16f); close()
            moveTo(8f, 10f); lineTo(16f, 10f)
        }
    }

    val Info: ImageVector by lazy {
        simpleIcon("Info") {
            moveTo(12f, 3f); lineTo(21f, 12f); lineTo(12f, 21f); lineTo(3f, 12f); close()
            moveTo(12f, 8f); lineTo(12f, 8.5f)
            moveTo(12f, 11f); lineTo(12f, 16f)
        }
    }

    val Program: ImageVector by lazy {
        simpleIcon("Program") {
            moveTo(5f, 4f); lineTo(19f, 4f); lineTo(19f, 20f); lineTo(5f, 20f); close()
            moveTo(9f, 9f); lineTo(15f, 9f)
            moveTo(9f, 13f); lineTo(15f, 13f)
            moveTo(9f, 17f); lineTo(13f, 17f)
        }
    }

    val Share: ImageVector by lazy {
        simpleIcon("Share") {
            moveTo(12f, 15f); lineTo(12f, 4f)
            moveTo(8f, 8f); lineTo(12f, 4f); lineTo(16f, 8f)
            moveTo(5f, 14f); lineTo(5f, 19f); lineTo(19f, 19f); lineTo(19f, 14f)
        }
    }

    private fun simpleIcon(
        name: String,
        builder: androidx.compose.ui.graphics.vector.PathBuilder.() -> Unit
    ): ImageVector = ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).apply {
        path(
            fill = null,
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 1.9f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
            pathBuilder = builder
        )
    }.build()
}

fun formatOneDecimalDe(value: Double): String {
    val tenths = (value * 10.0).roundToInt()
    val sign = if (tenths < 0) "-" else ""
    val absTenths = abs(tenths)
    return "$sign${absTenths / 10},${absTenths % 10}"
}

fun formatTwoDecimalsDe(value: Double): String {
    val hundredths = (value * 100.0).roundToInt()
    val sign = if (hundredths < 0) "-" else ""
    val absVal = abs(hundredths)
    val frac = (absVal % 100).toString().padStart(2, '0')
    return "$sign${absVal / 100},$frac"
}

fun formatDateDe(date: LocalDate): String {
    val day = date.dayOfMonth.toString().padStart(2, '0')
    val month = date.monthNumber.toString().padStart(2, '0')
    return "$day.$month.${date.year}"
}

fun formatCountdownMmSs(seconds: Int): String {
    val safe = maxOf(0, seconds)
    val mins = (safe / 60).toString().padStart(2, '0')
    val secs = (safe % 60).toString().padStart(2, '0')
    return "$mins:$secs"
}

fun formatElapsedHhMmSs(seconds: Long): String {
    val safe = maxOf(0L, seconds)
    val hours = safe / 3600L
    val mins = (safe % 3600L) / 60L
    val secs = safe % 60L
    return if (hours > 0L) {
        "${hours.toString().padStart(2, '0')}:${mins.toString().padStart(2, '0')}:${secs.toString().padStart(2, '0')}"
    } else {
        "${mins.toString().padStart(2, '0')}:${secs.toString().padStart(2, '0')}"
    }
}

fun parseDoubleDe(raw: String): Double? =
    raw.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() }

fun parseIntSafe(raw: String): Int? =
    raw.trim().toIntOrNull()

fun parseLocalDateFlexible(raw: String): LocalDate? {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return null
    runCatching { return LocalDate.parse(trimmed) }
    val parts = trimmed.split('.')
    if (parts.size == 3) {
        val day = parts[0].toIntOrNull() ?: return null
        val month = parts[1].toIntOrNull() ?: return null
        val year = parts[2].toIntOrNull() ?: return null
        return runCatching { LocalDate(year, month, day) }.getOrNull()
    }
    return null
}
