# جزيرة الفجر (Anime Open World)

Android WebView shell for the anime open-world game. The game itself is a
single self-contained HTML file at `app/src/main/assets/game/index.html`
(exported from the Muse Space `l-b-l-lm-lmftwh-l-nmy`): open-world island,
village, quests, roaming monsters, treasure, landscape, Arabic RTL,
SFX only (no music).

- Package: `com.zerkso.openworld`, version 1.0.0 (code 1)
- Landscape locked, fullscreen immersive, progress saved via localStorage
- Release build is debug-key signed with the same committed debug keystore
  as Zerkso AI (`android-app/app/debug.keystore`) for stable updates

Build: Vercel cloud route on `openworld*` branches
(`assembleDebug assembleRelease` via `server/cloud-build-apk.sh`).
