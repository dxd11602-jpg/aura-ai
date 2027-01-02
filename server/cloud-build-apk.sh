#!/usr/bin/env bash
# Temporary cloud build for the Android debug APK on Vercel preview
# deployments, used while GitHub Actions runners are not being assigned.
# Only runs on task* branches; every other deployment skips it.
# The result is reported in public/build-status.txt so a failed Android
# build never breaks the server deployment itself.
set -uo pipefail
mkdir -p public

case "${VERCEL_GIT_COMMIT_REF:-}" in
  task*|final*|montage*|dungeon*) ;;
  *) echo "skipped: branch ${VERCEL_GIT_COMMIT_REF:-unknown}" > public/build-status.txt; exit 0 ;;
esac

LOG=public/build-log.txt
: > "$LOG"
exec > >(tee -a "$LOG") 2>&1

fail() {
  echo "failed: $1" > public/build-status.txt
  echo "CLOUD_BUILD_FAILED: $1"
  exit 0
}

echo "=== cloud APK build, commit ${VERCEL_GIT_COMMIT_SHA:-unknown} ==="
free -m || true
nproc || true

export JAVA_HOME=/tmp/jdk17
export ANDROID_HOME=/tmp/android-sdk
export ANDROID_SDK_ROOT="$ANDROID_HOME"
export GRADLE_USER_HOME=/tmp/gradle-home

if [ ! -x "$JAVA_HOME/bin/java" ]; then
  echo "--- downloading Temurin JDK 17 ---"
  curl -fsSL --retry 3 -o /tmp/jdk.tar.gz \
    "https://api.adoptium.net/v3/binary/latest/17/ga/linux/x64/jdk/hotspot/normal/eclipse" \
    || fail "jdk download"
  mkdir -p "$JAVA_HOME"
  tar -xzf /tmp/jdk.tar.gz -C "$JAVA_HOME" --strip-components=1 || fail "jdk extract"
fi
export PATH="$JAVA_HOME/bin:$PATH"
java -version || fail "java"

mkdir -p "$ANDROID_HOME/platforms" "$ANDROID_HOME/build-tools" "$ANDROID_HOME/licenses"
printf '\n8933bad161af4178b1185d1a37fbf41ea5269c55\nd56f5187479451eabf01fb78af6dfcb131a6481e\n24333f8a63b6825ea9c5514f83c2829b004d1fee\n' \
  > "$ANDROID_HOME/licenses/android-sdk-license"
printf '\n84831b9409646a918e30573bab4c9c91346d8abd\n' \
  > "$ANDROID_HOME/licenses/android-sdk-preview-license"

unzip_to() { # zip destdir
  python3 -c "import zipfile,sys; zipfile.ZipFile(sys.argv[1]).extractall(sys.argv[2])" "$1" "$2"
}

if [ ! -f "$ANDROID_HOME/platforms/android-35/android.jar" ]; then
  echo "--- downloading Android platform 35 ---"
  curl -fsSL --retry 3 -o /tmp/platform35.zip \
    "https://dl.google.com/android/repository/platform-35_r02.zip" || fail "platform download"
  rm -rf /tmp/platform-extract && mkdir -p /tmp/platform-extract
  unzip_to /tmp/platform35.zip /tmp/platform-extract || fail "platform extract"
  inner=$(find /tmp/platform-extract -maxdepth 2 -name android.jar | head -1)
  [ -n "$inner" ] || fail "platform layout"
  mv "$(dirname "$inner")" "$ANDROID_HOME/platforms/android-35"
fi

if [ ! -x "$ANDROID_HOME/build-tools/35.0.0/aapt2" ]; then
  echo "--- downloading Android build-tools 35 ---"
  curl -fsSL --retry 3 -o /tmp/buildtools35.zip \
    "https://dl.google.com/android/repository/build-tools_r35_linux.zip" || fail "build-tools download"
  rm -rf /tmp/bt-extract && mkdir -p /tmp/bt-extract
  unzip_to /tmp/buildtools35.zip /tmp/bt-extract || fail "build-tools extract"
  inner=$(find /tmp/bt-extract -maxdepth 2 -name aapt2 | head -1)
  [ -n "$inner" ] || fail "build-tools layout"
  mv "$(dirname "$inner")" "$ANDROID_HOME/build-tools/35.0.0"
  chmod -R +x "$ANDROID_HOME/build-tools/35.0.0"
fi

# Prefer the checked-out sources next to server/; fall back to a fresh
# clone of this branch if the build context only contains server/.
case "${VERCEL_GIT_COMMIT_REF:-}" in
  montage*) PROJECT_DIR="montage-app" ;;
  dungeon*) PROJECT_DIR="dungeon-app" ;;
  *) PROJECT_DIR="android-app" ;;
