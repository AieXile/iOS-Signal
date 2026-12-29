package io.github.aiexile.iossignal

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

internal class AccessGate {
    enum class State(val title: String, val message: String) {
        CHECKING("正在检查运行环境", "正在识别系统版本…"),
        UNSUPPORTED("未识别到支持的系统", "未检测到 ColorOS、OxygenOS 或 realme UI 的版本信息。移植系统也需要保留相应的系统标识。"),
        DISCONNECTED("未连接 LSPosed", "请在 LSPosed 中启用本模块，并在作用域中勾选「系统界面」。连接后会自动进入设置。"),
        SCOPE("未勾选系统界面", "请在 LSPosed 的模块作用域中勾选「系统界面」，然后返回这里。"),
        ERROR("无法读取模块设置", "请确认 LSPosed 服务正常运行，再重新检测。"),
        READY("", "")
    }
    var state by mutableStateOf(State.CHECKING)
    val allowed get() = state == State.READY
}

@Composable
internal fun Screen.BlockedPage() {
    val reason = access.state
    GlassPage(getString(R.string.title), rememberLazyListState(), onBack = { finishAffinity() }) {
        item {
            GlassCard {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Label(reason.title, 20, bold = true)
                    Label(reason.message, 15, colors.sub)
                    if (reason != AccessGate.State.CHECKING) {
                        if (reason != AccessGate.State.UNSUPPORTED) {
                            Action("重新检测", Modifier.fillMaxWidth(), true) { checkAccess() }
                        }
                        Action("退出", Modifier.fillMaxWidth()) { finishAffinity() }
                    }
                }
            }
        }
    }
}
