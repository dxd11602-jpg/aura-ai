# Publishing a signed release

The APK from "Android CI" is a **debug** build signed with a key that is public in this repo. Real users get a release signed with YOUR private key.

## One time: make the key (Termux)
```
pkg install openjdk-17 -y
keytool -genkeypair -v -keystore zerkso-release.jks -alias zerkso -keyalg RSA -keysize 4096 -validity 10000
```
It asks for two passwords (store and key; use the same one) and some details. Then:
```
base64 -w0 zerkso-release.jks > zerkso-release.b64
```
Keep `zerkso-release.jks` and the password safe in TWO places (for example a USB stick and a parent's phone). If it is lost you can never update the app for your users. Never upload it anywhere.

## One time: add 4 secrets
GitHub > the repo > Settings > Secrets and variables > Actions > New repository secret:

| Name | Value |
|---|---|
| `RELEASE_KEYSTORE_BASE64` | the content of `zerkso-release.b64` |
| `RELEASE_KEYSTORE_PASSWORD` | the password |
| `RELEASE_KEY_ALIAS` | `zerkso` |
| `RELEASE_KEY_PASSWORD` | the same password |

## Every release
GitHub > Actions > **Release APK** > Run workflow > type a version like `v0.23`.
It builds, signs and creates a Release with the APK and its SHA-256. The app tells users when a newer release exists.

## Important
A phone that has the debug-signed app must uninstall it once before installing the release-signed one (the signature differs). After that, updates install over each other.
