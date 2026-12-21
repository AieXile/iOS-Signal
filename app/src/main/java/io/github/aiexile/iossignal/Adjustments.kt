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
import io.github.aiexile.iossignal.Tuning.Option
import io.github.aiexile.iossignal.Tuning.Option.*
import kotlin.math.roundToInt

private class Group(val name: String, val icon: Art, val color: Long, val hint: String, vararg val options: Option)
private val groups = listOf(
    Group("时钟自定义",Art.Clock,0xFF347EFF,"字号和边距默认跟随系统。字重 400 为常规，700 为粗体。改完字号请统一重启一次系统界面。",SIZE,WEIGHT,TOP,BOTTOM,LEFT,RIGHT),
    Group("图标大小",Art.Size,0xFF805AE7,"整体比例与单项比例相乘，电量数字和闪电随电池缩放。",ALL,SIGNAL,RAT,WIFI,BATTERY),
    Group("图标间距",Art.Gap,0xFF009C94,"负值使图标靠近。使用移动数据时可查看大号制式间距。",SIGNAL_WIFI,WIFI_BATTERY,SIGNAL_RAT,RAT_BATTERY),
    Group("右侧图标边距",Art.Margin,0xFFED7944,"每格 0.1 dp。增加上边距向下移，增加左边距向右移，相反方向的边距会互相抵消。",ICON_TOP,ICON_BOTTOM,ICON_LEFT,ICON_RIGHT)
)

@Composable
internal fun Entry(title: String, value: String, icon: Art? = null, color: Color = colors.accent,
                   enabled: Boolean = true, click: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(interactionSource = null, indication = null, enabled = enabled, onClick = click)
        .alpha(if (enabled) 1f else .55f).padding(17.dp,15.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        if (icon != null) Box(Modifier.size(35.dp).background(if (colors.monochrome) colors.secondary else color,
            RoundedCornerShape(11.dp)),Alignment.Center) {
            Symbol(icon,if (colors.monochrome) colors.ink else Color.White,21.dp)
        }
        Label(title,16,bold = true,modifier = Modifier.weight(1f))
        Label(value,13,colors.sub)
        Symbol(Art.Next,colors.sub,16.dp)
    }
}

internal fun LazyListScope.layoutItems(panel: Panel) {
    item { Section("布局调节") }
    item {
        GlassCard {
            groups.forEachIndexed { i, group ->
                if (i > 0) Divider()
                val count = group.options.count { panel.tuning.get(it) != it.initial }
                Entry(group.name, if (count == 0) "默认" else "$count 项已调整", group.icon, Color(group.color)) {
                    panel.editLayout(group)
                }
            }
        }
    }
    item { Note("预览跟随当前系统状态。每组可以单独恢复默认值，点击「应用」后保存。",Modifier.padding(horizontal = 9.dp)) }
}

private fun Panel.editLayout(group: Group) = dialogs.show {
    var draft by remember { mutableStateOf(tuning) }
    dialogs.Sheet(group.name,header = {
        StatusPreview(draft,true,Modifier.background(colors.sub.copy(.09f),RoundedCornerShape(17.dp)))
    },footer = {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Action("恢复默认",Modifier.weight(1.25f)) {
                draft = Tuning().apply { read { if (it in group.options) it.initial else draft.get(it) } }
            }
            Action("取消",Modifier.weight(1f)) { dialogs.close() }
            Action("应用",Modifier.weight(1f),true,connected) {
                val sizeChanged = SIZE in group.options && draft.get(SIZE) != tuning.get(SIZE)
                if (save { group.options.filter { draft.get(it) != tuning.get(it) }.forEach { putInt(it.key,draft.get(it)) } }) {
                    dialogs.close()
                    if (sizeChanged) toast("字号已保存。若未刷新，请完成所有调整后再重启一次系统界面。")
                }
            }
        }
    }) {
        Note(group.hint)
        if (!connected) Label("仅预览，连接 LSPosed 并勾选系统界面后可应用。",13,colors.warn)
        group.options.forEach { option ->
            val n = draft.get(option)
            val step = if (option in listOf(TOP,BOTTOM,LEFT,RIGHT)) 10 else 1
            AdjustSlider(option.title,option.display(n),n,option.min,option.max,step,{ next ->
                draft = Tuning().apply { read(draft::get); set(option,next) }

            })
        }
    }
}

@Composable
internal fun AdjustSlider(title: String, display: String, value: Int, min: Int, max: Int, step: Int,
                          change: (Int) -> Unit, finished: () -> Unit = {}) {
    val range = min.toFloat()..max.toFloat()
    fun snap(n: Float) = (min + ((n-min)/step).roundToInt()*step).coerceIn(min,max)
    Column {
        Row {
            Label(title,15,bold = true,modifier = Modifier.weight(1f))
            Label(display,14,colors.accent,true)
        }
        Row(verticalAlignment = Alignment.CenterVertically,horizontalArrangement = Arrangement.spacedBy(15.dp)) {
            Action("−",Modifier.size(40.dp).semantics { contentDescription = "减小$title" }) {
                change((value-step).coerceAtLeast(min)); finished()
            }
            LiquidSlider({ value.toFloat() },{ change(snap(it)) },range,.01f,LocalGlassBackground.current,
                Modifier.weight(1f).height(49.dp).semantics {
                    contentDescription = title
                    stateDescription = display
                    progressBarRangeInfo = ProgressBarRangeInfo(value.toFloat(),range,(max-min)/step-1)
                    setProgress { change(snap(it)); finished(); true }
                },finished, monochrome = colors.monochrome)
            Action("＋",Modifier.size(40.dp).semantics { contentDescription = "增大$title" }) {
                change((value+step).coerceAtMost(max)); finished()
            }
        }
    }
}
