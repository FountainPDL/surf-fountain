# Surf Fountain status

Last updated with delivery round 7. "Real" means the code path exists and was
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
- Real site icons everywhere a site is shown (bookmarks, history, pinned sites and most-visited tiles,
  tab switcher, downloads, search engines, Shields panel): taken from the page when it loads, otherwise
  fetched from the site itself (its own icon links, Apple touch icons first, then /favicon.ico), cached in
  memory and on disk. No third-party icon service, so nothing about the sites you use is sent to anyone else.
  Until an icon arrives (or if a site has none) the first letter is shown on a colour that is stable per site.
- Customizable New Tab page (Settings > New Tab page, or the pencil on the page): background
  presets, solid colours or your own photo (kept on the device, with a darkening slider),
  accent colour, card style (glass / solid / outline), show/hide/reorder sections (title,
  clock and greeting, blocked-trackers counter, search box, pinned sites, most visited, quick
  links, PDL AI card), 3-5 tiles per row, round or rounded tiles, optional names, pinned sites
  you can add, edit, reorder and remove (long-press a tile, or Add to Home in the menu).
- Downloads page (informed by Chrome, Firefox, Samsung Internet, Opera and Brave): search, type
  filter chips, sort (newest/oldest/name/size/type), date headers, "Using X of Y" storage line,
  multi-select (long-press) with share / delete / retry, swipe to remove with Undo, live progress,
  paused and failure reasons in plain words, "file missing" detection, summary of what is running.
- Per-file menu: Open, Open with, Share file, Share link, Copy link, Rename, Open source page,
  Download again, Retry, Cancel, Details, Select, Remove from list, Delete from device.
- Download settings: ask before downloading (edit the name), open automatically (media and
  documents only), progress notifications, Wi-Fi only, roaming, delete behaviour.
- The database now has a real migration (2 to 3), so bookmarks, history and tabs survive this update.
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
Zoom level, Desktop layout, Open in app, Find in page,
Save as PDF, Take snapshot.

## Known limits
- Downloads use Android's system DownloadManager: no manual pause/resume and no parallel
  (multi-connection) downloading. It resumes by itself when the network returns. Real pause/resume
  would need an in-app download engine (a larger project).
- Rename and share go through MediaStore and are best-effort; a failure shows a message.
- The wallpaper is one photo for the whole page (no slideshow); accent colours apply to the New Tab
  page, not yet to the whole app.
- Content Downloader has no thumbnails; data:/blob: items are counted, not downloadable.
- Camera / microphone / location requests from web pages are not granted.
- Database migrations are still destructive (`fallbackToDestructiveMigration`);
  a schema change wipes bookmarks, history and tabs.
