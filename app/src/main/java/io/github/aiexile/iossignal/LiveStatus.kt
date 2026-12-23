package io.github.aiexile.iossignal

import android.app.NotificationManager
import android.content.*
import android.media.AudioManager
import android.net.*
import android.net.NetworkCapabilities.*
import android.net.wifi.*
import android.os.*
import android.text.format.DateFormat
import androidx.compose.runtime.*
import io.github.aiexile.iossignal.Protocol.*
import java.util.UUID
import kotlinx.coroutines.*

/** One foreground subscription for all cards, including the editor and preset list. */
internal class LiveStatus(private val panel: Panel) {
    var state by mutableStateOf(Bundle())
        private set
    private val local = Bundle()
    private var remote: Bundle? = null
    private var received = 0L
    private var token = ""
    private var job: Job? = null
    private val changes = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_BATTERY_CHANGED) {
                val n = intent.getIntExtra(BatteryManager.EXTRA_LEVEL,-1)
                val total = intent.getIntExtra(BatteryManager.EXTRA_SCALE,100)
                if (n >= 0 && total > 0) local.putInt("battery",n*100/total)
                local.putBoolean("charging",intent.getIntExtra(BatteryManager.EXTRA_STATUS,0) == BatteryManager.BATTERY_STATUS_CHARGING)
            }
            publish()
        }
    }
    private val response = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (token.isEmpty() || !runCatching { intent.getStringExtra(SESSION) == token }.getOrDefault(false)) return
            runCatching { panel.readProtection(intent) }.onFailure { ModuleLog.error("读取保护状态",it) }
            remote = intent.extras
            received = SystemClock.elapsedRealtime()
            publish()
        }
    }
    private fun publish() {
        if (SystemClock.elapsedRealtime()-received > 4000) remote = null
        state = Bundle(local).apply {
            putString("time",DateFormat.getTimeFormat(panel).format(java.util.Date()))
            remote?.let {
                if (it.containsKey("level0") || it.getBoolean("flight")) {
                    remove("level0")
                    remove("level1")
                }
                putAll(it)
            }
        }
    }
    private fun subscribe(next: String) {
        runCatching {
            val channel = Screen.service?.getRemotePreferences(CHANNEL) ?: return
            if (next.isEmpty() && channel.getString(SESSION,"") != token) return
            channel.edit().putString(SESSION,next).apply()
            token = next
        }.onFailure { ModuleLog.error("实时预览订阅",it) }
    }
    fun start() {
        panel.registerReceiver(changes,IntentFilter(Intent.ACTION_BATTERY_CHANGED).apply {
            addAction(Intent.ACTION_TIME_TICK)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
            addAction(AudioManager.RINGER_MODE_CHANGED_ACTION)
        },Context.RECEIVER_NOT_EXPORTED)
        panel.registerReceiver(response,IntentFilter(PREVIEW),Context.RECEIVER_EXPORTED)
        job = CoroutineScope(Dispatchers.Main.immediate).launch {
            var renew = 0L
            while (isActive) {
                val now = SystemClock.elapsedRealtime()
                if (panel.connected && now >= renew) {
                    subscribe(UUID.randomUUID().toString())
                    renew = now+10000
                }
                val fallback = remote == null
                ModuleLog.event("预览来源",if (fallback) "本机" else "系统界面")
                val snapshot = withContext(Dispatchers.IO) { sample(fallback) }
                val battery = local.getInt("battery",-1)
                val charging = local.getBoolean("charging")
                local.clear()
                local.putInt("battery",battery)
                local.putBoolean("charging",charging)
                local.putAll(snapshot)
                publish()
                delay(1500)
            }
        }
    }
    fun stop() {
        job?.cancel()
        panel.unregisterReceiver(changes)
        panel.unregisterReceiver(response)
        if (token.isNotEmpty()) subscribe("")
        token = ""
        remote = null
        state = Bundle()
    }

    @Suppress("DEPRECATION")
    private fun sample(fallback: Boolean) = Bundle().apply {
        if (fallback) {
            RadioStatus.read(panel,this)
            var bits = when (runCatching { panel.getSystemService(AudioManager::class.java)?.ringerMode }.getOrNull()) {
                AudioManager.RINGER_MODE_SILENT -> ClockSlot.SILENT.bit
                AudioManager.RINGER_MODE_VIBRATE -> ClockSlot.VIBRATE.bit
                else -> 0
            }
            val filter = runCatching { panel.getSystemService(NotificationManager::class.java)?.currentInterruptionFilter }.getOrNull()
            if (filter != null && filter in 2..4) bits = bits or ClockSlot.ZEN.bit
            putInt("slots",bits)
        }
        runCatching {
            val cm = panel.getSystemService(ConnectivityManager::class.java) ?: return@runCatching
            val wm = panel.getSystemService(WifiManager::class.java)
            cm.allNetworks.forEach { network ->
                val caps = cm.getNetworkCapabilities(network) ?: return@forEach
                when {
                    caps.hasTransport(TRANSPORT_VPN) -> putBoolean("vpn",true)
                    caps.hasTransport(TRANSPORT_WIFI) && caps.hasCapability(NET_CAPABILITY_NOT_RESTRICTED) -> {
                        putBoolean("wifi",true)
                        val rssi = (caps.transportInfo as? WifiInfo)?.rssi ?: wm?.connectionInfo?.rssi
                        if (rssi != null && rssi in -126..0) putInt("strength",WifiManager.calculateSignalLevel(rssi,5))
                    }
                    caps.hasTransport(TRANSPORT_CELLULAR) && caps.hasCapability(NET_CAPABILITY_INTERNET) -> putBoolean("cell",true)
                }
            }
        }.onFailure { ModuleLog.error("本机网络预览",it) }
    }
}
