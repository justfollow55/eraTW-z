package com.eratw.port.android.textzone

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.min

/**
 * Matte Obsidian & Warm-Paper Ink minimalist design tokens.
 * Restrained neutral monochrome surfaces separated by 0.5dp hairlines and a single calm warm-sand accent.
 */
internal object SglPalette {
    val Backdrop = Color(0xFF09090B)
    val Surface = Color(0xFF0F0F12)
    val SurfaceElevated = Color(0xFF141418)
    val Recessed = Color(0xFF121216)
    val HeaderBg = Color(0xFF0C0C0F)

    val BtnBg = Color(0xFF17171C)
    val BtnBgAlt = Color(0xFF1B1B21)
    val BtnBgPressed = Color(0xFF24242C)
    val BtnBgDisabled = Color(0xFF111114)
    val PillDarkBg = Color(0xE6111114)

    val BorderGutter = Color(0xFF18181D)
    val BorderSubtle = Color(0xFF202026)
    val BorderMuted = Color(0xFF2C2C34)

    val Gold = Color(0xFFD2C1A0)
    val GoldBright = Color(0xFFE4D6BC)
    val GoldMuted = Color(0xFF968A74)
    val GoldBg = Color(0x18D2C1A0)
    val GoldBorderDim = Color(0x45D2C1A0)

    val Ink = Color(0xFFECECEF)
    val InkSecondary = Color(0xFF9696A0)
    val InkMuted = Color(0xFF5E5E68)
    val InkDisabled = Color(0xFF404048)
    val InkOnGold = Color(0xFF111114)

    val Stamina = Color(0xFF7AB37C)
    val StaminaLow = Color(0xFFC99B62)
    val StaminaCrit = Color(0xFFC96B73)
    val Energy = Color(0xFF6A9BC2)
    val Tsp = Color(0xFF9483BD)
    val ApFill = Color(0xFFDCDCE4)
    val ApEmpty = Color(0xFF14141A)
    val NotifyRed = Color(0xFFC96B73)
    val DeltaPos = Color(0xFF7AB37C)
    val DeltaNeg = Color(0xFFC96B73)

    val ErrorAccent = Color(0xFFC96B73)
    val ErrorBg = Color(0x1FC96B73)
    val DialogueSurface = Color(0xFF111115)
    val DialogueBorder = Color(0xFF23232A)
    val MapAccent = Color(0xFF8AB89A)
    val CanvasAccent = Color(0xFFA89CC4)
}

internal val CARD_SHAPE = RoundedCornerShape(0.dp)
internal val DIALOGUE_SHAPE = RoundedCornerShape(2.dp)
internal val CHOICE_SHAPE = RoundedCornerShape(3.dp)
internal val PILL_SHAPE = RoundedCornerShape(3.dp)

private const val MIN_READABLE_LUMA = 0.28f

private val SPEAKER_PASTELS = listOf(
    Color(0xFFE6D77C), // Gold / Marisa
    Color(0xFFEB7A84), // Crimson / Reimu
    Color(0xFF9AC7EC), // Silver-Blue / Sakuya
    Color(0xFF7FD49B), // Emerald / Sanae
    Color(0xFFC29AE8), // Violet / Yukari & Patchouli
    Color(0xFFD8B15B), // Amber / Suika & Shou
)

internal enum class SglIconKind {
    HISTORY,
    MAP,
    CANVAS,
    STATUS,
    EXPAND,
    COLLAPSE,
    CLOSE,
    ZOOM_IN,
    ZOOM_OUT,
    CHEVRON_RIGHT,
    PIN,
    LOCK,
    PLAY,
    REFRESH,
    SKIP,
    KEYBOARD,
    SETTINGS,
    AUTO,
    SEARCH,
    FILTER,
    MACRO,
    GRID,
}

/**
 * Crisp 1.5dp monochrome Canvas vector icons (Phosphor Regular inspired).
 */
