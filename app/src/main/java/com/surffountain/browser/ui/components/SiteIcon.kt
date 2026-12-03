package com.surffountain.browser.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.surffountain.browser.data.cache.FaviconLinks
import com.surffountain.browser.data.cache.FaviconLoader

/** Where every [SiteIcon] gets its pictures. Provided once, at the top of the app. */
val LocalFaviconLoader = staticCompositionLocalOf<FaviconLoader?> { null }

/**
 * A site's real icon, wherever a site is shown: bookmarks, history, shortcuts,
 * tabs, downloads. It appears instantly if the icon is already known, is
 * fetched from the site if not, and until then (or if the site has none) shows
 * the site's first letter on a colour that is always the same for that site.
 */
@Composable
fun SiteIcon(
    url: String,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
    shape: Shape = CircleShape,
    containerColor: Color? = null,
    label: String? = null,
    letterColor: Color = Color.White
) {
    val host = remember(url) { FaviconLinks.hostOf(url) }
    val loader = LocalFaviconLoader.current
    val icon by produceState<ImageBitmap?>(loader?.peek(host)?.asImageBitmap(), host, loader) {
        if (value == null && loader != null && host.isNotBlank()) {
            value = loader.load(host)?.asImageBitmap()
        }
    }
    val letter = (label?.firstOrNull { it.isLetterOrDigit() } ?: host.firstOrNull() ?: '?').uppercaseChar()
    val fallback = remember(host) { Color(FaviconLinks.colorFor(host)) }
    val bitmap = icon
    val background = containerColor ?: if (bitmap != null) MaterialTheme.colorScheme.surfaceVariant else fallback

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.size(size).clip(shape).background(background).then(modifier)
    ) {
        if (bitmap != null) {
            Image(bitmap = bitmap, contentDescription = null, modifier = Modifier.size(size * 0.62f))
        } else {
            Text(
                text = letter.toString(),
                color = letterColor,
                fontSize = (size.value * 0.42f).sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}
