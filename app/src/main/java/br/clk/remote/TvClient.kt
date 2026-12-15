package br.clk.remote

import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

enum class ConnState { DISCONNECTED, CONNECTING, PAIRING, CONNECTED }

/**
 * Cliente SSAP (LG webOS) via WebSocket seguro na porta 3001.
 * A TV usa certificado autoassinado, por isso a validação de certificado é
 * desativada SOMENTE neste cliente, que só fala com o IP da TV na rede local.
 */
class TvClient(private val prefs: Prefs, private val scope: CoroutineScope) {

    val state = MutableStateFlow(ConnState.DISCONNECTED)
    val status = MutableStateFlow("Desconectado")

    private val trustAll = object : X509TrustManager {
        override fun checkClientTrusted(c: Array<X509Certificate>, a: String) {}
        override fun checkServerTrusted(c: Array<X509Certificate>, a: String) {}
        override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
    }

    private val http: OkHttpClient = run {
        val ctx = SSLContext.getInstance("TLS")
        ctx.init(null, arrayOf<TrustManager>(trustAll), SecureRandom())
        OkHttpClient.Builder()
            .sslSocketFactory(ctx.socketFactory, trustAll)
            .hostnameVerifier { _, _ -> true }
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(0, TimeUnit.MILLISECONDS)
            .pingInterval(15, TimeUnit.SECONDS)
            .build()
    }

    @Volatile private var ws: WebSocket? = null
    @Volatile private var inputWs: WebSocket? = null
    private val inputLock = Mutex()
    private val counter = AtomicInteger()
    private val pending = ConcurrentHashMap<String, CompletableDeferred<JSONObject>>()
    private var job: Job? = null
    @Volatile private var denied = false

    // ---------- conexão / reconexão automática ----------

    fun start() {
        job?.cancel()
        closeSockets()
        denied = false
        job = scope.launch(Dispatchers.IO) {
            while (isActive && !denied) {
                val closed = CompletableDeferred<Unit>()
                state.value = ConnState.CONNECTING
                status.value = "Conectando a ${prefs.ip}…"
                val socket = try {
                    http.newWebSocket(
                        Request.Builder().url("wss://${prefs.ip}:3001").build(),
                        mainListener(closed)
                    )
                } catch (e: Exception) {
                    status.value = "IP inválido"
                    delay(5000); continue
                }
                ws = socket
                try {
                    closed.await()
                } finally {
                    socket.cancel()
                    ws = null
                    closeInput()
                    failPending("Conexão perdida")
                }
                if (denied) break
                state.value = ConnState.DISCONNECTED
                status.value = "Reconectando…"
                delay(3000)
            }
            if (denied) {
                state.value = ConnState.DISCONNECTED
                status.value = "Pareamento recusado na TV. Toque em Reconectar."
            }
        }
    }

    fun stop() { job?.cancel(); closeSockets() }

    private fun closeSockets() { ws?.cancel(); ws = null; closeInput() }
    private fun closeInput() { inputWs?.cancel(); inputWs = null }
    private fun failPending(msg: String) {
        pending.values.forEach { it.completeExceptionally(Exception(msg)) }
        pending.clear()
    }