@Composable
internal fun SglIcon(
    kind: SglIconKind,
    tint: Color,
    size: Dp = 14.dp,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val s = min(w, h)
        val strokeWidth = 1.5.dp.toPx().coerceAtLeast(1f)
        val stroke = Stroke(width = strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round)

        when (kind) {
            SglIconKind.HISTORY -> {
                // Counter-clockwise arc + clock hands
                val pad = s * 0.14f
                val arcSize = s - pad * 2f
                drawArc(
                    color = tint,
                    startAngle = -145f,
                    sweepAngle = 290f,
                    useCenter = false,
                    topLeft = Offset(pad, pad),
                    size = Size(arcSize, arcSize),
                    style = stroke,
                )
                val arrow = Path().apply {
                    moveTo(s * 0.14f, s * 0.18f)
                    lineTo(s * 0.14f, s * 0.38f)
                    lineTo(s * 0.34f, s * 0.38f)
                }
                drawPath(arrow, color = tint, style = stroke)
                drawLine(tint, Offset(s * 0.50f, s * 0.30f), Offset(s * 0.50f, s * 0.52f), strokeWidth, StrokeCap.Round)
                drawLine(tint, Offset(s * 0.50f, s * 0.52f), Offset(s * 0.67f, s * 0.62f), strokeWidth, StrokeCap.Round)
            }

            SglIconKind.MAP -> {
                val mapPath = Path().apply {
                    moveTo(s * 0.12f, s * 0.25f)
                    lineTo(s * 0.37f, s * 0.16f)
                    lineTo(s * 0.63f, s * 0.25f)
                    lineTo(s * 0.88f, s * 0.16f)
                    lineTo(s * 0.88f, s * 0.75f)
                    lineTo(s * 0.63f, s * 0.84f)
                    lineTo(s * 0.37f, s * 0.75f)
                    lineTo(s * 0.12f, s * 0.84f)
                    close()
                }
                drawPath(mapPath, color = tint, style = stroke)
                drawLine(tint, Offset(s * 0.37f, s * 0.16f), Offset(s * 0.37f, s * 0.75f), strokeWidth, StrokeCap.Round)
                drawLine(tint, Offset(s * 0.63f, s * 0.25f), Offset(s * 0.63f, s * 0.84f), strokeWidth, StrokeCap.Round)
            }

            SglIconKind.CANVAS -> {
                val padX = s * 0.12f
                val padY = s * 0.18f
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(padX, padY),
                    size = Size(s - padX * 2f, s - padY * 2f),
                    cornerRadius = CornerRadius(s * 0.10f, s * 0.10f),
                    style = stroke,
                )
                val hills = Path().apply {
                    moveTo(s * 0.15f, s * 0.72f)
                    lineTo(s * 0.40f, s * 0.48f)
                    lineTo(s * 0.56f, s * 0.64f)
                    lineTo(s * 0.70f, s * 0.52f)
                    lineTo(s * 0.85f, s * 0.68f)
                }
                drawPath(hills, color = tint, style = stroke)
                drawCircle(color = tint, radius = s * 0.065f, center = Offset(s * 0.68f, s * 0.35f))
            }

            SglIconKind.STATUS -> {
                drawCircle(
                    color = tint,
                    radius = s * 0.17f,
                    center = Offset(s * 0.50f, s * 0.32f),
                    style = stroke,
                )
                val shoulders = Path().apply {
                    moveTo(s * 0.18f, s * 0.84f)
                    quadraticTo(s * 0.24f, s * 0.60f, s * 0.50f, s * 0.60f)
                    quadraticTo(s * 0.76f, s * 0.60f, s * 0.82f, s * 0.84f)
                }
                drawPath(shoulders, color = tint, style = stroke)
            }

            SglIconKind.EXPAND -> {
                val chevron = Path().apply {
                    moveTo(s * 0.22f, s * 0.36f)
                    lineTo(s * 0.50f, s * 0.66f)
                    lineTo(s * 0.78f, s * 0.36f)
                }
                drawPath(chevron, color = tint, style = stroke)
            }

            SglIconKind.COLLAPSE -> {
                val chevron = Path().apply {
                    moveTo(s * 0.22f, s * 0.64f)
                    lineTo(s * 0.50f, s * 0.34f)
                    lineTo(s * 0.78f, s * 0.64f)
                }
                drawPath(chevron, color = tint, style = stroke)
            }

            SglIconKind.CLOSE -> {
                drawLine(tint, Offset(s * 0.24f, s * 0.24f), Offset(s * 0.76f, s * 0.76f), strokeWidth, StrokeCap.Round)
                drawLine(tint, Offset(s * 0.76f, s * 0.24f), Offset(s * 0.24f, s * 0.76f), strokeWidth, StrokeCap.Round)
            }

            SglIconKind.ZOOM_IN -> {
                drawCircle(
                    color = tint,
                    radius = s * 0.27f,
                    center = Offset(s * 0.44f, s * 0.44f),
                    style = stroke,
                )
                drawLine(tint, Offset(s * 0.64f, s * 0.64f), Offset(s * 0.86f, s * 0.86f), strokeWidth, StrokeCap.Round)
                drawLine(tint, Offset(s * 0.34f, s * 0.44f), Offset(s * 0.54f, s * 0.44f), strokeWidth, StrokeCap.Round)
                drawLine(tint, Offset(s * 0.44f, s * 0.34f), Offset(s * 0.44f, s * 0.54f), strokeWidth, StrokeCap.Round)
            }

            SglIconKind.ZOOM_OUT -> {
                drawCircle(
                    color = tint,
                    radius = s * 0.27f,
                    center = Offset(s * 0.44f, s * 0.44f),
                    style = stroke,
                )
                drawLine(tint, Offset(s * 0.64f, s * 0.64f), Offset(s * 0.86f, s * 0.86f), strokeWidth, StrokeCap.Round)
                drawLine(tint, Offset(s * 0.34f, s * 0.44f), Offset(s * 0.54f, s * 0.44f), strokeWidth, StrokeCap.Round)
            }

            SglIconKind.CHEVRON_RIGHT -> {
                val chevron = Path().apply {
                    moveTo(s * 0.36f, s * 0.22f)
                    lineTo(s * 0.66f, s * 0.50f)
                    lineTo(s * 0.36f, s * 0.78f)
                }
                drawPath(chevron, color = tint, style = stroke)
            }

            SglIconKind.PIN -> {
                val pin = Path().apply {
                    moveTo(s * 0.56f, s * 0.16f)
                    lineTo(s * 0.84f, s * 0.44f)
                    lineTo(s * 0.66f, s * 0.54f)
                    lineTo(s * 0.58f, s * 0.72f)
                    lineTo(s * 0.28f, s * 0.42f)
                    lineTo(s * 0.46f, s * 0.34f)
                    close()
                }
                drawPath(pin, color = tint, style = stroke)
                drawLine(tint, Offset(s * 0.43f, s * 0.57f), Offset(s * 0.18f, s * 0.82f), strokeWidth, StrokeCap.Round)
            }

            SglIconKind.LOCK -> {
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(s * 0.20f, s * 0.46f),
                    size = Size(s * 0.60f, s * 0.40f),
                    cornerRadius = CornerRadius(s * 0.08f, s * 0.08f),
                    style = stroke,
                )
                val shackle = Path().apply {
                    moveTo(s * 0.33f, s * 0.46f)
                    lineTo(s * 0.33f, s * 0.34f)
                    quadraticTo(s * 0.33f, s * 0.16f, s * 0.50f, s * 0.16f)
                    quadraticTo(s * 0.67f, s * 0.16f, s * 0.67f, s * 0.34f)
                    lineTo(s * 0.67f, s * 0.46f)
                }
                drawPath(shackle, color = tint, style = stroke)
            }

            SglIconKind.PLAY -> {
                val tri = Path().apply {
                    moveTo(s * 0.30f, s * 0.20f)
                    lineTo(s * 0.80f, s * 0.50f)
                    lineTo(s * 0.30f, s * 0.80f)
                    close()
                }
                drawPath(tri, color = tint, style = stroke)
            }

            SglIconKind.REFRESH -> {
                val pad = s * 0.16f
                val arcSize = s - pad * 2f
                drawArc(
                    color = tint,
                    startAngle = 35f,
                    sweepAngle = 285f,
                    useCenter = false,
                    topLeft = Offset(pad, pad),
                    size = Size(arcSize, arcSize),
                    style = stroke,
                )
                val arrow = Path().apply {
                    moveTo(s * 0.64f, s * 0.18f)
                    lineTo(s * 0.84f, s * 0.18f)
                    lineTo(s * 0.84f, s * 0.38f)
                }
                drawPath(arrow, color = tint, style = stroke)
            }

            SglIconKind.SKIP -> {
                val left = Path().apply {
                    moveTo(s * 0.16f, s * 0.24f)
                    lineTo(s * 0.48f, s * 0.50f)
                    lineTo(s * 0.16f, s * 0.76f)
                }
                val right = Path().apply {
                    moveTo(s * 0.50f, s * 0.24f)
                    lineTo(s * 0.82f, s * 0.50f)
                    lineTo(s * 0.50f, s * 0.76f)
                }
                drawPath(left, color = tint, style = stroke)
                drawPath(right, color = tint, style = stroke)
            }

            SglIconKind.KEYBOARD -> {
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(s * 0.10f, s * 0.24f),
                    size = Size(s * 0.80f, s * 0.52f),
                    cornerRadius = CornerRadius(s * 0.10f, s * 0.10f),
                    style = stroke,
                )
                drawLine(tint, Offset(s * 0.24f, s * 0.42f), Offset(s * 0.34f, s * 0.42f), strokeWidth, StrokeCap.Round)
                drawLine(tint, Offset(s * 0.45f, s * 0.42f), Offset(s * 0.55f, s * 0.42f), strokeWidth, StrokeCap.Round)
                drawLine(tint, Offset(s * 0.66f, s * 0.42f), Offset(s * 0.76f, s * 0.42f), strokeWidth, StrokeCap.Round)
                drawLine(tint, Offset(s * 0.30f, s * 0.60f), Offset(s * 0.70f, s * 0.60f), strokeWidth, StrokeCap.Round)
            }

            SglIconKind.SETTINGS -> {
                drawCircle(
                    color = tint,
                    radius = s * 0.17f,
                    center = Offset(s * 0.50f, s * 0.50f),
                    style = stroke,
                )
                val cx = s * 0.50f
                val cy = s * 0.50f
                val rIn = s * 0.30f
                val rOut = s * 0.42f
                for (k in 0 until 6) {
                    val rad = Math.toRadians(k * 60.0)
                    val dx = kotlin.math.cos(rad).toFloat()
                    val dy = kotlin.math.sin(rad).toFloat()
                    drawLine(
                        tint,
                        Offset(cx + dx * rIn, cy + dy * rIn),
                        Offset(cx + dx * rOut, cy + dy * rOut),
                        strokeWidth,
                        StrokeCap.Round,
                    )
                }
            }

            SglIconKind.AUTO -> {
                val pad = s * 0.16f
                val arcSize = s - pad * 2f
                drawArc(
                    color = tint,
                    startAngle = -60f,
                    sweepAngle = 250f,
                    useCenter = false,
                    topLeft = Offset(pad, pad),
                    size = Size(arcSize, arcSize),
                    style = stroke,
                )
                val tri = Path().apply {
                    moveTo(s * 0.42f, s * 0.34f)
                    lineTo(s * 0.68f, s * 0.50f)
                    lineTo(s * 0.42f, s * 0.66f)
                    close()
                }
                drawPath(tri, color = tint, style = stroke)
            }

            SglIconKind.SEARCH -> {
                drawCircle(
                    color = tint,
                    radius = s * 0.28f,
                    center = Offset(s * 0.44f, s * 0.44f),
                    style = stroke,
                )
                drawLine(tint, Offset(s * 0.65f, s * 0.65f), Offset(s * 0.86f, s * 0.86f), strokeWidth, StrokeCap.Round)
            }

            SglIconKind.FILTER -> {
                drawLine(tint, Offset(s * 0.14f, s * 0.26f), Offset(s * 0.86f, s * 0.26f), strokeWidth, StrokeCap.Round)
                drawLine(tint, Offset(s * 0.26f, s * 0.50f), Offset(s * 0.74f, s * 0.50f), strokeWidth, StrokeCap.Round)
                drawLine(tint, Offset(s * 0.40f, s * 0.74f), Offset(s * 0.60f, s * 0.74f), strokeWidth, StrokeCap.Round)
            }

            SglIconKind.MACRO -> {
                val bolt = Path().apply {
                    moveTo(s * 0.56f, s * 0.12f)
                    lineTo(s * 0.24f, s * 0.54f)
                    lineTo(s * 0.50f, s * 0.54f)
                    lineTo(s * 0.42f, s * 0.88f)
                    lineTo(s * 0.76f, s * 0.44f)
                    lineTo(s * 0.50f, s * 0.44f)
                    close()
                }
                drawPath(bolt, color = tint, style = stroke)
            }

            SglIconKind.GRID -> {
                val r = s * 0.26f
                drawRoundRect(tint, Offset(s * 0.16f, s * 0.16f), Size(r, r), CornerRadius(1.5f, 1.5f), style = stroke)
                drawRoundRect(tint, Offset(s * 0.58f, s * 0.16f), Size(r, r), CornerRadius(1.5f, 1.5f), style = stroke)
                drawRoundRect(tint, Offset(s * 0.16f, s * 0.58f), Size(r, r), CornerRadius(1.5f, 1.5f), style = stroke)
                drawRoundRect(tint, Offset(s * 0.58f, s * 0.58f), Size(r, r), CornerRadius(1.5f, 1.5f), style = stroke)
            }
        }
    }
}

