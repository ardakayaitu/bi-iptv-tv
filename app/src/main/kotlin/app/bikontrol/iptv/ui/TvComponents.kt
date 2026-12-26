package app.bikontrol.iptv.ui

import android.view.KeyEvent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TvFocusableSurface(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    shape: Shape = RoundedCornerShape(14.dp),
    containerColor: Color = BiColors.Surface,
    focusedContainerColor: Color = BiColors.SurfaceRaised,
    borderColor: Color = BiColors.Border,
    focusedBorderColor: Color = BiColors.Cyan,
    scaleOnFocus: Float = 1.03f,
    content: @Composable BoxScope.(focused: Boolean) -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    var longPressFired by remember { mutableStateOf(false) }
    var holdJob by remember { mutableStateOf<Job?>(null) }
    val scope = rememberCoroutineScope()
    val scale by animateFloatAsState(if (focused) scaleOnFocus else 1f, label = "tvScale")
    val interaction = remember { MutableInteractionSource() }

    DisposableEffect(Unit) {
        onDispose {
            holdJob?.cancel()
            holdJob = null
        }
    }

    val keyModifier = if (onLongClick != null) {
        Modifier.onPreviewKeyEvent { ev ->
            val code = ev.nativeKeyEvent.keyCode
            val isOk = code == KeyEvent.KEYCODE_DPAD_CENTER ||
                code == KeyEvent.KEYCODE_ENTER ||
                code == KeyEvent.KEYCODE_NUMPAD_ENTER
            if (!isOk) return@onPreviewKeyEvent false
            when (ev.nativeKeyEvent.action) {
                KeyEvent.ACTION_DOWN -> {
                    if (ev.nativeKeyEvent.repeatCount == 0) {
                        holdJob?.cancel()
                        longPressFired = false
                        holdJob = scope.launch {
                            delay(500L)
                            longPressFired = true
                            onLongClick()
                        }
                    }
                    true
                }
                KeyEvent.ACTION_UP -> {
                    holdJob?.cancel()
                    holdJob = null
                    if (longPressFired) {
                        longPressFired = false
                    } else {
                        onClick()
                    }
                    true
                }
                else -> false
            }
        }
    } else {
        Modifier
    }

    Box(
        modifier = modifier
            .scale(scale)
            .clip(shape)
            .background(if (focused) focusedContainerColor else containerColor, shape)
            .border(
                BorderStroke(
                    width = if (focused) 2.5.dp else 1.dp,
                    color = if (focused) focusedBorderColor else borderColor,
                ),
                shape = shape,
            )
            .onFocusChanged {
                focused = it.isFocused
                if (!it.isFocused) {
                    holdJob?.cancel()
                    holdJob = null
                    longPressFired = false
                }
            }
            .then(keyModifier)
            .combinedClickable(
                interactionSource = interaction,
                indication = null,
                onClick = {
                    if (!longPressFired) onClick()
                },
                onLongClick = onLongClick,
            ),
    ) {
        content(focused)
    }
}

@Composable
fun TvButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    active: Boolean = false,
    accent: Color = BiColors.Cyan,
    horizontalPadding: Dp = 14.dp,
    verticalPadding: Dp = 9.dp,
    leading: (@Composable () -> Unit)? = null,
) {
    TvFocusableSurface(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        containerColor = if (active) accent.copy(alpha = 0.22f) else BiColors.SurfaceRaised,
        focusedContainerColor = if (active) accent.copy(alpha = 0.36f) else Color(0xFF24324D),
        borderColor = if (active) accent.copy(alpha = 0.65f) else BiColors.Border,
        focusedBorderColor = accent,
        scaleOnFocus = 1.04f,
    ) { focused ->
        Row(
            modifier = Modifier.padding(horizontal = horizontalPadding, vertical = verticalPadding),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            leading?.invoke()
            Text(
                text = text,
                color = if (focused || active) Color.White else BiColors.TextPrimary,
                fontSize = 13.sp,
                fontWeight = if (active || focused) FontWeight.Bold else FontWeight.SemiBold,
                maxLines = 1,
            )
        }
    }
}

@Composable
fun TvBadge(
    text: String,
    bgColor: Color = Color(0xCC020617),
    textColor: Color = BiColors.Cyan,
) {
    Text(
        text = text,
        color = textColor,
        fontSize = 10.sp,
        fontWeight = FontWeight.Bold,
        modifier = Modifier
            .background(bgColor, RoundedCornerShape(6.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp),
    )
}
