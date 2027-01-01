# دنجين الأنمي (Anime Dungeon)

Android WebView shell for the anime dungeon game. The game itself is a
single self-contained HTML file at `app/src/main/assets/game/index.html`
(exported from the Muse Space `l-b-ldnjyn-l-nmy-3d`): 3D hero models,
arenas, ranked/online vs AI, landscape, Arabic RTL, SFX only (no music).

- Package: `com.zerkso.dungeon`, version 1.0.0 (code 1)
- Landscape locked, fullscreen immersive, progress saved via localStorage
- Release build is debug-key signed with the same committed debug keystore
  as Zerkso AI (`android-app/app/debug.keystore`) for stable updates

Build: GitHub Actions workflow `.github/workflows/dungeon-apk.yml`
(`gradle assembleRelease`, uploads the APK as a workflow artifact).
