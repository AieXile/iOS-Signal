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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.text.TextStyle
import io.github.aiexile.iossignal.Presets.*
import kotlinx.coroutines.launch

internal fun LazyListScope.presetItems(panel: Panel, scroll: LazyListState) {
    val data = panel.catalog
    val revision = panel.catalogVersion
    val tab = data.tab
    val idle = !data.uploading && !data.fetching
    fun hint(text: String) = item { Note(text,Modifier.padding(horizontal = 10.dp)) }
    fun section(title: String, list: List<Preset>, source: String) {
        if (list.isEmpty()) return
        if (title.isNotEmpty()) item { Section(title) }
        items(list) { preset -> panel.PresetCard(preset,source,revision) }
    }
    item {
        val scope = rememberCoroutineScope()
        GlassCard {
            Row(Modifier.padding(17.dp,16.dp), verticalAlignment = Alignment.CenterVertically) {
                Symbol(Art.Phone,colors.accent)
                Label(panel.modelName,17,bold = true,modifier = Modifier.weight(1f).padding(horizontal = 10.dp))
                Note("${data.dpi()} dpi")
            }
            Row(Modifier.padding(start = 9.dp,end = 9.dp,bottom = 9.dp),horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("推荐","社区","我的").forEachIndexed { i, title ->
                    Action(title,Modifier.weight(1f).semantics { selected = tab == i },tab == i) {
                        data.select(i)
                        scope.launch { scroll.scrollToItem(0) }
                    }
                }
            }
        }
    }
    if (!panel.connected) hint("未连接系统界面。可以浏览预设，应用前请检查 LSPosed 作用域。")
    if (data.unreadable) {
        hint("预设列表暂时无法读取。")
        return
    }
    when (tab) {
        0 -> {
            val featured = data.feed.filter { it.featured }
            if (featured.isNotEmpty()) hint("预览跟随本机当前状态。应用前会自动备份布局，可在「我的」中恢复。")
            else if (data.fetching) hint("正在获取推荐预设…")
            else if (data.feedError.isEmpty()) hint("暂无推荐预设，可以去「社区」看看。")
            if (data.feedError.isNotEmpty()) item { Action("推荐暂未刷新，点击重试", Modifier.fillMaxWidth(),enabled = idle) { data.sync() } }
            section("",featured,COMMUNITY)
        }
        1 -> {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Action(if (data.uploading) "正在上传…" else "上传当前预设",Modifier.weight(2f),true,idle) {
                        data.capture(null)?.let { panel.publish(it,null) }
                    }
                    Action(if (data.fetching) "刷新中…" else "刷新",Modifier.weight(1f),enabled = idle) { data.sync() }
                }
            }
            hint(when {
                data.fetching -> "正在获取社区预设…"
                data.feedError.isNotEmpty() -> data.feedError + if (data.feed.isEmpty()) " 可在「我的」中保存并分享预设文件。" else " 以下为上次更新的预设。"
                data.feed.isEmpty() -> "还没有公开预设。欢迎分享你的布局。"
                data.settingsSupported -> "同机型方案优先展示。预设包含布局和显示设置，使用次数按实际应用布局统计。"
                data.modern -> "同机型方案优先展示。社区公开布局参数，使用次数按实际应用布局统计。"
                else -> "当前社区仅支持匿名上传，暂不支持右侧图标边距和使用统计。"
            })
            section("",data.feed.filter { it.listed },COMMUNITY)
        }
        2 -> {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Action("保存当前布局",Modifier.weight(1f),true) { panel.saveLayout() }
                    Action("导入预设",Modifier.weight(1f)) { panel.importOptions() }
                }
            }
            hint(if (data.settingsSupported) "预设会保存 19 项布局参数和 25 项显示设置。社区上传前会明确展示公开内容，保存和导入不会自动上传。"
                else "预设会保存布局参数和显示设置。当前社区只接收布局参数，保存和导入不会自动上传。")
            section("我的发布",data.feed.filter { it.mine },COMMUNITY)
            section("我的收藏 · ${data.stars.size}",data.stars,FAVORITES)
            if (data.mine.isEmpty() && data.stars.isEmpty()) hint("还没有保存或收藏的预设。")
            section("本地保存",data.mine,MINE)
            section("应用前备份 · 最近 5 次",data.history,HISTORY)
        }
    }
}

