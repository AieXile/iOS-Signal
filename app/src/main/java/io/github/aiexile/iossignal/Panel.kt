package io.github.aiexile.iossignal

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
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
import android.content.SharedPreferences
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.platform.LocalDensity
import io.github.aiexile.iossignal.Protocol.*
import kotlinx.coroutines.launch

private val titles = listOf("大小位置", "图标内容显示", "机型预设", "关于")
private val labels = listOf("布局", "图标", "预设", "关于")
private val icons = listOf(Art.Adjust, Art.Icons, Art.Phone, Art.Info)
private val features = mapOf("inside" to Match.BATTERY, APPLE_BATTERY to Match.BATTERY,
    APPLE_RAT to Match.LARGE, "hide" to Match.TEXT, "large" to Match.LARGE,
    "arrows" to Match.ARROWS, "merge" to Match.VPN)
private val defaults = mapOf(AppleFont.RAT.custom to false, AppleFont.BATTERY.custom to false,
    APPLE_RAT to false, APPLE_BATTERY to false, "style" to true, "inside" to false, "hide" to true, "large" to true,
    "arrows" to true, "merge" to true, AUTO_LOCATION to true, GLYPHS to true, ANIMATE to true,
    FOCUS to false, CAPSULES to false, HIDE_APPS to false, NOTIFICATION_SIZE to false)