/**
 * Ambient atmospheric tint wash derived from EraTW's in-game time string (e.g. `"9时15分"`, `"黄昏"`, `"夜"`).
 */
internal fun timeOfDayWashColor(timeText: String?): Color {
    if (timeText.isNullOrBlank()) return Color(0x24708AC4)
    val hour = parseHourFromTimeText(timeText)
    if (hour != null) {
        return when (hour) {
            in 5..7 -> Color(0x38708AC4)   // Dawn
            in 8..15 -> Color(0x29849CB8)  // Day
            in 16..18 -> Color(0x38C48056) // Dusk
            else -> Color(0x3D403A76)      // Night (19..23, 0..4)
        }
    }
    return when {
        timeText.contains("清晨") || timeText.contains("黎明") || timeText.contains("拂晓") ||
            timeText.contains("朝") || timeText.contains("早") -> Color(0x38708AC4)
        timeText.contains("黄昏") || timeText.contains("傍晚") || timeText.contains("夕") ||
            timeText.contains("日落") -> Color(0x38C48056)
        timeText.contains("夜") || timeText.contains("子时") || timeText.contains("丑时") ||
            timeText.contains("深夜") -> Color(0x3D403A76)
        timeText.contains("昼") || timeText.contains("午") || timeText.contains("日") -> Color(0x29849CB8)
        else -> Color(0x24708AC4)
    }
}

