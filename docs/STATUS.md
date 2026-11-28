# Surf Fountain status

Last updated with delivery round 3. "Real" means the code path exists and was
read through carefully; nothing below has been run on a device by the author
of the change. Verify on a real build before trusting it.

## Real (implemented)
- Tabs on one always-mounted WebView; new tabs start with a clean history.
- Back / Forward state pushed from the WebView client (not polled).
- Address bar: focus-aware, select-all on tap, lifts above the keyboard.
- Cold start reuses a blank Home tab instead of adding one per launch.
- Menu: Back/Forward/Home/Reload row, Share, Full Screen (hides system bars),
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
