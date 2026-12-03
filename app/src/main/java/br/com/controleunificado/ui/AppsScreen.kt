package br.com.controleunificado.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import br.com.controleunificado.RemoteViewModel
import br.com.controleunificado.firetv.FireTvController

private val tileColors = listOf(
    Color(0xFFE50914), Color(0xFF00A8E1), Color(0xFFFF0000), Color(0xFF113CCF),
    Color(0xFFF2552C), Color(0xFF7B2FF7), Color(0xFF1DB954), Color(0xFF0064FF),
)

@Composable
fun AppsScreen(vm: RemoteViewModel, onOpenSettings: () -> Unit) {
    val fire by vm.fireState.collectAsStateWithLifecycle()
    val apps by vm.apps.collectAsStateWithLifecycle()
    val loading by vm.appsLoading.collectAsStateWithLifecycle()
    val connected = fire.status == FireTvController.Status.CONECTADO

    LaunchedEffect(connected) {
        if (connected && apps.isEmpty()) vm.loadApps()
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Apps do Fire TV",
                color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
            )
            if (loading) {
                CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
            } else {
                IconButton(onClick = vm::loadApps, enabled = connected) {
                    Icon(Icons.Filled.Refresh, contentDescription = "Atualizar lista", tint = Color.White)
                }
            }
        }
        Spacer(Modifier.height(12.dp))

        if (!connected) {
            Text("Conecte o Fire TV para ver e abrir os apps instalados.", color = Muted)
            Spacer(Modifier.height(12.dp))
            Button(onClick = onOpenSettings) { Text("Ir para Ajustes") }
            return@Column
        }

        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(apps, key = { it.pkg }) { app ->
                val color = tileColors[(app.label.hashCode() and Int.MAX_VALUE) % tileColors.size]
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(Color(0xFF2C2C2C))
                        .clickable { vm.launchApp(app.pkg) }
                        .padding(14.dp),
                ) {
                    Box(
                        Modifier.size(40.dp).clip(CircleShape).background(color),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            app.label.take(1).uppercase(),
                            color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp,
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        app.label,
                        color = Color.White, fontWeight = FontWeight.SemiBold,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        app.pkg,
                        color = Muted, fontSize = 11.sp,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
