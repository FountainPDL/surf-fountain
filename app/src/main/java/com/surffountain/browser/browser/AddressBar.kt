package com.surffountain.browser.browser

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.surffountain.browser.R

/**
 * The bottom toolbar. Back / Forward / Home / Reload live in the overflow
 * menu's top icon row (see BrowserScreen), so the bar itself is just: the
 * address field, bookmark star, tab count, menu.
 *
 * The field is focus-aware:
 *  - not focused: shows the current page URL (kept in sync with the page);
 *  - focused: selects the whole URL so typing replaces it, hides the other
 *    buttons so the field expands to the full width, and — crucially — never
 *    overwrites what is being typed when the page's URL changes underneath.
 */
@Composable
fun AddressBar(
    displayUrl: String,
    isSecure: Boolean,
    isLoading: Boolean,
    progress: Int,
    isBookmarked: Boolean,
    canBookmark: Boolean,
    tabCount: Int,
    shieldsEnabled: Boolean,
    blockedCount: Int,
    onSubmit: (String) -> Unit,
    onToggleBookmark: () -> Unit,
    onTabsClick: () -> Unit,
    onReloadOrStop: () -> Unit,
    onMenuClick: () -> Unit,
    onShieldsClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    var isFocused by remember { mutableStateOf(false) }

    Column(modifier = modifier) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(start = 8.dp, end = 4.dp, top = 4.dp, bottom = 4.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = colorScheme.surfaceVariant,
                modifier = Modifier.weight(1f).height(44.dp)
            ) {
                AddressField(
                    displayUrl = displayUrl,
                    isSecure = isSecure,
                    isFocused = isFocused,
                    isLoading = isLoading,
                    shieldsEnabled = shieldsEnabled,
                    blockedCount = blockedCount,
                    onFocusChange = { isFocused = it },
                    onSubmit = onSubmit,
                    onShieldsClick = onShieldsClick,
                    onReloadOrStop = onReloadOrStop
                )
            }

            // The side buttons slide away while typing so the field can grow,
            // and slide back afterwards, instead of popping in and out.
            AnimatedVisibility(
                visible = !isFocused,
                enter = fadeIn(tween(140)) + expandHorizontally(tween(200)),
                exit = fadeOut(tween(100)) + shrinkHorizontally(tween(200))
            ) {
              Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onToggleBookmark, enabled = canBookmark) {
                    Icon(
                        Icons.Filled.Star,
                        contentDescription = stringResource(
                            if (isBookmarked) R.string.action_remove_bookmark else R.string.action_add_bookmark
                        ),
                        tint = when {
                            isBookmarked -> colorScheme.primary
                            canBookmark -> colorScheme.onSurface.copy(alpha = 0.5f)
                            else -> colorScheme.onSurface.copy(alpha = 0.2f)
                        }
                    )
                }
                TabCountButton(count = tabCount, onClick = onTabsClick, tint = colorScheme.onSurface)
                IconButton(onClick = onMenuClick) {
                    Icon(
                        Icons.Filled.MoreVert,
                        contentDescription = stringResource(R.string.settings_title),
                        tint = colorScheme.onSurface
                    )
                }
              }
            }
        }

        // Eases between progress reports (which now arrive in coarse steps)
        // and fades out when the page is done, rather than snapping.
        val animatedProgress by animateFloatAsState(
            targetValue = progress.coerceIn(0, 100) / 100f,
            animationSpec = tween(200),
            label = "loadProgress"
        )
        AnimatedVisibility(
            visible = isLoading,
            enter = fadeIn(tween(100)),
            exit = fadeOut(tween(300))
        ) {
            LinearProgressIndicator(
                progress = { animatedProgress },
                modifier = Modifier.fillMaxWidth().height(2.dp),
                color = colorScheme.primary,
                trackColor = Color.Transparent
            )
        }
    }
}

