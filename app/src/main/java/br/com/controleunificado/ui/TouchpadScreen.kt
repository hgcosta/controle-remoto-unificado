package br.com.controleunificado.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Undo
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import br.com.controleunificado.RemoteViewModel
import kotlin.math.abs
import kotlin.math.sign

@Composable
fun TouchpadScreen(vm: RemoteViewModel) {
    val target by vm.target.collectAsStateWithLifecycle()
    val haptic = LocalHapticFeedback.current

    Column(Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 12.dp)) {
        Text("Touchpad", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(12.dp))
        TargetSelector(target, vm::setTarget)
        Spacer(Modifier.height(16.dp))

        Box(
            Modifier
                .fillMaxWidth()
                .weight(1f)
                .clip(RoundedCornerShape(28.dp))
                .background(Color(0xFF2C2C2C))
                .pointerInput(Unit) {
                    detectTapGestures(onTap = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        vm.ok()
                    })
                }
                .pointerInput(Unit) {
                    val step = 64.dp.toPx()
                    var accX = 0f
                    var accY = 0f
                    detectDragGestures(
                        onDragStart = { accX = 0f; accY = 0f },
                        onDrag = { change, drag ->
                            change.consume()
                            accX += drag.x
                            accY += drag.y
                            while (abs(accX) >= step) {
                                vm.nav(if (accX > 0) RemoteViewModel.Dir.RIGHT else RemoteViewModel.Dir.LEFT)
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                accX -= step * sign(accX)
                                accY = 0f
                            }
                            while (abs(accY) >= step) {
                                vm.nav(if (accY > 0) RemoteViewModel.Dir.DOWN else RemoteViewModel.Dir.UP)
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                accY -= step * sign(accY)
                                accX = 0f
                            }
                        },
                    )
                },
            contentAlignment = Alignment.Center,
        ) {
            Text(
                "Deslize para navegar\nToque para OK",
                color = Muted,
                textAlign = TextAlign.Center,
                fontSize = 16.sp,
            )
        }

        Spacer(Modifier.height(16.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            RemoteIconButton(Icons.Filled.Undo, "Voltar", vm::back)
            RemoteIconButton(Icons.Filled.Home, "Início", vm::home)
            RemoteIconButton(Icons.Filled.PlayArrow, "Reproduzir ou pausar", vm::playPause)
            RemoteIconButton(Icons.Filled.Menu, "Menu", vm::menu)
        }
        Spacer(Modifier.height(8.dp))
    }
}