esac
APP_DIR=""
if [ -f "../$PROJECT_DIR/gradlew" ]; then
  APP_DIR=$(cd "../$PROJECT_DIR" && pwd)
else
  echo "--- cloning branch for $PROJECT_DIR ---"
  rm -rf /tmp/aura-ai-src
  git clone --depth 1 --branch "$VERCEL_GIT_COMMIT_REF" \
    https://github.com/dxd11602-jpg/aura-ai.git /tmp/aura-ai-src || fail "git clone"
  APP_DIR=/tmp/aura-ai-src/$PROJECT_DIR
fi
echo "app dir: $APP_DIR"
# Binary wrapper jars cannot be pushed through the snapshot tool; reuse
# the android-app wrapper jar from the same checkout when missing.
if [ ! -f "$APP_DIR/gradle/wrapper/gradle-wrapper.jar" ]; then
  for cand in "$(dirname "$APP_DIR")/android-app/gradle/wrapper/gradle-wrapper.jar" ../android-app/gradle/wrapper/gradle-wrapper.jar; do
    if [ -f "$cand" ]; then mkdir -p "$APP_DIR/gradle/wrapper"; cp "$cand" "$APP_DIR/gradle/wrapper/gradle-wrapper.jar"; break; fi
  done
fi

cd "$APP_DIR" || fail "cd app"
# Legacy PNG launcher icons (sword) for file managers that cannot render
# adaptive-icon XML; generated here because binary files cannot be pushed.
if [ "$PROJECT_DIR" = "dungeon-app" ]; then
python3 - <<'PYEOF'
import os, struct, zlib
def png(path, size):
    def inside(x,y,pts):
        c=False; j=len(pts)-1
        for i in range(len(pts)):
            xi,yi=pts[i]; xj,yj=pts[j]
            if ((yi>y)!=(yj>y)) and (x < (xj-xi)*(y-yi)/(yj-yi)+xi): c=not c
            j=i
        return c
    rows=b''
    for py in range(size):
        row=b'\x00'
        for px in range(size):
            x=(px+0.5)*108/size; y=(py+0.5)*108/size
            r,g,b=20,16,43
            if inside(x,y,[(54,14),(60,44),(54,52),(48,44)]): r,g,b=255,213,79
            if 38<=x<70 and 56<=y<63: r,g,b=255,68,85
            if 50<=x<58 and 63<=y<82: r,g,b=141,110,99
            if (x-54)**2+(y-82)**2<=36: r,g,b=255,213,79
            row+=bytes((r,g,b))
        rows+=row
    def chunk(t,data):
        c=struct.pack('>I',len(data))+t+data
        return c+struct.pack('>I',zlib.crc32(t+data)&0xffffffff)
    data=b'\x89PNG\r\n\x1a\n'+chunk(b'IHDR',struct.pack('>IIBBBBB',size,size,8,2,0,0,0))+chunk(b'IDAT',zlib.compress(rows))+chunk(b'IEND',b'')
    open(path,'wb').write(data)
for name,size in [('mdpi',48),('hdpi',72),('xhdpi',96),('xxhdpi',144),('xxxhdpi',192)]:
    d=os.path.join(os.environ.get('APP_DIR','.'),'app/src/main/res','mipmap-'+name)
    os.makedirs(d,exist_ok=True)
    png(os.path.join(d,'ic_launcher_png.png'),size)
    png(os.path.join(d,'ic_launcher_png.png'),size)
print('legacy launcher icons generated')
PYEOF
fi
echo "--- gradle assembleDebug ---"
GRADLE_TASKS="testDebugUnitTest lintDebug assembleDebug assembleDebugAndroidTest"
case "${VERCEL_GIT_COMMIT_REF:-}" in
  final*) GRADLE_TASKS="$GRADLE_TASKS assembleRelease" ;;
  montage*) GRADLE_TASKS="testDebugUnitTest lintDebug assembleDebug assembleRelease" ;;
  dungeon*) GRADLE_TASKS="assembleDebug assembleRelease" ;;
esac
bash gradlew $GRADLE_TASKS --console=plain
code=$?
cd - > /dev/null || true

APK="$APP_DIR/app/build/outputs/apk/debug/app-debug.apk"
if [ "$code" -ne 0 ] || [ ! -f "$APK" ]; then
  fail "gradle assembleDebug exit $code"
fi

cp "$APK" public/zerkso-debug.apk
sha256sum public/zerkso-debug.apk > public/zerkso-debug.apk.sha256 || true
cp "$APP_DIR/app/build/outputs/apk/release/app-release.apk" public/zerkso-release.apk 2>/dev/null || true
sha256sum public/zerkso-release.apk > public/zerkso-release.apk.sha256 2>/dev/null || true
ls -lh public/
echo "success" > public/build-status.txt
echo "CLOUD_BUILD_OK"
exit 0
