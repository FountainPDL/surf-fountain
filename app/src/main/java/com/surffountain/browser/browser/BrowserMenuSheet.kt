package com.surffountain.browser.browser

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.surffountain.browser.R
import com.surffountain.browser.ui.motion.SfMotion
import com.surffountain.browser.ui.motion.pressScale
import kotlinx.coroutines.delay

/** One tile in the browser menu. [soon] marks a feature that is not built yet. */
data class MenuEntry(
    val label: String,
    val icon: ImageVector,
    val enabled: Boolean = true,
    val soon: Boolean = false,
    val onClick: () -> Unit
)

/**
 * The overflow menu: a bottom sheet with a grid of large tiles instead of a
 * long dropdown list. The first row is Back / Forward / Home / Reload. Tiles
 * fade and rise in one after another and spring when pressed, which reads as
 * far smoother than a tall list popping open at once.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BrowserMenuSheet(entries: List<MenuEntry>, onDismiss: () -> Unit) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(4),
            contentPadding = PaddingValues(start = 8.dp, end = 8.dp, bottom = 24.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            itemsIndexed(entries) { index, entry ->
                MenuTile(entry = entry, index = index)
            }
        }
    }
}

@Composable
private fun MenuTile(entry: MenuEntry, index: Int) {
    val appear = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay((index * 14L).coerceAtMost(200L))
        appear.animateTo(1f, tween(220, easing = SfMotion.Emphasized))
    }
    val interaction = remember { MutableInteractionSource() }
    val baseAlpha = if (entry.enabled && !entry.soon) 1f else 0.5f
    val colors = MaterialTheme.colorScheme

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .graphicsLayer {
                alpha = appear.value * baseAlpha
                translationY = (1f - appear.value) * 24.dp.toPx()
            }
            .pressScale(interaction)
            .clip(RoundedCornerShape(16.dp))
            .clickable(
                interactionSource = interaction,
                indication = LocalIndication.current,
                enabled = entry.enabled,
                onClick = entry.onClick
            )
            .padding(vertical = 8.dp, horizontal = 2.dp)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(52.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(colors.surfaceVariant)
        ) {
            Icon(entry.icon, contentDescription = null, tint = colors.onSurfaceVariant)
            if (entry.soon) {
                Text(
                    text = stringResource(R.string.menu_soon),
                    fontSize = 8.sp,
                    color = colors.primary,
                    modifier = Modifier.align(Alignment.BottomEnd).padding(end = 4.dp, bottom = 2.dp)
                )
            }
        }
        Text(
            text = entry.label,
            style = MaterialTheme.typography.labelSmall,
            color = colors.onSurface,
            textAlign = TextAlign.Center,
            maxLines = 2,
            minLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 6.dp)
        )
    }
}
