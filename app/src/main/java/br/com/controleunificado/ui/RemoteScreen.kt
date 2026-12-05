package br.com.controleunificado.ui

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Backspace
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Dialpad
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Input
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Undo
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import br.com.controleunificado.RemoteViewModel
import br.com.controleunificado.firetv.FireTvController
import br.com.controleunificado.ir.IrCodes
import br.com.controleunificado.samsung.SamsungTvController

private val MicBrush = Brush.linearGradient(listOf(Color(0xFFF7931E), Color(0xFFE6347A)))

@Composable
fun RemoteScreen(vm: RemoteViewModel, onOpenSettings: () -> Unit) {
    val fire by vm.fireState.collectAsStateWithLifecycle()
    val tv by vm.tvState.collectAsStateWithLifecycle()
    val tvMode by vm.tvMode.collectAsStateWithLifecycle()
    val irSet by vm.irSet.collectAsStateWithLifecycle()
    val target by vm.target.collectAsStateWithLifecycle()
    var showKeyboard by remember { mutableStateOf(false) }
    var showNumbers by remember { mutableStateOf(false) }
    val context = LocalContext.current

    val speech = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val text = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
            if (!text.isNullOrBlank()) vm.sendText(text)
        }
    }
    val startVoice = {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "pt-BR")
            .putExtra(RecognizerIntent.EXTRA_PROMPT, "Fale o que digitar no Fire TV")
        try {
            speech.launch(intent)
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(context, "Reconhecimento de voz indisponível neste celular", Toast.LENGTH_SHORT).show()
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Cabeçalho com o estado de cada aparelho
        Text(
            "Controle Unificado",
            color = Color.White,
            fontSize = 26.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatusChip(
                label = fire.deviceName ?: "Fire TV",
                detail = fireDetail(fire.status),
                dotColor = fireDot(fire.status),
                onClick = { if (fire.status == FireTvController.Status.CONECTADO) vm.ensureConnected() else onOpenSettings() },
                modifier = Modifier.weight(1f),
            )
            if (tvMode == RemoteViewModel.TvMode.IR) {
                val brand = IrCodes.sets.getOrNull(irSet)?.brand
                StatusChip(
                    label = "TV (IR)",
                    detail = when {
                        !vm.irAvailable -> "Sem emissor IR"
                        brand != null -> brand
                        else -> "Toque para configurar"
                    },
                    dotColor = if (vm.irAvailable && brand != null) OkGreen else Muted,
                    onClick = { if (brand == null) onOpenSettings() },
                    modifier = Modifier.weight(1f),
                )
            } else {
                StatusChip(
                    label = "TV Samsung",
                    detail = tvDetail(tv.status),
                    dotColor = tvDot(tv.status),
                    onClick = { if (tv.status == SamsungTvController.Status.CONECTADO) vm.ensureConnected() else onOpenSettings() },
                    modifier = Modifier.weight(1f),
                )
            }
        }

        Spacer(Modifier.height(20.dp))

        // Linha superior: energia e entrada (TV), voz, dormir e teclado (Fire TV)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            RemoteIconButton(
                Icons.Filled.PowerSettingsNew, "Ligar ou desligar a TV. Segure para desligar tudo",
                onClick = vm::tvPower, onLongClick = vm::powerOffAll, size = 56.dp, tint = OkGreen,
            )
            RemoteIconButton(Icons.Filled.Input, "Entrada da TV (source)", vm::tvSource, size = 56.dp)
            RemoteIconButton(Icons.Filled.Mic, "Falar para digitar no Fire TV", startVoice, size = 56.dp, brush = MicBrush)
            RemoteIconButton(Icons.Filled.Bedtime, "Fire TV dormir", vm::fireSleep, size = 56.dp)
            RemoteIconButton(Icons.Filled.Keyboard, "Teclado do Fire TV", { showKeyboard = true }, size = 56.dp)
        }

        Spacer(Modifier.height(20.dp))
        Text(
            "Setas, OK, voltar, início, menu e canais vão para:",
            color = Muted,
            fontSize = 12.sp,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(6.dp))
        TargetSelector(target, vm::setTarget)

        Spacer(Modifier.height(22.dp))
        DPad(onDir = vm::nav, onOk = vm::ok)
        Spacer(Modifier.height(22.dp))

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            RemoteIconButton(Icons.Filled.Undo, "Voltar", vm::back)
            RemoteIconButton(Icons.Filled.Home, "Início", vm::home)
            RemoteIconButton(Icons.Filled.Menu, "Menu", vm::menu)
        }
        Spacer(Modifier.height(16.dp))

        // Mídia: sempre Fire TV
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            RemoteIconButton(Icons.Filled.FastRewind, "Retroceder", vm::rewind, repeat = true)
            RemoteButton(vm::playPause, "Reproduzir ou pausar") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.PlayArrow, null, tint = Color.White, modifier = Modifier.size(22.dp))
                    Icon(Icons.Filled.Pause, null, tint = Color.White, modifier = Modifier.size(20.dp))
                }
            }
            RemoteIconButton(Icons.Filled.FastForward, "Avançar", vm::fastForward, repeat = true)
        }
        Spacer(Modifier.height(20.dp))

        // Volume (TV Samsung) | atalhos | Canais (destino escolhido)
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Rocker(
                label = "VOL",
                upIcon = Icons.Filled.Add, downIcon = Icons.Filled.Remove,
                upDescription = "Aumentar volume", downDescription = "Diminuir volume",
                onUp = vm::volumeUp, onDown = vm::volumeDown,
                accent = SamsungColor,
            )
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                RemoteIconButton(Icons.Filled.VolumeOff, "Mudo", vm::mute, size = 52.dp)
                RemoteIconButton(Icons.Filled.Dialpad, "Teclado numérico", { showNumbers = true }, size = 52.dp)
                RemoteIconButton(Icons.Filled.Settings, "Configurações do Fire TV", vm::fireSettings, size = 52.dp)
            }
            Rocker(
                label = "CH",
                upIcon = Icons.Filled.KeyboardArrowUp, downIcon = Icons.Filled.KeyboardArrowDown,
                upDescription = "Próximo canal", downDescription = "Canal anterior",
                onUp = vm::channelUp, onDown = vm::channelDown,
            )
        }
        Spacer(Modifier.height(24.dp))
    }

    if (showKeyboard) KeyboardDialog(vm, onDismiss = { showKeyboard = false })
    if (showNumbers) NumbersDialog(onNumber = vm::number, onDismiss = { showNumbers = false })
}

