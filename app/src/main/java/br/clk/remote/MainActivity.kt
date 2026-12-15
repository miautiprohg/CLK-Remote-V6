package br.clk.remote

import android.app.Application
import android.app.Activity
import android.content.Intent
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalContext
import java.util.Locale
import java.text.Normalizer
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.ui.draw.alpha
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
                var intro by remember { mutableStateOf(!getPreferences(MODE_PRIVATE).getBoolean("intro_v8_seen", false)) }
                if (intro) WelcomeV8 {
                    getPreferences(MODE_PRIVATE).edit().putBoolean("intro_v8_seen", true).apply()
                    intro = false
                } else RemoteScreen(vm) { intro = true }
            }
        }
    }
}


private val Panel8 = Color(0xFF191525)
private val Muted8 = Color(0xFFAAA2BA)
private val Line8 = Color(0xFF332943)

@Composable
private fun WelcomeV8(done: () -> Unit) {
    var step by remember { mutableStateOf(0) }
    var visible by remember { mutableStateOf(true) }
    val opacity by animateFloatAsState(if (visible) 1f else 0f, tween(420), label = "intro")
    LaunchedEffect(Unit) {
        repeat(2) {
            delay(1900); visible = false; delay(450); step++; visible = true
        }
    }
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF26134A), Bg, Bg))).systemBarsPadding().padding(28.dp)) {
        TextButton(onClick = done, modifier = Modifier.align(Alignment.TopEnd)) { Text("Pular", color = Muted8) }
        Column(Modifier.align(Alignment.Center).alpha(opacity), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(84.dp).background(Purple, RoundedCornerShape(26.dp)), contentAlignment = Alignment.Center) {
                Text("CLK", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Black)
            }
            Spacer(Modifier.height(30.dp))
            Text(listOf("O FUTURO\nCHEGOU.", "PREPARAMOS\nISSO DO ZERO.", "PRA SUA CASA.")[step], color = Color.White, fontSize = 36.sp, fontWeight = FontWeight.Black, textAlign = TextAlign.Center, lineHeight = 42.sp)
            Spacer(Modifier.height(14.dp))
            Text(listOf("Uma nova maneira de controlar.", "Tecnologia que simplifica.", "CLK Remote. Seu controle, suas regras.")[step], color = Muted8, textAlign = TextAlign.Center)
            Spacer(Modifier.height(22.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                repeat(3) { Box(Modifier.size(if(it == step) 22.dp else 7.dp, 7.dp).background(if(it == step) Purple else Line8, CircleShape)) }
            }
        }
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Button(onClick = done, modifier = Modifier.fillMaxWidth().height(58.dp), shape = RoundedCornerShape(18.dp)) { Text("COMEÇAR", fontWeight = FontWeight.Bold) }
            Spacer(Modifier.height(12.dp))
            Text("SEM ANÚNCIOS  •  SEM COMPLICAÇÃO", color = Muted8, fontSize = 11.sp)
        }
    }
}

