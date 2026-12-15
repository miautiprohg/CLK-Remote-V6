package br.clk.remote

import android.app.Application
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

private val Bg = Color(0xFF0B0812)
private val Key = Color(0xFF30243E)
private val Purple = Color(0xFF873EFF)
private val OkColor = Color(0xFF7839DB)
private val PowerColor = Color(0xFFA52D41)
private val Green = Color(0xFF60DF99)
private val Amber = Color(0xFFFFC857)

/** Mesmos botões, rótulos e ordem do clk_v5.py. */
private val BUTTONS = listOf(
    "volup" to "VOL +", "home" to "HOME", "chup" to "CH +",
    "voldown" to "VOL -", "up" to "▲", "chdown" to "CH -",
    "left" to "◀", "ok" to "OK", "right" to "▶",
    "back" to "VOLTAR", "down" to "▼", "mute" to "MUDO",
    "netflix" to "NETFLIX", "menu" to "MENU", "youtube" to "YOUTUBE",
    "play" to "PLAY", "pause" to "PAUSE", "power" to "DESLIGAR"
)
private val NUMBERS = (1..9).map { "num_$it" to "$it" } + ("num_0" to "0")

class RemoteViewModel(app: Application) : AndroidViewModel(app) {
    val prefs = Prefs(app)
    private val client = TvClient(prefs, viewModelScope)
    val state = client.state
    val status = client.status
    val feedback = MutableStateFlow<String?>(null)

    init { client.start() }

    fun send(key: String) = viewModelScope.launch(Dispatchers.IO) {
        feedback.value = try { client.execute(key); "Comando enviado!" }
        catch (e: Exception) { e.message ?: "Erro de conexão" }
        delay(2500); feedback.value = null
    }

    fun save(ip: String, clientKey: String) {
        prefs.ip = ip.trim()
        prefs.clientKey = clientKey.trim()
        client.start()
    }


    fun wakeTv() = viewModelScope.launch(Dispatchers.IO) {
        feedback.value = try {
            val mac = prefs.mac.replace(":", "").replace("-", "")
            require(mac.matches(Regex("[0-9A-Fa-f]{12}"))) {
                "Configure o MAC da TV primeiro"
            }
            val bytes = ByteArray(6) {
                mac.substring(it * 2, it * 2 + 2).toInt(16).toByte()
            }
            val packet = ByteArray(102) {
                if (it < 6) 0xFF.toByte() else bytes[(it - 6) % 6]
            }
            java.net.DatagramSocket().use { socket ->
                socket.broadcast = true
                val address = java.net.InetAddress.getByName("192.168.1.255")
                repeat(5) {
                    socket.send(java.net.DatagramPacket(packet, packet.size, address, 9))
                    delay(500)
                }
            }
            "Comando para ligar enviado!"
        } catch (e: Exception) {
            e.message ?: "Erro ao ligar TV"
        }
        delay(3000)
        feedback.value = null
    }

    fun reconnect() = client.start()
    override fun onCleared() { client.stop() }
}

class MainActivity : ComponentActivity() {
    private val vm: RemoteViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = Purple, background = Bg, surface = Bg)) {
                RemoteScreen(vm)
            }
        }
    }
}

@Composable
private fun RemoteScreen(vm: RemoteViewModel) {
    val state by vm.state.collectAsStateWithLifecycle()
    val status by vm.status.collectAsStateWithLifecycle()
    val feedback by vm.feedback.collectAsStateWithLifecycle()
    var showSettings by remember { mutableStateOf(false) }
    var confirmPower by remember { mutableStateOf(false) }
    val haptic = LocalHapticFeedback.current

    Column(
        Modifier.fillMaxSize().background(Bg).systemBarsPadding()
            .verticalScroll(rememberScrollState()).padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("CLK REMOTE V7", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        Text(
            feedback ?: status,
            color = when (state) { ConnState.CONNECTED -> Green; ConnState.DISCONNECTED -> Color(0xFFFF6B7A); else -> Amber },
            fontSize = 15.sp
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = { showSettings = true }) { Text("Alterar IP / TV", color = Purple) }
            TextButton(onClick = { vm.reconnect() }) { Text("Reconectar", color = Purple) }
        }
        Spacer(Modifier.height(8.dp))


        RemoteKey("LIGAR TV", Modifier.fillMaxWidth(), Color(0xFF237A48)) {
            vm.wakeTv()
        }

        BUTTONS.chunked(3).forEach { row ->
            Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { (k, label) ->
                    RemoteKey(label, Modifier.weight(1f), when (k) { "ok" -> OkColor; "power" -> PowerColor; else -> Key }) {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        if (k == "power") confirmPower = true else vm.send(k)
                    }
                }
            }
        }
        NUMBERS.chunked(3).forEach { row ->
            Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { (k, label) ->
                    RemoteKey(label, Modifier.weight(1f), Key) {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        vm.send(k)
                    }
                }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }

    if (confirmPower) AlertDialog(
        onDismissRequest = { confirmPower = false },
        title = { Text("Desligar TV?") },
        confirmButton = { TextButton(onClick = { confirmPower = false; vm.send("power") }) { Text("Desligar", color = PowerColor) } },
        dismissButton = { TextButton(onClick = { confirmPower = false }) { Text("Cancelar") } },
        containerColor = Color(0xFF1B1428)
    )

    if (showSettings) {
        var mac by remember { mutableStateOf(vm.prefs.mac) }
        var ip by remember { mutableStateOf(vm.prefs.ip) }
        var key by remember { mutableStateOf(vm.prefs.clientKey) }
        AlertDialog(
            onDismissRequest = { showSettings = false },
            containerColor = Color(0xFF1B1428),
            title = { Text("Televisão") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(ip, { ip = it }, label = { Text("IP da TV") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                    OutlinedTextField(mac, { mac = it }, label = { Text("MAC da TV") }, singleLine = true)
                    OutlinedTextField(key, { key = it }, label = { Text("Chave de pareamento (opcional)") }, singleLine = true)
                    Text("Deixe a chave vazia para parear de novo. Para reaproveitar o pareamento do V5, cole o client_key do clk-tv.json.",
                        color = Color.Gray, fontSize = 12.sp)
                }
            },
            confirmButton = { TextButton(onClick = { vm.prefs.mac = mac.trim(); vm.save(ip, key); showSettings = false }) { Text("Salvar", color = Purple) } },
            dismissButton = { TextButton(onClick = { showSettings = false }) { Text("Cancelar") } }
        )
    }
}

@Composable
private fun RemoteKey(label: String, modifier: Modifier, color: Color, onClick: () -> Unit) {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    Button(
        onClick = onClick, interactionSource = src, modifier = modifier.height(64.dp),
        shape = RoundedCornerShape(15.dp), contentPadding = PaddingValues(2.dp),
        colors = ButtonDefaults.buttonColors(containerColor = if (pressed) Purple else color, contentColor = Color.White)
    ) { Text(label, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1) }
}
