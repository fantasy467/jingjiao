# 精校处理

<p align="center">
  <strong>一款基于 Kotlin + Jetpack Compose (Material Design 3) 打造的 Android 本地极速小说 TXT 批量精校工具</strong>
</p>

<p align="center">
  <img src="https://img.shields.io/badge/Platform-Android-3DDC84?style=flat-square&logo=android&logoColor=white" />
  <img src="https://img.shields.io/badge/Language-Kotlin-7F52FF?style=flat-square&logo=kotlin&logoColor=white" />
  <img src="https://img.shields.io/badge/UI-Jetpack%20Compose%20%C2%B7%20MD3-4285F4?style=flat-square&logo=jetpackcompose&logoColor=white" />
  <img src="https://img.shields.io/badge/Engine-Local%20Rule%20First-009688?style=flat-square" />
</p>

---

## ✨ 项目简介

网文 TXT 资源常伴有编码乱码、盗版站点广告、内联混淆水印、章节目录不规范、错误硬换行等问题。**精校处理**坚持**本地极速规则优先**的设计理念，95% 以上的清洗工作无需联网即可在手机本地毫秒级完成，支持多文件并发处理、体检报告审阅、直连外部阅读器预览，以及可选的按需 AI 局部精校。

---

## 🚀 核心特色

- **⚡ 本地极速引擎，多核并发批处理**
  基于零额外内存分配的原生数组查表、首字符快速剪枝与协程并发池（最多 4 本并行），10 MB 级长篇小说可在本地快速完成全书转码、去噪与章节重构。
- **🧠 泛化内联乱码与混淆水印清洗**
  不依赖死板的“逐字枚举”，而是采用**完整 GB2312（一级+二级）字库基准，并增加繁体保护、英文缩写撇号保护与对话行规则收紧**，结合正统中文字符集校验与滑窗桥接聚簇算法，精准识别并整段剥离掺杂日文假名、生僻异体字、偏旁笔画、带圈数字及特殊符号的盗版混淆水印，同时智能保护 DND/系统文属性面板、数学数值与正常英文缩写（如 `AC=17`、`1d6+1`、`+4` 等）。
- **📚 开源阅读级目录解析与分卷感知**
  兼容 `第X章/回/节`、`卷X 第X章`、`第X卷 卷名：第X章`、`一 标题`、`1. 标题`、特殊章节（前言/序章/楔子/尾声/番外）及符号装饰标题等多种格式；分卷独立计数，避免跨卷章节序号误判重复。
- **🎨 Material Design 3 现代交互体验**
  全面遵循 MD3 设计规范：采用零投影的扁平色调卡片层级（Tonal Surface）、MD3 Expressive 变形加载动画、可折叠吸顶报告顶栏、左右滑动切换 Tab，并原生支持 Android 预测性返回手势（Predictive Back）。
- **📖 一键直连外部阅读器，记住你的选择**
  精校完成后无需先导出再手动导入，点击书籍即可通过 `FileProvider` 直接唤起手机里的本地阅读器（如开源阅读等）预览实际排版效果，支持记住默认阅读器并随时在设置中重选。

---

## 🛠️ 功能一览

### 1. 智能编码识别与文本规范化
- 自动识别 `UTF-8`、`UTF-8-BOM`、`UTF-16LE/BE` 与 `GB18030/GBK`，遇到混合编码时自动评分修复，告别整篇乱码。
- 自动清除零宽不可见字符（`\u200B-\u200D`、`\uFEFF` 等）与常见编码坏字。
- 支持智能合并段落中误断的硬换行，并可选统一段首两全角空格缩进。

### 2. 多维度去广告与安全保护
- **抗变形规则库**：自动忽略全半角与夹杂干扰符号后匹配广告关键词，内置常用规则并支持用户在设置中自由增删与恢复默认。
- **跨章节高频挖掘**：自动统计全书跨章节重复出现 3 次以上且命中广告特征词的句段并予以清理。
- **社群水印剥离**：自动识别并清理行首如 `【xx免费外群】—— 123456` 类的群号整理水印。
- **作者的话保护**：自动识别并保留“作者的话 / 作者注 / 作者有话说 / PS”等正文附加内容，防止误删。

### 3. 精校体检报告与误删恢复
每本书处理完成后都会生成独立的体检报告，支持左右滑动切换三个标签页：
- **异常预警**：自动检测缺章、重章与字数过少（< 250 字）的疑似防盗/抓空章节（已排除前言/序、简介、后记、尾声、番外、纯卷标等非正文章节）。
- **已删广告**：完整列出所有被清理的广告与内联水印片段及命中原因，支持**单条一键恢复**并自动重算全书。
- **标准目录**：清晰展示标准化后的章节目录与各章字数统计。

### 4. 可选 AI 局部精校（默认关闭）
- 支持在设置中配置任意 OpenAI 兼容接口（Endpoint / API Key / 模型名）。
- **全程不自动消耗额度**：仅当用户在体检报告的“异常预警”列表中手动点击某章的 **AI 精校** 时，才对该单章发起请求并支持预览后应用。

### 5. 批量导入与导出
- 支持通过系统文件选择器（SAF）多选 `.txt` 文件或一键导入整个文件夹。
- 处理完成后支持批量导出为标准 UTF-8 `.txt` 文件，并可在设置中开启**额外生成 `.epub` 电子书**选项。

---

## 🧩 技术栈

- **开发语言**：Kotlin
- **UI 框架**：Jetpack Compose + Material 3 (`HorizontalPager`、`PrimaryTabRow`、`PredictiveBackHandler`)
- **异步并发**：Kotlin Coroutines (`Dispatchers.Default` / `IO` + `Semaphore` 并发控制 + `Mutex` 状态同步)
- **编码探测**：[juniversalchardet](https://github.com/albfernandez/juniversalchardet)
- **文件访问与分享**：Android Storage Access Framework (SAF) + `androidx.core.content.FileProvider`

---

## 📦 编译与构建

1. 使用 **Android Studio**（建议 Ladybug 或更高版本，JDK 17）打开项目根目录。
2. 等待 Gradle 同步完成（依赖 `compileSdk 35` / `minSdk 26`）。
3. 连接真机或模拟器，点击 **Run** 即可编译安装。

> **权限说明**：应用仅在用户主动配置并使用“可选 AI 局部精校”时使用网络权限（`INTERNET`），所有本地精校、目录解析与文件读写均通过系统 SAF 授权在本地离线完成。

---

## 📄 开源协议

本项目仅供个人学习与本地文本排版整理使用，请支持正版阅读。