@Composable
private fun RemoteScreen(vm: RemoteViewModel, showIntro: () -> Unit) {
    val state by vm.state.collectAsStateWithLifecycle()
    val status by vm.status.collectAsStateWithLifecycle()
    val feedback by vm.feedback.collectAsStateWithLifecycle()
    var assistant by remember { mutableStateOf(false) }
    var settings by remember { mutableStateOf(false) }
    var confirmPower by remember { mutableStateOf(false) }
    var numbers by remember { mutableStateOf(false) }
    val haptic = LocalHapticFeedback.current
    val connected = state == ConnState.CONNECTED
    val statusColor = when(state) { ConnState.CONNECTED -> Green; ConnState.DISCONNECTED -> Color(0xFFFF818F); else -> Amber }
    val send: (String) -> Unit = { key -> haptic.performHapticFeedback(HapticFeedbackType.LongPress); vm.send(key); Unit }

    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF1C1032), Bg, Bg))).systemBarsPadding(), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 560.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(46.dp).background(Purple, RoundedCornerShape(15.dp)), contentAlignment = Alignment.Center) { Text("CLK", fontWeight = FontWeight.Black, color = Color.White, fontSize = 14.sp) }
                Spacer(Modifier.width(11.dp))
                Column(Modifier.weight(1f)) {
                    Text("CLK Remote", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 24.sp)
                    Text("CONTROLE INTELIGENTE  /  V9", color = Muted8, fontSize = 10.sp, letterSpacing = 1.sp)
                }
                OutlinedButton(onClick = { settings = true }, contentPadding = PaddingValues(horizontal = 13.dp)) { Text("⚙", fontSize = 22.sp) }
            }
            PanelV8 {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(9.dp).background(statusColor, CircleShape))
                    Spacer(Modifier.width(9.dp))
                    Column(Modifier.weight(1f)) {
                        Text("LG Smart TV", fontWeight = FontWeight.Bold, color = Color.White)
                        Text(status, color = statusColor, fontSize = 12.sp)
                    }
                    TextButton(onClick = { vm.reconnect() }) { Text("Reconectar", fontSize = 12.sp) }
                }
                Text(feedback ?: "Controle local • Wi-Fi", color = Muted8, fontSize = 12.sp)
            }
            KeyV8("🎙  CLK ASSISTANT", Modifier.fillMaxWidth(), Purple) { assistant = true }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                KeyV8("⏻  LIGAR", Modifier.weight(1f), Color(0xFF17553C)) { haptic.performHapticFeedback(HapticFeedbackType.LongPress); vm.wakeTv() }
                KeyV8("⏻  DESLIGAR", Modifier.weight(1f), Color(0xFF702B42), connected) { confirmPower = true }
            }
            PanelV8 {
                SectionV8("CONTROLES")
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        KeyV8("+", Modifier.fillMaxWidth(), enabled = connected) { send("volup") }
                        Text("VOLUME", color = Muted8, fontSize = 10.sp)
                        KeyV8("−", Modifier.fillMaxWidth(), enabled = connected) { send("voldown") }
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        KeyV8("⌂", Modifier.fillMaxWidth(), enabled = connected) { send("home") }
                        KeyV8("MUDO", Modifier.fillMaxWidth(), enabled = connected) { send("mute") }
                    }
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        KeyV8("+", Modifier.fillMaxWidth(), enabled = connected) { send("chup") }
                        Text("CANAL", color = Muted8, fontSize = 10.sp)
                        KeyV8("−", Modifier.fillMaxWidth(), enabled = connected) { send("chdown") }
                    }
                }
            }
            PanelV8 {
                SectionV8("NAVEGAÇÃO")
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Column(Modifier.widthIn(max = 280.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        listOf(listOf("" to "", "up" to "▲", "" to ""), listOf("left" to "◀", "ok" to "OK", "right" to "▶"), listOf("" to "", "down" to "▼", "" to "")).forEach { row ->
                            Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                                row.forEach { (k, label) ->
                                    if(k.isEmpty()) Spacer(Modifier.weight(1f)) else KeyV8(label, Modifier.weight(1f), if(k == "ok") Purple else Key, connected) { send(k) }
                                }
                            }
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    KeyV8("↶  Voltar", Modifier.weight(1f), enabled = connected) { send("back") }
                    KeyV8("☰  Menu", Modifier.weight(1f), enabled = connected) { send("menu") }
                }
            }
            PanelV8 {
                SectionV8("SEUS APPS")
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    KeyV8("NETFLIX", Modifier.weight(1f), Color(0xFF6B2030), connected) { send("netflix") }
                    KeyV8("▶ YouTube", Modifier.weight(1f), Color(0xFF4B243A), connected) { send("youtube") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    KeyV8("▶ Play", Modifier.weight(1f), enabled = connected) { send("play") }
                    KeyV8("Ⅱ Pause", Modifier.weight(1f), enabled = connected) { send("pause") }
                }
            }
            PanelV8 {
                TextButton(onClick = { numbers = !numbers }, modifier = Modifier.fillMaxWidth()) { Text(if(numbers) "−  Ocultar teclado numérico" else "+  Teclado numérico") }
                if(numbers) NUMBERS.chunked(3).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { (k, label) -> KeyV8(label, Modifier.weight(1f), enabled = connected) { send(k) } }
                        repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
            Text("CLK TECHNOLOGY  •  FEITO PRA SUA CASA", color = Muted8, fontSize = 10.sp, letterSpacing = 1.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp))
        }
    }
    if(assistant) AssistantV9(vm) { assistant = false }
    if(confirmPower) AlertDialog(onDismissRequest = { confirmPower = false }, title = { Text("Desligar televisão?") }, text = { Text("Você poderá ligá-la novamente pelo Wi-Fi.") }, confirmButton = { TextButton(onClick = { confirmPower = false; send("power") }) { Text("Desligar") } }, dismissButton = { TextButton(onClick = { confirmPower = false }) { Text("Cancelar") } })
    if(settings) {
        var ip by remember { mutableStateOf(vm.prefs.ip) }
        var mac by remember { mutableStateOf(vm.prefs.mac) }
        var pair by remember { mutableStateOf(vm.prefs.clientKey) }
        val validMac = mac.isBlank() || mac.replace(":", "").replace("-", "").matches(Regex("[0-9a-fA-F]{12}"))
        val validIp = ip.trim().split('.').let { parts -> parts.size == 4 && parts.all { (it.toIntOrNull() ?: -1) in 0..255 } }
        AlertDialog(onDismissRequest = { settings = false }, title = { Text("Minha televisão") }, text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(ip, { ip = it }, label = { Text("IP da TV") }, singleLine = true, isError = !validIp, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                OutlinedTextField(mac, { mac = it }, label = { Text("MAC da TV") }, singleLine = true, isError = !validMac)
                OutlinedTextField(pair, { pair = it }, label = { Text("Chave de pareamento") }, singleLine = true, visualTransformation = PasswordVisualTransformation())
                Text("O MAC é necessário para ligar a TV. Mantenha a chave salva para não precisar parear novamente.", color = Muted8, fontSize = 12.sp)
                TextButton(onClick = { settings = false; showIntro() }) { Text("Rever apresentação") }
            }
        }, confirmButton = { TextButton(enabled = validIp && validMac, onClick = { vm.prefs.mac = mac.trim(); vm.save(ip, pair); settings = false }) { Text("Salvar") } }, dismissButton = { TextButton(onClick = { settings = false }) { Text("Cancelar") } })
    }
}

