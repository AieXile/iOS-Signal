package io.github.aiexile.iossignal

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.shape.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.compose.ui.viewinterop.AndroidView
import com.kyant.backdrop.catalog.components.*
import android.view.View
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberBackdrop
import com.kyant.backdrop.backdrops.rememberCombinedBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.drawPlainBackdrop
import com.kyant.backdrop.effects.*
import com.kyant.backdrop.shadow.Shadow

internal class Appearance(private val prefs: android.content.SharedPreferences, private val dark: Boolean) {
    init {
        // Apply the new default once, including upgrades with an explicit blue choice in 5.0.25.
        if (!prefs.getBoolean("monochromeDefaultApplied", false)) {
            prefs.edit().putBoolean("monochrome", true).putBoolean("monochromeDefaultApplied", true).apply()
        }
    }

    var palette by mutableStateOf(Palette(dark, prefs.getBoolean("monochrome", true)))
        private set

    fun select(monochrome: Boolean) {
        if (palette.monochrome == monochrome) return
        prefs.edit().putBoolean("monochrome", monochrome).apply()
        palette = Palette(dark, monochrome)
    }
}

internal class Palette(val dark: Boolean, val monochrome: Boolean = true) {
    private fun shade(light: Long, night: Long) = Color(if (dark) night else light)
    val ink = if (monochrome) shade(0xFF161616, 0xFFF5F5F5) else shade(0xFF15213A, 0xFFF4F7FF)
    val sub = if (monochrome) shade(0xFF606060, 0xFFB5B5B5) else shade(0xFF51617B, 0xFFBBCAE1)
    val accent = if (monochrome) ink else shade(0xFF075CCC, 0xFF88C9FF)
    val tint = if (monochrome) shade(0xFFFFFFFF, 0xFF1C1C1C) else shade(0xFFFFFFFF, 0xFF19233A)
    val background = if (monochrome) shade(0xFFEDEDED, 0xFF090909) else shade(0xFFEDF3FF, 0xFF0C1325)
    val shadow = if (monochrome) Color(0x14000000) else Color(0x14213466)
    val warn = if (monochrome) ink else shade(0xFF975010, 0xFFFFCA84)
    val primary = if (monochrome) ink.copy(.95f) else Color(0xF20C6BEA)
    val onPrimary = if (monochrome && dark) Color.Black else Color.White
    val secondary = if (monochrome) shade(0xFFEAEAEA, 0xFF333333).copy(.70f) else tint.copy(.70f)
    val previewInk = if (monochrome) ink.toArgb() else if (dark) 0xfff3f4f6.toInt() else 0xff1b2029.toInt()
    fun accentArgb(): Int = accent.toArgb()
    fun subArgb(): Int = sub.toArgb()
}

private val LocalPalette = staticCompositionLocalOf { Palette(false) }
internal val colors @Composable get() = LocalPalette.current
internal val LocalGlassBackground = staticCompositionLocalOf<Backdrop> { error("Missing glass background") }

@Composable
internal fun Label(text: String, size: Int = 15, color: Color = colors.ink, bold: Boolean = false,
                   modifier: Modifier = Modifier, center: Boolean = false) {
    BasicText(text, modifier, style = TextStyle(color, size.sp,
        if (bold) FontWeight.SemiBold else FontWeight.Normal,
        lineHeight = (size * 1.38f).sp, textAlign = if (center) TextAlign.Center else TextAlign.Start))
}

@Composable
internal fun Note(text: String, modifier: Modifier = Modifier) =
    Label(text, 13, colors.sub, modifier = modifier)

@Composable
internal fun Section(text: String) =
    Label(text, 17, bold = true, modifier = Modifier.padding(start = 9.dp, top = 7.dp).semantics { heading() })

@Composable
internal fun Divider() {
    Spacer(Modifier.fillMaxWidth().padding(horizontal = 18.dp).height(0.7.dp).background(colors.sub.copy(.16f)))
}

