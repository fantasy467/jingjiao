# 墨净 Txt 精校（精校处理）

一款本地优先的 TXT 小说精校工具，去广告、章节整理、编码识别，支持可选的 AI 校对与 TXT/EPUB 导出。基于 Kotlin + Jetpack Compose 开发。

## 功能

- **本地批量精校**：多文件/文件夹导入，多线程并发处理，无需联网即可使用核心功能
- **智能去广告**：内置规则 + 跨章节高频重复检测 + 域名/链接识别 + 水印过滤
- **章节整理**：自动识别卷/章标题、中文数字、特殊章节名，并给出缺章/重复章预警
- **编码识别**：UTF-8 / UTF-8 BOM / UTF-16 / GB18030/GBK 自动检测与修复
- **导出**：精校后的 TXT 或 EPUB，可导出到任意文件夹或通过系统分享
- **可选 AI 校对**：在设置中填写 OpenAI 兼容的 API 地址、密钥和模型后，可对单章进行 AI 精校（默认不启用）
- **阅读器**：内置章节阅读视图

## 项目结构

```
app/src/main/java/com/mojing/cleaner/
├── MainActivity.kt                 # 入口
├── engine/
│   ├── NovelCleanerEngine.kt       # 精校核心引擎（编码/去广告/章节解析/EPUB）
│   └── AiFixClient.kt              # 可选 AI 校对客户端
└── ui/
    ├── MojingApp.kt                # Compose UI
    ├── MainViewModel.kt            # 状态与业务逻辑
    └── theme/Theme.kt              # Material3 主题
```

## 技术栈

- Kotlin 2.0.21 / Kotlin Coroutines
- Jetpack Compose（Material3）+ Compose BOM 2024.10.00
- Android Gradle Plugin 8.7.2 / Gradle 8.9
- compileSdk / targetSdk 35，minSdk 26
