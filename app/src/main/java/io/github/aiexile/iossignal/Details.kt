package io.github.aiexile.iossignal

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.compose.ui.viewinterop.AndroidView
import com.kyant.backdrop.catalog.components.*
import android.content.ClipData
import android.content.ClipboardManager
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import android.os.Build
import android.os.Bundle
import android.widget.ImageView
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.ui.text.style.TextAlign

private const val QQ_GROUP_URL = "https://qun.qq.com/universal-share/share?ac=1" +
    "&authKey=iurrmxBzuniSX1czgeTldmXIifsAMoJxVKsWovsnG2GEqsuIzXFCypDgyVSzMxmF" +
    "&busi_data=eyJncm91cENvZGUiOiIxMDE0MzgzNDgyIiwidG9rZW4iOiJpWThjbWtTR2U3Q29pa2NiYUNXS1pSekxjS2doWWdCbm9VaFc3UEFBVUZ2cGkvczQyZDhENjhyTytEdHgvMVozIiwidWluIjoiMTIxOTU3NjQwOCJ9" +
    "&data=NZm6YiN2E0m457X1rn-Kj_AJhGyy9YDtlrgJWOibYdab-9OgM6iixkufTbFn7m-mod5Ufrg_yo_67R4KIHH4hQ" +
    "&svctype=4" +
    "&tempid=h5_group_info"

@Composable
private fun RecommendedModule(panel: Panel, name: String, description: String, url: String,
                              icon: Int, background: Color = Color.White, iconScale: Float = 1f) {
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = "查看 $name 介绍") {
        panel.confirm(name, description, "在 GitHub 查看") { panel.openWebLink(url) }
    }.heightIn(min = 56.dp).padding(horizontal = 17.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        val monochrome = colors.monochrome
        Image(painterResource(icon), contentDescription = null,
            modifier = Modifier.size(30.dp).clip(RoundedCornerShape(8.dp))
                .background(if (monochrome) Color.White else background).scale(iconScale),
            colorFilter = if (monochrome) ColorFilter.tint(Color.Black) else null)
        Label(name, 15, colors.accent, modifier = Modifier.weight(1f))
        Symbol(Art.Next, colors.accent, 16.dp)
    }
}

