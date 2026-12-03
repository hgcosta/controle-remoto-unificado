package br.com.controleunificado

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SettingsRemote
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import br.com.controleunificado.ui.Accent
import br.com.controleunificado.ui.AppTheme
import br.com.controleunificado.ui.AppsScreen
import br.com.controleunificado.ui.Bg
import br.com.controleunificado.ui.RemoteScreen
import br.com.controleunificado.ui.SettingsScreen
import br.com.controleunificado.ui.TouchpadScreen

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { AppTheme { MainApp() } }
    }
}

private data class Tab(val label: String, val icon: ImageVector)

private val tabs = listOf(
    Tab("Controle", Icons.Filled.SettingsRemote),
    Tab("Touchpad", Icons.Filled.TouchApp),
    Tab("Apps", Icons.Filled.Apps),
    Tab("Ajustes", Icons.Filled.Settings),
)

@Composable
fun MainApp(vm: RemoteViewModel = viewModel()) {
    val context = LocalContext.current
    LaunchedEffect(Unit) {
        vm.events.collect { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.ensureConnected() }

    // Na primeira abertura, sem nada configurado, começa em Ajustes.
    var tab by rememberSaveable {
        mutableIntStateOf(if (vm.prefs.fireIp.isBlank() && vm.prefs.samsungIp.isBlank()) 3 else 0)
    }

    Scaffold(
        containerColor = Bg,
        bottomBar = {
            NavigationBar(containerColor = Color.Black) {
                tabs.forEachIndexed { i, t ->
                    NavigationBarItem(
                        selected = tab == i,
                        onClick = { tab = i },
                        icon = { Icon(t.icon, contentDescription = null) },
                        label = { Text(t.label) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = Accent,
                            selectedTextColor = Accent,
                            indicatorColor = Color(0xFF2C2C2C),
                            unselectedIconColor = Color.White,
                            unselectedTextColor = Color.White,
                        ),
                    )
                }
            }
        },
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            when (tab) {
                0 -> RemoteScreen(vm, onOpenSettings = { tab = 3 })
                1 -> TouchpadScreen(vm)
                2 -> AppsScreen(vm, onOpenSettings = { tab = 3 })
                else -> SettingsScreen(vm)
            }
        }
    }
}
