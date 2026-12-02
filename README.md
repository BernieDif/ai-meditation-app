# 静屿 · AI 冥想 App

跟着声音做冥想：AI 生成的引导语音 + 程序化合成的氛围音乐循环。
语音播完后音乐不停，陪你到设定的时间，最后 15 秒渐弱淡出。

## 流程

1. **文案**：LLM 生成 14 段冥想引导词（身体扫描 + 森林湖意象 + 呼吸锚点）→ `content/script_segments.txt`
2. **语音**：edge-tts（zh-CN-XiaoxiaoNeural，-18% 语速，-4Hz 音调）逐段合成，段间自动插入 2.5–4.5s 静默 → `voice.m4a`（约 7 分钟）
3. **音乐**：numpy 程序化合成的无缝循环氛围音（Am add9 失谐正弦垫 + 雨声噪声 + 颂钵铃）→ `music.m4a`（4 分钟循环）
4. **App**：Android 前台服务双 MediaPlayer 混播，用户选 10/15/20/30/45 分钟，到时音乐 15s 淡出

## 构建

```bash
export JAVA_HOME=~/opt/jdk-17.0.21.1+2
~/medapp/tools/gradle-8.7/bin/gradle assembleDebug
# 产物: app/build/outputs/apk/debug/app-debug.apk
```

要求：JDK 17、Android SDK（platform 34 + build-tools 34.0.0，`local.properties` 里 `sdk.dir` 指向它）。

## 重新生成素材

```bash
python3 content/make_music.py   # music_loop.wav
python3 content/make_voice.py   # tts/voice_full.m4a（需 edge-tts，可断点续合成）
```
