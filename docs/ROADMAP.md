# Roadmap

## The goal

Bring the **full desktop browser experience to mobile**, working the same way
it does on a PC. The test for every item below is: *does a desktop browser do
this, and does ours do it just as well on a phone?* Where a desktop idea needs
a mobile translation (right-click becomes long-press, a tab strip becomes a tab
grid, a hardware keyboard still works), the behaviour stays the same.

Constraints that never change: built and released entirely from a phone (Termux
+ GitHub Actions), one persistent signing key, `applicationId`
`com.surffountain.browser`, `versionCode` from `GITHUB_RUN_NUMBER`.

## Where we are

Done and in the app (see [STATUS.md](STATUS.md) for the honest detail):

- Multi-tab browsing, one live WebView per tab, tab state saved to disk
- Ad and tracker blocking (Shields v1) with a per-page counter
- Bookmarks, history, search-engine choice, settings
- Content Downloader (scan a page for assets, filter, batch download)
- Downloads manager: search, filters, sort, multi-select, per-file menus, rename,
  share, retry, undo, failure reasons, settings
- Customizable New Tab page: background and photo, accent, card style, sections,
  pinned sites, tile layout
- Animated, themed UI with a real database migration path

## Order of work

Each item is one small, independently valid delivery.

1. **In-app download engine** *(new — needed for desktop parity)*
   Replace Android's system DownloadManager with our own engine: real
   pause / resume, several connections per file (parallel segments), a download
   queue with a limit on simultaneous downloads, speed limit and Wi-Fi-only /
   scheduled downloads, resume after the app is killed, checksum display,
   a foreground notification with pause/cancel actions. This is what makes the
   Downloads page behave like a desktop download manager.
2. **Desktop mode and site settings** — "Desktop layout" (desktop user agent and
   viewport, per site and global), per-site permissions, zoom per site, cookie
   and storage controls.
3. **Page tools** — Find in page, Save as PDF, snapshot / screenshot, print,
   Zoom level control, view source.
4. **Tabs, the desktop way** — private tabs, tab groups, pin / mute tabs, tab
   search, recently closed tabs, restore session, drag to reorder, a tab strip on
   tablets and foldables.
5. **Shields v2 and the Privacy digest** — cosmetic filtering, per-site
   Shields, HTTPS upgrades, fingerprinting protection, a weekly digest.
6. **Reader mode, password manager and autofill.**
7. **Developer tools** — console, network log, element inspector (remote and
   on-device), user-agent and viewport tools.
8. **Keyboard and pointer** — hardware-keyboard shortcuts that match the
   desktop ones, mouse hover and right-click, bookmarks bar and downloads bar on
   large screens.
9. **PDL AI wiring** — summarize, translate, ask about the page.
10. **Search suggestions, sync, widgets, extensions** — sync of bookmarks,
    history, tabs and settings between phone and desktop; scoped extension support.
11. **Tests and docs** — instrumented tests on CI, a contributor guide.

## Rules for how we build

- Honest status: a feature is "built" only when the code path exists; stubs are
  labelled SOON in the app and listed in STATUS.md.
- Checks before shipping a script: brace balance, every resource exists, every
  import resolves, nothing the script writes is git-ignored, and a clean-copy
  run is byte-identical.
- Database changes always ship with a real migration. No data is wiped.
