package br.com.controleunificado.firetv

import android.content.Context
import br.com.controleunificado.data.Prefs
import br.com.controleunificado.net.isPortOpen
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
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.X509TrustManager

/**
 * Controle do Fire TV do mesmo jeito que o app oficial da Amazon e os apps de controle da loja:
 * API local do Fire TV (HTTPS na porta 8080), pareada com um PIN de 4 dígitos que aparece na TV.
 * Não precisa de Opções do desenvolvedor nem de Depuração ADB.
 *
 * Se o Fire TV não responder por essa API, cai para o ADB ([FireTvController]).
 */
class FireTvRemote(context: Context, private val prefs: Prefs) {

    private enum class Mode { LIGHTNING, ADB }

    private val adb = FireTvController(context)

    private val _state = MutableStateFlow(FireTvController.State())
    val state: StateFlow<FireTvController.State> = _state.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val requests = Channel<() -> Unit>(Channel.UNLIMITED)

    @Volatile private var mode = Mode.LIGHTNING
    @Volatile private var host: String? = null
    private var connectJob: Job? = null
    private var mirrorJob: Job? = null

    val isConnected: Boolean
        get() = if (mode == Mode.ADB) adb.isConnected else _state.value.status == FireTvController.Status.CONECTADO

    init {
        // Uma requisição por vez, na ordem dos toques.
        scope.launch { for (r in requests) runCatching { r() } }
    }

    /**
     * Conecta ao Fire TV. Com [allowPairing] = false (reconexão automática) não mostra PIN na TV:
     * só reconecta se já houver um pareamento salvo.
     */
    fun connect(ip: String, allowPairing: Boolean = true) {
        val target = ip.trim()
        if (target.isEmpty()) return
        connectJob?.cancel()
        stopMirroringAdb()
        host = target
        mode = Mode.LIGHTNING
        _state.value = FireTvController.State(FireTvController.Status.CONECTANDO, message = "Conectando a $target…")

        connectJob = scope.launch {
            if (!wakeLightning(target)) {
                // Sem a API da Amazon: tenta o ADB (exige Depuração ADB ativada).
                if (isPortOpen(target, FireTvController.PORT, 1500)) {
                    useAdb(target)
                } else {
                    _state.value = FireTvController.State(
                        FireTvController.Status.ERRO,
                        message = "O Fire TV não respondeu em $target. Confira o IP, se o Fire TV está ligado " +
                            "e no mesmo Wi-Fi do celular.",
                    )
                }
                return@launch
            }

            val token = prefs.fireToken
            if (token.isNotBlank()) {
                when (checkToken(target, token)) {
                    TokenCheck.VALID -> {
                        setConnected()
                        return@launch
                    }
                    TokenCheck.REJECTED -> prefs.fireToken = ""
                    TokenCheck.UNREACHABLE -> {
                        _state.value = FireTvController.State(
                            FireTvController.Status.ERRO,
                            message = "O Fire TV não respondeu. Ele está ligado?",
                        )
                        return@launch
                    }
                }
            }

            if (!allowPairing) {
                _state.value = FireTvController.State(
                    FireTvController.Status.DESCONECTADO,
                    message = "Toque em Conectar / Parear para parear com o PIN.",
                )
                return@launch
            }

            val shown = runCatching {
                post(target, "/v1/FireTV/pin/display", JSONObject().put("friendlyName", FRIENDLY_NAME), token = null)
            }.getOrNull()
            if (shown == null || shown.code !in 200..299) {
                _state.value = FireTvController.State(
                    FireTvController.Status.ERRO,
                    message = "O Fire TV não mostrou o PIN (${shown?.code ?: "sem resposta"}). Tente de novo.",
                )
                return@launch
            }
            _state.value = FireTvController.State(
                FireTvController.Status.AGUARDANDO_PIN,
                message = "Digite abaixo o PIN de 4 dígitos que apareceu na TV.",
            )
        }
    }

    /** Confirma o PIN mostrado na TV e salva o token de acesso. */
    fun verifyPin(pin: String) {
        val target = host ?: return
        val clean = pin.filter { it.isDigit() }
        if (clean.isEmpty()) return
        connectJob?.cancel()
        _state.value = _state.value.copy(message = "Confirmando PIN…")
        connectJob = scope.launch {
            val resp = runCatching {
                post(target, "/v1/FireTV/pin/verify", JSONObject().put("pin", clean), token = null)
            }.getOrNull()
            val token = resp?.takeIf { it.code in 200..299 }?.body
                ?.let { runCatching { JSONObject(it).optString("description") }.getOrNull() }
                .orEmpty()
            if (token.isBlank()) {
                _state.value = FireTvController.State(
                    FireTvController.Status.AGUARDANDO_PIN,
                    message = "PIN incorreto. Confira o número na TV e digite de novo.",
                )
                return@launch
            }
            prefs.fireToken = token
            setConnected()
        }
    }