@Composable
@Suppress("UNUSED_PARAMETER")
private fun Panel.PresetCard(p: Preset, source: String, revision: Int) {
    val data = catalog
    val starred = p.`in`(data.stars)
    val device = DeviceNames.display(p.model,p.market)
    val title = if (p.name == p.model+" 布局") "$device 布局" else p.name
    val layout = remember(p,tuning) { p.merged(tuning) }
    GlassCard {
        Column(Modifier.padding(17.dp),verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Label(title,18,bold = true,modifier = Modifier.weight(1f))
                if (starred) Label("已收藏",13,colors.accent,true)
            }
            Note("$device  ·  ${p.dpi} dpi" + if (data.same(p)) "  ·  同机型" else "")
            Note("${p.system}  ·  ${p.author}")
            if (source == COMMUNITY && p.legacy) Label("旧版 · 仅布局参数",13,colors.sub)
            if (p.id > 0) Label((if (p.featured) "推荐  ·  " else "")+"使用 ${p.uses} 次  ·  收藏 ${p.stars} 次",13,colors.accent)
            StatusPreview(layout,presetSettings = p.settings,
                modifier = Modifier.background(colors.sub.copy(.09f),RoundedCornerShape(17.dp)))
            val layoutText = p.values.filter { (o,n) -> n != o.initial || p.values.size < 14 }
                .map { (o,n) -> o.title+" "+o.display(n) }.joinToString("    ").ifEmpty { "全部默认" }
            Note(layoutText + if (p.settingCount() == 0) "" else "\n${p.settingSummary()}")
            Action("查看详情",Modifier.fillMaxWidth()) { showPresetDetails(p) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (source == MINE) {
                    Action("删除",Modifier.weight(1f)) { confirm("删除预设？",p.name,"删除") { data.remove(p) } }
                } else {
                    Action(if (starred) "取消收藏" else "收藏",Modifier.weight(1f),
                        enabled = p.id == 0L || (!data.uploading && !data.fetching)) { data.toggleFavorite(p) }
                }
                if (source == MINE || source == FAVORITES) {
                    Action("分享",Modifier.weight(1f)) {
                        options("分享预设","导出 JSON 文件",{ data.export(p) },"分享 JSON 文本") { data.shareText(p) }
                    }
                }
                Action(if (source == HISTORY) "恢复" else "应用",Modifier.weight(1f),true) { data.review(p) }
            }
            if (p.id > 0 && source == COMMUNITY && data.modern && (data.admin || p.mine)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (p.mine) Action("编辑",Modifier.weight(1f)) {
                        options("编辑「$title」","修改名称或昵称",{ publish(p,p) },"用当前布局更新") {
                            data.capture(p)?.let { publish(it,p) }
                        }
                    }
                    if (data.admin) {
                        val action = if (p.featured) "取消推荐" else "设为推荐"
                        Action(action,Modifier.weight(1f)) { confirm("$action？","$title · ${p.author}",action) { data.change(p,"feature") } }
                    }
                    Action("删除",Modifier.weight(1f)) {
                        confirm(if (p.mine) "删除公开预设？" else "以管理员身份删除？",
                            "「$title」 · ${p.author}\n$device · #${p.id}\n\n该预设会从社区和推荐列表中移除，无法撤销。已保存的本地副本会保留。",
                            "确认删除") { data.change(p,"delete") }
                    }
                }
            }
        }
    }
}

private fun Panel.showPresetDetails(p: Preset) {
    val device = DeviceNames.display(p.model,p.market)
    dialogs.show {
        dialogs.Sheet("预设详情",footer = {
            Action("关闭",Modifier.fillMaxWidth()) { dialogs.close() }
        }) {
            Note("${p.name}  ·  $device\n${p.system}  ·  ${p.author}  ·  ${p.dpi} dpi")
            Note(p.detailText())
        }
    }
}

