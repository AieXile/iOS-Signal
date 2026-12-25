package io.github.aiexile.iossignal

import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.text.Collator

private data class AppRow(val key: String, val title: String, val info: ApplicationInfo?)
private data class AppList(val rows: List<AppRow>, val checked: Set<String>)

private suspend fun loadApps(pm: PackageManager, saved: String) = withContext(Dispatchers.IO) {
    val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    val entries = pm.queryIntentActivities(intent,PackageManager.ResolveInfoFlags.of(0))
        .mapNotNull { it.activityInfo?.applicationInfo }.distinctBy { it.packageName }
    val apps = entries.map { info ->
        ensureActive()
        val name = try { ReturnPolicy.clean(info.loadLabel(pm).toString()) }
            catch (_: RuntimeException) { "" }
        AppRow(info.packageName,name.ifEmpty { info.packageName },info)
    }
    val titles = apps.associate { it.key to it.title }
    val checked = ReturnPolicy.selectedApps(saved,titles)
    val missing = (checked - titles.keys).map { AppRow(it,it,null) }
    val collator = Collator.getInstance()
    // Keep rows in place while editing, including when a checked app is deselected.
    val order = compareByDescending<AppRow> { it.key in checked }
        .thenBy(collator) { it.title }.thenBy { it.key }
    AppList((apps + missing).sortedWith(order),checked)
}

@Composable
internal fun AppBlocklist(panel: Panel, saved: String, onSave: (String) -> Unit) {
    val pm = panel.packageManager
    var attempt by remember { mutableIntStateOf(0) }
    val result by produceState<Result<AppList>?>(null,saved,attempt) {
        value = null
        value = try { Result.success(loadApps(pm,saved)) }
            catch (e: RuntimeException) {
                ensureActive()
                ModuleLog.error("读取应用列表",e)
                Result.failure(e)
            }
    }
    val apps = result?.getOrNull()
    var selected by remember(apps) { mutableStateOf(apps?.checked.orEmpty()) }
    var search by remember { mutableStateOf("") }
    val query = search.trim()
    val rows = remember(apps,query) {
        apps?.rows.orEmpty().filter { it.title.contains(query,true) || it.key.contains(query,true) }
    }
    // Use the dialog's available height directly, without nesting a lazy list in Sheet's scroll view.
    Column(Modifier.padding(18.dp),verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Label("应用黑名单",19,bold = true,modifier = Modifier.weight(1f))
            if (apps != null) Note("已选 ${selected.size} 项")
        }
        if (apps == null) {
            if (result == null) Note("正在读取应用列表…")
            else Note("无法读取应用列表，原有黑名单已保留。")
            panel.dialogs.Actions("重试",result != null) { attempt++ }
            return@Column
        }
        Note("切入或离开勾选的应用时，隐藏返回提示。")
        Field("搜索应用名或包名",search,256) { search = it }
        key(query) {
            LazyColumn(Modifier.fillMaxWidth().weight(1f)) {
                if (rows.isEmpty()) item {
                    Note(if (query.isEmpty()) "未找到可启动的应用" else "没有匹配的应用",Modifier.padding(10.dp))
                }
                items(rows,key = { it.key }) { app ->
                    BlocklistRow(pm,app,app.key in selected) { checked ->
                        selected = if (checked) selected + app.key else selected - app.key
                    }
                }
            }
        }
        panel.dialogs.Actions(if (panel.connected) "保存" else "预览") {
            onSave(selected.sorted().joinToString("\n"))
        }
    }
}

@Composable
private fun BlocklistRow(pm: PackageManager, app: AppRow, checked: Boolean, toggle: (Boolean) -> Unit) {
    val size = with(LocalDensity.current) { 36.dp.roundToPx() }
    val icon by produceState<ImageBitmap?>(null,app.info,size) {
        val info = app.info ?: return@produceState
        value = withContext(Dispatchers.IO) {
            try { info.loadIcon(pm).toBitmap(size,size).asImageBitmap() }
            catch (_: RuntimeException) { null }
        }
    }
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
        .background(colors.accent.copy(if (checked) .08f else 0f))
        .toggleable(checked,role = Role.Checkbox,onValueChange = toggle)
        .padding(10.dp),horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(36.dp),contentAlignment = Alignment.Center) {
            icon?.let { Image(it,null,Modifier.fillMaxSize()) } ?: Symbol(Art.Icons,colors.sub)
        }
        Column(Modifier.weight(1f)) {
            Label(app.title,15,bold = true)
            Note(if (app.info == null) "原有规则 · 未匹配到应用" else app.key)
        }
        Box(Modifier.size(22.dp).then(if (checked) Modifier.background(colors.primary,CircleShape)
            else Modifier.border(1.5.dp,colors.sub.copy(.55f),CircleShape)),contentAlignment = Alignment.Center) {
            if (checked) Symbol(Art.Check,colors.onPrimary,16.dp)
        }
    }
}
