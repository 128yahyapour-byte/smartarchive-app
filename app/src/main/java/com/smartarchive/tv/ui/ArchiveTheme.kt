package com.smartarchive.tv.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.FocusInteraction
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import com.smartarchive.tv.R
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch

// 2027-ready TV palette: deep cinematic navy, soft surfaces, electric teal accent and warm amber.
internal val AppBackground = Color(0xFF060A11)
internal val AppBackgroundAlt = Color(0xFF0B1220)
internal val AppSurface = Color(0xFF101827)
internal val AppSurfaceAlt = Color(0xFF0C1320)
internal val AppSurfaceRaised = Color(0xFF192334)
internal val AppAccent = Color(0xFF5EEAD4)
internal val AppAccentBlue = Color(0xFF60A5FA)
internal val AppGold = Color(0xFFFBBF24)
internal val AppText = Color(0xFFF8FAFC)
internal val AppMuted = Color(0xFF94A3B8)
internal val AppBorder = Color(0xFF243247)
internal val AppDanger = Color(0xFFF87171)

// Shared names used by the existing screens so every surface adopts the dark TV theme.
internal val Ink = AppBackground
internal val Panel = AppSurface
internal val Raised = AppSurfaceRaised
internal val Mint = AppAccent
internal val Gold = AppGold
internal val Paper = AppText
internal val Muted = AppMuted
internal val Line = AppBorder

internal val Vazirmatn = FontFamily(
    Font(R.font.vazirmatn_regular, FontWeight.Normal),
    Font(R.font.vazirmatn_medium, FontWeight.Medium),
    Font(R.font.vazirmatn_bold, FontWeight.SemiBold),
    Font(R.font.vazirmatn_bold, FontWeight.Bold)
)

private val BaseTypography = Typography()

private fun TextStyle.withFamily(): TextStyle = copy(fontFamily = Vazirmatn)

internal val ArchiveTypography = Typography(
    displayLarge = BaseTypography.displayLarge.withFamily().copy(fontSize = 48.sp, lineHeight = 58.sp, fontWeight = FontWeight.Bold),
    displayMedium = BaseTypography.displayMedium.withFamily().copy(fontSize = 40.sp, lineHeight = 50.sp, fontWeight = FontWeight.Bold),
    displaySmall = BaseTypography.displaySmall.withFamily().copy(fontSize = 34.sp, lineHeight = 44.sp, fontWeight = FontWeight.Bold),
    headlineLarge = BaseTypography.headlineLarge.withFamily().copy(fontSize = 30.sp, lineHeight = 40.sp, fontWeight = FontWeight.Bold),
    headlineMedium = BaseTypography.headlineMedium.withFamily().copy(fontSize = 26.sp, lineHeight = 34.sp, fontWeight = FontWeight.Bold),
    headlineSmall = BaseTypography.headlineSmall.withFamily().copy(fontSize = 22.sp, lineHeight = 30.sp, fontWeight = FontWeight.SemiBold),
    titleLarge = BaseTypography.titleLarge.withFamily().copy(fontSize = 20.sp, lineHeight = 28.sp, fontWeight = FontWeight.SemiBold),
    titleMedium = BaseTypography.titleMedium.withFamily().copy(fontSize = 17.sp, lineHeight = 24.sp, fontWeight = FontWeight.Medium),
    titleSmall = BaseTypography.titleSmall.withFamily().copy(fontSize = 15.sp, lineHeight = 21.sp, fontWeight = FontWeight.Medium),
    bodyLarge = BaseTypography.bodyLarge.withFamily().copy(fontSize = 16.sp, lineHeight = 25.sp),
    bodyMedium = BaseTypography.bodyMedium.withFamily().copy(fontSize = 14.sp, lineHeight = 22.sp),
    bodySmall = BaseTypography.bodySmall.withFamily().copy(fontSize = 12.sp, lineHeight = 18.sp),
    labelLarge = BaseTypography.labelLarge.withFamily().copy(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold),
    labelMedium = BaseTypography.labelMedium.withFamily().copy(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium),
    labelSmall = BaseTypography.labelSmall.withFamily().copy(fontSize = 11.sp, lineHeight = 15.sp, fontWeight = FontWeight.Medium)
)

