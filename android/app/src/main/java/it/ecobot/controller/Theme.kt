package it.ecobot.controller

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat

/* «Tavola solare»: the same identity as the ECOBOT-3 site. Paper prepares the robot, night drives it. */
internal val Night = Color(0xFF101E37)
internal val Panel = Color(0xFF17294A)
internal val Raised = Color(0xFF213A63)
internal val PadWell = Color(0xFF0D1830)
internal val NightLine = Color(0xFF2B4470)
internal val NightOutline = Color(0xFF4A6694)
internal val Gold = Color(0xFFF6C65B)
internal val Sky = Color(0xFF8FBAF2)
internal val SkySoft = Color(0xFFCFE0F8)
internal val Armor = Color(0xFF245DAA)
internal val StopRed = Color(0xFFC93138)
internal val StopShadow = Color(0xFF7E1D25)
internal val Alert = Color(0xFFE4554E)
internal val AlertDark = Color(0xFFB6363F)
internal val AlertSoft = Color(0xFFFF8A80)
internal val Paper = Color(0xFFF7F3E9)
internal val Card = Color(0xFFFFFDF7)
internal val PaperShade = Color(0xFFECE6D6)
internal val PaperLine = Color(0xFFD7D9DB)
internal val InkText = Color(0xFF14233E)
internal val MutedPaper = Color(0xFF596477)
internal val OnNight = Color(0xFFF7F3E9)
internal val MutedNight = Color(0xFFA9B8CF)

internal val Barlow = FontFamily(
    Font(R.font.barlow_regular, FontWeight.Normal),
    Font(R.font.barlow_semibold, FontWeight.SemiBold),
    Font(R.font.barlow_bold, FontWeight.Bold)
)
internal val Condensed = FontFamily(
    Font(R.font.barlow_condensed_bold, FontWeight.Bold),
    Font(R.font.barlow_condensed_extrabold, FontWeight.ExtraBold)
)
internal val Mono = FontFamily(Font(R.font.ibm_plex_mono_medium, FontWeight.Medium))

private val base = Typography()
internal val ecobotTypography = Typography(
    displayLarge = base.displayLarge.copy(fontFamily = Condensed, fontWeight = FontWeight.ExtraBold),
    displayMedium = base.displayMedium.copy(fontFamily = Condensed, fontWeight = FontWeight.ExtraBold),
    displaySmall = base.displaySmall.copy(fontFamily = Condensed, fontWeight = FontWeight.ExtraBold),
    headlineLarge = base.headlineLarge.copy(fontFamily = Condensed, fontWeight = FontWeight.ExtraBold),
    headlineMedium = base.headlineMedium.copy(fontFamily = Condensed, fontWeight = FontWeight.ExtraBold),
    headlineSmall = base.headlineSmall.copy(fontFamily = Condensed, fontWeight = FontWeight.Bold),
    titleLarge = base.titleLarge.copy(fontFamily = Barlow, fontWeight = FontWeight.Bold),
    titleMedium = base.titleMedium.copy(fontFamily = Barlow, fontWeight = FontWeight.SemiBold),
    titleSmall = base.titleSmall.copy(fontFamily = Barlow, fontWeight = FontWeight.SemiBold),
    bodyLarge = base.bodyLarge.copy(fontFamily = Barlow),
    bodyMedium = base.bodyMedium.copy(fontFamily = Barlow),
    bodySmall = base.bodySmall.copy(fontFamily = Barlow),
    labelLarge = base.labelLarge.copy(fontFamily = Barlow, fontWeight = FontWeight.SemiBold),
    labelMedium = base.labelMedium.copy(fontFamily = Barlow, fontWeight = FontWeight.SemiBold),
    labelSmall = base.labelSmall.copy(fontFamily = Barlow, fontWeight = FontWeight.SemiBold)
)

/** Night scheme for driving, parameters and robot maintenance. */
internal val palette = darkColorScheme(
    primary = Gold, onPrimary = Night, primaryContainer = Gold, onPrimaryContainer = Night,
    secondary = Sky, onSecondary = Night, secondaryContainer = NightLine, onSecondaryContainer = Gold,
    background = Night, onBackground = OnNight, surface = Panel, onSurface = OnNight,
    surfaceVariant = Raised, onSurfaceVariant = MutedNight, outline = NightOutline, outlineVariant = NightLine,
    surfaceContainerLowest = PadWell, surfaceContainerLow = Panel, surfaceContainer = Panel,
    surfaceContainerHigh = Raised, surfaceContainerHighest = Raised,
    error = AlertSoft, onError = Night
)

/** Paper scheme for the first steps: choice, connection, USB installation, privacy. */
internal val paperScheme = lightColorScheme(
    primary = Night, onPrimary = Paper, primaryContainer = Gold, onPrimaryContainer = Night,
    secondary = Armor, onSecondary = Color.White, secondaryContainer = PaperShade, onSecondaryContainer = InkText,
    background = Paper, onBackground = InkText, surface = Card, onSurface = InkText,
    surfaceVariant = PaperShade, onSurfaceVariant = MutedPaper, outline = Color(0xFF8A93A3), outlineVariant = PaperLine,
    surfaceContainerLowest = Card, surfaceContainerLow = Card, surfaceContainer = Card,
    surfaceContainerHigh = Card, surfaceContainerHighest = PaperShade,
    error = AlertDark, onError = Color.White
)

