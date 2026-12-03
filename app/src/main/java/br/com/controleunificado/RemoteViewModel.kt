package br.com.controleunificado

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import br.com.controleunificado.data.Prefs
import br.com.controleunificado.firetv.FireKeys
import br.com.controleunificado.firetv.FireTvController
import br.com.controleunificado.firetv.KnownApps
import br.com.controleunificado.net.NetworkScanner
import br.com.controleunificado.net.WakeOnLan
import br.com.controleunificado.net.localIpv4
import br.com.controleunificado.samsung.SamsungTvController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Junta os dois controles. Regras de roteamento:
 *  - Liga/desliga TV, entrada (source), volume e mudo → sempre TV Samsung
 *    (se a TV não estiver pareada, volume/mudo caem para o Fire TV via HDMI-CEC).
 *  - Mídia (voltar/avançar, play/pause), dormir, teclado, voz e apps → sempre Fire TV.
 *  - Setas, OK, voltar, início, menu, canais e números → o aparelho escolhido no seletor.
 */
class RemoteViewModel(app: Application) : AndroidViewModel(app) {

    enum class Target { FIRE_TV, SAMSUNG }
    enum class Dir { UP, DOWN, LEFT, RIGHT }
    data class AppEntry(val pkg: String, val label: String)

    val prefs = Prefs(app)
    private val fire = FireTvController(app)
    private val tv = SamsungTvController()

    val fireState = fire.state
    val tvState = tv.state

    private val _target = MutableStateFlow(
        runCatching { Target.valueOf(prefs.navTarget) }.getOrDefault(Target.FIRE_TV),
    )
    val target = _target.asStateFlow()

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val events = _events.asSharedFlow()

    private val _apps = MutableStateFlow<List<AppEntry>>(emptyList())
    val apps = _apps.asStateFlow()
    private val _appsLoading = MutableStateFlow(false)
    val appsLoading = _appsLoading.asStateFlow()

    private val _scanResults = MutableStateFlow<List<NetworkScanner.Found>>(emptyList())
    val scanResults = _scanResults.asStateFlow()
    private val _scanning = MutableStateFlow(false)
    val scanning = _scanning.asStateFlow()

    private val _tvMac = MutableStateFlow(prefs.samsungMac)
    val tvMac = _tvMac.asStateFlow()

    private val lastMessageAt = mutableMapOf<String, Long>()

    init {
        tv.onTokenReceived = { prefs.samsungToken = it }
        ensureConnected()
    }

    // ---------------------------------------------------------------- conexão / pareamento

    fun ensureConnected() {
        val idle = setOf(FireTvController.Status.DESCONECTADO, FireTvController.Status.ERRO)
        if (prefs.fireIp.isNotBlank() && fire.state.value.status in idle) fire.connect(prefs.fireIp)

        val tvIdle = setOf(SamsungTvController.Status.DESCONECTADO, SamsungTvController.Status.ERRO)
        if (prefs.samsungIp.isNotBlank() && tv.state.value.status in tvIdle) {
            tv.connect(prefs.samsungIp, prefs.samsungToken.ifBlank { null })
        }
    }

    fun connectFire(ip: String) {
        prefs.fireIp = ip.trim()
        fire.connect(ip)
    }

    fun disconnectFire() = fire.disconnect()

    fun pairTv(ip: String, mac: String) {
        val clean = ip.trim()
        if (clean.isEmpty()) return
        if (clean != prefs.samsungIp) prefs.samsungToken = ""
        prefs.samsungIp = clean
        if (mac.isNotBlank()) saveMac(mac)
        viewModelScope.launch {
            val info = withContext(Dispatchers.IO) { SamsungTvController.fetchInfo(clean) }
            if (info?.mac != null && prefs.samsungMac.isBlank()) saveMac(info.mac)
            tv.connect(clean, prefs.samsungToken.ifBlank { null })
        }
    }

    fun saveMac(mac: String) {
        prefs.samsungMac = mac.trim().uppercase()
        _tvMac.value = prefs.samsungMac
    }

    fun forgetTv() {
        tv.disconnect()
        prefs.samsungToken = ""
        message("Pareamento da TV apagado. Toque em Parear para autorizar de novo.")
    }

    fun scan() {
        if (_scanning.value) return
        viewModelScope.launch {
            _scanning.value = true
            _scanResults.value = emptyList()
            val found = NetworkScanner.scan()
            _scanResults.value = found
            _scanning.value = false
            if (found.isEmpty()) message("Nada encontrado. Confira se o celular está no mesmo Wi-Fi e os aparelhos ligados.")
        }
    }

    fun setTarget(t: Target) {
        _target.value = t
        prefs.navTarget = t.name
    }

    // ---------------------------------------------------------------- teclas roteadas

    private val toFire get() = _target.value == Target.FIRE_TV