private fun Panel.options(title: String, a: String, first: () -> Unit, b: String, second: () -> Unit) = dialogs.show {
    dialogs.Sheet(title,footer = { Action("取消",Modifier.fillMaxWidth()) { dialogs.close() } }) {
        Action(a,Modifier.fillMaxWidth()) { dialogs.close(); first() }
        Action(b,Modifier.fillMaxWidth()) { dialogs.close(); second() }
    }
}

@Composable
internal fun Field(hint: String, text: String, limit: Int, lines: Int = 1, onChange: (String) -> Unit) {
    BasicTextField(text,{ onChange(it.take(limit)) },
        Modifier.fillMaxWidth().background(colors.tint.copy(.75f),RoundedCornerShape(16.dp))
            .padding(14.dp).semantics { contentDescription = hint },
        textStyle = TextStyle(color = colors.ink,fontSize = 16.sp), singleLine = lines == 1,maxLines = lines,
        cursorBrush = SolidColor(colors.accent), decorationBox = {
            Box { if (text.isEmpty()) Note(hint); it() }
        })
}

private fun Panel.importOptions() = options("导入预设","选择 JSON 文件",catalog::open,"粘贴 JSON 文本") {
    dialogs.show {
        var text by remember { mutableStateOf("") }
        dialogs.Sheet("粘贴预设",footer = {
            dialogs.Actions("导入") { dialogs.close(); catalog.importText(text) }
        }) { Field("在这里粘贴预设",text,Preset.FILE_LIMIT+1,6) { text = it } }
    }
}

private fun Panel.saveLayout() {
    if (!connected) return toast("请先连接 LSPosed")
    dialogs.show {
        var name by remember { mutableStateOf("") }
        var author by remember { mutableStateOf("") }
        dialogs.Sheet("保存当前布局",footer = {
            dialogs.Actions("保存") { dialogs.close(); catalog.saveLayout(name.trim(),author.trim()) }
        }) {
            Field("方案名称",name,40) { name = it }
            Field("作者昵称（可选）",author,32) { author = it }
        }
    }
}

private fun Panel.publish(p: Preset, original: Preset?) {
    val modern = catalog.modern
    val includeSettings = catalog.settingsSupported && p.settings.isNotEmpty()
    val count = p.values.keys.count { (modern || !it.isIconMargin) && (catalog.ratSupported && modern || it != Tuning.Option.RAT) }
    if (!catalog.ratSupported && (p.values[Tuning.Option.RAT] ?: 100) != 100) return toast("请刷新社区后再上传 4G / 5G 大小")
    if (!modern && p.values.any { it.key.isIconMargin && it.value != 0 }) return toast("当前社区还不支持右侧图标边距，请先导出文件分享")
    dialogs.show {
        var name by remember { mutableStateOf(original?.name.orEmpty()) }
        var author by remember { mutableStateOf(original?.author?.takeUnless { it == "匿名" }.orEmpty()) }
        dialogs.Sheet(if (original == null) "分享到社区" else "编辑公开预设",footer = {
            dialogs.Actions(if (original == null) "确认上传" else "保存更改") {
                if (listOf(name,author).any { it.isNotBlank() && !Preset.allowedName(it.trim()) }) toast("名称或昵称包含不允许的字符或词语")
                else if (catalog.publish(p,original,name.trim(),author.trim(),includeSettings)) dialogs.close()
            }
        }) {
            StatusPreview(p.merged(tuning), presetSettings = if (includeSettings) p.settings else null)
            Field("方案名称（可选）",name,24) { name = it }
            if (modern) Field("公开昵称（留空匿名）",author,24) { author = it }
            Note("${DeviceNames.display(p.model,p.market)} · ${p.system}\n${p.dpi} dpi · $count 项布局参数" +
                if (includeSettings) " · ${p.settingCount()} 项显示设置" else "")
            Note(if (includeSettings) "方案名称、昵称、机型、系统版本、显示密度、布局参数和显示设置将公开，请勿填写个人信息。"
                else if (modern) "方案名称、昵称、机型、系统版本、显示密度和布局参数将公开，请勿填写个人信息。"
                else "匿名上传会公开方案名称、机型、系统版本、显示密度和布局参数。")
            if (modern) Note(if (original?.featured == true) "更新后将取消推荐，需重新审核。" else "仅本机可编辑或删除。卸载或清除应用数据会失去管理权限。")
        }
    }
}
