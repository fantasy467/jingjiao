package com.mojing.cleaner.ui

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.FileProvider
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.mojing.cleaner.engine.AiFixClient
import com.mojing.cleaner.engine.CleanOptions
import com.mojing.cleaner.engine.CleanResult
import com.mojing.cleaner.engine.NovelCleanerEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File

data class ReaderAppInfo(val packageName: String, val label: String)

data class BookTask(
    val id: String,
    val name: String,
    val uri: Uri,
    val sizeBytes: Long,
    val status: String = "pending",
    val errorMsg: String? = null,
    val result: CleanResult? = null,
    val restoredLines: Set<String> = emptySet()
)

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val prefs = application.getSharedPreferences("mojing_prefs", Context.MODE_PRIVATE)
    private val stateMutex = Mutex()

    var books by mutableStateOf<List<BookTask>>(emptyList())
        private set

    var activeBookId by mutableStateOf<String?>(null)
        private set

    var isProcessing by mutableStateOf(false)
        private set

    var options by mutableStateOf(CleanOptions())
        private set

    var rulesText by mutableStateOf(
        prefs.getString("rules", null) ?: NovelCleanerEngine.DEFAULT_RULES.joinToString("\n")
    )
        private set

    var aiEndpoint by mutableStateOf(prefs.getString("ai_endpoint", "") ?: "")
    var aiApiKey by mutableStateOf(prefs.getString("ai_key", "") ?: "")
    var aiModel by mutableStateOf(prefs.getString("ai_model", "deepseek-chat") ?: "deepseek-chat")
    var preferredReaderPkg by mutableStateOf(prefs.getString("preferred_reader_pkg", "") ?: "")
        private set
    var preferredReaderLabel by mutableStateOf(prefs.getString("preferred_reader_label", "") ?: "")
        private set
    var pendingReaderPickerBookId by mutableStateOf<String?>(null)
        private set
    var availableReaders by mutableStateOf<List<ReaderAppInfo>>(emptyList())
        private set

    var isDarkMode by mutableStateOf<Boolean?>(
        if (prefs.contains("dark_mode")) prefs.getBoolean("dark_mode", false) else null
    )
    var statusMessage by mutableStateOf<String?>(null)
        private set

    var aiLoading by mutableStateOf(false)
        private set
    var aiPreviewResult by mutableStateOf<String?>(null)
        private set
    var aiTargetChapterIndex by mutableStateOf<Int?>(null)
        private set

    fun clearStatusMessage() { statusMessage = null }

    fun showMessage(message: String) {
        statusMessage = message
    }

    fun setDarkMode(enabled: Boolean) {
        isDarkMode = enabled
        prefs.edit().putBoolean("dark_mode", enabled).apply()
    }

    fun toggleDarkMode() {
        setDarkMode(!(isDarkMode ?: false))
    }

    fun updateOptions(newOptions: CleanOptions) {
        options = newOptions
    }

    fun saveRules(newRules: String) {
        rulesText = newRules
        prefs.edit().putString("rules", newRules).apply()
        statusMessage = "已保存去广告规则"
    }

    fun resetRules() {
        val def = NovelCleanerEngine.DEFAULT_RULES.joinToString("\n")
        saveRules(def)
    }

    fun saveAiConfig(endpoint: String, key: String, model: String) {
        aiEndpoint = endpoint
        aiApiKey = key
        aiModel = model.ifBlank { "deepseek-chat" }
        prefs.edit()
            .putString("ai_endpoint", aiEndpoint)
            .putString("ai_key", aiApiKey)
            .putString("ai_model", aiModel)
            .apply()
        statusMessage = "已保存可选 AI 配置"
    }

    fun importFiles(uris: List<Uri>) {
        val added = uris.mapNotNull { uri ->
            val doc = DocumentFile.fromSingleUri(getApplication(), uri)
            val name = doc?.name ?: "novel.txt"
            if (!name.endsWith(".txt", ignoreCase = true)) return@mapNotNull null
            val size = doc?.length() ?: 0L
            BookTask(id = "${System.currentTimeMillis()}_${uri.hashCode()}", name = name, uri = uri, sizeBytes = size)
        }
        books = books + added
        if (added.isNotEmpty()) statusMessage = "已导入 ${added.size} 本 Txt 小说"
    }

    fun importFolder(treeUri: Uri) {
        val root = DocumentFile.fromTreeUri(getApplication(), treeUri) ?: return
        val txtFiles = root.listFiles().filter { it.isFile && (it.name?.endsWith(".txt", ignoreCase = true) == true) }
        val added = txtFiles.map { doc ->
            BookTask(
                id = "${System.currentTimeMillis()}_${doc.uri.hashCode()}",
                name = doc.name ?: "novel.txt",
                uri = doc.uri,
                sizeBytes = doc.length()
            )
        }
        books = books + added
        statusMessage = "从文件夹导入了 ${added.size} 本 Txt 小说"
    }

    fun removeBook(bookId: String) {
        books = books.filterNot { it.id == bookId }
        if (activeBookId == bookId) {
            activeBookId = books.firstOrNull { it.status == "done" }?.id
        }
    }

    fun clearBooks() {
        books = emptyList()
        activeBookId = null
    }

    fun selectBook(bookId: String) {
        activeBookId = bookId
    }

    fun cleanAll() {
        if (isProcessing || books.isEmpty()) return
        val ruleList = rulesText.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val currentOptions = options
        val resolver = getApplication<Application>().contentResolver

        isProcessing = true
        books = books.map { it.copy(status = "processing", errorMsg = null) }

        viewModelScope.launch {
            val semaphore = Semaphore(4)
            val snapshot = books
            snapshot.map { task ->
                async(Dispatchers.Default) {
                    semaphore.withPermit {
                        val updatedTask = try {
                            val bytes = withContext(Dispatchers.IO) {
                                resolver.openInputStream(task.uri)?.use { it.readBytes() }
                                    ?: throw IllegalStateException("无法读取文件，请重新导入")
                            }
                            if (NovelCleanerEngine.isExecutableSpoof(bytes)) {
                                task.copy(status = "error", errorMsg = "拦截到伪装可执行文件，已拒绝读取")
                            } else {
                                val res = NovelCleanerEngine.clean(bytes, ruleList, currentOptions, task.restoredLines)
                                task.copy(status = "done", result = res, errorMsg = null)
                            }
                        } catch (e: Exception) {
                            task.copy(status = "error", errorMsg = e.message ?: "处理失败")
                        }
                        stateMutex.withLock {
                            withContext(Dispatchers.Main) {
                                books = books.map { if (it.id == updatedTask.id) updatedTask else it }
                            }
                        }
                    }
                }
            }.awaitAll()

            isProcessing = false
            if (activeBookId == null) {
                activeBookId = books.firstOrNull { it.status == "done" }?.id
            }
            val okCount = books.count { it.status == "done" }
            val errCount = books.count { it.status == "error" }
            statusMessage = if (errCount == 0) "精校完成：共处理 $okCount 本" else "精校完成：成功 $okCount 本，失败 $errCount 本"
        }
    }

    fun restoreAdLine(bookId: String, line: String) {
        val task = books.find { it.id == bookId } ?: return
        val newRestored = task.restoredLines + line
        val ruleList = rulesText.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val resolver = getApplication<Application>().contentResolver
        viewModelScope.launch(Dispatchers.Default) {
            val bytes = withContext(Dispatchers.IO) {
                resolver.openInputStream(task.uri)?.use { it.readBytes() }
            } ?: return@launch
            val res = NovelCleanerEngine.clean(bytes, ruleList, options, newRestored)
            withContext(Dispatchers.Main) {
                books = books.map {
                    if (it.id == bookId) it.copy(restoredLines = newRestored, result = res) else it
                }
                statusMessage = "已恢复该行并重新生成"
            }
        }
    }

    fun dismissReaderPicker() {
        pendingReaderPickerBookId = null
    }

    fun clearPreferredReader() {
        preferredReaderPkg = ""
        preferredReaderLabel = ""
        prefs.edit().remove("preferred_reader_pkg").remove("preferred_reader_label").apply()
        statusMessage = "已清除默认阅读器，下次阅读将重新询问"
    }

    private fun queryTxtReaders(): List<ReaderAppInfo> {
        val app = getApplication<Application>()
        val pm = app.packageManager
        val probe = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(Uri.parse("content://com.mojing.cleaner.probe/test.txt"), "text/plain")
        }
        val resolved = pm.queryIntentActivities(probe, 0)
        return resolved
            .filter { it.activityInfo.packageName != app.packageName }
            .distinctBy { it.activityInfo.packageName }
            .map {
                ReaderAppInfo(
                    packageName = it.activityInfo.packageName,
                    label = it.loadLabel(pm).toString().ifBlank { it.activityInfo.packageName }
                )
            }
    }

    fun openInExternalReader(bookId: String) {
        val book = books.find { it.id == bookId } ?: return
        if (book.result == null) return

        val savedPkg = preferredReaderPkg
        if (savedPkg.isNotEmpty()) {
            launchBookWithPackage(bookId, savedPkg)
            return
        }

        val readers = queryTxtReaders()
        if (readers.size == 1) {
            selectReaderAndOpen(bookId, readers[0], rememberChoice = true)
        } else if (readers.isNotEmpty()) {
            availableReaders = readers
            pendingReaderPickerBookId = bookId
        } else {
            // Fallback to system ACTION_VIEW directly
            launchBookWithPackage(bookId, null)
        }
    }

    fun selectReaderAndOpen(bookId: String, reader: ReaderAppInfo?, rememberChoice: Boolean) {
        pendingReaderPickerBookId = null
        if (rememberChoice && reader != null) {
            preferredReaderPkg = reader.packageName
            preferredReaderLabel = reader.label
            prefs.edit()
                .putString("preferred_reader_pkg", reader.packageName)
                .putString("preferred_reader_label", reader.label)
                .apply()
        }
        launchBookWithPackage(bookId, reader?.packageName)
    }

    private fun launchBookWithPackage(bookId: String, targetPackage: String?) {
        val book = books.find { it.id == bookId } ?: return
        val res = book.result ?: return
        val app = getApplication<Application>()
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val previewDir = File(app.cacheDir, "preview").apply { mkdirs() }
                previewDir.listFiles()?.forEach { it.delete() }
                val baseName = book.name.removeSuffix(".txt").removeSuffix(".TXT")
                val outFile = File(previewDir, "${baseName}_精校预览.txt")
                outFile.writeText(res.outputTxt, Charsets.UTF_8)

                val uri = FileProvider.getUriForFile(app, "${app.packageName}.fileprovider", outFile)
                val intent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, "text/plain")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                    if (!targetPackage.isNullOrEmpty()) {
                        setPackage(targetPackage)
                    }
                }
                app.startActivity(intent)
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    if (!targetPackage.isNullOrEmpty()) {
                        // Saved reader might have been uninstalled; clear and show picker
                        preferredReaderPkg = ""
                        preferredReaderLabel = ""
                        prefs.edit().remove("preferred_reader_pkg").remove("preferred_reader_label").apply()
                        availableReaders = queryTxtReaders()
                        if (availableReaders.isNotEmpty()) {
                            pendingReaderPickerBookId = bookId
                        } else {
                            statusMessage = "无法调用阅读器: ${e.message}"
                        }
                    } else {
                        statusMessage = "未找到可用的外部阅读器: ${e.message}"
                    }
                }
            }
        }
    }

    fun exportAllToFolder(treeUri: Uri) {
        val root = DocumentFile.fromTreeUri(getApplication(), treeUri) ?: return
        val doneBooks = books.filter { it.status == "done" && it.result != null }
        if (doneBooks.isEmpty()) return
        val resolver = getApplication<Application>().contentResolver
        val exportEpub = options.exportEpub

        viewModelScope.launch(Dispatchers.IO) {
            var count = 0
            for (book in doneBooks) {
                val res = book.result ?: continue
                val baseName = book.name.removeSuffix(".txt").removeSuffix(".TXT")
                val outDoc = root.createFile("text/plain", "${baseName}_精校.txt")
                if (outDoc != null) {
                    resolver.openOutputStream(outDoc.uri)?.use {
                        it.write(res.outputTxt.toByteArray(Charsets.UTF_8))
                    }
                    count++
                }
                if (exportEpub) {
                    val epubDoc = root.createFile("application/epub+zip", "${baseName}_精校.epub")
                    if (epubDoc != null) {
                        val epubBytes = NovelCleanerEngine.buildEpubBytes(baseName, res.chapters)
                        resolver.openOutputStream(epubDoc.uri)?.use { it.write(epubBytes) }
                    }
                }
            }
            withContext(Dispatchers.Main) {
                statusMessage = "已批量导出 $count 本精校小说到选定文件夹"
            }
        }
    }

    fun runAiFix(bookId: String, chapterIndex: Int) {
        val book = books.find { it.id == bookId } ?: return
        val ch = book.result?.chapters?.getOrNull(chapterIndex) ?: return
        if (aiEndpoint.isBlank() || aiApiKey.isBlank()) {
            statusMessage = "请先在“设置”中填写可选的 AI API 配置"
            return
        }
        aiTargetChapterIndex = chapterIndex
        aiLoading = true
        aiPreviewResult = null
        viewModelScope.launch {
            val res = AiFixClient.fixChapter(aiEndpoint, aiApiKey, aiModel, ch.bodyText)
            aiLoading = false
            res.onSuccess { aiPreviewResult = it }
                .onFailure { statusMessage = "AI 请求失败: ${it.message}" }
        }
    }

    fun applyAiFix(bookId: String) {
        val chIdx = aiTargetChapterIndex ?: return
        val fixed = aiPreviewResult ?: return
        val task = books.find { it.id == bookId } ?: return
        val res = task.result ?: return
        val updatedChapters = res.chapters.map { ch ->
            if (ch.index == chIdx) {
                val paras = fixed.lines().map { it.trim() }.filter { it.isNotEmpty() }
                ch.copy(paragraphs = paras, bodyText = fixed, charCount = fixed.length)
            } else ch
        }
        val newOutput = updatedChapters.joinToString("\n\n\n") { "${it.title}\n\n${it.bodyText}" }
        books = books.map {
            if (it.id == bookId) it.copy(result = res.copy(chapters = updatedChapters, outputTxt = newOutput)) else it
        }
        aiPreviewResult = null
        aiTargetChapterIndex = null
        statusMessage = "已应用 AI 精校结果"
    }

    fun dismissAiDialog() {
        aiPreviewResult = null
        aiTargetChapterIndex = null
        aiLoading = false
    }
}