@Composable
private fun KeyboardDialog(vm: RemoteViewModel, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf("") }
    val send = {
        if (text.isNotBlank()) vm.sendText(text)
        text = ""
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Digitar no Fire TV") },
        text = {
            Column {
                Text(
                    "Abra um campo de texto no Fire TV (ex.: busca) e envie. Acentos são removidos.",
                    color = Muted, fontSize = 13.sp,
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    singleLine = true,
                    placeholder = { Text("Texto") },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { send() }),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(12.dp))
                OutlinedButton(onClick = vm::backspace) {
                    Icon(Icons.Filled.Backspace, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Apagar na TV")
                }
            }
        },
        confirmButton = { TextButton(onClick = { send() }) { Text("Enviar") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Fechar") } },
    )
}

@Composable
private fun NumbersDialog(onNumber: (Int) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Números") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                listOf(listOf(1, 2, 3), listOf(4, 5, 6), listOf(7, 8, 9), listOf(0)).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        row.forEach { n ->
                            RemoteButton({ onNumber(n) }, "Número $n", size = 60.dp) {
                                Text("$n", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Fechar") } },
    )
}

// ------------------------------------------------------------------ textos de status

fun fireDetail(s: FireTvController.Status) = when (s) {
    FireTvController.Status.CONECTADO -> "Conectado"
    FireTvController.Status.CONECTANDO -> "Conectando…"
    FireTvController.Status.AGUARDANDO_AUTORIZACAO -> "Autorize na TV"
    FireTvController.Status.AGUARDANDO_PIN -> "Digite o PIN"
    FireTvController.Status.ERRO -> "Sem conexão"
    FireTvController.Status.DESCONECTADO -> "Toque para configurar"
}

fun fireDot(s: FireTvController.Status) = when (s) {
    FireTvController.Status.CONECTADO -> OkGreen
    FireTvController.Status.CONECTANDO,
    FireTvController.Status.AGUARDANDO_AUTORIZACAO,
    FireTvController.Status.AGUARDANDO_PIN -> Accent
    FireTvController.Status.ERRO -> Color(0xFFE53935)
    FireTvController.Status.DESCONECTADO -> Muted
}

fun tvDetail(s: SamsungTvController.Status) = when (s) {
    SamsungTvController.Status.CONECTADO -> "Conectada"
    SamsungTvController.Status.CONECTANDO -> "Conectando…"
    SamsungTvController.Status.AGUARDANDO_AUTORIZACAO -> "Permita na TV"
    SamsungTvController.Status.ERRO -> "Sem conexão"
    SamsungTvController.Status.DESCONECTADO -> "Toque para configurar"
}

fun tvDot(s: SamsungTvController.Status) = when (s) {
    SamsungTvController.Status.CONECTADO -> OkGreen
    SamsungTvController.Status.CONECTANDO, SamsungTvController.Status.AGUARDANDO_AUTORIZACAO -> Accent
    SamsungTvController.Status.ERRO -> Color(0xFFE53935)
    SamsungTvController.Status.DESCONECTADO -> Muted
}