private val ArchiveColorScheme = darkColorScheme(
    primary = AppAccent,
    onPrimary = AppBackground,
    primaryContainer = Color(0xFF123B38),
    onPrimaryContainer = Color(0xFFC7FFF7),
    secondary = AppAccentBlue,
    onSecondary = AppBackground,
    secondaryContainer = Color(0xFF172B4D),
    onSecondaryContainer = Color(0xFFD8E7FF),
    tertiary = AppGold,
    onTertiary = AppBackground,
    tertiaryContainer = Color(0xFF3B2C0D),
    onTertiaryContainer = Color(0xFFFFE7B8),
    background = AppBackground,
    onBackground = AppText,
    surface = AppSurface,
    onSurface = AppText,
    surfaceVariant = AppSurfaceRaised,
    onSurfaceVariant = AppMuted,
    outline = AppBorder,
    outlineVariant = AppBorder,
    error = AppDanger,
    onError = Color(0xFF2B0707),
    errorContainer = Color(0xFF4A1212),
    onErrorContainer = Color(0xFFFFD6D6),
    scrim = Color(0xCC02060D)
)

/** Strong, high-contrast D-pad focus ring applied to every clickable without a custom focus UI. */
private object TvFocusIndication : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode =
        TvFocusIndicationNode(interactionSource)

    override fun equals(other: Any?): Boolean = other === this
    override fun hashCode(): Int = System.identityHashCode(this)
}

private class TvFocusIndicationNode(
    private val interactionSource: InteractionSource
) : Modifier.Node(), DrawModifierNode {
    private var focused = false
    private var interactionJob: Job? = null

    override fun onAttach() {
        interactionJob = coroutineScope.launch {
            interactionSource.interactions.collect { interaction ->
                when (interaction) {
                    is FocusInteraction.Focus -> {
                        focused = true
                        invalidateDraw()
                    }
                    is FocusInteraction.Unfocus -> {
                        focused = false
                        invalidateDraw()
                    }
                }
            }
        }
    }

    override fun onDetach() {
        interactionJob?.cancel()
        interactionJob = null
    }

    override fun onReset() {
        focused = false
        interactionJob?.cancel()
        interactionJob = null
    }

    override fun ContentDrawScope.draw() {
        drawContent()
        if (focused) {
            val stroke = 3.dp.toPx()
            val radius = CornerRadius(16.dp.toPx(), 16.dp.toPx())
            drawRoundRect(
                color = AppAccent.copy(alpha = 0.35f),
                cornerRadius = radius,
                style = Stroke(width = stroke * 2f)
            )
            drawRoundRect(
                color = AppAccent,
                cornerRadius = radius,
                style = Stroke(width = stroke)
            )
        }
    }
}

@Composable
fun SmartArchiveTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = ArchiveColorScheme,
        typography = ArchiveTypography
    ) {
        CompositionLocalProvider(
            LocalLayoutDirection provides LayoutDirection.Rtl,
            LocalTextStyle provides ArchiveTypography.bodyLarge,
            LocalIndication provides TvFocusIndication
        ) {
            content()
        }
    }
}

internal enum class TvButtonStyle { Primary, Secondary, Ghost, Danger }

