package br.com.controleunificado

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import br.com.controleunificado.data.Prefs
import br.com.controleunificado.firetv.FireKeys
import br.com.controleunificado.firetv.FireTvController
import br.com.controleunificado.firetv.FireTvRemote
import br.com.controleunificado.firetv.KnownApps
import br.com.controleunificado.ir.IrCodes
import br.com.controleunificado.ir.IrTvController
import br.com.controleunificado.ir.TvKey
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
 *  - Liga/desliga TV, entrada (source), volume e mudo → sempre a TV, por infravermelho (IR)
 *    ou pela rede (Samsung), conforme o modo escolhido em Ajustes
 *    (se a TV não estiver configurada, volume/mudo caem para o Fire TV via HDMI-CEC).
 *  - Mídia (voltar/avançar, play/pause), dormir, teclado, voz e apps → sempre Fire TV.
 *  - Setas, OK, voltar, início, menu, canais e números → o aparelho escolhido no seletor.
 */
class RemoteViewModel(app: Application) : AndroidViewModel(app) {

    enum class Target { FIRE_TV, SAMSUNG }
    enum class TvMode { IR, WIFI }
    enum class Dir { UP, DOWN, LEFT, RIGHT }
    data class AppEntry(val pkg: String, val label: String)

    val prefs = Prefs(app)
    private val fire = FireTvRemote(app, prefs)
    private val tv = SamsungTvController()
    private val ir = IrTvController(app)

    /** O celular tem emissor infravermelho? */
    val irAvailable: Boolean = ir.hasEmitter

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

    private val _tvMode = MutableStateFlow(
        runCatching { TvMode.valueOf(prefs.tvMode) }
            .getOrDefault(if (ir.hasEmitter) TvMode.IR else TvMode.WIFI),
    )
    val tvMode = _tvMode.asStateFlow()

    private val _irSet = MutableStateFlow(prefs.irSet.takeIf { it in IrCodes.sets.indices } ?: -1)
    /** Índice do controle IR escolhido em [IrCodes.sets]; -1 = nenhum. */
    val irSet = _irSet.asStateFlow()

    private val lastMessageAt = mutableMapOf<String, Long>()

    init {
        tv.onTokenReceived = { prefs.samsungToken = it }
        ensureConnected()
    }

    // ---------------------------------------------------------------- conexão / pareamento

    fun ensureConnected() {
        val idle = setOf(FireTvController.Status.DESCONECTADO, FireTvController.Status.ERRO)
        if (prefs.fireIp.isNotBlank() && fire.state.value.status in idle) {
            fire.connect(prefs.fireIp, allowPairing = false)
        }

        val tvIdle = setOf(SamsungTvController.Status.DESCONECTADO, SamsungTvController.Status.ERRO)
        if (_tvMode.value == TvMode.WIFI && prefs.samsungIp.isNotBlank() && tv.state.value.status in tvIdle) {
            tv.connect(prefs.samsungIp, prefs.samsungToken.ifBlank { null })
        }
    }

    fun connectFire(ip: String) {
        prefs.fireIp = ip.trim()
        fire.connect(ip)
    }

    fun verifyFirePin(pin: String) = fire.verifyPin(pin)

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

    fun setTvMode(mode: TvMode) {
        _tvMode.value = mode
        prefs.tvMode = mode.name
        if (mode == TvMode.IR) tv.disconnect() else ensureConnected()
    }

    /** Assistente de IR: envia [key] usando o jogo de códigos [index] sem salvá-lo. */
    fun irTest(index: Int, key: TvKey = TvKey.POWER) {
        val set = IrCodes.sets.getOrNull(index) ?: return
        if (ir.send(set, key) == IrTvController.Result.SEM_EMISSOR) {
            message("Este celular não tem emissor infravermelho.")
        }
    }

    fun irSelect(index: Int) {
        val set = IrCodes.sets.getOrNull(index) ?: return
        _irSet.value = index
        prefs.irSet = index
        message("Controle IR salvo: ${set.brand}")
    }

    fun setTarget(t: Target) {
        _target.value = t
        prefs.navTarget = t.name
    }

    // ---------------------------------------------------------------- teclas roteadas

    private val toFire get() = _target.value == Target.FIRE_TV

    private fun route(fireCode: Int, key: TvKey) {
        if (toFire) fireKey(fireCode) else tvKey(key)
    }

