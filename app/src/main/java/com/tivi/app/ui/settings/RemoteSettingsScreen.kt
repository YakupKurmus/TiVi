package com.tivi.app.ui.settings

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tivi.app.data.model.DefaultRemoteMappings
import com.tivi.app.data.model.RemoteAction
import com.tivi.app.data.model.RemoteButton
import com.tivi.app.data.model.RemoteContext
import com.tivi.app.ui.components.TvActionButton
import com.tivi.app.ui.components.TvGlassPillItem
import com.tivi.app.ui.theme.TiViColors

@Composable
fun RemoteSettingsPanel(
    remoteMappings: Map<RemoteContext, Map<RemoteButton, RemoteAction>>,
    onUpdateBinding: (RemoteContext, RemoteButton, RemoteAction) -> Unit,
    onResetContext: (RemoteContext) -> Unit
) {
    var activeContext by remember { mutableStateOf(RemoteContext.PLAYER) }
    val bindings = remoteMappings[activeContext] ?: DefaultRemoteMappings.defaultsFor(activeContext)
    val actions = DefaultRemoteMappings.availableActions

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "Fernbedienung",
                    color = TiViColors.TextPrimary,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "Drücke OK auf einer Zeile, um die Tastenaktion zu wechseln",
                    color = TiViColors.TextMuted,
                    fontSize = 13.sp
                )
            }
            TvActionButton(
                text = "Standard",
                onClick = { onResetContext(activeContext) }
            )
        }

        // Context switcher pills (Player / TV-Guide / Allgemein)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            RemoteContext.entries.forEach { ctx ->
                TvGlassPillItem(
                    text = ctx.label,
                    selected = ctx == activeContext,
                    onClick = { activeContext = ctx },
                    shape = CircleShape
                )
            }
        }

        // Remappable button rows in Apple TV frosted-glass style
        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(vertical = 4.dp)
        ) {
            items(RemoteButton.entries, key = { "${activeContext.name}_${it.name}" }) { btn ->
                val currentAction = bindings[btn] ?: RemoteAction.NONE
                RemoteBindingRow(
                    button = btn,
                    action = currentAction,
                    onCycleAction = {
                        val idx = actions.indexOf(currentAction)
                        val next = actions[(idx + 1) % actions.size]
                        onUpdateBinding(activeContext, btn, next)
                    }
                )
            }
        }

        Spacer(Modifier.height(2.dp))
        Text(
            text = "OK Ändern  •  Speichert automatisch in DataStore",
            color = TiViColors.TextMuted,
            fontSize = 12.sp
        )
    }
}

@Composable
private fun RemoteBindingRow(
    button: RemoteButton,
    action: RemoteAction,
    onCycleAction: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val bg by animateColorAsState(
        if (focused) TiViColors.FocusWhite else Color(0x3D262630),
        tween(130),
        label = "remBg"
    )
    val fg = if (focused) TiViColors.FocusDarkText else TiViColors.TextPrimary
    val sub = if (focused) Color(0xFF3E3E48) else TiViColors.TextSecondary

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .shadow(if (focused) 12.dp else 0.dp, RoundedCornerShape(14.dp))
            .clip(RoundedCornerShape(14.dp))
            .background(bg)
            .border(
                width = if (focused) 0.dp else 1.dp,
                color = TiViColors.GlassBorder,
                shape = RoundedCornerShape(14.dp)
            )
            .onFocusChanged { focused = it.isFocused }
            .focusable()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onCycleAction
            )
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .width(46.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (focused) Color(0x1A000000) else Color(0x26FFFFFF))
                    .padding(vertical = 4.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = button.badge,
                    color = if (button == RemoteButton.COLOR_RED && !focused) Color(0xFFFF453A) else fg,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(Modifier.width(14.dp))
            Text(
                text = button.label,
                color = fg,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
        Text(
            text = action.label,
            color = sub,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium
        )
    }
}
