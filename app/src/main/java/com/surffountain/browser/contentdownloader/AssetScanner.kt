package com.surffountain.browser.contentdownloader

import android.webkit.WebView
import org.json.JSONObject
import org.json.JSONTokener

/**
 * Finds every downloadable asset on the page currently loaded in a WebView
 * by running one self-contained script inside the page, then classifying
 * the URLs it returns on the Kotlin side.
 *
 * What it sees: <img>/srcset/<picture>, <video>/<audio>/<source>/<track>,
 * stylesheets, scripts, icons, iframes/embeds, links that point at a known
 * file type, social meta images, CSS background images, and — via the
 * Resource Timing API — whatever the page fetched dynamically (video
 * segments, playlists, fonts, XHR/fetch responses of a known file type).
 *
 * What it can NOT see (and the UI says so): data: and blob: URLs (counted,
 * not downloadable by the system downloader), canvas contents, and anything
 * the page streams through MediaSource with no stable URL.
 */
object AssetScanner {

    private const val MAX_ASSETS = 500

    private val SCRIPT = """
        (function () {
          var base = document.baseURI;
          var seen = {};
          var items = [];
          var skipped = 0;
          function add(raw, hint) {
            if (!raw) return;
            raw = String(raw).trim();
            if (!raw) return;
            if (/^(data|blob):/i.test(raw)) { skipped++; return; }
            if (/^(javascript|about|mailto|tel):/i.test(raw)) return;
            var abs;
            try { abs = new URL(raw, base).href; } catch (e) { return; }
            if (!/^https?:/i.test(abs)) return;
            if (seen[abs]) return;
            seen[abs] = 1;
            items.push({ u: abs, h: hint });
          }
          function addSrcset(v, hint) {
            if (!v) return;
            String(v).split(',').forEach(function (part) { add(part.trim().split(/\s+/)[0], hint); });
          }
          document.querySelectorAll('img').forEach(function (e) {
            add(e.currentSrc || e.src, 'image'); addSrcset(e.srcset, 'image'); add(e.getAttribute('data-src'), 'image');
          });
          document.querySelectorAll('picture source').forEach(function (e) { addSrcset(e.srcset, 'image'); });
          document.querySelectorAll('video').forEach(function (e) { add(e.currentSrc || e.src, 'video'); add(e.poster, 'image'); });
          document.querySelectorAll('audio').forEach(function (e) { add(e.currentSrc || e.src, 'audio'); });
          document.querySelectorAll('source').forEach(function (e) {
            var t = (e.type || '').toLowerCase();
            add(e.src, t.indexOf('audio') === 0 ? 'audio' : (t.indexOf('image') === 0 ? 'image' : 'video'));
          });
          document.querySelectorAll('track').forEach(function (e) { add(e.src, 'other'); });
          document.querySelectorAll('link[rel~="stylesheet"]').forEach(function (e) { add(e.href, 'css'); });
          document.querySelectorAll('link[rel*="icon"], link[rel="manifest"]').forEach(function (e) { add(e.href, 'other'); });
          document.querySelectorAll('script[src]').forEach(function (e) { add(e.src, 'script'); });
          document.querySelectorAll('iframe[src], embed[src], object[data]').forEach(function (e) { add(e.src || e.data, 'embed'); });
          document.querySelectorAll('a[href]').forEach(function (e) { add(e.href, 'link'); });
          document.querySelectorAll('meta[property="og:image"], meta[property="og:video"], meta[name="twitter:image"]').forEach(function (e) {
            add(e.content, e.getAttribute('property') === 'og:video' ? 'video' : 'image');
          });
          var all = document.querySelectorAll('*');
          var limit = Math.min(all.length, 3000);
          for (var i = 0; i < limit; i++) {
            var bg = getComputedStyle(all[i]).backgroundImage;
            if (bg && bg !== 'none') {
              var re = /url\(["']?([^"')]+)["']?\)/g;
              var m;
              while ((m = re.exec(bg)) !== null) add(m[1], 'image');
            }
          }
          try {
            performance.getEntriesByType('resource').forEach(function (r) { add(r.name, r.initiatorType); });
          } catch (e) {}
          return JSON.stringify({ items: items, skipped: skipped });
        })();
    """.trimIndent()

    /** Runs the scan; [onResult] is called on the main thread, with null if
     *  the page could not be scanned (for example it was mid-navigation). */
    fun scan(webView: WebView, onResult: (ScanResult?) -> Unit) {
        webView.evaluateJavascript(SCRIPT) { raw -> onResult(parse(raw)) }
    }

    private fun parse(raw: String?): ScanResult? {
        if (raw.isNullOrBlank() || raw == "null") return null
        return try {
            // evaluateJavascript hands back the script's string result as a
            // JSON string literal, so it has to be unwrapped once first.
            val json = JSONTokener(raw).nextValue() as? String ?: return null
            val root = JSONObject(json)
            val array = root.getJSONArray("items")
            val skipped = root.optInt("skipped", 0)
            val assets = LinkedHashMap<String, PageAsset>()
            for (i in 0 until array.length()) {
                val item = array.getJSONObject(i)
                val url = item.getString("u")
                val hint = item.optString("h", "")
                val type = AssetClassifier.classify(url, hint)
                // A bare link or an unrecognised fetch is page navigation or
                // an API call, not a file; only embedded frames are kept as
                // "other".
                if (type == AssetType.OTHER && hint != "embed") continue
                assets.putIfAbsent(
                    url,
                    PageAsset(
                        url = url,
                        type = type,
                        fileName = AssetClassifier.fileNameOf(url),
                        host = AssetClassifier.hostOf(url),
                        source = hint
                    )
                )
                if (assets.size >= MAX_ASSETS) break
            }
            ScanResult(
                assets = assets.values.sortedWith(compareBy<PageAsset>({ it.type.ordinal }, { it.fileName.lowercase() })),
                skippedInline = skipped
            )
        } catch (_: Exception) {
            null
        }
    }
}