    fun nav(d: Dir) = when (d) {
        Dir.UP -> route(FireKeys.DPAD_UP, TvKey.UP)
        Dir.DOWN -> route(FireKeys.DPAD_DOWN, TvKey.DOWN)
        Dir.LEFT -> route(FireKeys.DPAD_LEFT, TvKey.LEFT)
        Dir.RIGHT -> route(FireKeys.DPAD_RIGHT, TvKey.RIGHT)
    }

    fun ok() = route(FireKeys.DPAD_CENTER, TvKey.OK)
    fun back() = route(FireKeys.BACK, TvKey.BACK)
    fun home() = route(FireKeys.HOME, TvKey.HOME)
    fun menu() = route(FireKeys.MENU, TvKey.MENU)
    fun channelUp() = route(FireKeys.CHANNEL_UP, TvKey.CH_UP)
    fun channelDown() = route(FireKeys.CHANNEL_DOWN, TvKey.CH_DOWN)
    fun number(n: Int) = route(FireKeys.number(n), TvKey.number(n))

    // ---------------------------------------------------------------- TV (IR ou Samsung)

    fun volumeUp() {
        if (!sendTv(TvKey.VOL_UP)) fireKey(FireKeys.VOLUME_UP)
    }

    fun volumeDown() {
        if (!sendTv(TvKey.VOL_DOWN)) fireKey(FireKeys.VOLUME_DOWN)
    }

    fun mute() {
        if (!sendTv(TvKey.MUTE)) fireKey(FireKeys.VOLUME_MUTE)
    }

    fun tvSource() = tvKey(TvKey.SOURCE)

    fun tvPower() {
        if (_tvMode.value == TvMode.IR) {
            tvKey(TvKey.POWER)
            return
        }
        if (sendTv(TvKey.POWER)) return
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
        sendTv(TvKey.POWER)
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
        if (requireFire()) fire.openSettings()
    }

    fun sendText(text: String) {
        if (requireFire()) fire.sendText(text)
    }

    fun loadApps() {
        if (!requireFire() || _appsLoading.value) return
        viewModelScope.launch {
            _appsLoading.value = true
            val list = fire.listApps()
                .map { (pkg, name) -> AppEntry(pkg, if (KnownApps.isKnown(pkg) || name.isNullOrBlank()) KnownApps.label(pkg) else name) }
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

    /** Envia para a TV pelo modo escolhido. Retorna false se não deu para enviar. */
    private fun sendTv(key: TvKey): Boolean = when (_tvMode.value) {
        TvMode.IR -> {
            val set = IrCodes.sets.getOrNull(_irSet.value)
            set != null && ir.send(set, key) == IrTvController.Result.OK
        }
        TvMode.WIFI -> tv.sendKey(SAMSUNG_KEYS.getValue(key))
    }

    private fun tvKey(key: TvKey) {
        if (sendTv(key)) return
        when {
            _tvMode.value == TvMode.WIFI -> {
                message("TV Samsung não conectada")
                ensureConnected()
            }
            !ir.hasEmitter -> message("Este celular não tem emissor infravermelho. Use o modo Wi-Fi em Ajustes.")
            _irSet.value !in IrCodes.sets.indices -> message("Configure o controle IR da TV em Ajustes.")
            else -> message("Este botão não existe no controle IR da TV.")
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

    private companion object {
        /** Nomes das teclas na API de rede das TVs Samsung. */
        val SAMSUNG_KEYS: Map<TvKey, String> = mapOf(
            TvKey.POWER to "KEY_POWER", TvKey.VOL_UP to "KEY_VOLUP", TvKey.VOL_DOWN to "KEY_VOLDOWN",
            TvKey.MUTE to "KEY_MUTE", TvKey.CH_UP to "KEY_CHUP", TvKey.CH_DOWN to "KEY_CHDOWN",
            TvKey.SOURCE to "KEY_SOURCE", TvKey.MENU to "KEY_MENU", TvKey.HOME to "KEY_HOME",
            TvKey.UP to "KEY_UP", TvKey.DOWN to "KEY_DOWN", TvKey.LEFT to "KEY_LEFT",
            TvKey.RIGHT to "KEY_RIGHT", TvKey.OK to "KEY_ENTER", TvKey.BACK to "KEY_RETURN",
        ) + (0..9).associate { TvKey.number(it) to "KEY_$it" }
    }

    override fun onCleared() {
        fire.disconnect()
        tv.disconnect()
    }
}