internal fun LazyListScope.aboutItems(panel: Panel) {
    item {
        GlassCard {
            Column(Modifier.padding(21.dp),horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                val monochrome = colors.monochrome
                AndroidView({ ImageView(it).apply { setImageResource(R.mipmap.launcher) } },Modifier.size(70.dp)) {
                    if (monochrome) it.colorFilter = android.graphics.ColorMatrixColorFilter(
                        android.graphics.ColorMatrix().apply { setSaturation(0f) })
                    else it.clearColorFilter()
                }
                Label(panel.getString(R.string.title),22,bold = true)
                Label("v${BuildConfig.VERSION_NAME}   ·   LSPosed 模块",14,colors.accent,true)
                Label(panel.getString(R.string.about_intro),14,colors.sub,center = true)
                Divider()
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Label("作者",14,colors.sub,modifier = Modifier.weight(1f))
                    Label("AieXile",14,bold = true)
                }
                Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = "打开 GitHub 项目") {
                    panel.openWebLink(Releases.PROJECT_URL)
                }.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Label("项目地址",14,colors.sub)
                    androidx.compose.foundation.text.BasicText(Releases.PROJECT_URL.removePrefix("https://"),
                        Modifier.weight(1f), style = androidx.compose.ui.text.TextStyle(
                            colors.accent,13.sp,textAlign = TextAlign.End))
                    Symbol(Art.Next,colors.accent,16.dp)
                }
                Row(Modifier.fillMaxWidth().clickable(role = Role.Button,
                    onClickLabel = "加入 iOS 27 状态栏模块交流 QQ 群") { panel.openWebLink(QQ_GROUP_URL) }
                    .heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Label("QQ 交流群",14,colors.sub,modifier = Modifier.weight(1f))
                    Label("加入群聊",14,colors.accent)
                    Symbol(Art.Next,colors.accent,16.dp)
                }
                Action("检测更新",Modifier.fillMaxWidth(),true) { panel.checkRelease(true) }
            }
        }
    }
    item { Section("作者其他模块") }
    item {
        GlassCard {
            RecommendedModule(panel, "FlyKit",
                "在 ColorOS 上使用 Flyme 风格的小窗手势。从屏幕底角向内斜滑，选择应用即可用小窗打开。",
                "https://github.com/Ayanami684/FlyKit", R.drawable.flykit_mark)
            Divider()
            RecommendedModule(panel, "LiquidGlass",
                "为微信和 QQ 添加悬浮玻璃底栏，让聊天顶栏和输入栏也呈现液态玻璃效果。微信还支持圆角分组卡片。",
                "https://github.com/AieXile/WeChat_LiquidGlass", R.drawable.liquidglass_mark,
                background = Color(0xFF07C160), iconScale = 1.5f)
        }
    }
    item { Section("界面配色") }
    item {
        GlassCard {
            val inset = 6.dp
            val buttonShape = RoundedCornerShape(glassCardRadius - inset)
            Row(Modifier.fillMaxWidth().selectableGroup().padding(inset),
                horizontalArrangement = Arrangement.spacedBy(inset)) {
                listOf("蓝白", "黑白").forEachIndexed { index, title ->
                    val monochrome = index == 1
                    val selected = colors.monochrome == monochrome
                    val text = if (selected) colors.onPrimary else colors.sub
                    Row(Modifier.weight(1f).clip(buttonShape)
                        .background(if (selected) colors.primary else Color.Transparent)
                        .selectable(selected, role = Role.RadioButton) { panel.appearance.select(monochrome) }
                        .heightIn(min = 48.dp).padding(6.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically) {
                        if (selected) Symbol(Art.Check, text, 17.dp)
                        Label(title, 15, text, selected, center = true)
                    }
                }
            }
        }
    }
    item { Section("运行环境") }
    item {
        GlassCard {
            SelectionContainer {
                Column {
                    val framework = remember(panel.connected) { panel.framework() }
                    listOf("当前机型" to panel.modelName,"识别系统" to DeviceNames.system(),"系统版本" to Build.DISPLAY,
                        "Android" to panel.androidVersion(),"系统界面" to remember { panel.systemVersion() },
                        "框架版本" to framework).forEachIndexed { i,(title, value) ->
                        if (i > 0) Divider()
                        Row(Modifier.padding(17.dp,14.dp),verticalAlignment = Alignment.CenterVertically) {
                            Label(title,14,colors.sub,modifier = Modifier.width(81.dp))
                            Spacer(Modifier.weight(1f))
                            androidx.compose.foundation.text.BasicText(value,Modifier.widthIn(max = 214.dp),
                                style = androidx.compose.ui.text.TextStyle(colors.ink,14.sp,textAlign = TextAlign.End))
                        }
                    }
                }
            }
        }
    }
    item { Action("收集适配信息",Modifier.fillMaxWidth()) { panel.diagnostics() } }
}