internal class Panel : Screen() {
    private val live = LiveStatus(this)
    private val fonts = StatusFonts(null)
    private var weights by mutableStateOf(AppleFont.entries.associateWith { REGULAR })
    private val liveWeights = mutableStateMapOf<AppleFont,Int>()
    private var livePercent by mutableStateOf<Int?>(null)
    private var settings: SharedPreferences? = null
    var connected by mutableStateOf(false)
        private set
    var tuning by mutableStateOf(Tuning())
        private set
    private var flags by mutableStateOf(defaults)
    private var mask by mutableIntStateOf(0)
    private var custom by mutableStateOf(Protocol.Symbol.NONE)
    private var percent by mutableIntStateOf(NOTIFICATION_DEFAULT)
    private var status by mutableStateOf("")
    private var styleNote by mutableStateOf("")
    private var update by mutableStateOf<Releases?>(null)
    var modelName by mutableStateOf("")
    lateinit var catalog: Presets
    var catalogVersion by mutableIntStateOf(0)
    private var available by mutableIntStateOf(-1)

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        enableEdgeToEdge()
        ClockGlyph.load(resources)
        catalog = Presets(this, state)
        modelName = device()
        DeviceNames.whenReady(this) { modelName = device() }
        Thread({ runCatching { CommunityKey.get(applicationContext) } }, "PrepareCommunityKey").start()
        setContent {
            var page by rememberSaveable { mutableIntStateOf(0) }
            val scroll = List(4) { rememberLazyListState() }
            val scope = rememberCoroutineScope()
            LaunchedEffect(page) { if (page == 2) catalog.enter() }
            GlassPage(titles[page], scroll[page], tabs = { layer ->
                LiquidBottomTabs({ page }, { page = it }, layer, titles.size, monochrome = colors.monochrome) {
                    titles.forEachIndexed { i, title ->
                        LiquidBottomTab({
                            if (page == i) scope.launch { scroll[i].animateScrollToItem(0) }
                            page = i
                        }, Modifier.semantics { selected = page == i; contentDescription = title }) {
                            Symbol(icons[i], side = 20.dp)
                            val size = (11f / LocalDensity.current.fontScale.coerceAtLeast(1f)).sp
                            androidx.compose.foundation.text.BasicText(labels[i],
                                style = androidx.compose.ui.text.TextStyle(color = colors.ink, fontSize = size,
                                    fontWeight = FontWeight.SemiBold), maxLines = 1)
                        }
                    }
                }
            }, pinned = if (page == 1) { fraction -> PinnedPreview(fraction) } else null) {
                if (page < 2) {
                    if (page == 0) item { LivePreview() } else item { Spacer(Modifier.height(103.dp)) }
                    item { Connection() }
                    update?.let { item { Action("发现新版本 v" + it.version + "  ·  查看更新", Modifier.fillMaxWidth()) { showRelease(it) } } }
                }
                when (page) {
                    0 -> layoutItems(this@Panel)
                    1 -> iconItems()
                    2 -> presetItems(this@Panel, scroll[2])
                    3 -> aboutItems(this@Panel)
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        live.start()
        checkRelease(false)
        refreshUpdate()
    }

    override fun onPause() {
        live.stop()
        super.onPause()
    }

    override fun refreshUpdate() {
        update = Releases.cachedUpdate(local.getString("releaseUrl", null), VERSION, local.getString("releaseNotes",""))
        update?.let { if (!releaseChecks.running() && it.shouldPrompt(VERSION,local.getString("releaseShown",""))) showRelease(it) }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        catalog.saveState(outState)
    }

    fun catalogChanged() { catalogVersion++ }

    override fun refreshPage() {
        try {
            val framework = service
            val p = framework?.getRemotePreferences("icons")
            connected = p != null && framework.scope.contains(SYSTEM)
            settings = if (connected) p else null
            tuning = Tuning().apply { read { p?.getInt(it.key,it.initial) ?: it.initial } }
            available = matched
            flags = defaults.mapValues { (key, initial) -> supported(key) && (p?.getBoolean(key, initial) ?: initial) }
            weights = AppleFont.entries.associateWith { font ->
                AppleFont.resolve(true,true,p?.getInt(font.weight,REGULAR) ?: REGULAR)
            }
            mask = ClockSlot.selection(p?.getInt(CLOCK_SLOTS,-1) ?: -1,p?.getInt(LEGACY_CLOCK_SLOTS,0) ?: 0)
            custom = Protocol.Symbol.custom(p?.getString(CUSTOM,"NONE"))
            percent = notificationPercent(p?.getInt(NOTIFICATION_PERCENT,NOTIFICATION_DEFAULT) ?: NOTIFICATION_DEFAULT)
            styleNote = when {
                !connected -> "未连接时仅供预览，修改不会保存。"
                matched < 0 -> "图标样式在重新加载系统界面后生效。"
                flags["style"] != runningStyle -> "设置已保存，重启系统界面后生效。"
                else -> styleStatus.orEmpty()
            }
            status = when {
                p == null -> "请在 LSPosed 启用本模块"
                !connected -> "请在 LSPosed 勾选「系统界面」"
                matched < 0 -> "已连接 LSPosed  ·  系统界面"
                matched != Match.ALL -> "接口匹配 ${matched.countOneBits()}/${Match.COUNT}  ·  查看未适配项"
                !textReached -> "接口匹配 5/5 · 暂未检测到制式绘制"
                else -> Match.status(matched)
            }
        } catch (e: RuntimeException) {
            ModuleLog.error("读取面板",e)
            settings = null
            connected = false
            status = "请检查 LSPosed 服务"
        }
    }

    override fun onResult(ok: Boolean, message: String) {
        refreshPage()
        if (!ok && connected && matched < 0) status = when {
            message == "系统界面仍在运行旧版本" -> "模块已更新，重启系统界面后生效"
            message.startsWith("系统界面未响应") -> "系统界面未响应  ·  查看诊断"
            else -> "检测到异常  ·  查看诊断"
        }
    }

    fun save(edit: SharedPreferences.Editor.() -> Unit): Boolean {
        try {
            val p = settings ?: error("Disconnected")
            if (service?.scope?.contains(SYSTEM) != true) error("No scope")
            p.edit().apply(edit).apply()
            ModuleLog.event("设置","写入成功")
            refreshPage()
            return true
        } catch (e: RuntimeException) {
            ModuleLog.error("保存设置",e)
            toast("未保存，请检查 LSPosed 连接")
            refreshPage()
            return false
        }
    }

    @Composable
    fun StatusPreview(layout: Tuning, editing: Boolean = false, modifier: Modifier = Modifier) {
        AndroidView({ Preview(this@Panel) }, modifier.fillMaxWidth().height(66.dp)) { v ->
            v.model = layout
            v.editing = editing
            v.builtIn = flags.getValue("style")
            v.notifications = !flags.getValue(HIDE_APPS)
            v.notificationScale = if (flags.getValue(NOTIFICATION_SIZE)) (livePercent ?: percent)/100f else 0f
            v.inside = flags.getValue("inside")
            v.merge = flags.getValue("merge")
            v.arrows = flags.getValue("arrows")
            v.large = flags.getValue("large")
            v.fonts(fonts,weight(AppleFont.RAT),weight(AppleFont.BATTERY))
            v.hide = flags.getValue("hide")
            val slots = mask or if (flags.getValue(AUTO_LOCATION)) ClockSlot.LOCATION.bit else 0
            v.update(live.state,slots,custom,flags.getValue(FOCUS),flags.getValue(CAPSULES),
                flags.getValue(GLYPHS),flags.getValue(ANIMATE))
        }
    }

    @Composable
    private fun PinnedPreview(fraction: Float) {
        GlassCard(opacity = .52f + fraction * .30f) {
            Column(Modifier.padding(horizontal = 16.dp,vertical = (12f-6f*fraction).dp)) {
                PreviewTitle(13)
                StatusPreview(tuning,modifier = Modifier.height((60f-13f*fraction).dp))
            }
        }
    }

    @Composable
    private fun PreviewTitle(size: Int) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Label("状态栏预览",size,bold = true,modifier = Modifier.weight(1f))
            Spacer(Modifier.size(6.dp).background(colors.accent,CircleShape))
            Label(if (live.state.containsKey(SESSION)) "  系统界面" else "  本机状态",13,colors.accent,true)
        }
    }

