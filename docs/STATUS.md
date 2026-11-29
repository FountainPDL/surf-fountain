# Surf Fountain status

Last updated with delivery round 4. "Real" means the code path exists and was
read through carefully; nothing below has been run on a device by the author
of the change. Verify on a real build before trusting it.

## Real (implemented)
- One live WebView per tab, kept alive across screens (WebViewPool): switching tabs
  or opening Settings/History/Downloads and coming back keeps the page, scroll,
  forms and history. At most 5 stay alive; older ones are saved and rebuilt on demand.
  Tabs on the New Tab page have no WebView at all.
- Tab state (back-stack, scroll, forms) is written to disk, so tabs survive Android
  killing the app. Site icons are cached on disk (memory + disk).
- Pages visited before open from the HTTP cache when offline.
- Motion: screen transitions, tab switcher open/close and card animations, a tile-based
  menu sheet with staggered entrance, eased progress bar, animated address bar, Home fade,
  Downloads list with swipe-to-delete, progress bars and item animation.
- Smoother loading: progress and blocked-count updates are throttled; WebView is warmed up
  shortly after launch.
- Back / Forward state pushed from the WebView client (not polled).
- Address bar: focus-aware, select-all on tap, lifts above the keyboard.
- Cold start reuses a blank Home tab instead of adding one per launch.
- Menu (bottom sheet grid): Back/Forward/Home/Reload first row, Share, Full Screen (hides system bars),
  Download Content, Ask AI, History, Downloads, Bookmarks, Settings, Set as default.
- Downloads: failures are reported, completion is detected, stale rows are
  reconciled at start, live percent on the Downloads screen, finished files open.
- Content Downloader: scan the page for assets, filter by type, open / copy /
  share links, batch download through the system DownloadManager.
- File upload (`<input type="file">`) and page fullscreen video.
- Links from other apps open in a new tab.

## Not built yet (visible as SOON in the app)
New Private Tab, Add tab to group, Recent tabs, Summarize, Translate,
Add to..., Zoom level, Desktop layout, Open in app, Find in page,
Save as PDF, Take snapshot.

## Known limits
- Content Downloader has no thumbnails; data:/blob: items are counted, not downloadable.
- Camera / microphone / location requests from web pages are not granted.
- Database migrations are still destructive (`fallbackToDestructiveMigration`);
  a schema change wipes bookmarks, history and tabs.