@Composable
internal fun EcobotTheme(paper: Boolean, content: @Composable () -> Unit) {
    SystemBarAppearance(lightBars = paper)
    MaterialTheme(colorScheme = if (paper) paperScheme else palette, typography = ecobotTypography, content = content)
}

@Composable
private fun SystemBarAppearance(lightBars: Boolean) {
    val view = LocalView.current
    if (view.isInEditMode) return
    SideEffect {
        val activity = view.context.findActivity() ?: return@SideEffect
        WindowCompat.getInsetsController(activity.window, view).apply {
            isAppearanceLightStatusBars = lightBars
            isAppearanceLightNavigationBars = lightBars
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/** Flat offset shadow, like the printed buttons of the site. */
internal fun Modifier.solidShadow(color: Color, shape: Shape, offsetY: Dp = 5.dp): Modifier = drawBehind {
    val outline = shape.createOutline(size, layoutDirection, this)
    translate(top = offsetY.toPx()) { drawOutline(outline, color) }
}

internal val grotesk = TextStyle(fontFamily = Barlow)

@Composable
internal fun Eyebrow(text: String, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.onSurfaceVariant) {
    Text(text, modifier, color = color, fontFamily = Mono, fontWeight = FontWeight.Medium, fontSize = 11.sp, letterSpacing = 1.sp)
}

/** Big condensed uppercase title; screen readers get the sentence-case text. */
@Composable
internal fun DisplayTitle(text: String, modifier: Modifier = Modifier, size: Int = 36) {
    Text(text.uppercase(), modifier.semantics { heading(); contentDescription = text },
        fontFamily = Condensed, fontWeight = FontWeight.ExtraBold, fontSize = size.sp, lineHeight = (size * 1.04f).sp)
}

@Composable
internal fun SectionTitle(text: String, modifier: Modifier = Modifier, color: Color = Gold) {
    Text(text.uppercase(), modifier.semantics { heading(); contentDescription = text },
        color = color, fontFamily = Condensed, fontWeight = FontWeight.Bold, fontSize = 20.sp, letterSpacing = .6.sp)
}

/** The gold call to action. On paper it is outlined in night blue with a printed shadow. */
@Composable
internal fun GoldButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, onPaper: Boolean = false) {
    val shape = RoundedCornerShape(16.dp)
    val shadow = if (onPaper && enabled) Modifier.padding(bottom = 5.dp).solidShadow(Night, shape) else Modifier.padding(bottom = if (onPaper) 5.dp else 0.dp)
    Button(onClick = onClick, enabled = enabled, shape = shape, modifier = modifier.then(shadow).heightIn(min = 56.dp),
        border = if (onPaper) BorderStroke(1.5.dp, if (enabled) Night else Night.copy(alpha = .3f)) else null,
        colors = ButtonDefaults.buttonColors(containerColor = Gold, contentColor = Night,
            disabledContainerColor = Gold.copy(alpha = .38f), disabledContentColor = Night.copy(alpha = .55f))) {
        Text(text, fontFamily = Condensed, fontWeight = FontWeight.ExtraBold, fontSize = 20.sp, letterSpacing = .6.sp)
    }
}

/** Secondary action: outline in the scheme's ink (paper) or gold (night). */
@Composable
internal fun LineButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val night = MaterialTheme.colorScheme.background == Night
    val color = if (night) Gold else InkText
    OutlinedButton(onClick = onClick, enabled = enabled, shape = RoundedCornerShape(14.dp), modifier = modifier.heightIn(min = 50.dp),
        border = BorderStroke(1.5.dp, if (enabled) (if (night) Gold else Color(0xFFB9BCC2)) else color.copy(alpha = .25f)),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = color, disabledContentColor = color.copy(alpha = .4f))) {
        Text(text, fontWeight = FontWeight.Bold, fontSize = 16.sp)
    }
}

/** The solar emblem with the number 3, drawn from shapes (no font metrics needed for the rays). */
@Composable
internal fun SunEmblem(size: Dp, modifier: Modifier = Modifier, rays: Color = Gold, outline: Color? = null) {
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Box(Modifier.matchParentSize().drawBehind {
            val c = Offset(this.size.width / 2, this.size.height / 2); val u = this.size.minDimension / 34f
            for (i in 0 until 8) {
                val a = Math.toRadians(i * 45.0); val dx = kotlin.math.cos(a).toFloat(); val dy = kotlin.math.sin(a).toFloat()
                drawLine(outline ?: rays, c + Offset(dx, dy) * (12.5f * u), c + Offset(dx, dy) * (16f * u), 2f * u, StrokeCap.Round)
            }
        })
        Box(Modifier.size(size * (20f / 34f)).background(Gold, CircleShape)
            .then(if (outline != null) Modifier.border(size * (2f / 34f), outline, CircleShape) else Modifier),
            contentAlignment = Alignment.Center) {
            Text("3", color = Night, fontFamily = Condensed, fontWeight = FontWeight.ExtraBold, fontSize = (size.value * .38f).sp, lineHeight = (size.value * .38f).sp)
        }
    }
}