private fun parseHourFromTimeText(text: String): Int? {
    var i = 0
    val n = text.length
    while (i < n) {
        if (text[i] in '0'..'9') {
            var end = i
            while (end < n && text[end] in '0'..'9') end++
            if (end < n && (text[end] == '时' || text[end] == '時' || text[end] == ':')) {
                val h = text.substring(i, end).toIntOrNull()
                if (h != null && h in 0..23) return h
            }
            i = end
        } else {
            i++
        }
    }
    return null
}

/**
 * Soft luminous Touhou pastel accent matched to well-known character names or deterministic hash.
 */
internal fun speakerAccentColor(speaker: String?): Color {
    val name = speaker?.trim().orEmpty()
    if (name.isEmpty()) return SglPalette.GoldBright
    return when {
        name.contains("魔理沙") || name.contains("Marisa", ignoreCase = true) ||
            name.contains("白莲") || name.contains("芙兰") || name.contains("爱丽丝") ||
            name.contains("八云蓝") || name.contains("神子") || name.contains("露米娅") -> SPEAKER_PASTELS[0]

        name.contains("灵梦") || name.contains("博丽") || name.contains("Reimu", ignoreCase = true) ||
            name.contains("蕾米") || name.contains("美铃") || name.contains("妹红") ||
            name.contains("觉") || name.contains("恋") || name.contains("辉夜") ||
            name.contains("铃仙") || name.contains("燐") -> SPEAKER_PASTELS[1]

        name.contains("咲夜") || name.contains("Sakuya", ignoreCase = true) ||
            name.contains("琪露诺") || name.contains("妖梦") || name.contains("幽幽子") ||
            name.contains("永琳") || name.contains("荷取") || name.contains("水蜜") ||
            name.contains("青娥") -> SPEAKER_PASTELS[2]

        name.contains("早苗") || name.contains("Sanae", ignoreCase = true) ||
            name.contains("诹访子") || name.contains("神奈子") || name.contains("射命丸") ||
            name.contains("文") || name.contains("幽香") || name.contains("响子") ||
            name.contains("娜兹玲") -> SPEAKER_PASTELS[3]

        name.contains("紫") || name.contains("帕秋莉") || name.contains("Patchouli", ignoreCase = true) ||
            name.contains("Yukari", ignoreCase = true) || name.contains("慧音") ||
            name.contains("鵺") || name.contains("秦心") || name.contains("纯狐") ||
            name.contains("哆来咪") -> SPEAKER_PASTELS[4]

        name.contains("萃香") || name.contains("勇仪") || name.contains("寅丸") ||
            name.contains("一轮") || name.contains("橙") || name.contains("因幡") ||
            name.contains("影狼") || name.contains("屠自古") -> SPEAKER_PASTELS[5]

        else -> SPEAKER_PASTELS[abs(name.hashCode()) % SPEAKER_PASTELS.size]
    }
}

