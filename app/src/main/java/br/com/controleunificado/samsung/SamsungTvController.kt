package br.com.controleunificado.samsung

import android.util.Base64
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.X509TrustManager

/**
 * Controla TVs Samsung Tizen (2016 em diante) pela API WebSocket local.
 * Modelos 2018+ usam wss na porta 8002 e exigem token: a TV mostra "Permitir" na primeira vez
 * e devolve um token, que salvamos para as próximas conexões. Modelos 2016/2017 usam ws na 8001.
 */
class SamsungTvController {

    enum class Status { DESCONECTADO, CONECTANDO, AGUARDANDO_AUTORIZACAO, CONECTADO, ERRO }

    data class State(
        val status: Status = Status.DESCONECTADO,
        val message: String? = null,
    )

    data class DeviceInfo(val name: String, val mac: String?, val model: String?)

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    /** Chamado quando a TV autoriza o app e entrega um token novo. */
    var onTokenReceived: ((String) -> Unit)? = null

    @Volatile private var socket: WebSocket? = null
    @Volatile private var generation = 0

    val isConnected: Boolean get() = _state.value.status == Status.CONECTADO && socket != null

    fun connect(host: String, token: String?) {
        val h = host.trim()
        if (h.isEmpty()) return
        closeSocket()
        _state.value = State(Status.CONECTANDO, "Conectando a $h…")
        openSocket(h, token, secure = true)
    }

    fun disconnect() {
        closeSocket()
        _state.value = State(Status.DESCONECTADO)
    }

    /** Envia uma tecla (ex.: "KEY_VOLUP"). Retorna false se a TV não estiver conectada. */
    fun sendKey(key: String): Boolean {
        val ws = socket ?: return false
        if (_state.value.status != Status.CONECTADO) return false
        val payload = JSONObject()
            .put("method", "ms.remote.control")
            .put(
                "params",
                JSONObject()
                    .put("Cmd", "Click")
                    .put("DataOfCmd", key)
                    .put("Option", "false")
                    .put("TypeOfRemote", "SendRemoteKey"),
            )
        return ws.send(payload.toString())
    }

    private fun openSocket(host: String, token: String?, secure: Boolean) {
        val gen = ++generation
        val name = Base64.encodeToString(APP_NAME.toByteArray(), Base64.NO_WRAP)
        val url = if (secure) {
            "wss://$host:8002/api/v2/channels/samsung.remote.control?name=$name" +
                (if (!token.isNullOrBlank()) "&token=$token" else "")
        } else {
            "ws://$host:8001/api/v2/channels/samsung.remote.control?name=$name"
        }

        socket = wsClient.newWebSocket(Request.Builder().url(url).build(), object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                if (gen != generation) return
                _state.value = State(
                    Status.AGUARDANDO_AUTORIZACAO,
                    "Se aparecer um aviso na TV, escolha \"Permitir\".",
                )
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                if (gen != generation) return
                val json = runCatching { JSONObject(text) }.getOrNull() ?: return
                when (json.optString("event")) {
                    "ms.channel.connect" -> {
                        val newToken = json.optJSONObject("data")?.optString("token").orEmpty()
                        if (newToken.isNotBlank()) onTokenReceived?.invoke(newToken)
                        _state.value = State(Status.CONECTADO)
                    }
                    "ms.channel.unauthorized" ->
                        _state.value = State(Status.ERRO, "A TV recusou o acesso. Toque em Parear e escolha \"Permitir\".")
                    "ms.channel.timeOut" ->
                        _state.value = State(Status.ERRO, "Tempo esgotado esperando a autorização na TV.")
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                if (gen != generation) return
                if (secure && _state.value.status == Status.CONECTANDO) {
                    // TVs 2016/2017 não têm a porta segura: tenta a 8001.
                    openSocket(host, token, secure = false)
                } else {
                    socket = null
                    _state.value = State(Status.ERRO, "TV Samsung indisponível (${t.message ?: "sem resposta"}). Ela está ligada?")
                }
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                if (gen != generation) return
                socket = null
                _state.value = State(Status.DESCONECTADO, "Conexão com a TV encerrada.")
            }
        })
    }

    private fun closeSocket() {
        generation++
        socket?.close(1000, null)
        socket = null
    }

    companion object {
        private const val APP_NAME = "Controle Unificado"

        // A TV usa certificado autoassinado; aceitamos apenas para este cliente local.
        private val trustAll = object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {}
            override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {}
            override fun getAcceptedIssuers(): Array<X509Certificate> = arrayOf()
        }

        private val wsClient: OkHttpClient by lazy {
            val ssl = SSLContext.getInstance("TLS").apply { init(null, arrayOf(trustAll), SecureRandom()) }
            OkHttpClient.Builder()
                .sslSocketFactory(ssl.socketFactory, trustAll)
                .hostnameVerifier { _, _ -> true }
                .connectTimeout(4, TimeUnit.SECONDS)
                .readTimeout(0, TimeUnit.MILLISECONDS)
                .pingInterval(20, TimeUnit.SECONDS)
                .build()
        }

        private val httpClient: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .connectTimeout(1500, TimeUnit.MILLISECONDS)
                .readTimeout(2000, TimeUnit.MILLISECONDS)
                .build()
        }

        /** Lê nome, modelo e MAC da TV (só responde com a TV ligada). Chamada bloqueante. */
        fun fetchInfo(host: String): DeviceInfo? = try {
            httpClient.newCall(Request.Builder().url("http://$host:8001/api/v2/").build()).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val json = JSONObject(resp.body?.string().orEmpty())
                val device = json.optJSONObject("device")
                val name = device?.optString("name")?.takeIf { it.isNotBlank() }
                    ?: json.optString("name", "TV Samsung")
                DeviceInfo(
                    name = name,
                    mac = device?.optString("wifiMac")?.takeIf { it.isNotBlank() },
                    model = device?.optString("modelName")?.takeIf { it.isNotBlank() },
                )
            }
        } catch (_: Exception) {
            null
        }
    }
}
