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

## 构建

### 方式一：Android Studio（图形界面）

1. 安装最新版 Android Studio。
2. 打开本项目文件夹，等待 Gradle 同步完成。
3. 菜单 Build → Build App Bundle(s) / APK(s) → Build APK(s) 生成 Debug 包。
4. 详见 `README_构建说明.txt`。

### 方式二：命令行

```bash
# Debug 包
./gradlew assembleDebug

# Release 包（需先配置签名，见下方“签名说明”）
./gradlew assembleRelease
```

产物路径：

- Debug：`app/build/outputs/apk/debug/app-debug.apk`
- Release：`app/build/outputs/apk/release/app-release.apk`

> 需要 Android SDK platform 35 与 build-tools 35，并在 `local.properties` 中配置 `sdk.dir`。
> `local.properties` 已被 `.gitignore` 忽略，不会提交。

## 签名说明

**签名密钥不随仓库分发。** 为了安全，`.jks` / `.keystore` 文件已被 `.gitignore` 排除，仓库中不包含任何私钥或密码。

如需自行构建带签名的 release 包，请在本机 `local.properties`（不会被提交）中添加：

```properties
release.keystore.file=/绝对路径/你的密钥.jks
release.keystore.password=你的store密码
release.keystore.alias=你的别名
release.keystore.keyPassword=你的key密码
```

未配置以上信息时，`assembleRelease` 仍可正常执行，但产出的是**未签名** APK，需要你自行用 `apksigner` 签名后才能安装。

可使用如下命令生成自己的签名密钥：

```bash
keytool -genkeypair -v -keystore my-release.jks -alias mykey \
  -keyalg RSA -keysize 2048 -validity 10000
```

正式上架应用商店时，请使用你自己的正式发布密钥并妥善保管。

## 技术栈

- Kotlin 2.0.21 / Kotlin Coroutines
- Jetpack Compose（Material3）+ Compose BOM 2024.10.00
- Android Gradle Plugin 8.7.2 / Gradle 8.9
- compileSdk / targetSdk 35，minSdk 26