internal val glassCardRadius = 26.dp

@Composable
internal fun GlassCard(modifier: Modifier = Modifier, opacity: Float = .64f,
                       exportedBackdrop: LayerBackdrop? = null,
                       content: @Composable ColumnScope.() -> Unit) {
    val shadow = colors.shadow
    val tint = colors.tint.copy(opacity)
    val shape = RoundedCornerShape(glassCardRadius)
    Column(modifier.fillMaxWidth().drawBackdrop(
        backdrop = LocalGlassBackground.current, shape = { shape },
        exportedBackdrop = exportedBackdrop,
        effects = {
            vibrancy()
            blur(14.dp.toPx())
            lens(10.dp.toPx(), 14.dp.toPx())
        },
        shadow = { Shadow(radius = 12.dp, color = shadow) },
        onDrawSurface = { drawRect(tint) }
    ), content = content)
}

@Composable
internal fun Action(text: String, modifier: Modifier = Modifier, primary: Boolean = false,
                    enabled: Boolean = true, onClick: () -> Unit) {
    LiquidButton(onClick, LocalGlassBackground.current, modifier.alpha(if (enabled) 1f else .45f),
        enabled = enabled, surfaceColor = if (primary) colors.primary else colors.secondary) {
        Label(text, 14, if (primary) colors.onPrimary else colors.accent, true, center = true)
    }
}

@Composable
internal fun Setting(title: String, detail: String, checked: Boolean, enabled: Boolean = true,
                     change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().alpha(if (enabled) 1f else .56f)
        .toggleable(checked, interactionSource = null, indication = null,
            enabled = enabled, role = Role.Switch, onValueChange = change)
        .padding(18.dp, 15.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 15.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Label(title, 16, bold = true)
            if (detail.isNotEmpty()) Note(detail)
        }
        LiquidToggle({ checked }, change, LocalGlassBackground.current, Modifier.clearAndSetSemantics {}, enabled,
            monochrome = colors.monochrome)
    }
}

internal enum class Art { Adjust, Icons, Phone, Info, Back, Reload, Clock, Size, Gap, Margin, Next, Check, Scene,
    Notifications, Signal, Battery }