    private fun mainListener(closed: CompletableDeferred<Unit>) = object : WebSocketListener() {
        override fun onOpen(webSocket: WebSocket, response: Response) {
            webSocket.send(registerMessage().toString())
        }
        override fun onMessage(webSocket: WebSocket, text: String) = handle(text)
        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) { closed.complete(Unit) }
        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) { closed.complete(Unit) }
    }

    // ---------- pareamento SSAP ----------

    private fun registerMessage(): JSONObject {
        val perms = listOf(
            "LAUNCH", "LAUNCH_WEBAPP", "APP_TO_APP", "CONTROL_AUDIO", "CONTROL_DISPLAY",
            "CONTROL_INPUT_JOYSTICK", "CONTROL_INPUT_MEDIA_PLAYBACK", "CONTROL_INPUT_MEDIA_RECORDING",
            "CONTROL_INPUT_TV", "CONTROL_INPUT_TEXT", "CONTROL_MOUSE_AND_KEYBOARD", "CONTROL_POWER",
            "READ_APP_STATUS", "READ_CURRENT_CHANNEL", "READ_INPUT_DEVICE_LIST", "READ_INSTALLED_APPS",
            "READ_NETWORK_STATE", "READ_POWER_STATE", "READ_RUNNING_APPS", "READ_TV_CHANNEL_LIST",
            "WRITE_NOTIFICATION_TOAST"
        )
        val manifest = JSONObject()
            .put("manifestVersion", 1)
            .put("appVersion", "1.1")
            .put("permissions", JSONArray(perms))
        val payload = JSONObject()
            .put("forcePairing", false)
            .put("pairingType", "PROMPT")
            .put("manifest", manifest)
        if (prefs.clientKey.isNotEmpty()) payload.put("client-key", prefs.clientKey)
        return JSONObject().put("type", "register").put("id", REGISTER_ID).put("payload", payload)
    }

    private fun handle(text: String) {
        val j = try { JSONObject(text) } catch (e: Exception) { return }
        val id = j.optString("id")
        val payload = j.optJSONObject("payload") ?: JSONObject()
        when (j.optString("type")) {
            "registered" -> {
                payload.optString("client-key").takeIf { it.isNotEmpty() }?.let { prefs.clientKey = it }
                state.value = ConnState.CONNECTED
                status.value = "Conectado à TV"
            }
            "response" -> {
                if (id == REGISTER_ID) {
                    state.value = ConnState.PAIRING
                    status.value = "Aceite o pareamento na tela da TV"
                } else if (!payload.optBoolean("returnValue", true)) {
                    pending.remove(id)?.completeExceptionally(
                        Exception(payload.optString("errorText", "Erro da TV"))
                    )
                } else pending.remove(id)?.complete(j)
            }
            "error" -> {
                if (id == REGISTER_ID) {
                    denied = true
                    ws?.cancel()
                } else pending.remove(id)?.completeExceptionally(
                    Exception(j.optString("error", "Erro da TV"))
                )
            }
        }
    }

    // ---------- requisições SSAP ----------

    private suspend fun call(uri: String, payload: JSONObject = JSONObject()): JSONObject {
        if (state.value != ConnState.CONNECTED) throw Exception("TV não conectada")
        val socket = ws ?: throw Exception("TV não conectada")
        val id = "clk_${counter.incrementAndGet()}"
        val d = CompletableDeferred<JSONObject>()
        pending[id] = d
        val msg = JSONObject().put("type", "request").put("id", id)
            .put("uri", uri).put("payload", payload)
        if (!socket.send(msg.toString())) { pending.remove(id); throw Exception("Falha ao enviar") }
        try {
            return withTimeout(6000) { d.await() }
        } catch (e: TimeoutCancellationException) {
            throw Exception("A TV não respondeu")
        } finally { pending.remove(id) }
    }

    /** Socket de entrada (setas, OK, números etc.). */
    private suspend fun ensureInput(): WebSocket = inputLock.withLock {
        inputWs?.let { return it }
        val r = call("ssap://com.webos.service.networkinput/getPointerInputSocket")
        val path = r.optJSONObject("payload")?.optString("socketPath").orEmpty()
        if (path.isEmpty()) throw Exception("Socket de entrada indisponível")
        val opened = CompletableDeferred<Unit>()
        val s = http.newWebSocket(Request.Builder().url(path).build(), object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) { opened.complete(Unit) }
            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                if (inputWs === webSocket) inputWs = null
            }
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                if (inputWs === webSocket) inputWs = null
                opened.completeExceptionally(t)
            }
        })
        try { withTimeout(5000) { opened.await() } } catch (e: Exception) { s.cancel(); throw Exception("Falha no socket de entrada") }
        inputWs = s
        s
    }

    private suspend fun button(name: String) {
        val s = ensureInput()
        if (!s.send("type:button\nname:$name\n\n")) { inputWs = null; throw Exception("Falha ao enviar") }
    }

    private suspend fun launchApp(keyword: String) {
        val apps = call("ssap://com.webos.applicationManager/listApps")
            .optJSONObject("payload")?.optJSONArray("apps") ?: throw Exception("App não encontrado")
        for (i in 0 until apps.length()) {
            val a = apps.getJSONObject(i)
            if (a.optString("title").lowercase().contains(keyword)) {
                call("ssap://system.launcher/launch", JSONObject().put("id", a.getString("id")))
                return
            }
        }
        throw Exception("App não encontrado")
    }

    /** Executa um comando com as mesmas chaves do código original (clk_v5.py). */
    suspend fun execute(key: String) {
        when (key) {
            "volup" -> call("ssap://audio/volumeUp")
            "voldown" -> call("ssap://audio/volumeDown")
            "power" -> call("ssap://system/turnOff")
            "netflix" -> launchApp("netflix")
            "youtube" -> launchApp("youtube")
            "play" -> call("ssap://media.controls/play")
            "pause" -> call("ssap://media.controls/pause")
            else -> button(BUTTONS[key] ?: throw Exception("Comando inválido"))
        }
    }

    companion object {
        private const val REGISTER_ID = "register_0"
        private val BUTTONS: Map<String, String> = mapOf(
            "up" to "UP", "down" to "DOWN", "left" to "LEFT", "right" to "RIGHT",
            "ok" to "ENTER", "home" to "HOME", "back" to "BACK", "menu" to "MENU",
            "mute" to "MUTE", "chup" to "CHANNELUP", "chdown" to "CHANNELDOWN"
        ) + (0..9).associate { "num_$it" to "$it" }
    }
}