/** Modern TV action button with animated lift, clear focus ring and 2027-grade contrast. */
@Composable
internal fun TvButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    style: TvButtonStyle = TvButtonStyle.Primary,
    dense: Boolean = false,
    focusRequester: FocusRequester? = null,
    leading: (@Composable () -> Unit)? = null
) {
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = when {
            !enabled -> 1f
            focused -> 1.045f
            pressed -> 0.97f
            else -> 1f
        },
        label = "tvButtonScale"
    )
    val shape = RoundedCornerShape(if (dense) 12.dp else 16.dp)
    val container = when (style) {
        TvButtonStyle.Primary -> AppAccent
        TvButtonStyle.Secondary -> AppSurfaceRaised
        TvButtonStyle.Ghost -> Color.Transparent
        TvButtonStyle.Danger -> AppDanger
    }
    val contentColor = when (style) {
        TvButtonStyle.Primary -> AppBackground
        TvButtonStyle.Secondary -> AppText
        TvButtonStyle.Ghost -> AppAccent
        TvButtonStyle.Danger -> Color.White
    }
    val borderColor = when {
        !enabled -> AppBorder.copy(alpha = 0.5f)
        focused -> AppAccent
        style == TvButtonStyle.Ghost -> Color.Transparent
        else -> AppBorder
    }
    val borderWidth = when {
        focused -> 2.dp
        style == TvButtonStyle.Ghost -> 0.dp
        else -> 1.dp
    }
    val horizontal = if (dense) 14.dp else 22.dp
    val vertical = if (dense) 8.dp else 13.dp
    val gradient = when {
        style == TvButtonStyle.Primary && enabled -> Brush.horizontalGradient(listOf(AppAccent, Color(0xFF7DD3FC)))
        else -> Brush.horizontalGradient(listOf(container, container))
    }
    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                alpha = if (enabled) 1f else 0.55f
            }
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .clip(shape)
            .background(gradient, shape)
            .border(borderWidth, borderColor, shape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick
            )
            .padding(horizontal = horizontal, vertical = vertical),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            leading?.invoke()
            Text(
                text = text,
                color = contentColor,
                fontSize = if (dense) 13.sp else 15.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
internal fun StatusPill(
    text: String,
    modifier: Modifier = Modifier,
    dotColor: Color = AppAccent,
    enabledDot: Boolean = true
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(AppSurfaceRaised.copy(alpha = 0.9f))
            .border(1.dp, AppBorder, RoundedCornerShape(50))
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        if (enabledDot) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(dotColor)
            )
        }
        Text(
            text = text,
            color = AppText,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
internal fun AppCard(
    modifier: Modifier = Modifier,
    shape: RoundedCornerShape = RoundedCornerShape(22.dp),
    background: Brush = Brush.verticalGradient(listOf(AppSurface.copy(alpha = 0.98f), AppSurfaceAlt.copy(alpha = 0.98f))),
    borderColor: Color = AppBorder,
    content: @Composable () -> Unit
) {
    Box(
        modifier = modifier
            .clip(shape)
            .background(background, shape)
            .border(1.dp, borderColor, shape)
    ) {
        content()
    }
}

internal enum class NavGlyphKind {
    Gallery, Search, Collections, People, Favorites, Memories, Cameras, Places,
    Scenes, Similar, Clip, Files, Arrange, Backup, Dashboard, History, Settings
}

/** Compact monochrome line glyphs drawn on Canvas, so the rail needs no icon dependency. */
@Composable
internal fun NavGlyph(kind: NavGlyphKind, color: Color, modifier: Modifier = Modifier, size: Dp = 22.dp) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val strokeWidth = 1.9.dp.toPx()
        val stroke = Stroke(width = strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round)
        fun line(x1: Float, y1: Float, x2: Float, y2: Float) {
            drawLine(color, Offset(x1 * w, y1 * h), Offset(x2 * w, y2 * h), strokeWidth, StrokeCap.Round)
        }
        fun rect(l: Float, t: Float, r: Float, b: Float, radius: Float = 0.14f, fill: Boolean = false) {
            drawRoundRect(
                color = color,
                topLeft = Offset(l * w, t * h),
                size = Size((r - l) * w, (b - t) * h),
                cornerRadius = CornerRadius(radius * w),
                style = if (fill) Fill else stroke
            )
        }
        fun circle(cx: Float, cy: Float, r: Float, fill: Boolean = false) {
            drawCircle(color, r * w, Offset(cx * w, cy * h), style = if (fill) Fill else stroke)
        }
        when (kind) {
            NavGlyphKind.Gallery -> {
                rect(0.12f, 0.14f, 0.46f, 0.46f)
                rect(0.54f, 0.14f, 0.88f, 0.46f)
                rect(0.12f, 0.54f, 0.46f, 0.86f)
                rect(0.54f, 0.54f, 0.88f, 0.86f)
            }
            NavGlyphKind.Search -> {
                circle(0.43f, 0.43f, 0.25f)
                line(0.62f, 0.62f, 0.86f, 0.86f)
            }
            NavGlyphKind.Collections -> {
                rect(0.18f, 0.3f, 0.76f, 0.86f)
                line(0.3f, 0.18f, 0.84f, 0.18f)
                line(0.24f, 0.24f, 0.8f, 0.24f)
            }
            NavGlyphKind.People -> {
                circle(0.5f, 0.33f, 0.15f)
                drawArc(
                    color = color,
                    startAngle = 200f,
                    sweepAngle = 140f,
                    useCenter = false,
                    topLeft = Offset(0.2f * w, 0.5f * h),
                    size = Size(0.6f * w, 0.44f * h),
                    style = stroke
                )
            }
            NavGlyphKind.Favorites -> {
                val heart = Path().apply {
                    moveTo(0.5f * w, 0.84f * h)
                    cubicTo(0.08f * w, 0.58f * h, 0.08f * w, 0.2f * h, 0.32f * w, 0.2f * h)
                    cubicTo(0.42f * w, 0.2f * h, 0.5f * w, 0.28f * h, 0.5f * w, 0.36f * h)
                    cubicTo(0.5f * w, 0.28f * h, 0.58f * w, 0.2f * h, 0.68f * w, 0.2f * h)
                    cubicTo(0.92f * w, 0.2f * h, 0.92f * w, 0.58f * h, 0.5f * w, 0.84f * h)
                    close()
                }
                drawPath(heart, color, style = stroke)
            }
            NavGlyphKind.Memories -> {
                rect(0.14f, 0.24f, 0.86f, 0.86f)
                line(0.14f, 0.42f, 0.86f, 0.42f)
                line(0.32f, 0.14f, 0.32f, 0.32f)
                line(0.68f, 0.14f, 0.68f, 0.32f)
                line(0.5f, 0.52f, 0.5f, 0.76f)
                line(0.38f, 0.64f, 0.62f, 0.64f)
            }
            NavGlyphKind.Cameras -> {
                rect(0.1f, 0.34f, 0.9f, 0.84f)
                rect(0.34f, 0.2f, 0.66f, 0.34f, radius = 0.08f)
                circle(0.5f, 0.59f, 0.15f)
            }
            NavGlyphKind.Places -> {
                circle(0.5f, 0.4f, 0.23f)
                line(0.31f, 0.56f, 0.5f, 0.88f)
                line(0.69f, 0.56f, 0.5f, 0.88f)
                circle(0.5f, 0.4f, 0.06f, fill = true)
            }
            NavGlyphKind.Scenes -> {
                rect(0.12f, 0.2f, 0.88f, 0.8f)
                line(0.26f, 0.2f, 0.26f, 0.8f)
                line(0.74f, 0.2f, 0.74f, 0.8f)
                val play = Path().apply {
                    moveTo(0.42f * w, 0.35f * h)
                    lineTo(0.64f * w, 0.5f * h)
                    lineTo(0.42f * w, 0.65f * h)
                    close()
                }
                drawPath(play, color, style = stroke)
            }
            NavGlyphKind.Similar -> {
                rect(0.12f, 0.2f, 0.64f, 0.72f)
                rect(0.36f, 0.3f, 0.88f, 0.82f)
            }
            NavGlyphKind.Clip -> {
                // نوار فیلم با نت موسیقی: استودیو کلیپ
                rect(0.08f, 0.28f, 0.92f, 0.78f)
                line(0.24f, 0.28f, 0.24f, 0.78f)
                line(0.76f, 0.28f, 0.76f, 0.78f)
                line(0.42f, 0.42f, 0.42f, 0.68f)
                line(0.58f, 0.38f, 0.58f, 0.64f)
                circle(0.35f, 0.42f, 0.07f)
                circle(0.65f, 0.38f, 0.06f)
            }
            NavGlyphKind.Files -> {
                val folder = Path().apply {
                    moveTo(0.1f * w, 0.34f * h)
                    lineTo(0.38f * w, 0.34f * h)
                    lineTo(0.46f * w, 0.22f * h)
                    lineTo(0.76f * w, 0.22f * h)
                    lineTo(0.84f * w, 0.34f * h)
                    lineTo(0.9f * w, 0.34f * h)
                    lineTo(0.9f * w, 0.84f * h)
                    lineTo(0.1f * w, 0.84f * h)
                    close()
                }
                drawPath(folder, color, style = stroke)
            }
            NavGlyphKind.Arrange -> {
                rect(0.12f, 0.18f, 0.44f, 0.46f)
                rect(0.56f, 0.18f, 0.88f, 0.46f)
                rect(0.12f, 0.56f, 0.44f, 0.84f)
                line(0.58f, 0.66f, 0.86f, 0.66f)
                line(0.72f, 0.54f, 0.72f, 0.8f)
            }
            NavGlyphKind.Backup -> {
                rect(0.14f, 0.26f, 0.86f, 0.76f, radius = 0.16f)
                circle(0.5f, 0.51f, 0.16f)
                circle(0.72f, 0.38f, 0.04f, fill = true)
            }
            NavGlyphKind.Dashboard -> {
                drawArc(
                    color = color,
                    startAngle = 180f,
                    sweepAngle = 180f,
                    useCenter = false,
                    topLeft = Offset(0.14f * w, 0.28f * h),
                    size = Size(0.72f * w, 0.72f * h),
                    style = stroke
                )
                line(0.5f, 0.58f, 0.68f, 0.4f)
                circle(0.5f, 0.58f, 0.06f, fill = true)
            }
            NavGlyphKind.History -> {
                circle(0.5f, 0.52f, 0.33f)
                line(0.5f, 0.52f, 0.5f, 0.3f)
                line(0.5f, 0.52f, 0.66f, 0.6f)
            }
            NavGlyphKind.Settings -> {
                line(0.14f, 0.3f, 0.86f, 0.3f)
                line(0.14f, 0.5f, 0.86f, 0.5f)
                line(0.14f, 0.7f, 0.86f, 0.7f)
                circle(0.35f, 0.3f, 0.07f, fill = true)
                circle(0.66f, 0.5f, 0.07f, fill = true)
                circle(0.43f, 0.7f, 0.07f, fill = true)
            }
        }
    }
}
