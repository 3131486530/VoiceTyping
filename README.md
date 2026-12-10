# 语音打字 VoiceTyping

安卓端写作工具，Kotlin + Jetpack Compose 原生实现。

## 技术栈

- Kotlin 2.1 / Jetpack Compose（Material 3）
- Navigation Compose
- ViewModel + StateFlow
- kotlinx.serialization（书籍元信息）
- 构建：Gradle 版本目录统一锁版

## 已实现

- 书架：作品网格、新建 / 重命名 / 移入回收站，字数与更新时间展示
- 写作台：章节切换、正文编辑、600ms 防抖自动保存、切后台立即落盘
- 章节管理：新建 / 重命名 / 上移下移排序 / 移入回收站，字数按非空白字符统计
- 排版设置：正文字号 14–26sp、行距 1.2–2.2 倍，实时预览并持久化
- 回收站：作品与章节软删除，可恢复或彻底删除，支持一键清空
- 语音输入：写作台右下角麦克风按钮，接入系统语音识别服务（zh-CN），边说边出字，成句结果插入光标处；连续听写直到再次点击停止

## 数据存放

应用私有目录 `filesDir/library/<bookId>/`：

- `book.json`：书籍元信息 + 章节列表
- `chapters/<chapterId>.txt`：章节正文纯文本

写入统一走 `.tmp` + rename，避免掉电产生半截文件。

删除一律为软删除（写 `deletedAt` 时间戳），回收站读取同一份索引，彻底删除时才移除正文文件。

排版偏好存于 SharedPreferences（`writer_settings`）。

语音输入使用系统 `SpeechRecognizer`，需要 `RECORD_AUDIO` 权限；设备若未安装语音识别服务（部分无 Google 服务机型），界面会提示不可用。

## 构建

```bash
./gradlew assembleDebug
```

产物：`app/build/outputs/apk/debug/app-debug.apk`

CI 会在每次推送到 `main` 时自动构建 debug 包并上传产物。

## 包名

`com.voicetyping.app`
