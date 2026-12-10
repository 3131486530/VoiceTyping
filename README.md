# 语音打字 VoiceTyping

安卓端写作工具，Kotlin + Jetpack Compose 原生实现。

## 技术栈

- Kotlin 2.1 / Jetpack Compose（Material 3）
- Navigation Compose
- ViewModel + StateFlow
- 构建：Gradle 版本目录统一锁版

## 构建

```bash
./gradlew assembleDebug
```

产物：`app/build/outputs/apk/debug/app-debug.apk`

CI 会在每次推送到 `main` 时自动构建 debug 包并上传产物。

## 包名

`com.voicetyping.app`