internal class Details : Screen() {
    private var autoCheck by mutableStateOf(false)
    private var feedback by mutableStateOf("")
    private var warning by mutableStateOf(false)
    private var report by mutableStateOf("")
    private var stamp by mutableStateOf("")
    private var busy by mutableStateOf(false)
    private var exportText: String? = null
    private var exportStamp = 0L
    private enum class Format { TXT, DIAGNOSTIC, FULL }
    private var format = Format.TXT
    private var original by mutableStateOf<Uri?>(null)
    private val pickLog = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (verifiedSettings() == null) return@registerForActivityResult
        original = uri?.takeIf { it.scheme == "content" }
    }
    private val export = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val pack = format
        val source = if (pack == Format.TXT) null else original.also { original = null }
        val text = exportText ?: return@registerForActivityResult
        exportText = null
        if (verifiedSettings() == null) return@registerForActivityResult
        val uri = result.data?.data ?: return@registerForActivityResult
        if (result.resultCode != RESULT_OK || uri.scheme != "content") return@registerForActivityResult
        if (uri == source) {
            toast("保存位置与原始日志相同，请重新导出")
            return@registerForActivityResult
        }
        Thread({
            val message = try {
                requireNotNull(contentResolver.openOutputStream(uri,"wt")).use {
                    if (pack == Format.TXT) {
                        it.write(text.toByteArray())
                        "已导出报告"
                    } else {
                        val attachment = source?.let { file ->
                            DiagnosticArchive.Attachment { requireNotNull(contentResolver.openInputStream(file)) }
                        }
                        Survey.archive(this,text,it,pack == Format.FULL,attachment)
                    }
                }
            } catch (e: Exception) {
                ModuleLog.error("导出报告",e)
                "导出失败，请检查系统文件权限或改用 TXT"
            }
            runOnUiThread { toast(message) }
        },"ReportExport").start()
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        enableEdgeToEdge()
        // Keep large reports out of the activity state Binder transaction.
        exportStamp = state?.getLong("exportStamp") ?: 0L
        if (exportStamp != 0L && exportStamp == local.getLong("last",0L)) {
            refreshPage()
            exportText = report
        } else if (exportStamp != 0L) toast("报告已变更，请重新导出")
        format = Format.entries.getOrNull(state?.getInt("format") ?: 0) ?: Format.TXT
        original = state?.getParcelable("original",Uri::class.java)
        autoCheck = autoEnabled()
        feedback = if (autoCheck) "正在检查运行状态…" else "已关闭自动检查"
        setContent {
            if (!access.allowed) {
                BlockedPage()
                return@setContent
            }
            val file = original
            var fileName by remember(file) { mutableStateOf("") }
            LaunchedEffect(file) {
                if (file == null) return@LaunchedEffect
                val name = withContext(Dispatchers.IO) {
                    runCatching {
                        contentResolver.query(file,arrayOf(OpenableColumns.DISPLAY_NAME),null,null,null)?.use {
                            if (it.moveToFirst()) it.getString(0) else null
                        }
                    }.getOrNull().orEmpty()
                }
                if (name.substringAfterLast('.',"").lowercase() in listOf("log","txt","zip")) {
                    fileName = name.take(200)
                } else {
                    original = null
                    toast("无法确认日志格式，请选择 LOG、TXT 或 ZIP 文件")
                }
            }
            GlassPage("收集适配信息",rememberLazyListState()) {
                item {
                    GlassCard {
                        Setting("异常时自动收集","打开应用时检查框架、作用域和系统界面，异常时保留最近一份报告。",autoCheck) {
                            autoCheck = it
                            local.edit().putBoolean("auto",it).apply()
                            warning = false
                            feedback = if (it) "正在检查运行状态…" else "已关闭自动检查"
                            if (it) scheduleCheck()
                        }
                        Column(Modifier.padding(start = 16.dp,end = 16.dp,bottom = 16.dp),verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Action("立即收集",Modifier.fillMaxWidth(),true) { probe(MANUAL) }
                            Note("出现问题后尽快收集并导出诊断包。重启系统界面会清空当前运行事件，启动记录单独保留。")
                            Label(feedback,14,if (warning) colors.warn else colors.accent)
                        }
                    }
                }
                item {
                    GlassCard {
                        Column(Modifier.padding(16.dp),verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Label("本地报告",18,bold = true)
                            Note(stamp)
                            val ready = report.isNotEmpty() && !busy
                            val zipReady = ready && (file == null || fileName.isNotEmpty())
                            Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                                Action("导出 TXT",Modifier.weight(1.35f),enabled = ready) { save(Format.TXT) }
                                Action("复制",Modifier.weight(1f),enabled = ready) {
                                    getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("适配报告",report))
                                    toast("已复制报告")
                                }
                                Action("清除",Modifier.weight(1f),enabled = true) {
                                    confirm("清除本地报告和事件？","同时清除应用崩溃样本、启动记录和日志副本，并请求清空系统界面模块的内存记录。已导出文件、框架原始日志和系统退出记录不受影响。","确认清除") {
                                        local.edit().remove("report").remove("stamp").remove("survey").remove("result").remove("last").remove("appCrash").apply()
                                        original = null
                                        runCatching { StartupReceiver.clear(this@Details) }
                                            .onFailure { toast("启动记录未能清除") }
                                        ModuleLog.clear()
                                        runCatching {
                                            val channel = requireNotNull(service).getRemotePreferences(Protocol.CHANNEL)
                                            channel.edit().putString("clearLogs",java.util.UUID.randomUUID().toString()).apply()
                                        }.onFailure { toast("本地已清除，未能通知系统界面") }
                                        refreshPage()
                                    }
                                }
                            }
                            Action("导出诊断包 · ZIP",Modifier.fillMaxWidth(),true,enabled = zipReady) { save(Format.DIAGNOSTIC) }
                            Note("两种 ZIP 均含报告、最近 5 次启动记录和本模块发往 LSPosed 的启动日志副本。默认不含框架原始日志。")
                            Action("导出完整适配包 · ZIP",Modifier.fillMaxWidth(),enabled = zipReady) {
                                confirm("导出完整适配包？","在诊断包基础上附加当前机型的系统界面 APK（${Survey.size(this@Details)}）。仅在开发者需要排查混淆或布局差异时使用。请确认有权分享，文件不会自动发送。","选择保存位置") { save(Format.FULL) }
                            }
                            Action(if (original == null) "另附 LSPosed 原始日志…" else "已选原始日志 · 点击移除",Modifier.fillMaxWidth(),enabled = ready) {
                                if (original != null) original = null
                                else confirm("附加原始日志？","请先在 LSPosed 导出日志，再选择对应的 ZIP、LOG 或 TXT 文件（最多 8 MiB）。文件会原样附在下一次 ZIP 导出中，可能含其他模块和个人信息，请先检查内容。","选择日志") {
                                    try {
                                        pickLog.launch(arrayOf("text/plain","application/zip","application/x-zip-compressed","application/octet-stream","application/x-log"))
                                    } catch (e: android.content.ActivityNotFoundException) { toast("未找到文件选择器") }
                                }
                            }
                            if (file != null) Note(if (fileName.isEmpty()) "正在检查文件名…" else "下一次导出 ZIP 时会原样附加「$fileName」。请确认内容可以分享。")
                            Note("应用生成的报告仅保存在本机，不自动上传。包含设备、框架、设置、网络状态、布局与字体、近期事件、异常堆栈和进程退出原因。不会采集通知正文、网络名称、IP 或设备序列号。")
                            if (report.isEmpty()) Note("点击「立即收集」可生成并查看报告。")
                        }
                    }
                }
                items(sections) { part ->
                    GlassCard {
                        Column(Modifier.padding(16.dp)) {
                            SelectionContainer { Label(part,13) }
                        }
                    }
                }
            }
        }
    }

    override fun onCollecting() { feedback = "正在读取系统界面状态…" }
    override fun onResult(ok: Boolean, result: String) {
        warning = !ok
        feedback = result
        refreshPage()
    }
    private var sections by mutableStateOf<List<String>>(emptyList())
    override fun refreshPage() {
        val value = local.getString("report","").orEmpty()
        busy = value.isNotEmpty() && !local.contains("survey")
        stamp = if (value.isEmpty()) "尚无报告" else local.getString("stamp","").orEmpty() + if (busy) "  ·  扫描接口中…" else ""
        val next = if (value.isEmpty()) "" else value+"\n\n"+local.getString("survey","")
        if (report != next) {
            report = next
            sections = next.split("\n\n").filter { it.isNotBlank() }.flatMap { block ->
                block.lines().chunked(24).map { it.joinToString("\n") }
            }
        }
    }
    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        if (exportText != null) outState.putLong("exportStamp",exportStamp)
        outState.putInt("format",format.ordinal)
        outState.putParcelable("original",original)
    }
    private fun save(pack: Format) {
        exportText = report
        exportStamp = local.getLong("last",0L)
        format = pack
        val suffix = when (pack) {
            Format.TXT -> ".txt"
            Format.DIAGNOSTIC -> "-diagnostics.zip"
            Format.FULL -> "-full.zip"
        }
        try {
            export.launch(android.content.Intent(android.content.Intent.ACTION_CREATE_DOCUMENT)
                .addCategory(android.content.Intent.CATEGORY_OPENABLE)
                .setType(if (pack == Format.TXT) "text/plain" else "application/zip")
                .putExtra(android.content.Intent.EXTRA_TITLE,"iOS-27-StatusBar-"+System.currentTimeMillis()+suffix))
        } catch (e: android.content.ActivityNotFoundException) { exportText = null; ModuleLog.error("打开导出器",e); toast("未找到文件选择器，请使用复制") }
    }
}