@Composable
internal fun Mascot(size: Dp, modifier: Modifier = Modifier, description: String? = null) {
    Image(painterResource(R.drawable.ecobot_mascot), description, modifier.size(size), contentScale = ContentScale.Fit)
}

@Composable
internal fun StatusDot(color: Color, hollow: Boolean = false) {
    Box(Modifier.size(9.dp).then(if (hollow) Modifier.border(2.dp, color, CircleShape) else Modifier.background(color, CircleShape)))
}

/** Stroke icons drawn on a 24-unit grid, tinted by Icon(). */
internal object EcoIcons {
    private fun circle(cx: Float, cy: Float, r: Float) = "M${cx - r},${cy}a$r,$r 0 1,0 ${2 * r},0a$r,$r 0 1,0 ${-2 * r},0"
    private fun icon(name: String, strokes: List<String>, fills: List<String> = emptyList(), width: Float = 2.2f): ImageVector =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
            strokes.forEach { addPath(PathParser().parsePathString(it).toNodes(), stroke = SolidColor(Color.Black), strokeLineWidth = width,
                strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) }
            fills.forEach { addPath(PathParser().parsePathString(it).toNodes(), fill = SolidColor(Color.Black)) }
        }.build()

    val Wifi = icon("wifi", listOf("M5 12.5a10 10 0 0 1 14 0", "M8.5 16a5 5 0 0 1 7 0"), listOf(circle(12f, 19.5f, 1.3f)))
    val Drive = icon("drive", listOf(circle(12f, 12f, 9f), circle(12f, 12f, 3.5f), "M12 3v3M12 18v3M3 12h3M18 12h3"))
    val Sliders = icon("sliders", listOf("M4 7h10M18 7h2M4 17h4M12 17h8", circle(16f, 7f, 2f), circle(10f, 17f, 2f)))
    val Robot = icon("robot", listOf("M8 7h8a3 3 0 0 1 3 3v6a3 3 0 0 1-3 3H8a3 3 0 0 1-3-3v-6a3 3 0 0 1 3-3z", "M12 3v4M9.5 16h5"),
        listOf(circle(9f, 12f, 1.2f), circle(15f, 12f, 1.2f)))
    val Cannon = icon("cannon", listOf(circle(12f, 12f, 8f), circle(12f, 12f, 3f), "M12 1v4M12 19v4M1 12h4M19 12h4"))
    val Siren = icon("siren", listOf("M6 18v-6a6 6 0 0 1 12 0v6", "M4 18h16v3H4z", "M12 2v2M3.5 6l1.5 1.2M20.5 6L19 7.2"))
    val Light = icon("light", listOf("M9 18h6M10 21h4", "M12 3a6 6 0 0 0-3.5 10.9c.6.5 1 1.2 1 2.1h5c0-.9.4-1.6 1-2.1A6 6 0 0 0 12 3z"))
    val Infrared = icon("infrared", listOf(circle(5f, 12f, 2f), "M10 8a6 6 0 0 1 0 8M14 5a10 10 0 0 1 0 14M18 2.5a14 14 0 0 1 0 19"))
    val Back = icon("back", listOf("M19 12H5M11 6l-6 6 6 6"))
    val Forward = icon("forward", listOf("M5 12h14M13 6l6 6-6 6"), width = 2.4f)
    val Download = icon("download", listOf("M12 3v12M7 10l5 5 5-5M5 21h14"))
    val Shield = icon("shield", listOf("M12 3l8 3v6c0 4.5-3.4 8.3-8 9-4.6-.7-8-4.5-8-9V6z", "M9 12l2 2 4-4"))
    val Check = icon("check", listOf("M5 12l5 5L20 7"), width = 3f)
    val Info = icon("info", listOf(circle(12f, 12f, 9f), "M12 11v5M12 8v.01"))
    val Warning = icon("warning", listOf("M12 3l10 18H2z", "M12 10v5M12 18v.01"))
    val Usb = icon("usb", listOf("M12 2v14", "M8 6l4-4 4 4", "M6 12v2a6 6 0 0 0 12 0v-2", circle(12f, 20f, 2f)))
    val File = icon("file", listOf("M14 3H7a2 2 0 0 0-2 2v14a2 2 0 0 0 2 2h10a2 2 0 0 0 2-2V8z", "M14 3v5h5"))
    val Reboot = icon("reboot", listOf("M3 12a9 9 0 1 0 3-6.7", "M3 4v5h5"))
    val Chevron = icon("chevron", listOf("M9 6l6 6-6 6"))
    val ChevronDown = icon("chevron-down", listOf("M6 9l6 6 6-6"))
    val Stop = icon("stop", listOf("M8 2h8l6 6v8l-6 6H8l-6-6V8z"), listOf("M8.5 8.5h7v7h-7z"), width = 2f)
}
