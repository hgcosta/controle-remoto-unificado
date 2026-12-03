package br.com.controleunificado.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import br.com.controleunificado.RemoteViewModel
import br.com.controleunificado.net.NetworkScanner

@Composable
fun SettingsScreen(vm: RemoteViewModel) {
    val fire by vm.fireState.collectAsStateWithLifecycle()
    val tv by vm.tvState.collectAsStateWithLifecycle()
    val scanning by vm.scanning.collectAsStateWithLifecycle()
    val results by vm.scanResults.collectAsStateWithLifecycle()
    val savedMac by vm.tvMac.collectAsStateWithLifecycle()

    var fireIp by rememberSaveable { mutableStateOf(vm.prefs.fireIp) }
    var tvIp by rememberSaveable { mutableStateOf(vm.prefs.samsungIp) }
    var tvMac by rememberSaveable { mutableStateOf(vm.prefs.samsungMac) }
    LaunchedEffect(savedMac) {
        if (savedMac.isNotBlank()) {
            tvMac = savedMac
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("Ajustes", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold)

        // ---------------------------------------------------------- busca na rede
        Section(title = "Encontrar aparelhos", color = Accent) {
            Text(
                "O celular precisa estar no mesmo Wi-Fi. A TV aparece só se estiver ligada; " +
                    "o Fire TV aparece depois de ativar a Depuração ADB.",
                color = Muted, fontSize = 13.sp,
            )
            Spacer(Modifier.height(10.dp))
            Button(onClick = vm::scan, enabled = !scanning) {
                if (scanning) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = Color.Black)
                } else {
                    Icon(Icons.Filled.Search, null, modifier = Modifier.size(18.dp))
                }
                Spacer(Modifier.width(8.dp))
                Text(if (scanning) "Procurando…" else "Procurar na rede")
            }
            results.forEach { f ->
                val isFire = f.type == NetworkScanner.Type.FIRE_TV
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF333333))
                        .clickable { if (isFire) { fireIp = f.ip } else { tvIp = f.ip } }
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(10.dp).clip(CircleShape).background(if (isFire) FireColor else SamsungColor))
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(f.name, color = Color.White, fontWeight = FontWeight.SemiBold)
                        Text(f.ip, color = Muted, fontSize = 12.sp)
                    }
                    Text("Usar", color = Accent, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        // ---------------------------------------------------------- Fire TV
        Section(title = "Fire TV Stick", color = FireColor) {
            Steps(
                "Como ativar (uma vez só)",
                listOf(
                    "No Fire TV: Configurações › Meu Fire TV › Sobre.",
                    "Clique 7 vezes no nome do aparelho até aparecer \"Você agora é um desenvolvedor\".",
                    "Volte em Meu Fire TV › Opções do desenvolvedor e ative \"Depuração ADB\".",
                    "Veja o IP em Meu Fire TV › Sobre › Rede (ex.: 192.168.100.9).",
                    "Digite o IP abaixo e toque em Conectar. Na TV, marque \"Sempre permitir deste computador\" e toque em OK.",
                ),
            )
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = fireIp,
                onValueChange = { fireIp = it.trim() },
                label = { Text("IP do Fire TV") },
                placeholder = { Text("192.168.100.9") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Button(
                    onClick = { vm.connectFire(fireIp) },
                    enabled = fireIp.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(containerColor = FireColor),
                ) { Text("Conectar / Parear") }
                Spacer(Modifier.width(8.dp))
                TextButton(onClick = vm::disconnectFire) { Text("Desconectar") }
            }
            StatusLine(
                dot = fireDot(fire.status),
                text = listOfNotNull(
                    fireDetail(fire.status) + (fire.deviceName?.let { " · $it" } ?: ""),
                    fire.message,
                ).joinToString("\n"),
            )
        }

        // ---------------------------------------------------------- Samsung
        Section(title = "TV Samsung", color = SamsungColor) {
            Steps(
                "Como parear",
                listOf(
                    "Ligue a TV e deixe-a no mesmo Wi-Fi do celular.",
                    "Veja o IP em Configurações › Geral › Rede › Status da rede › Configurações de IP.",
                    "Toque em Parear: na TV aparece um aviso pedindo acesso — escolha \"Permitir\".",
                    "Para ligar a TV pelo app, ative em Configurações › Geral › Rede › Configurações especialista › \"Ligar com celular\" (Power On with Mobile).",
                ),
            )
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = tvIp,
                onValueChange = { tvIp = it.trim() },
                label = { Text("IP da TV") },
                placeholder = { Text("192.168.100.5") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = tvMac,
                onValueChange = { tvMac = it.trim() },
                label = { Text("MAC da TV (preenchido ao parear)") },
                placeholder = { Text("AA:BB:CC:DD:EE:FF") },
                supportingText = { Text("Usado para ligar a TV. Se ela estiver no cabo de rede, use o MAC do cabo.") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Button(
                    onClick = { vm.pairTv(tvIp, tvMac) },
                    enabled = tvIp.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(containerColor = SamsungColor),
                ) { Text("Parear com a TV") }
                Spacer(Modifier.width(8.dp))
                TextButton(onClick = vm::forgetTv) { Text("Esquecer") }
            }
            if (tvMac.isNotBlank() && tvMac != savedMac) {
                TextButton(onClick = { vm.saveMac(tvMac) }) { Text("Salvar MAC") }
            }
            StatusLine(
                dot = tvDot(tv.status),
                text = listOfNotNull(tvDetail(tv.status), tv.message).joinToString("\n"),
            )
        }

        Section(title = "Como os botões funcionam", color = Color.White) {
            Text(
                "• Energia, entrada, volume e mudo vão sempre para a TV Samsung. Segure a energia para desligar TV e Fire TV juntos.\n" +
                    "• Voltar/avançar, play/pause, dormir, teclado, voz e apps vão sempre para o Fire TV.\n" +
                    "• Setas, OK, voltar, início, menu, canais e números vão para o aparelho escolhido no seletor da tela Controle.",
                color = Muted, fontSize = 13.sp,
            )
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun Section(title: String, color: Color, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(Color(0xFF2A2A2A))
            .padding(16.dp),
    ) {
        Text(title, color = color, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        content()
    }
}

@Composable
private fun Steps(title: String, steps: List<String>) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().clickable { expanded = !expanded }.padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, color = Color.White, modifier = Modifier.weight(1f))
        Icon(if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, null, tint = Color.White)
    }
    if (expanded) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            steps.forEachIndexed { i, s ->
                Text("${i + 1}. $s", color = Muted, fontSize = 13.sp)
            }
        }
    }
}

@Composable
private fun StatusLine(dot: Color, text: String) {
    Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.Top) {
        Box(Modifier.padding(top = 5.dp).size(10.dp).clip(CircleShape).background(dot))
        Spacer(Modifier.width(8.dp))
        Text(text, color = Color.White, fontSize = 13.sp)
    }
}
