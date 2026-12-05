package br.com.controleunificado.firetv

import android.content.Context
import br.com.controleunificado.net.isPortOpen
import dadb.AdbKeyPair
import dadb.Dadb
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.EOFException
import java.io.File
import java.net.SocketException
import java.text.Normalizer

/**
 * Controla o Fire TV Stick via ADB pela rede (porta 5555).
 *
 * Sincronização/pareamento: na primeira conexão o app gera um par de chaves RSA
 * (guardado no armazenamento interno). O Fire TV mostra o aviso "Permitir depuração USB?";
 * ao marcar "Sempre permitir deste computador" a chave fica autorizada e as próximas
 * conexões são automáticas.
 */
class FireTvController(private val context: Context) {

    enum class Status { DESCONECTADO, CONECTANDO, AGUARDANDO_AUTORIZACAO, AGUARDANDO_PIN, CONECTADO, ERRO }

    data class State(
        val status: Status = Status.DESCONECTADO,
        val deviceName: String? = null,
        val message: String? = null,
    )

    private sealed interface Command {
        data class Key(val code: Int) : Command
        data class Shell(val cmd: String, val result: CompletableDeferred<String>?) : Command
    }

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val commands = Channel<Command>(Channel.UNLIMITED)

    @Volatile private var dadb: Dadb? = null
    @Volatile private var host: String? = null
    private var connectJob: Job? = null
    private var autoReconnectUsed = false

    private val keyPair: AdbKeyPair by lazy {
        val priv = File(context.filesDir, "adbkey")
        val pub = File(context.filesDir, "adbkey.pub")
        if (!priv.exists() || !pub.exists()) AdbKeyPair.generate(priv, pub)
        AdbKeyPair.read(priv, pub)
    }

    init {
        scope.launch { worker() }
    }

    val isConnected: Boolean get() = _state.value.status == Status.CONECTADO && dadb != null

    fun connect(ip: String) {
        val target = ip.trim()
        if (target.isEmpty()) return
        connectJob?.cancel()
        closeQuietly()
        host = target
        _state.value = State(Status.CONECTANDO, message = "Conectando a $target…")

        connectJob = scope.launch {
            if (!isPortOpen(target, PORT, 2500)) {
                _state.value = State(
                    Status.ERRO,
                    message = "Fire TV não respondeu em $target:$PORT. Confira o IP e se a " +
                        "\"Depuração ADB\" está ativada nas Opções do desenvolvedor.",
                )
                return@launch
            }
            // O Fire TV mostra "Permitir depuração USB?" e, enquanto o usuário não responde, costuma
            // fechar a conexão (EOFException). Então tentamos de novo até ele permitir ou o tempo acabar.
            val deadline = System.currentTimeMillis() + AUTH_WAIT_MS
            var attempt = 0
            while (true) {
                attempt++
                val hint = launch {
                    delay(1500)
                    if (_state.value.status == Status.CONECTANDO) {
                        _state.value = _state.value.copy(
                            status = Status.AGUARDANDO_AUTORIZACAO,
                            message = AUTH_HINT,
                        )
                    }
                }
                var d: Dadb? = null
                try {
                    d = Dadb.create(target, PORT, keyPair)
                    val name = d.shell("settings get global device_name").output.trim()
                    hint.cancel()
                    dadb = d
                    autoReconnectUsed = false
                    _state.value = State(
                        Status.CONECTADO,
                        deviceName = name.takeIf { it.isNotBlank() && it != "null" } ?: "Fire TV",
                    )
                    return@launch
                } catch (e: Exception) {
                    hint.cancel()
                    try { d?.close() } catch (_: Exception) { }
                    if (e is CancellationException) throw e
                    if (closedByDevice(e) && System.currentTimeMillis() < deadline) {
                        _state.value = State(
                            Status.AGUARDANDO_AUTORIZACAO,
                            message = "$AUTH_HINT\nAguardando permissão… (tentativa $attempt)",
                        )
                        delay(RETRY_DELAY_MS)
                        continue
                    }
                    _state.value = State(
                        Status.ERRO,
                        message = if (closedByDevice(e)) {
                            "O Fire TV encerrou a conexão sem autorizar. Toque em Conectar e, na TV, " +
                                "marque \"Sempre permitir deste computador\" e toque em OK. Se o aviso não " +
                                "aparecer, desative e ative de novo a \"Depuração ADB\" no Fire TV."
                        } else {
                            "Não foi possível conectar (${e.message ?: e.javaClass.simpleName})."
                        },
                    )
                    return@launch
                }
            }
        }
    }

    /** EOF/conexão resetada durante o aperto de mão = o Fire TV fechou a porta (falta autorização). */
    private fun closedByDevice(e: Throwable): Boolean {
        var t: Throwable? = e
        while (t != null) {
            if (t is EOFException || t is SocketException) return true
            if (t.javaClass.simpleName == "AdbAuthException") return true
            t = t.cause
        }
        return false
    }

    fun disconnect() {
        connectJob?.cancel()
        closeQuietly()
        host = null
        _state.value = State(Status.DESCONECTADO)
    }

    /** Envia um KEYCODE do Android (ver [FireKeys]). Toques rápidos são agrupados num só comando. */
    fun key(code: Int) {
        commands.trySend(Command.Key(code))
    }

    fun shell(cmd: String) {
        commands.trySend(Command.Shell(cmd, null))
    }

    suspend fun shellResult(cmd: String): String {
        val result = CompletableDeferred<String>()
        commands.send(Command.Shell(cmd, result))
        return result.await()
    }

