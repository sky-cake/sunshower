![alt text](fastlane/metadata/android/en-US/images/icon.png)

Sunshower is a light image editor that allows you to,

- Take animated GIFs directly from your phone camera. It supports,
    - dither
    - frames per second
    - animation loop count
    - resolution
    - file naming
- Overlay rectangles and box frames on media files.
- Draw freehand on images and GIFs.
- Crop media
- Trim videos and audio
- Remove and extract audio from videos
- Apply KurobaEx edits to media


| Feature        | Images | GIF | Video | Audio |
| -------------- | ------ | --- | ----- | ----- |
| Capture        |        | ✅  |       |       |
| Crop           | ✅     | ✅  | ✅    |       |
| Trim           |        |     | ✅    | ✅    |
| Overlay shape  | ✅     | ✅  | ✅    |       |
| Draw           | ✅     | ✅  |       |       |
| Compress       | ✅     | ✅  | ✅    | ✅    |
| Audio Extract  |        |     | ✅    | ✅    |


## Build and install on Debian 13 (Trixie)

### 1. Install prerequisites

```bash
sudo apt update
sudo apt install openjdk-21-jdk-headless unzip ca-certificates
```

### 2. Install Android command-line tools

Save the [Linux command-line tools ZIP](https://developer.android.com/studio#command-line-tools-only) in `~/Downloads`.

```bash
mkdir -p ~/Android/Sdk/cmdline-tools
unzip ~/Downloads/commandlinetools-linux*_latest.zip -d ~/Android/Sdk/cmdline-tools
mv ~/Android/Sdk/cmdline-tools/cmdline-tools ~/Android/Sdk/cmdline-tools/latest
```

```bash
cat >> ~/.bashrc <<'EOF'
export ANDROID_HOME="$HOME/Android/Sdk"
export PATH="$ANDROID_HOME/cmdline-tools/latest/bin:$ANDROID_HOME/platform-tools:$PATH"
EOF
source ~/.bashrc
```

### 3. Install the Android SDK

```bash
sdkmanager --licenses
sdkmanager "platforms;android-37" "platform-tools"
```

### 4. Build from the project root

```bash
chmod +x gradlew
./gradlew :app:assembleDebug :app:testDebugUnitTest
```

### 5. Install on a phone

Enable **USB debugging**, connect the phone, and approve the debugging prompt.

```bash
adb devices
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

### Rebuild offline after the first successful build

```bash
./gradlew --offline --no-daemon :app:assembleDebug
```

## Screenshots

<p align="center">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/01_menu.png" width="240" alt="Sunshower home screen">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/02_gif_capture.png" width="240" alt="GIF camera">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/03_gif_settings.png" width="240" alt="GIF camera settings">
</p>
<p align="center">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/04_edit.png" width="240" alt="Image and GIF editor">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/05_kuroba.png" width="240" alt="Kuroba image options">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/06_video.png" width="240" alt="Video editor">
</p>

### Update screenshots

```bash
dir=fastlane/metadata/android/en-US/images/phoneScreenshots

for name in 01_menu 02_gif_capture 03_gif_settings 04_edit 05_kuroba 06_video; do
    read -rp "Open $name on your phone, then press Enter..." || break
    tmp=$(mktemp "$dir/.capture.XXXXXX") || break
    if adb exec-out screencap -p > "$tmp" && [[ -s "$tmp" ]]; then
        mv "$tmp" "$dir/$name.png"
    else
        rm -f "$tmp"
        echo "Capture failed for $name. Check adb devices."
        break
    fi
done
```

### Remove the status bar from screenshots

```bash
sudo apt install imagemagick


set -e
cd fastlane/metadata/android/en-US/images/phoneScreenshots
backup=$(mktemp -d)
echo "Originals saved in: $backup"

for file in *.png; do
    read -r w h < <(magick identify -format '%w %h\n' "$file")
    if (( w * 20 != h * 9 )); then
        echo "Skipped: $file"
        continue
    fi
    cp -p "$file" "$backup/"
    magick mogrify -gravity North -chop "0x$((h / 20))" +repage "$file"
    echo "Cropped: $file"
done
```
