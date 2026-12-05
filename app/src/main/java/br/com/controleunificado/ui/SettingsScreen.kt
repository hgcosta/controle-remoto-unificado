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
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.PowerSettingsNew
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import br.com.controleunificado.RemoteViewModel
import br.com.controleunificado.firetv.FireTvController
import br.com.controleunificado.ir.IrCodes
import br.com.controleunificado.ir.TvKey
import br.com.controleunificado.net.NetworkScanner
import br.com.controleunificado.samsung.SamsungTvController

@Composable
fun SettingsScreen(vm: RemoteViewModel) {
    val fire by vm.fireState.collectAsStateWithLifecycle()
    val tv by vm.tvState.collectAsStateWithLifecycle()
    val scanning by vm.scanning.collectAsStateWithLifecycle()
    val results by vm.scanResults.collectAsStateWithLifecycle()
    val savedMac by vm.tvMac.collectAsStateWithLifecycle()
    val tvMode by vm.tvMode.collectAsStateWithLifecycle()
    val irSet by vm.irSet.collectAsStateWithLifecycle()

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
                "O celular precisa estar no mesmo Wi-Fi. A TV e o Fire TV aparecem só se estiverem ligados.",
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
                "Como conectar",
                listOf(
                    "Ligue o Fire TV e deixe-o no mesmo Wi-Fi do celular.",
                    "Toque em Procurar na rede (ou digite o IP: Configurações › Meu Fire TV › Sobre › Rede).",
                    "Toque em Conectar / Parear: aparece um PIN de 4 dígitos na TV.",
                    "Digite o PIN aqui e toque em Confirmar. Pronto — não precisa ativar nada no Fire TV.",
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
            if (fire.status == FireTvController.Status.AGUARDANDO_PIN) {
                var pin by rememberSaveable { mutableStateOf("") }
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = pin,
                        onValueChange = { v -> pin = v.filter { it.isDigit() }.take(8) },
                        label = { Text("PIN da TV") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = { vm.verifyFirePin(pin) },
                        enabled = pin.length >= 4,
                        colors = ButtonDefaults.buttonColors(containerColor = FireColor),
                    ) { Text("Confirmar") }
                }
            }
            StatusLine(
                dot = fireDot(fire.status),
                text = listOfNotNull(
                    fireDetail(fire.status) + (fire.deviceName?.let { " · $it" } ?: ""),
                    fire.message,
                ).joinToString("\n"),
            )
        }

        // ---------------------------------------------------------- TV
        Section(title = "TV", color = SamsungColor) {
            ModeSelector(tvMode, vm::setTvMode)
            Spacer(Modifier.height(12.dp))
            if (tvMode == RemoteViewModel.TvMode.IR) {
                IrSetup(vm, irSet)
            } else {
                SamsungSetup(vm, tv, savedMac, tvIp, { tvIp = it }, tvMac, { tvMac = it })
            }
        }

        Section(title = "Como os botões funcionam", color = Color.White) {
            Text(
                "• Energia, entrada, volume e mudo vão sempre para a TV (por infravermelho ou Wi-Fi, conforme o modo acima). Segure a energia para desligar TV e Fire TV juntos.\n" +
                    "• Voltar/avançar, play/pause, dormir, teclado, voz e apps vão sempre para o Fire TV.\n" +
                    "• Setas, OK, voltar, início, menu, canais e números vão para o aparelho escolhido no seletor da tela Controle.",
                color = Muted, fontSize = 13.sp,
            )
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun ModeSelector(mode: RemoteViewModel.TvMode, onChange: (RemoteViewModel.TvMode) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Color(0xFF333333)).padding(4.dp),
    ) {
        listOf(
            RemoteViewModel.TvMode.IR to "Infravermelho",
            RemoteViewModel.TvMode.WIFI to "Wi-Fi (Samsung)",
        ).forEach { (m, label) ->
            val selected = m == mode
            Box(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(20.dp))
                    .background(if (selected) SamsungColor else Color.Transparent)
                    .clickable { onChange(m) }
                    .padding(vertical = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(label, color = if (selected) Color.Black else Color.White, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

/** Assistente estilo "aponte o controle e toque": testa cada jogo de códigos até a TV responder. */
@Composable
private fun IrSetup(vm: RemoteViewModel, irSet: Int) {
    if (!vm.irAvailable) {
        Text(
            "Este celular não tem emissor infravermelho, então não consegue controlar a TV por IR. " +
                "Use o modo Wi-Fi (TVs Samsung) ou o volume pelo Fire TV.",
            color = Muted, fontSize = 13.sp,
        )
        return
    }
    val sets = IrCodes.sets
    var testing by rememberSaveable { mutableStateOf(false) }
    var index by rememberSaveable { mutableIntStateOf(0) }

    val saved = sets.getOrNull(irSet)
    Text(
        if (saved != null) "Controle salvo: ${saved.brand}" else "Nenhum controle configurado.",
        color = Color.White,
    )
    Spacer(Modifier.height(8.dp))

    if (!testing) {
        Button(
            onClick = { index = if (irSet in sets.indices) irSet else 0; testing = true },
            colors = ButtonDefaults.buttonColors(containerColor = SamsungColor),
        ) { Text(if (saved != null) "Configurar de novo" else "Configurar controle IR") }
        return
    }

    Text(
        "Aponte o celular para a TV e toque no botão. Veja se a TV respondeu.",
        color = Color.White, fontSize = 15.sp, textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth(),
    )
    Spacer(Modifier.height(6.dp))
    Text(
        "Configuração ${index + 1}/${sets.size} · ${sets[index].brand}",
        color = SamsungColor, fontSize = 14.sp, textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth(),
    )
    Spacer(Modifier.height(16.dp))
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        RoundAction(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Anterior", Modifier.weight(1f)) {
            index = (index - 1 + sets.size) % sets.size
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                Modifier
                    .size(110.dp)
                    .clip(CircleShape)
                    .background(OkGreen)
                    .clickable { vm.irTest(index, TvKey.POWER) },
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Filled.PowerSettingsNew, "Testar liga/desliga", tint = Color.White, modifier = Modifier.size(52.dp))
            }
            Spacer(Modifier.height(6.dp))
            Text("Liga/Desliga", color = Color.White)
        }
        RoundAction(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Próxima", Modifier.weight(1f)) {
            index = (index + 1) % sets.size
        }
    }
    Spacer(Modifier.height(10.dp))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
        TextButton(onClick = { vm.irTest(index, TvKey.VOL_DOWN) }) { Text("Testar volume −") }
        TextButton(onClick = { vm.irTest(index, TvKey.VOL_UP) }) { Text("Testar volume +") }
    }
    Spacer(Modifier.height(6.dp))
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        TextButton(onClick = { testing = false }) { Text("Cancelar") }
        Spacer(Modifier.weight(1f))
        Button(
            onClick = { vm.irSelect(index); testing = false },
            colors = ButtonDefaults.buttonColors(containerColor = OkGreen),
        ) { Text("A TV respondeu") }
    }
    Text(
        "Se nenhuma configuração funcionar, sua marca ainda não está na lista. Marcas disponíveis: " +
            sets.joinToString { it.brand } + ".",
        color = Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp),
    )
}

@Composable
private fun RoundAction(icon: ImageVector, description: String, modifier: Modifier, onClick: () -> Unit) {
    Box(modifier, contentAlignment = Alignment.Center) {
        Box(
            Modifier.size(52.dp).clip(CircleShape).background(Color(0xFF333333)).clickable(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, description, tint = Color.White)
        }
    }
}

@Composable
private fun SamsungSetup(
    vm: RemoteViewModel,
    tv: SamsungTvController.State,
    savedMac: String,
    tvIp: String,
    onTvIp: (String) -> Unit,
    tvMac: String,
    onTvMac: (String) -> Unit,
) {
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
        onValueChange = { onTvIp(it.trim()) },
        label = { Text("IP da TV") },
        placeholder = { Text("192.168.100.5") },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
        modifier = Modifier.fillMaxWidth(),
    )
    Spacer(Modifier.height(8.dp))
    OutlinedTextField(
        value = tvMac,
        onValueChange = { onTvMac(it.trim()) },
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