    private fun route(fireCode: Int, tvKey: String) {
        if (toFire) fireKey(fireCode) else tvKey(tvKey)
    }

    fun nav(d: Dir) = when (d) {
        Dir.UP -> route(FireKeys.DPAD_UP, "KEY_UP")
        Dir.DOWN -> route(FireKeys.DPAD_DOWN, "KEY_DOWN")
        Dir.LEFT -> route(FireKeys.DPAD_LEFT, "KEY_LEFT")
        Dir.RIGHT -> route(FireKeys.DPAD_RIGHT, "KEY_RIGHT")
    }

    fun ok() = route(FireKeys.DPAD_CENTER, "KEY_ENTER")
    fun back() = route(FireKeys.BACK, "KEY_RETURN")
    fun home() = route(FireKeys.HOME, "KEY_HOME")
    fun menu() = route(FireKeys.MENU, "KEY_MENU")
    fun channelUp() = route(FireKeys.CHANNEL_UP, "KEY_CHUP")
    fun channelDown() = route(FireKeys.CHANNEL_DOWN, "KEY_CHDOWN")
    fun number(n: Int) = route(FireKeys.number(n), "KEY_$n")

    // ---------------------------------------------------------------- TV Samsung

    fun volumeUp() {
        if (!tv.sendKey("KEY_VOLUP")) fireKey(FireKeys.VOLUME_UP)
    }

    fun volumeDown() {
        if (!tv.sendKey("KEY_VOLDOWN")) fireKey(FireKeys.VOLUME_DOWN)
    }

    fun mute() {
        if (!tv.sendKey("KEY_MUTE")) fireKey(FireKeys.VOLUME_MUTE)
    }

    fun tvSource() = tvKey("KEY_SOURCE")

    fun tvPower() {
        if (tv.sendKey("KEY_POWER")) return
        val mac = prefs.samsungMac
        if (mac.isBlank()) {
            message("TV desconectada e sem MAC salvo. Pareie a TV em Ajustes com ela ligada.")
            ensureConnected()
            return
        }
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching { WakeOnLan.send(mac, localIpv4()) }.isSuccess
            }
            if (!ok) {
                message("MAC da TV inválido. Corrija em Ajustes.")
                return@launch
            }
            message("Ligando a TV…")
            delay(6000)
            if (prefs.samsungIp.isNotBlank()) tv.connect(prefs.samsungIp, prefs.samsungToken.ifBlank { null })
        }
    }

    /** Segurar o botão de energia: desliga a TV e põe o Fire TV para dormir. */
    fun powerOffAll() {
        tv.sendKey("KEY_POWER")
        if (fire.isConnected) fire.key(FireKeys.SLEEP)
        message("Desligando TV e Fire TV")
    }

    // ---------------------------------------------------------------- Fire TV

    fun playPause() = fireKey(FireKeys.MEDIA_PLAY_PAUSE)
    fun rewind() = fireKey(FireKeys.MEDIA_REWIND)
    fun fastForward() = fireKey(FireKeys.MEDIA_FAST_FORWARD)
    fun fireSleep() = fireKey(FireKeys.SLEEP)
    fun backspace() = fireKey(FireKeys.DEL)

    fun fireSettings() {
        if (requireFire()) fire.shell("am start -a android.settings.SETTINGS")
    }

    fun sendText(text: String) {
        if (requireFire()) fire.sendText(text)
    }

    fun loadApps() {
        if (!requireFire() || _appsLoading.value) return
        viewModelScope.launch {
            _appsLoading.value = true
            val list = fire.listPackages()
                .map { AppEntry(it, KnownApps.label(it)) }
                .sortedWith(compareBy<AppEntry>({ !KnownApps.isKnown(it.pkg) }, { it.label.lowercase() }))
            _apps.value = list
            _appsLoading.value = false
        }
    }

    fun launchApp(pkg: String) {
        if (requireFire()) fire.launchApp(pkg)
    }

    // ---------------------------------------------------------------- helpers

    private fun fireKey(code: Int) {
        if (requireFire()) fire.key(code)
    }

    private fun requireFire(): Boolean {
        if (fire.isConnected) return true
        message("Fire TV não conectado")
        ensureConnected()
        return false
    }

    private fun tvKey(key: String) {
        if (!tv.sendKey(key)) {
            message("TV Samsung não conectada")
            ensureConnected()
        }
    }

    /** Evita uma enxurrada de avisos repetidos (ex.: segurando uma seta sem conexão). */
    private fun message(text: String) {
        val now = System.currentTimeMillis()
        val last = lastMessageAt[text] ?: 0L
        if (now - last < 2500) return
        lastMessageAt[text] = now
        _events.tryEmit(text)
    }

    override fun onCleared() {
        fire.disconnect()
        tv.disconnect()
    }
}
