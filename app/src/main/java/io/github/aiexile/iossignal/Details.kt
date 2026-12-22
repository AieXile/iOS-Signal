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
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.compose.ui.viewinterop.AndroidView
import com.kyant.backdrop.catalog.components.*
import android.content.ClipData
import android.content.ClipboardManager
import android.os.Build
import android.os.Bundle
import android.widget.ImageView
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.ui.text.style.TextAlign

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
                Action("检测更新",Modifier.fillMaxWidth(),true) { panel.checkRelease(true) }
            }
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
                    listOf("当前机型" to panel.modelName,"系统版本" to Build.DISPLAY,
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
    private var zip = false
    private val export = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val text = exportText ?: return@registerForActivityResult
        exportText = null
        val uri = result.data?.data ?: return@registerForActivityResult
        if (result.resultCode != RESULT_OK || uri.scheme != "content") return@registerForActivityResult
        val pack = zip
        Thread({
            val message = try {
                requireNotNull(contentResolver.openOutputStream(uri,"wt")).use {
                    if (pack) Survey.archive(this,text,it) else it.write(text.toByteArray())
                }
                "已导出报告"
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
        zip = state?.getBoolean("zip") ?: false
        autoCheck = autoEnabled()
        feedback = if (autoCheck) "正在检查运行状态…" else "已关闭自动检查"
        setContent {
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
                            Note("出现问题后请尽快收集，再导出 TXT。重启系统界面会清空该进程的运行事件。")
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
                            Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                                Action("导出 TXT",Modifier.weight(1.35f),enabled = ready) { save(false) }
                                Action("复制",Modifier.weight(1f),enabled = ready) {
                                    getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("适配报告",report))
                                    toast("已复制报告")
                                }
                                Action("清除",Modifier.weight(1f),enabled = true) {
                                    confirm("清除本地报告和事件？","同时清除应用崩溃样本，并请求清空系统界面模块的内存记录。已导出文件和系统退出记录不受影响。","确认清除") {
                                        local.edit().remove("report").remove("stamp").remove("survey").remove("result").remove("last").remove("appCrash").apply()
                                        ModuleLog.clear()
                                        runCatching {
                                            val channel = requireNotNull(service).getRemotePreferences(Protocol.CHANNEL)
                                            channel.edit().putString("clearLogs",java.util.UUID.randomUUID().toString()).apply()
                                        }.onFailure { toast("本地已清除，未能通知系统界面") }
                                        refreshPage()
                                    }
                                }
                            }
                            Action("导出完整适配包 · ZIP",Modifier.fillMaxWidth(),enabled = ready) {
                                confirm("导出完整适配包？","包含诊断报告及当前机型的系统界面 APK（${Survey.size(this@Details)}）。仅在开发者需要排查混淆或布局差异时使用。请确认有权分享，文件不会自动发送。","选择保存位置") { save(true) }
                            }
                            Note("报告仅保存在本机，不自动上传。包含设备、框架、设置、网络状态、布局与字体、近期事件、异常堆栈和进程退出原因。不会采集通知正文、网络名称、IP 或设备序列号。")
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
        outState.putBoolean("zip",zip)
    }
    private fun save(pack: Boolean) {
        exportText = report
        exportStamp = local.getLong("last",0L)
        zip = pack
        try {
            export.launch(android.content.Intent(android.content.Intent.ACTION_CREATE_DOCUMENT)
                .addCategory(android.content.Intent.CATEGORY_OPENABLE)
                .setType(if (zip) "application/zip" else "text/plain")
                .putExtra(android.content.Intent.EXTRA_TITLE,"iOS-27-StatusBar-"+System.currentTimeMillis()+if (zip) ".zip" else ".txt"))
        } catch (e: android.content.ActivityNotFoundException) { ModuleLog.error("打开导出器",e); toast("未找到文件选择器，请使用复制") }
    }
}