@Composable
private fun TabCountButton(count: Int, onClick: () -> Unit, tint: Color) {
    IconButton(onClick = onClick) {
        Box(
            modifier = Modifier
                .size(24.dp)
                .border(1.5.dp, tint, RoundedCornerShape(6.dp)),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = if (count > 99) "99+" else count.toString(),
                style = MaterialTheme.typography.labelSmall,
                color = tint
            )
        }
    }
}

@Composable
private fun AddressField(
    displayUrl: String,
    isSecure: Boolean,
    isFocused: Boolean,
    isLoading: Boolean,
    shieldsEnabled: Boolean,
    blockedCount: Int,
    onFocusChange: (Boolean) -> Unit,
    onSubmit: (String) -> Unit,
    onShieldsClick: () -> Unit,
    onReloadOrStop: () -> Unit
) {
    var text by remember { mutableStateOf(TextFieldValue(displayUrl)) }
    val colorScheme = MaterialTheme.colorScheme
    val focusManager = LocalFocusManager.current
    val insecureWarning = displayUrl.isNotEmpty() && !isSecure

    // Back while typing just leaves the field (and brings the buttons back)
    // instead of also navigating the page.
    BackHandler(enabled = isFocused) { focusManager.clearFocus() }

    // Mirror the page's URL into the field only while the user is NOT
    // editing it. Keyed on isFocused too, so leaving the field without
    // submitting snaps it back to the real URL.
    LaunchedEffect(displayUrl, isFocused) {
        if (!isFocused) text = TextFieldValue(displayUrl)
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().padding(start = 10.dp, end = 4.dp)
    ) {
        if (!isFocused) {
            ShieldsBadge(blockedCount = blockedCount, enabled = shieldsEnabled, onClick = onShieldsClick)
            Box(modifier = Modifier.width(8.dp))
        }
        Box(modifier = Modifier.weight(1f)) {
            if (text.text.isEmpty()) {
                Text(
                    text = stringResource(R.string.address_bar_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                )
            }
            BasicTextField(
                value = text,
                onValueChange = { text = it },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium.copy(
                    color = if (insecureWarning && !isFocused) colorScheme.error else colorScheme.onSurface
                ),
                cursorBrush = SolidColor(colorScheme.primary),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go, keyboardType = KeyboardType.Uri),
                keyboardActions = KeyboardActions(onGo = {
                    onSubmit(text.text)
                    focusManager.clearFocus()
                }),
                modifier = Modifier
                    .fillMaxWidth()
                    .onFocusChanged { state ->
                        onFocusChange(state.isFocused)
                        if (state.isFocused) {
                            text = text.copy(selection = TextRange(0, text.text.length))
                        }
                    }
            )
        }
        if (isFocused) {
            if (text.text.isNotEmpty()) {
                IconButton(onClick = { text = TextFieldValue("") }, modifier = Modifier.size(36.dp)) {
                    Icon(
                        Icons.Filled.Close,
                        contentDescription = stringResource(R.string.action_clear),
                        tint = colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        } else {
            IconButton(onClick = onReloadOrStop, modifier = Modifier.size(36.dp)) {
                Icon(
                    if (isLoading) Icons.Filled.Close else Icons.Filled.Refresh,
                    contentDescription = stringResource(if (isLoading) R.string.action_stop else R.string.action_reload),
                    tint = colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

/**
 * A count badge rather than a generic padlock: tap it to see (and toggle)
 * Shields for this site. Shows the blocked-on-this-page count once anything
 * has been blocked, a plain dot before that. Deliberately not a literal
 * shield glyph — that icon is not in material-icons-core.
 */
@Composable
private fun ShieldsBadge(blockedCount: Int, enabled: Boolean, onClick: () -> Unit) {
    val tint = if (enabled) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
    }
    Box(
        modifier = Modifier
            .size(26.dp)
            .clip(CircleShape)
            .background(tint.copy(alpha = 0.15f))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        if (blockedCount > 0) {
            Text(
                text = if (blockedCount > 99) "99+" else blockedCount.toString(),
                style = MaterialTheme.typography.labelSmall,
                color = tint,
                fontSize = 9.sp
            )
        } else {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(tint)
            )
        }
    }
}
