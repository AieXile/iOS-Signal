package io.github.aiexile.iossignal

import android.content.SharedPreferences
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import io.github.aiexile.iossignal.ReturnPolicy.Option
import kotlin.math.roundToInt

internal class ReturnSettings {
    private val values = mutableStateMapOf<Option,Int>()
    private var names by mutableStateOf("")
    private var excluded by mutableStateOf("")

    fun read(prefs: SharedPreferences?) {
        for (opt in Option.entries) values[opt] = opt.limit(prefs?.getInt(opt.key,opt.initial) ?: opt.initial)
        names = prefs?.getString(ReturnPolicy.ALIASES,"").orEmpty()
        excluded = prefs?.getString(ReturnPolicy.BLOCKED,"").orEmpty()
    }

    fun items(list: LazyListScope, panel: Panel, fonts: StatusFonts, apple: Boolean) = with(list) {
        item {
            GlassCard {
                Sample(fonts,apple,panel.tuning.dp(Tuning.Option.LEFT))
                Divider()
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (opt in Option.entries) {
                        val n = values[opt] ?: opt.initial
                        val (title,display) = when (opt) {
                            Option.SIZE -> "应用名字号" to "$n dp"
                            Option.WEIGHT -> "应用名字重" to "$n"
                            Option.ARROW -> "箭头大小" to "$n%"
                            Option.LEFT -> "返回左边距" to "${n / 10}.${n % 10} dp"
                            Option.GAP -> "与时钟最小间距" to "$n dp"
                            Option.OFFSET -> "上下偏移" to "$n dp"
                            Option.DURATION -> "动画时长" to if (n == 0) "关闭" else "$n ms"
                            Option.TIMEOUT -> "自动隐藏" to if (n == 0) "不限时" else "$n 秒"
                        }
                        AdjustSlider(title,display,n,opt.min,opt.max,if (opt == Option.DURATION) 20 else 1,
                            { values[opt] = it }, {
                                val value = values.getValue(opt)
                                if (panel.connected) panel.save { putInt(opt.key,value) }
                            })
                    }
                    Action("恢复样式与计时默认值",Modifier.fillMaxWidth()) {
                        if (panel.connected) panel.save { Option.entries.forEach { remove(it.key) } }
                        else Option.entries.forEach { values[it] = it.initial }
                    }
                }
            }
        }
        item {
            GlassCard {
                Entry("应用简称",count(names)) { editNames(panel) }
                Divider()
                Entry("应用黑名单",count(excluded)) {
                    panel.dialogs.show {
                        AppBlocklist(panel,excluded) { value ->
                            if (!panel.connected) excluded = value
                            else if (!panel.save { putString(ReturnPolicy.BLOCKED,value) }) return@AppBlocklist
                            panel.dialogs.close()
                        }
                    }
                }
            }
        }
        item { Note("仅支持能识别来源、同一用户的独立全屏任务。最多逐级返回 8 次。回桌面、锁屏或超时会清空返回链，原任务已结束时不会重新启动。",Modifier.padding(horizontal = 12.dp)) }
    }

    private fun count(text: String) = text.lineSequence().count { it.isNotBlank() }.let {
        if (it == 0) "未设置" else "$it 条"
    }
    private fun editNames(panel: Panel) = panel.dialogs.show {
        var input by remember { mutableStateOf(names) }
        val valid = input.lineSequence().all {
            it.isBlank() || ('=' in it && it.substringBefore('=').isNotBlank() && it.substringAfter('=').isNotBlank())
        }
        panel.dialogs.Sheet("应用简称",footer = {
            panel.dialogs.Actions(if (panel.connected) "保存" else "预览",valid) {
                val value = input.trim()
                if (!panel.connected) names = value
                else if (!panel.save { putString(ReturnPolicy.ALIASES,value) }) return@Actions
                panel.dialogs.close()
            }
        }) {
            Note("每行填写一组「应用名=简称」，也可以用包名。包名优先，清空可恢复原名。")
            Field("哔哩哔哩=B站\ncom.tencent.mm=微信",input,2048,7) { input = it }
            if (!valid) Note("请检查每行的等号和两侧内容。")
        }
    }

    @Composable
    private fun Sample(fonts: StatusFonts, apple: Boolean, clockLeftDp: Float) {
        val host = LocalView.current
        val ink = colors.ink.toArgb()
        val mark = remember { ReturnMark() }
        val paint = remember { android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            typeface = android.graphics.Typeface.create(android.graphics.Typeface.SANS_SERIF,600,false)
        } }
        var show by remember { mutableStateOf(true) }
        val options = Option.entries.map { values[it] ?: it.initial }.toIntArray()
        val progress by animateFloatAsState(if (show) 1f else 0f,
            tween(options[Option.DURATION.ordinal],easing = CubicBezierEasing(.22f,.75f,.24f,1f)))
        Column(Modifier.fillMaxWidth().clickable { show = !show }.padding(16.dp)) {
            Note("左边距设为 0 时，提示尽量靠近屏幕左边缘，自动避让圆角。轻点预览时钟让位。")
            Canvas(Modifier.fillMaxWidth().height(54.dp)) {
                paint.color = ink
                paint.textSize = 17.dp.toPx()
                drawIntoCanvas {
                    val canvas = it.nativeCanvas
                    for ((index,name) in listOf("微信","Safari").withIndex()) {
                        val x = index*size.width/2
                        val y = size.height/2
                        val left = (2+options[Option.LEFT.ordinal]/10f).dp.roundToPx()
                        val room = ReturnPolicy.promptWidth((size.width/2-6.dp.toPx()).toInt(),
                            paint.measureText("9:41").roundToInt(),left,0)
                        mark.style(host,fonts,apple,options)
                        val w = (mark.measure(name,room,density,options[Option.GAP.ordinal])*progress).roundToInt()
                        mark.draw(canvas,x+left,y,paint.textSize,ink,w,progress)
                        val digits = ReturnPolicy.clockLeft((16+clockLeftDp).dp.roundToPx(),ReturnPolicy.overlap(left,w),0)
                        canvas.drawText("9:41",x+digits,y-(paint.ascent()+paint.descent())/2,paint)
                    }
                }
            }
        }
    }
}