@Composable
private fun PanelV8(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().background(Panel8, RoundedCornerShape(22.dp)).border(1.dp, Line8, RoundedCornerShape(22.dp)).padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
}
@Composable
private fun SectionV8(text: String) { Text(text, color = Muted8, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp) }
@Composable
private fun KeyV8(label: String, modifier: Modifier = Modifier, color: Color = Key, enabled: Boolean = true, action: () -> Unit) {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    Button(onClick = action, enabled = enabled, interactionSource = src, modifier = modifier.height(55.dp), shape = RoundedCornerShape(16.dp), contentPadding = PaddingValues(horizontal = 4.dp), colors = ButtonDefaults.buttonColors(containerColor = if(pressed) Purple else color, contentColor = Color.White, disabledContainerColor = Color(0xFF211C2C), disabledContentColor = Muted8.copy(alpha = 0.5f))) {
        Text(label, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1)
    }
}


private fun voiceKeyV9(raw: String): String? {
    val t = Normalizer.normalize(raw.lowercase(Locale.ROOT), Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"), "").replace(Regex("[^a-z0-9 ]"), " ")
        .replace(Regex("\\s+"), " ").trim()
        .replace(Regex("^(ei )?clk( assistant)? +"), "")
        .replace(Regex("^por favor +| +por favor$"), "")
    return when {
        t.matches(Regex("(liga|ligue|ligar|acenda|acender)( a)? (tv|televisao)")) -> "wake"
        t.matches(Regex("(desliga|desligue|desligar|apague|apagar)( a)? (tv|televisao)")) -> "power"
        t.matches(Regex("(abre|abra|abrir|inicie|iniciar)( o| a)? netflix")) -> "netflix"
        t.matches(Regex("(abre|abra|abrir|inicie|iniciar)( o)? (youtube|you tube)")) -> "youtube"
        t.matches(Regex("(aumenta|aumente|aumentar|sobe|suba|subir)( o)? (volume|som)")) -> "volup"
        t.matches(Regex("(diminui|diminua|diminuir|abaixa|abaixe|abaixar|reduza|reduzir)( o)? (volume|som)")) -> "voldown"
        t in listOf("mudo", "silenciar", "silencie", "tirar o som", "ativar mudo") -> "mute"
        t in listOf("proximo canal", "avancar canal", "canal seguinte") -> "chup"
        t in listOf("canal anterior", "voltar canal") -> "chdown"
        t in listOf("inicio", "home", "tela inicial", "abrir inicio") -> "home"
        t in listOf("voltar", "volte") -> "back"
        t in listOf("pause", "pausar", "pausa") -> "pause"
        t in listOf("play", "reproduzir", "reproduza", "continuar") -> "play"
        t in listOf("menu", "abrir menu", "abra o menu") -> "menu"
        t in listOf("cima", "para cima") -> "up"
        t in listOf("baixo", "para baixo") -> "down"
        t in listOf("esquerda", "para esquerda") -> "left"
        t in listOf("direita", "para direita") -> "right"
        t in listOf("ok", "confirmar") -> "ok"
        else -> null
    }
}

@Composable
private fun AssistantV9(vm: RemoteViewModel, close: () -> Unit) {
    val context = LocalContext.current
    val state by vm.state.collectAsStateWithLifecycle()
    val feedback by vm.feedback.collectAsStateWithLifecycle()
    var input by remember { mutableStateOf("") }
    var answer by remember { mutableStateOf("Como posso ajudar?") }
    var confirm by remember { mutableStateOf(false) }
    var speechReady by remember { mutableStateOf(false) }
    var engine by remember { mutableStateOf<TextToSpeech?>(null) }
    DisposableEffect(context) {
        val tts = TextToSpeech(context.applicationContext) { code -> speechReady = code == TextToSpeech.SUCCESS }
        engine = tts
        onDispose { tts.stop(); tts.shutdown() }
    }
    fun reply(message: String) {
        answer = message
        if (speechReady) {
            val tts = engine
            if (tts != null && tts.setLanguage(Locale("pt", "BR")) >= TextToSpeech.LANG_AVAILABLE) {
                tts.speak(message, TextToSpeech.QUEUE_FLUSH, null, "clk-response")
            }
        }
    }
    fun execute(text: String) {
        input = text
        val key = voiceKeyV9(text)
        when {
            key == null -> reply("Não reconheci esse comando. Tente ligar a TV ou aumentar o volume.")
            key == "wake" -> { vm.wakeTv(); reply("Enviando comando para ligar a televisão.") }
            state != ConnState.CONNECTED -> reply("A televisão não está conectada.")
            key == "power" -> confirm = true
            else -> { vm.send(key); reply("Enviando comando para a televisão.") }
        }
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val spoken = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (result.resultCode == Activity.RESULT_OK && !spoken.isNullOrBlank()) execute(spoken)
        else answer = "Nenhum comando recebido. Você também pode digitar."
    }
    AlertDialog(onDismissRequest = close, title = { Text("CLK Assistant", color = Color.White, fontWeight = FontWeight.Bold) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(94.dp).background(Brush.radialGradient(listOf(Purple, Panel8)), CircleShape), contentAlignment = Alignment.Center) { Text("🎙", fontSize = 40.sp) }
            Text(answer, textAlign = TextAlign.Center, color = Color.White)
            Button(onClick = {
                try {
                    launcher.launch(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                        putExtra(RecognizerIntent.EXTRA_LANGUAGE, "pt-BR")
                        putExtra(RecognizerIntent.EXTRA_PROMPT, "CLK Assistant: fale seu comando")
                    })
                } catch (e: Exception) { reply("Reconhecimento de voz indisponível. Digite seu comando.") }
            }, modifier = Modifier.fillMaxWidth()) { Text("TOQUE PARA FALAR") }
            OutlinedTextField(input, { input = it }, label = { Text("Digite um comando") }, modifier = Modifier.fillMaxWidth())
            Button(onClick = { execute(input) }, enabled = input.isNotBlank(), modifier = Modifier.fillMaxWidth()) { Text("Enviar") }
            if(feedback != null) Text(feedback ?: "", color = Muted8, fontSize = 12.sp)
            Text("Experimente: Ligue a TV • Abra a Netflix • Aumente o volume", color = Muted8, fontSize = 12.sp, textAlign = TextAlign.Center)
            Text("A voz usa o serviço de reconhecimento do Android, que pode precisar de internet.", color = Muted8, fontSize = 11.sp)
        }
    }, confirmButton = { TextButton(onClick = close) { Text("Fechar") } })
    if(confirm) AlertDialog(onDismissRequest = { confirm = false }, title = { Text("Desligar a televisão?") }, confirmButton = { TextButton(onClick = { confirm = false; vm.send("power"); reply("Enviando comando para desligar.") }) { Text("Desligar") } }, dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancelar") } })
}