internal fun readableColorOnDark(
    rgb: Int,
    fallback: Color,
    isError: Boolean,
    minLuma: Float = MIN_READABLE_LUMA,
): Color {
    if (isError) return SglPalette.ErrorAccent
    val clean = rgb and 0xFFFFFF
    if (clean == DEFAULT_CONSOLE_RGB) return fallback
    val r = ((clean ushr 16) and 0xFF) / 255f
    val g = ((clean ushr 8) and 0xFF) / 255f
    val b = (clean and 0xFF) / 255f
    val luma = 0.2126f * r + 0.7152f * g + 0.0722f * b
    return if (luma < minLuma) {
        val boost = minLuma - luma
        Color(
            red = (r + boost).coerceIn(0f, 1f),
            green = (g + boost).coerceIn(0f, 1f),
            blue = (b + boost).coerceIn(0f, 1f),
            alpha = 1f,
        )
    } else {
        Color(0xFF000000.toInt() or clean)
    }
}

internal fun buildStyledAnnotatedString(
    spans: List<ConsoleStyledSpan>,
    fallbackText: String,
    fallback: Color,
    minLuma: Float = MIN_READABLE_LUMA,
): AnnotatedString {
    if (spans.isEmpty()) {
        return AnnotatedString(fallbackText, SpanStyle(color = fallback))
    }
    return buildAnnotatedString {
        for (span in spans) {
            if (span.text.isEmpty()) continue
            val color = readableColorOnDark(span.colorRgb, fallback, span.isError, minLuma = minLuma)
            val weight = if ((span.styleMask and STYLE_BOLD) != 0) FontWeight.Bold else FontWeight.Normal
            val italic = if ((span.styleMask and STYLE_ITALIC) != 0) FontStyle.Italic else FontStyle.Normal
            val decoration = when {
                (span.styleMask and STYLE_UNDERLINE) != 0 && (span.styleMask and STYLE_STRIKE) != 0 ->
                    TextDecoration.combine(listOf(TextDecoration.Underline, TextDecoration.LineThrough))
                (span.styleMask and STYLE_UNDERLINE) != 0 -> TextDecoration.Underline
                (span.styleMask and STYLE_STRIKE) != 0 -> TextDecoration.LineThrough
                else -> null
            }
            withStyle(
                SpanStyle(
                    color = color,
                    fontWeight = weight,
                    fontStyle = italic,
                    textDecoration = decoration,
                ),
            ) {
                append(span.text)
            }
        }
    }
}