@Composable
internal fun Symbol(id: Art, tint: Color = colors.ink, side: Dp = 24.dp) {
    Canvas(Modifier.size(side)) {
        scale(size.width / 24, pivot = Offset.Zero) {
            val stroke = Stroke(1.9f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            fun line(x: Int, y: Int, a: Int, b: Int) =
                drawLine(tint, Offset(x.toFloat(), y.toFloat()), Offset(a.toFloat(), b.toFloat()), 1.9f, StrokeCap.Round)
            fun circle(x: Int, y: Int, r: Float) =
                drawCircle(tint, r, Offset(x.toFloat(), y.toFloat()), style = stroke)
            fun rect(x: Int, y: Int, w: Int, h: Int, r: Float = 2f) =
                drawRoundRect(tint, Offset(x.toFloat(), y.toFloat()), androidx.compose.ui.geometry.Size(w.toFloat(), h.toFloat()),
                    androidx.compose.ui.geometry.CornerRadius(r), style = stroke)
            when (id) {
                Art.Adjust -> {
                    line(3,7,6,7); circle(9,7,3f); line(12,7,21,7)
                    line(3,17,12,17); circle(15,17,3f); line(18,17,21,17)
                }
                Art.Icons -> {
                    rect(3,3,7,7); rect(3,14,7,7); rect(14,14,7,7)
                    line(17,2,17,10); line(13,6,21,6)
                }
                Art.Phone -> { rect(5,2,14,20,3.5f); line(10,19,14,19); line(11,5,13,5) }
                Art.Clock -> { circle(12,12,9.5f); line(12,6,12,12); line(12,12,16,14) }
                Art.Notifications -> {
                    val bell = Path().apply {
                        moveTo(4f,17f)
                        cubicTo(8f,12f,3f,4f,12f,4f)
                        cubicTo(21f,4f,16f,12f,20f,17f)
                        close()
                    }
                    drawPath(bell,tint,style = stroke)
                    line(12,2,12,4)
                    line(11,20,13,20)
                }
                Art.Signal -> repeat(4) { i ->
                    drawLine(tint,Offset(4.5f + 5*i,18f),Offset(4.5f + 5*i,15f - 4*i),3.2f,StrokeCap.Round)
                }
                Art.Battery -> { rect(2,6,17,12,3f); line(22,10,22,14); line(6,10,6,14); line(10,10,10,14) }
                Art.Info -> { circle(12,12,9.5f); line(12,11,12,17); drawCircle(tint,1.3f,Offset(12f,7f)) }
                Art.Reload -> {
                    drawArc(tint, 9f, 317f, false, Offset(4f,4f), androidx.compose.ui.geometry.Size(16f,16f), style = stroke)
                    line(19,2,19,8); line(13,8,19,8)
                }
                Art.Size -> { rect(3,11,10,10); rect(15,3,6,6); line(3,7,3,3); line(3,3,8,3); line(17,21,21,21); line(21,21,21,16) }
                Art.Gap -> { line(2,5,2,19); line(22,5,22,19); line(6,12,18,12); line(6,12,9,9); line(6,12,9,15); line(18,12,15,9); line(18,12,15,15) }
                Art.Margin -> { rect(2,4,20,16,3f); rect(7,9,10,6,1f) }
                Art.Next -> { line(9,6,15,12); line(15,12,9,18) }
                Art.Back -> { line(15,6,9,12); line(9,12,15,18) }
                Art.Check -> { line(4,12,10,18); line(10,18,21,6) }
                Art.Scene -> { line(3,8,20,8); line(16,4,20,8); line(4,16,21,16); line(4,16,8,20) }
            }
        }
    }
}

// Adapted from Kyant0's ProgressiveBlurContent. The mask fades before the first unobscured row.
private const val EDGE = """
uniform shader content;
uniform float height;
half4 main(float2 p) {
    float fade = 1.0 - smoothstep(height * 0.60, height, p.y);
    return content.eval(p) * fade;
}
"""

@Composable
private fun Screen.GlassWallpaper(wallpaper: LayerBackdrop) {
    val palette = appearance.palette
    Canvas(Modifier.fillMaxSize().layerBackdrop(wallpaper)) {
        drawRect(palette.background)
        fun glow(x: Float, y: Float, radius: Float, light: Long, dark: Long) {
            val c = Color(if (night) dark else light)
            drawRect(Brush.radialGradient(listOf(c, c.copy(0f)),
                Offset(size.width*x, size.height*y), size.minDimension * radius))
        }
        if (palette.monochrome) {
            glow(.08f,.02f,.92f,0xFFFFFFFF,0xFF404040)
            glow(1f,.21f,.82f,0xFFB9B9B9,0xFF1D1D1D)
            glow(-.06f,.61f,.72f,0xFFC9C9C9,0xFF383838)
            glow(.94f,1f,.88f,0xFFFFFFFF,0xFF262626)
        } else {
            glow(.08f,.02f,.92f,0xFF9DDDFE,0xFF124977)
            glow(1f,.21f,.82f,0xFFC3B6FF,0xFF453879)
            glow(-.06f,.61f,.72f,0xFFB4EFE9,0xFF124552)
            glow(.94f,1f,.88f,0xFFB9D5FF,0xFF1C3665)
        }
    }
}

@Composable
internal fun TabPages(pager: PagerState, modifier: Modifier, enabled: Boolean, content: @Composable (Int) -> Unit) {
    HorizontalPager(state = pager, modifier = modifier, beyondViewportPageCount = 1,
        userScrollEnabled = enabled) { index ->
        content(index)
    }
}

@Composable
internal fun Screen.GlassTabs(pager: PagerState, covered: Boolean, tabs: @Composable (Backdrop) -> Unit,
                              content: @Composable (Int, LayerBackdrop) -> Unit) {
    val wallpaper = rememberLayerBackdrop()
    val pages = rememberLayerBackdrop()
    val bottom = WindowInsets.safeDrawing.asPaddingValues().calculateBottomPadding()
    CompositionLocalProvider(LocalPalette provides appearance.palette, LocalGlassBackground provides wallpaper) {
        Box(Modifier.fillMaxSize().then(if (covered) Modifier.clearAndSetSemantics {} else Modifier)) {
            // A single stationary gradient keeps the glass continuous between adjacent pages.
            Box(Modifier.fillMaxSize().layerBackdrop(pages)) {
                GlassWallpaper(wallpaper)
                TabPages(pager, Modifier.fillMaxSize(), !covered && !dialogs.busy()) { index ->
                    content(index, wallpaper)
                }
            }
            Box(Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                .padding(start = 16.dp, end = 16.dp, bottom = bottom + 12.dp).widthIn(max = 248.dp)) { tabs(pages) }
            if (!covered) dialogs.Render(wallpaper)
        }
    }
}

@Composable
internal fun Screen.GlassPage(title: String, state: LazyListState, tabWallpaper: LayerBackdrop? = null,
                              pinned: (@Composable (Float) -> Unit)? = null,
                              onBack: (() -> Unit)? = null,
                              covered: Boolean = false,
                              content: LazyListScope.() -> Unit) {
    val palette = appearance.palette
    val wallpaper = tabWallpaper ?: rememberLayerBackdrop()
    val list = rememberLayerBackdrop()
    val page = if (tabWallpaper == null) list else rememberCombinedBackdrop(wallpaper, list)
    val top = WindowInsets.safeDrawing.asPaddingValues().calculateTopPadding()
    val bottom = WindowInsets.safeDrawing.asPaddingValues().calculateBottomPadding()
    val threshold = with(LocalDensity.current) { 44.dp.toPx() }
    val progress = {
        if (state.firstVisibleItemIndex > 0) 1f else (state.firstVisibleItemScrollOffset / threshold).coerceIn(0f,1f)
    }
    CompositionLocalProvider(LocalPalette provides palette, LocalGlassBackground provides wallpaper) {
        Box(Modifier.fillMaxSize().then(if (covered) Modifier.clearAndSetSemantics {} else Modifier)) {
            Box(Modifier.fillMaxSize()) {
                Box(Modifier.fillMaxSize().layerBackdrop(list)) {
                    if (tabWallpaper == null) GlassWallpaper(wallpaper)
                    LazyColumn(Modifier.align(Alignment.TopCenter).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                        .widthIn(max = 640.dp).fillMaxSize(), state,
                        contentPadding = PaddingValues(16.dp, top + 77.dp, 16.dp, bottom + if (tabWallpaper == null) 24.dp else 88.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
                }
                Box(Modifier.fillMaxWidth().height(top + if (pinned == null) 86.dp else 160.dp).graphicsLayer { alpha = progress() }
                    .drawPlainBackdrop(page, { RectangleShape }, {
                        blur(16.dp.toPx())
                        runtimeShaderEffect("SignalScrollEdge", EDGE, "content") { setFloatUniform("height", size.height) }
                    }, onDrawSurface = {
                        drawRect(Brush.verticalGradient(0f to palette.tint.copy(.80f), .6f to palette.tint.copy(.55f), 1f to Color.Transparent))
                    }))
                Row(Modifier.align(Alignment.TopCenter).padding(top = top)
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                    .widthIn(max = 640.dp).fillMaxWidth().height(68.dp).padding(horizontal = 21.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    if (tabWallpaper == null) {
                        TopButton(Art.Back, "返回", page, onBack ?: { finish() })
                        Spacer(Modifier.width(12.dp))
                    }
                    Label(title, 27, bold = true, modifier = Modifier.weight(1f).graphicsLayer {
                        transformOrigin = TransformOrigin(0f,.5f)
                        scaleX = 1f - .22f * progress()
                        scaleY = scaleX
                    }.semantics { heading() })
                    if (tabWallpaper != null) TopButton(Art.Reload, "重启系统界面", page) { restart() }
                }
                if (pinned != null) {
                    Box(Modifier.align(Alignment.TopCenter)
                        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                        .widthIn(max = 640.dp).padding(horizontal = 16.dp).padding(top = top + 73.dp)) {
                        CompositionLocalProvider(LocalGlassBackground provides page) { pinned(progress()) }
                    }
                }
            }
            if (tabWallpaper == null && !covered && access.allowed) dialogs.Render(wallpaper)
        }
    }
}

@Composable
private fun TopButton(icon: Art, label: String, layer: Backdrop, action: () -> Unit) {
    LiquidButton(action, layer, Modifier.size(45.dp).semantics { contentDescription = label },
        surfaceColor = colors.tint.copy(.52f)) { Symbol(icon) }
}

internal class GlassDialogs {
    private var body by mutableStateOf<(@Composable () -> Unit)?>(null)
    fun busy() = body != null
    fun close() { body = null }
    fun show(content: @Composable () -> Unit) { body = content }
    fun confirm(title: String, text: String, action: String, run: Runnable, extra: View?) {
        show {
            Sheet(title, footer = { Actions(action) { close(); run.run() } }) {
                if (text.isNotBlank()) Label(text, 15, colors.sub)
                if (extra != null) AndroidView({ extra }, Modifier.fillMaxWidth()
                    .heightIn(max = 224.dp)
                    .background(colors.sub.copy(.055f),RoundedCornerShape(15.dp))
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 14.dp, vertical = 11.dp))
            }
        }
    }
    fun confirm(title: String, action: String, run: Runnable, header: View?, extra: View?) {
        show {
            Sheet(title, footer = { Actions(action) { close(); run.run() } }) {
                if (header != null) AndroidView({ header }, Modifier.fillMaxWidth())
                if (extra != null) AndroidView({ extra }, Modifier.fillMaxWidth()
                    .heightIn(max = 224.dp)
                    .background(colors.sub.copy(.055f),RoundedCornerShape(15.dp))
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 14.dp, vertical = 11.dp))
            }
        }
    }

    @Composable
    fun Actions(title: String, enabled: Boolean = true, onClick: () -> Unit) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Action("取消", Modifier.weight(1f)) { close() }
            Action(title, Modifier.weight(1.4f), true, enabled, onClick)
        }
    }

    @Composable
    fun Sheet(title: String, header: @Composable () -> Unit = {}, footer: @Composable () -> Unit = {},
              content: @Composable ColumnScope.() -> Unit) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Label(title, 19, bold = true)
            header()
            Column(Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(9.dp), content = content)
            footer()
        }
    }

    @Composable
    fun Render(backdrop: Backdrop) {
        val current = body ?: return
        BackHandler { close() }
        // Controls only sample the opaque dialog surface. Never refract the screen behind it.
        val tint = colors.tint
        val surface = rememberBackdrop(backdrop) { paint ->
            paint()
            drawRect(tint.copy(.86f))
        }
        Box(Modifier.fillMaxSize(),contentAlignment = Alignment.Center) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(.32f)).clickable(null, null) { close() })
            CompositionLocalProvider(LocalGlassBackground provides surface) {
                GlassCard(Modifier.safeDrawingPadding().imePadding().padding(10.dp).widthIn(max = 360.dp).clickable(null, null) {}
                    .semantics { paneTitle = "设置" }, .45f) {
                    key(current) { current() }
                }
            }
        }
    }
}