    fun disconnect() {
        connectJob?.cancel()
        stopMirroringAdb()
        adb.disconnect()
        host = null
        mode = Mode.LIGHTNING
        _state.value = FireTvController.State(FireTvController.Status.DESCONECTADO)
    }

    /** Envia um KEYCODE do Android (ver [FireKeys]). */
    fun key(code: Int) {
        if (mode == Mode.ADB) return adb.key(code)
        when (code) {
            FireKeys.DPAD_UP -> action("dpad_up")
            FireKeys.DPAD_DOWN -> action("dpad_down")
            FireKeys.DPAD_LEFT -> action("dpad_left")
            FireKeys.DPAD_RIGHT -> action("dpad_right")
            FireKeys.DPAD_CENTER -> action("select")
            FireKeys.BACK -> action("back")
            FireKeys.HOME -> action("home")
            FireKeys.MENU -> action("menu")
            FireKeys.SLEEP -> action("sleep")
            FireKeys.VOLUME_UP -> action("volume_up")
            FireKeys.VOLUME_DOWN -> action("volume_down")
            FireKeys.VOLUME_MUTE -> action("mute")
            FireKeys.MEDIA_PLAY_PAUSE -> media("play")
            FireKeys.MEDIA_REWIND -> scan("backward")
            FireKeys.MEDIA_FAST_FORWARD -> scan("forward")
            else -> Unit // números, canais e apagar não existem nesta API
        }
    }

    fun openSettings() {
        if (mode == Mode.ADB) adb.shell("am start -a android.settings.SETTINGS") else launchApp(SETTINGS_PKG)
    }

    fun sendText(text: String) {
        if (mode == Mode.ADB) return adb.sendText(text)
        val target = host ?: return
        val token = prefs.fireToken
        requests.trySend {
            val body = JSONObject().put("text", text)
            val r = post(target, "/v1/FireTV/keyboard", body, token)
            // Firmwares antigos só aceitam a rota /text.
            if (r.code !in 200..299) post(target, "/v1/FireTV/text", body, token)
        }
    }

    /** Lista (pacote, nome) dos apps instalados. */
    suspend fun listApps(): List<Pair<String, String?>> {
        if (mode == Mode.ADB) return adb.listPackages().map { it to null }
        val target = host ?: return emptyList()
        return withContext(Dispatchers.IO) {
            runCatching {
                val body = get(target, "/v1/FireTV/appsV2", prefs.fireToken).body.orEmpty()
                parseApps(body)
            }.getOrDefault(emptyList())
        }
    }

    fun launchApp(pkg: String) {
        if (mode == Mode.ADB) return adb.launchApp(pkg)
        val target = host ?: return
        val token = prefs.fireToken
        requests.trySend { post(target, "/v1/FireTV/app/$pkg", null, token) }
    }

    // ---------------------------------------------------------------------------------------

    private fun action(name: String) = command("/v1/FireTV?action=$name", null)
    private fun media(name: String) = command("/v1/media?action=$name", null)
    private fun scan(direction: String) = command(
        "/v1/media?action=scan",
        JSONObject().put("direction", direction).put("durationInSeconds", "10").put("speed", "1"),
    )

    private fun command(path: String, body: JSONObject?) {
        val target = host ?: return
        val token = prefs.fireToken
        requests.trySend {
            val r = runCatching { post(target, path, body, token) }.getOrNull()
            if (r == null) {
                onLost("O Fire TV não respondeu. Ele está ligado?")
            } else if (r.code == 401 || r.code == 403) {
                prefs.fireToken = ""
                onLost("O Fire TV cancelou o pareamento. Toque em Conectar / Parear para receber um novo PIN.")
            }
        }
    }

    private fun onLost(message: String) {
        if (_state.value.status == FireTvController.Status.CONECTADO) {
            _state.value = FireTvController.State(FireTvController.Status.ERRO, message = message)
        }
    }

    private fun setConnected() {
        _state.value = FireTvController.State(FireTvController.Status.CONECTADO, deviceName = "Fire TV")
    }

    private fun useAdb(target: String) {
        mode = Mode.ADB
        mirrorJob = scope.launch { adb.state.collect { _state.value = it } }
        adb.connect(target)
    }