@Composable
internal fun HeaderPill(
    text: String,
    accent: Color,
    onClick: () -> Unit,
    icon: SglIconKind? = null,
    active: Boolean = false,
    showDot: Boolean = false,
) {
    val bgColor = if (active) accent.copy(alpha = 0.12f) else Color.Transparent
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        modifier = Modifier
            .clip(PILL_SHAPE)
            .background(bgColor, PILL_SHAPE)
            .clickable(onClick = onClick)
            .padding(horizontal = 5.dp, vertical = 2.dp),
    ) {
        if (icon != null) {
            SglIcon(kind = icon, tint = accent, size = 10.5.dp)
        }
        if (text.isNotEmpty()) {
            Text(
                text = text,
                color = accent,
                fontSize = 9.5.sp,
                lineHeight = 12.sp,
                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 1,
            )
        }
        if (showDot) {
            Box(
                modifier = Modifier
                    .size(4.dp)
                    .background(SglPalette.NotifyRed, CircleShape),
            )
        }
    }
}

@Composable
internal fun CollapseButton(
    expanded: Boolean,
    expandA11y: String,
    collapseA11y: String,
    onClick: () -> Unit,
) {
    val desc = if (expanded) collapseA11y else expandA11y
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .semantics { contentDescription = desc }
            .clip(PILL_SHAPE)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 2.5.dp),
    ) {
        SglIcon(
            kind = if (expanded) SglIconKind.COLLAPSE else SglIconKind.EXPAND,
            tint = SglPalette.InkSecondary,
            size = 11.dp,
        )
    }
}
