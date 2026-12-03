package br.com.controleunificado.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import br.com.controleunificado.RemoteViewModel
import br.com.controleunificado.RemoteViewModel.Target
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// ------------------------------------------------------------------ cores e tema

val Bg = Color(0xFF1E1E1E)
val Btn = Color(0xFF3A3A3A)
val BtnPressed = Color(0xFF5C5C5C)
val Accent = Color(0xFFE8A23A)
val FireColor = Color(0xFFFF9900)
val SamsungColor = Color(0xFF4A90E2)
val OkGreen = Color(0xFF4CAF50)
val Muted = Color(0xFF9E9E9E)

@Composable
fun AppTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Accent,
            onPrimary = Color.Black,
            background = Bg,
            surface = Color(0xFF2A2A2A),
            surfaceVariant = Color(0xFF2E2E2E),
            onSurface = Color.White,
        ),
        content = content,
    )
}

// ------------------------------------------------------------------ botão do controle

/**
 * Botão com vibração ao tocar.
 *  - [repeat]: segurar repete o comando (setas, volume).
 *  - [onLongClick]: ação alternativa ao segurar (o toque simples dispara ao soltar).
 */
@Composable
fun RemoteButton(
    onClick: () -> Unit,
    description: String,
    modifier: Modifier = Modifier,
    size: Dp? = 60.dp,
    shape: Shape = CircleShape,
    background: Color = Btn,
    brush: Brush? = null,
    repeat: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val click by rememberUpdatedState(onClick)
    val longClick by rememberUpdatedState(onLongClick)
    var pressed by remember { mutableStateOf(false) }

    val base = modifier
        .then(if (size != null) Modifier.size(size) else Modifier)
        .clip(shape)
        .then(
            if (brush != null) Modifier.background(brush) else Modifier.background(if (pressed) BtnPressed else background),
        )
        .then(if (pressed && brush != null) Modifier.background(Color.White.copy(alpha = 0.18f)) else Modifier)
        .semantics {
            this.contentDescription = description
            this.role = Role.Button
            this.onClick(label = null, action = { click(); true })
        }
        .pointerInput(repeat) {
            coroutineScope {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false).consume()
                    pressed = true
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    var longFired = false
                    val hasLong = longClick != null
                    val job = launch {
                        if (hasLong) {
                            delay(600)
                            longFired = true
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            longClick?.invoke()
                        } else {
                            click()
                            if (repeat) {
                                delay(380)
                                while (true) {
                                    click()
                                    delay(120)
                                }
                            }
                        }
                    }
                    val up = waitForUpOrCancellation()
                    job.cancel()
                    if (hasLong && !longFired && up != null) click()
                    pressed = false
                }
            }
        }

    Box(base, contentAlignment = Alignment.Center, content = content)
}

@Composable
fun RemoteIconButton(
    icon: ImageVector,
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 60.dp,
    tint: Color = Color.White,
    brush: Brush? = null,
    repeat: Boolean = false,
    onLongClick: (() -> Unit)? = null,
) {
    RemoteButton(
        onClick = onClick,
        description = description,
        modifier = modifier,
        size = size,
        brush = brush,
        repeat = repeat,
        onLongClick = onLongClick,
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(size * 0.45f))
    }
}

// ------------------------------------------------------------------ direcional

@Composable
fun DPad(
    onDir: (RemoteViewModel.Dir) -> Unit,
    onOk: () -> Unit,
    modifier: Modifier = Modifier,
    diameter: Dp = 250.dp,
) {
    Box(
        modifier.size(diameter).clip(CircleShape).background(Btn),
        contentAlignment = Alignment.Center,
    ) {
        val arrow = diameter * 0.30f
        val iconSize = 40.dp
        RemoteButton({ onDir(RemoteViewModel.Dir.UP) }, "Para cima", Modifier.align(Alignment.TopCenter), size = arrow, background = Color.Transparent, repeat = true) {
            Icon(Icons.Filled.KeyboardArrowUp, null, tint = Color.White, modifier = Modifier.size(iconSize))
        }
        RemoteButton({ onDir(RemoteViewModel.Dir.DOWN) }, "Para baixo", Modifier.align(Alignment.BottomCenter), size = arrow, background = Color.Transparent, repeat = true) {
            Icon(Icons.Filled.KeyboardArrowDown, null, tint = Color.White, modifier = Modifier.size(iconSize))
        }
        RemoteButton({ onDir(RemoteViewModel.Dir.LEFT) }, "Para a esquerda", Modifier.align(Alignment.CenterStart), size = arrow, background = Color.Transparent, repeat = true) {
            Icon(Icons.Filled.KeyboardArrowLeft, null, tint = Color.White, modifier = Modifier.size(iconSize))
        }
        RemoteButton({ onDir(RemoteViewModel.Dir.RIGHT) }, "Para a direita", Modifier.align(Alignment.CenterEnd), size = arrow, background = Color.Transparent, repeat = true) {
            Icon(Icons.Filled.KeyboardArrowRight, null, tint = Color.White, modifier = Modifier.size(iconSize))
        }
        RemoteButton(onOk, "OK", size = diameter * 0.42f, background = Color(0xFF555555)) {
            Text("OK", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

// ------------------------------------------------------------------ rocker (volume / canal)

@Composable
fun Rocker(
    label: String,
    upIcon: ImageVector,
    downIcon: ImageVector,
    upDescription: String,
    downDescription: String,
    onUp: () -> Unit,
    onDown: () -> Unit,
    modifier: Modifier = Modifier,
    accent: Color = Color.White,
) {
    val pill = RoundedCornerShape(34.dp)
    Column(
        modifier.width(68.dp).clip(pill).background(Btn),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        RemoteButton(onUp, upDescription, Modifier.size(68.dp, 76.dp), size = null, shape = pill, repeat = true) {
            Icon(upIcon, null, tint = Color.White, modifier = Modifier.size(30.dp))
        }
        Text(label, color = accent, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        RemoteButton(onDown, downDescription, Modifier.size(68.dp, 76.dp), size = null, shape = pill, repeat = true) {
            Icon(downIcon, null, tint = Color.White, modifier = Modifier.size(30.dp))
        }
    }
}

// ------------------------------------------------------------------ seletor de destino

@Composable
fun TargetSelector(target: Target, onChange: (Target) -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Btn).padding(4.dp),
    ) {
        listOf(Target.FIRE_TV to "Fire TV", Target.SAMSUNG to "TV Samsung").forEach { (t, label) ->
            val selected = t == target
            val color = if (t == Target.FIRE_TV) FireColor else SamsungColor
            Box(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(20.dp))
                    .background(if (selected) color else Color.Transparent)
                    .clickable { onChange(t) }
                    .semantics { this.contentDescription = "Navegar no $label" }
                    .padding(vertical = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label,
                    color = if (selected) Color.Black else Color.White,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

// ------------------------------------------------------------------ status

@Composable
fun StatusChip(
    label: String,
    detail: String,
    dotColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xFF2C2C2C))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(dotColor))
        Column {
            Text(label, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Text(detail, color = Muted, fontSize = 11.sp, maxLines = 1)
        }
        Spacer(Modifier.width(2.dp))
    }
}