    @Composable
    private fun LivePreview() {
        GlassCard(opacity = .47f) {
            Column(Modifier.padding(18.dp,15.dp)) {
                PreviewTitle(16)
                StatusPreview(tuning)
            }
        }
    }

    @Composable
    private fun Connection() {
        GlassCard {
            Row(Modifier.clickable(interactionSource = null, indication = null) { diagnostics() }
                .padding(18.dp,14.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                val ready = connected && (available < 0 || available == Match.ALL)
                val dot = if (colors.monochrome) {
                    if (ready) Modifier.background(colors.ink, CircleShape) else Modifier.border(1.5.dp, colors.sub, CircleShape)
                } else Modifier.background(if (ready) Color(0xFF21B77E) else Color(0xFFF59D33), CircleShape)
                Spacer(Modifier.size(9.dp).then(dot))
                Label(status,14,modifier = Modifier.weight(1f))
                Symbol(Art.Next,colors.sub,16.dp)
            }
        }
    }

    private fun supported(key: String) = features[key]?.let { available and it != 0 } ?: true

    @Composable
    private fun Toggle(key: String, title: String, detail: String, enabled: Boolean = true) {
        Setting(title, if (supported(key)) detail else "当前系统接口未匹配", flags.getValue(key),
            supported(key) && enabled) { on ->
            if (connected) {
                if (!save { putBoolean(key,on) }) return@Setting
            } else flags = flags + (key to on)
        }
    }

    private fun weight(font: AppleFont) = AppleFont.resolve(flags.getValue(font.enabled),
        flags.getValue(font.custom), liveWeights[font] ?: weights.getValue(font))

    @Composable
    private fun WeightControl(font: AppleFont, title: String) {
        if (!flags.getValue(font.enabled)) return
        Divider()
        Toggle(font.custom,if (font == AppleFont.RAT) "自定义 4G / 5G 字重" else "自定义电量字重","关闭时使用 SF Pro 常规体（400）")
        if (!flags.getValue(font.custom)) return
        val number = weight(font)
        DisposableEffect(font) { onDispose { liveWeights.remove(font) } }
        fun commit(value: Int) {
            liveWeights.remove(font)
            if (connected) save { putInt(font.weight,value) }
            else weights = weights + (font to value)
        }
        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 14.dp)) {
            AdjustSlider("${title}字重",number.toString(),number,WEIGHT_MIN,WEIGHT_MAX,1,
                { liveWeights[font] = it }, { commit(liveWeights[font] ?: number) })
            Row(verticalAlignment = Alignment.CenterVertically) {
                // A fixed sample remains visible even on Wi-Fi or with percentages hidden.
                val sample = remember { android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG) }
                val ink = colors.ink.toArgb()
                Canvas(Modifier.weight(1f).height(42.dp)) {
                    sample.color = ink
                    sample.typeface = fonts.face(window.decorView,font,number)
                    sample.textSize = 19.dp.toPx()
                    val text = if (font == AppleFont.RAT) "4G+  5G" else "85%  100%"
                    drawIntoCanvas { it.nativeCanvas.drawText(text,0f,center.y-(sample.ascent()+sample.descent())/2,sample) }
                }
                Action("恢复默认",Modifier.width(112.dp)) { commit(REGULAR) }
            }
        }
    }

    private fun LazyListScope.iconItems() {
        item {
            GlassCard {
                Toggle("style","iOS 27 内置图标","替换移动信号、Wi-Fi、电池和充电闪电")
                Note(styleNote,Modifier.padding(start = 18.dp,end = 18.dp,bottom = 16.dp))
            }
        }
        item { Section("时钟与图标") }
        item {
            GlassCard {
                Entry("时钟后图标",if (mask == 0) "关闭" else "已选 ${mask.countOneBits()} 项", enabled = true) { chooseSlots() }
                Divider()
                Toggle(AUTO_LOCATION,"定位自动补位","时钟旁有空位时显示定位，否则留在原位")
                Divider()
                Entry("空闲时显示",custom.title) { chooseCustom() }
                Divider()
                Toggle(FOCUS,"专注模式联动","跟随就寝、驾驶和游戏模式，普通定时勿扰仍显示月亮")
                Divider()
                Toggle(GLYPHS,"iOS 风格图标","用于时钟旁的状态图标和原位定位箭头")
                Divider()
                Toggle(ANIMATE,"图标切换动画","时钟后的图标切换时淡入淡出")
                Divider()
                Toggle(CAPSULES,"彩色时钟胶囊","录屏为红色，通话为绿色，导航为蓝色。部分应用可能无法识别")
            }
        }
        item { Section("左侧通知") }
        item {
            GlassCard {
                Toggle(HIDE_APPS,"隐藏左侧应用通知图标","下拉仍可查看通知")
                Divider()
                val visible = !flags.getValue(HIDE_APPS)
                Toggle(NOTIFICATION_SIZE,"通知图标跟随时钟大小","保留应用图标的原有图案和颜色",visible)
                if (visible && flags.getValue(NOTIFICATION_SIZE)) {
                    val number = livePercent ?: percent
                    DisposableEffect(Unit) { onDispose { livePercent = null } }
                    fun commit(value: Int) {
                        livePercent = null
                        if (connected) save { putInt(NOTIFICATION_PERCENT,value) } else percent = value
                    }
                    Column(Modifier.padding(16.dp)) {
                        AdjustSlider("通知图标比例","$number%",number,NOTIFICATION_MIN,NOTIFICATION_MAX,1,
                            { livePercent = it }, { commit(livePercent ?: percent) })
                        Action("恢复默认",Modifier.fillMaxWidth()) { commit(NOTIFICATION_DEFAULT) }
                    }
                }
            }
        }
        item { Section("信号与电池") }
        item {
            GlassCard {
                Toggle("inside","电池内显示闪电","需使用横向电池，并将百分比设为电池内显示")
                Divider()
                Toggle(APPLE_BATTERY,"电池苹果字体","电池内外的电量百分比使用 SF Pro")
                WeightControl(AppleFont.BATTERY,"电量")
                Divider()
                Toggle("hide","隐藏信号角标","隐藏单卡和双卡的制式小字及漫游 R")
                Divider()
                Toggle("large","大号网络制式","仅使用移动数据时显示 4G、5G 等制式")
                Divider()
                Toggle(APPLE_RAT,"4G / 5G 苹果字体","大号网络制式使用 SF Pro",flags.getValue("large"))
                if (flags.getValue("large")) WeightControl(AppleFont.RAT,"4G / 5G")
                Divider()
                Toggle("arrows","隐藏流量箭头","隐藏移动数据的收发指示")
                Divider()
                Toggle("merge","合并 VPN 标记","只在连接 Wi-Fi 时显示钥匙角标")
            }
        }
        item { Note("若已安装旧版 KSU 状态栏模块，请先停用，避免重复覆盖图标。",Modifier.padding(horizontal = 9.dp)) }
    }

    private fun chooseSlots() = dialogs.show {
        var draft by remember { mutableIntStateOf(mask) }
        dialogs.Sheet("时钟后图标",footer = {
            dialogs.Actions(if (connected) "应用" else "预览") {
                if (!connected) mask = draft else if (!save { putInt(CLOCK_SLOTS,draft) }) return@Actions
                dialogs.close()
            }
        }) {
            Note("多项同时生效时，按列表顺序只显示一个图标。")
            ClockSlot.entries.filter { it != ClockSlot.LOCATION }.forEach { slot ->
                Setting(slot.glyph.title,"",draft and slot.bit != 0) {
                    draft = if (it) draft or slot.bit else draft and slot.bit.inv()
                }
            }
        }
    }

    private fun chooseCustom() = dialogs.show {
        dialogs.Sheet("空闲时显示", footer = { Action("取消", Modifier.fillMaxWidth()) { dialogs.close() } }) {
            Note("自选图标优先于定位，其他已勾选的状态可替换它。")
            Protocol.Symbol.entries.take(Protocol.Symbol.PLANE.ordinal+1).forEach { item ->
                Row(Modifier.fillMaxWidth().clickable(interactionSource = null, indication = null) {
                    if (!connected) custom = item else if (!save { putString(CUSTOM,item.name) }) return@clickable
                    dialogs.close()
                }.heightIn(min = 46.dp), verticalAlignment = Alignment.CenterVertically) {
                    val glyph = remember(item) { ClockGlyph(item) }
                    val tint = colors.ink.toArgb()
                    Canvas(Modifier.size(24.dp)) {
                        drawIntoCanvas { glyph.render(it.nativeCanvas,0f,0f,size.width,tint) }
                    }
                    Label(item.title,16,modifier = Modifier.weight(1f).padding(start = 12.dp))
                    if (item == custom) Symbol(Art.Check,colors.accent)
                }
            }
        }
    }
}