    private fun stopMirroringAdb() {
        mirrorJob?.cancel()
        mirrorJob = null
    }

    /**
     * Acorda o serviço de controle remoto do Fire TV (DIAL na porta 8009) e espera a API
     * abrir na porta 8080. Retorna false se o aparelho não tiver essa API.
     */
    private suspend fun wakeLightning(target: String): Boolean {
        if (isPortOpen(target, API_PORT, 800)) return true
        val woke = runCatching {
            val req = Request.Builder()
                .url("http://$target:$DIAL_PORT/apps/FireTVRemote")
                .post(ByteArray(0).toRequestBody(null))
                .build()
            plainClient.newCall(req).execute().use { it.code }
        }.isSuccess
        if (!woke) return false
        repeat(20) {
            if (isPortOpen(target, API_PORT, 500)) return true
            delay(400)
        }
        return false
    }

    private enum class TokenCheck { VALID, REJECTED, UNREACHABLE }

    private fun checkToken(target: String, token: String): TokenCheck {
        val r = runCatching { get(target, "/v1/FireTV/status", token) }.getOrNull()
            ?: return TokenCheck.UNREACHABLE
        return when (r.code) {
            in 200..299 -> TokenCheck.VALID
            401, 403 -> TokenCheck.REJECTED
            else -> TokenCheck.VALID // rota ausente em firmwares antigos: o token será testado no uso
        }
    }

    private class Resp(val code: Int, val body: String?)

    private fun post(target: String, path: String, body: JSONObject?, token: String?): Resp {
        val req = baseRequest(target, path, token)
            .post((body?.toString() ?: "").toRequestBody(JSON))
            .build()
        return apiClient.newCall(req).execute().use { Resp(it.code, it.body?.string()) }
    }

    private fun get(target: String, path: String, token: String?): Resp {
        val req = baseRequest(target, path, token).get().build()
        return apiClient.newCall(req).execute().use { Resp(it.code, it.body?.string()) }
    }

    private fun baseRequest(target: String, path: String, token: String?): Request.Builder =
        Request.Builder()
            .url("https://$target:$API_PORT$path")
            .header("X-Api-Key", API_KEY)
            .header("Content-Type", "application/json; charset=utf-8")
            .apply { if (!token.isNullOrBlank()) header("X-Client-Token", token) }

    /** A resposta de appsV2 varia entre firmwares: procura objetos com pacote + nome em qualquer nível. */
    private fun parseApps(body: String): List<Pair<String, String?>> {
        val out = linkedMapOf<String, String?>()
        fun visit(node: Any?) {
            when (node) {
                is JSONArray -> for (i in 0 until node.length()) visit(node.opt(i))
                is JSONObject -> {
                    val pkg = listOf("packageName", "appId", "package", "id")
                        .firstNotNullOfOrNull { k -> node.optString(k).takeIf { it.contains('.') && !it.contains(' ') } }
                    val name = listOf("name", "appName", "title", "displayName")
                        .firstNotNullOfOrNull { k -> node.optString(k).takeIf { it.isNotBlank() } }
                    if (pkg != null && pkg !in out) out[pkg] = name
                    node.keys().forEach { visit(node.opt(it)) }
                }
            }
        }
        val trimmed = body.trim()
        visit(if (trimmed.startsWith("[")) JSONArray(trimmed) else JSONObject(trimmed))
        return out.toList()
    }

    private companion object {
        const val API_PORT = 8080
        const val DIAL_PORT = 8009
        const val API_KEY = "0987654321" // chave pública fixa usada pelo app oficial
        const val FRIENDLY_NAME = "Controle Unificado"
        const val SETTINGS_PKG = "com.amazon.tv.settings.v2"
        val JSON = "application/json; charset=utf-8".toMediaType()

        // O Fire TV usa certificado autoassinado; aceitamos apenas para este cliente local.
        val trustAll = object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {}
            override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {}
            override fun getAcceptedIssuers(): Array<X509Certificate> = arrayOf()
        }

        val apiClient: OkHttpClient by lazy {
            val ssl = SSLContext.getInstance("TLS").apply { init(null, arrayOf(trustAll), SecureRandom()) }
            OkHttpClient.Builder()
                .sslSocketFactory(ssl.socketFactory, trustAll)
                .hostnameVerifier { _, _ -> true }
                .connectTimeout(3, TimeUnit.SECONDS)
                .readTimeout(8, TimeUnit.SECONDS)
                .build()
        }

        val plainClient: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .connectTimeout(2, TimeUnit.SECONDS)
                .readTimeout(4, TimeUnit.SECONDS)
                .build()
        }
    }
}
