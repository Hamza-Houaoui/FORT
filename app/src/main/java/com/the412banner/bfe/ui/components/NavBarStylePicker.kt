package com.the412banner.bfe.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.the412banner.bfe.ui.theme.BfeMotion
import com.the412banner.bfe.ui.theme.LocalReducedMotion
import com.the412banner.bfe.ui.theme.motionSpring
import com.the412banner.bfe.ui.theme.motionTween

/**
 * Interactive Navigation Bar style chooser (Settings → Appearance → Navigation bar).
 * Shows a live tappable preview bar on top + horizontal scrolling cards for all 6 [NavBarStyle] modes.
 */
@Composable
fun NavBarStylePicker(
    selected: NavBarStyle,
    onPick: (NavBarStyle) -> Unit,
    modifier: Modifier = Modifier,
) {
    var previewIndex by remember { mutableIntStateOf(0) }
    val demoItems = remember {
        listOf(
            NavBarItem(Icons.Filled.Home, "Home", onClick = { previewIndex = 0 }),
            NavBarItem(Icons.Filled.FolderOpen, "Files", onClick = { previewIndex = 1 }),
            NavBarItem(Icons.Filled.Add, "Add", onClick = { previewIndex = 2 }),
            NavBarItem(Icons.Filled.Settings, "Settings", onClick = { previewIndex = 3 }),
            NavBarItem(Icons.Filled.MoreVert, "More", onClick = { previewIndex = 4 }),
        )
    }

    Column(modifier = modifier.fillMaxWidth()) {
        // Live interactive preview bar — tap any icon right inside Settings to test the animation!
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.55f))
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f), RoundedCornerShape(18.dp))
                .padding(horizontal = 10.dp, vertical = 10.dp),
        ) {
            AnimatedGlassNavBar(
                items = demoItems,
                selectedIndex = previewIndex,
                style = selected,
                useHaze = false,
            )
        }
        Spacer(Modifier.height(10.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.horizontalScroll(rememberScrollState()),
        ) {
            NavBarStyle.entries.forEach { st ->
                NavBarStyleCard(
                    style = st,
                    selected = st == selected,
                    onClick = {
                        onPick(st)
                        // Nudge preview tab so the user immediately sees the new animation live
                        previewIndex = (previewIndex + 1) % demoItems.size
                    },
                )
            }
        }
    }
}

@Composable
private fun NavBarStyleCard(
    style: NavBarStyle,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val reduced = LocalReducedMotion.current
    val scale by animateFloatAsState(
        if (selected) 1.03f else 1f,
        motionSpring(reduced),
        label = "navCardScale",
    )
    val ring by animateColorAsState(
        if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
        motionTween(reduced, BfeMotion.SHORT),
        label = "navCardRing",
    )
    val bg by animateColorAsState(
        if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
        else MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.55f),
        motionTween(reduced, BfeMotion.SHORT),
        label = "navCardBg",
    )

    Column(
        modifier = Modifier
            .width(114.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(RoundedCornerShape(14.dp))
            .background(bg)
            .border(if (selected) 1.8.dp else 1.dp, ring, RoundedCornerShape(14.dp))
            .clickable(role = Role.RadioButton, onClick = onClick)
            .semantics {
                this.selected = selected
                contentDescription = "${style.label} navigation bar"
            }
            .padding(horizontal = 10.dp, vertical = 9.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = style.label,
                fontSize = 12.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (selected) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(16.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary),
                ) {
                    Icon(
                        Icons.Filled.Check,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(11.dp),
                    )
                }
            }
        }
        Spacer(Modifier.height(3.dp))
        Text(
            text = style.subtitle,
            fontSize = 10.sp,
            lineHeight = 13.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