    /** Digita texto no campo focado do Fire TV (ex.: busca). Acentos são removidos: o `input text` só aceita ASCII. */
    fun sendText(text: String) {
        val ascii = Normalizer.normalize(text, Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "")
            .replace(Regex("[^\\x20-\\x7E]"), "")
        if (ascii.isBlank()) return
        val arg = ascii.replace("%", "").replace(" ", "%s").replace("'", "'\\''")
        shell("input text '$arg'")
    }

    suspend fun listPackages(): List<String> {
        fun parse(out: String) = out.lineSequence()
            .map { it.trim() }
            .filter { it.startsWith("package:") }
            .map { it.removePrefix("package:").trim() }
            .toList()

        val thirdParty = parse(shellResult("pm list packages -3"))
        val knownSystem = parse(shellResult("pm list packages")).filter { KnownApps.isKnown(it) }
        return (knownSystem + thirdParty).distinct()
    }

    fun launchApp(pkg: String) {
        scope.launch {
            val out = shellResult("monkey -p $pkg -c android.intent.category.LEANBACK_LAUNCHER 1")
            if (out.contains("No activities", ignoreCase = true) || out.contains("aborted", ignoreCase = true)) {
                shell("monkey -p $pkg -c android.intent.category.LAUNCHER 1")
            }
        }
    }

    // ---------------------------------------------------------------------------------------

    private suspend fun worker() {
        for (first in commands) {
            val d = dadb
            if (d == null) {
                (first as? Command.Shell)?.result?.complete("")
                continue
            }
            try {
                if (first is Command.Key) {
                    // Junta teclas enfileiradas (ex.: segurar a seta) num único "input keyevent a b c",
                    // porque cada chamada ao "input" leva algumas centenas de ms no Fire TV.
                    val codes = mutableListOf(first.code)
                    var pending: Command? = null
                    while (codes.size < 6) {
                        val next = commands.tryReceive().getOrNull() ?: break
                        if (next is Command.Key) codes += next.code else { pending = next; break }
                    }
                    d.shell("input keyevent ${codes.joinToString(" ")}")
                    pending?.let { execute(d, it) }
                } else {
                    execute(d, first)
                }
            } catch (e: Exception) {
                (first as? Command.Shell)?.result?.complete("")
                onConnectionLost(e)
            }
        }
    }

    private fun execute(d: Dadb, c: Command) {
        when (c) {
            is Command.Key -> d.shell("input keyevent ${c.code}")
            is Command.Shell -> {
                try {
                    val out = d.shell(c.cmd).allOutput
                    c.result?.complete(out)
                } catch (e: Exception) {
                    c.result?.complete("")
                    throw e
                }
            }
        }
    }

    private fun onConnectionLost(e: Exception) {
        closeQuietly()
        val h = host
        if (h != null && !autoReconnectUsed) {
            autoReconnectUsed = true
            connect(h)
        } else {
            _state.value = State(Status.ERRO, message = "Conexão com o Fire TV perdida (${e.message}).")
        }
    }

    private fun closeQuietly() {
        try { dadb?.close() } catch (_: Exception) { }
        dadb = null
    }

    companion object {
        const val PORT = 5555
        private const val AUTH_WAIT_MS = 90_000L
        private const val RETRY_DELAY_MS = 2500L
        private const val AUTH_HINT =
            "Olhe para a TV: marque \"Sempre permitir deste computador\" e toque em OK."
    }
}

/** KEYCODEs do Android usados pelo Fire TV. */
object FireKeys {
    const val HOME = 3
    const val BACK = 4
    const val DPAD_UP = 19
    const val DPAD_DOWN = 20
    const val DPAD_LEFT = 21
    const val DPAD_RIGHT = 22
    const val DPAD_CENTER = 23
    const val VOLUME_UP = 24
    const val VOLUME_DOWN = 25
    const val DEL = 67
    const val MENU = 82
    const val SEARCH = 84
    const val MEDIA_PLAY_PAUSE = 85
    const val MEDIA_REWIND = 89
    const val MEDIA_FAST_FORWARD = 90
    const val VOLUME_MUTE = 164
    const val CHANNEL_UP = 166
    const val CHANNEL_DOWN = 167
    const val SLEEP = 223
    const val WAKEUP = 224

    fun number(n: Int): Int = 7 + n.coerceIn(0, 9) // KEYCODE_0 = 7 … KEYCODE_9 = 16
}

/** Nomes amigáveis para os apps de streaming mais comuns no Brasil. */
object KnownApps {
    private val names = mapOf(
        "com.netflix.ninja" to "Netflix",
        "com.amazon.firebat" to "Prime Video",
        "com.amazon.avod.thirdpartyclient" to "Prime Video",
        "com.amazon.firetv.youtube" to "YouTube",
        "com.google.android.youtube.tv" to "YouTube",
        "com.amazon.firetv.youtube.kids" to "YouTube Kids",
        "com.disney.disneyplus" to "Disney+",
        "com.globo.globotv" to "Globoplay",
        "com.wbd.stream" to "Max",
        "com.hbo.hbonow" to "HBO Max",
        "com.spotify.tv.android" to "Spotify",
        "com.cbs.ott" to "Paramount+",
        "com.apple.atve.amazon.appletv" to "Apple TV",
        "com.crunchyroll.crunchyroid" to "Crunchyroll",
        "tv.pluto.android" to "Pluto TV",
        "com.plexapp.android" to "Plex",
        "org.xbmc.kodi" to "Kodi",
        "com.amazon.tv.music" to "Amazon Music",
        "com.twitch.android.app" to "Twitch",
        "com.amazon.cloud9" to "Silk Browser",
    )

    fun isKnown(pkg: String) = pkg in names

    fun label(pkg: String): String = names[pkg]
        ?: pkg.substringAfterLast('.').replaceFirstChar { it.uppercase() }
}
