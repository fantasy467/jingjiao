package com.mojing.cleaner.ui

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.activity.compose.PredictiveBackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.Image
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.toBitmap
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.LibraryBooks
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.automirrored.rounded.NoteAdd
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mojing.cleaner.BuildConfig
import com.mojing.cleaner.ui.theme.LocalMojingCardColor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

enum class AppScreen {
    WORKBENCH, REPORT, SETTINGS
}

private fun TextStyle.tabular(): TextStyle = copy(fontFeatureSettings = "tnum")

private enum class SegmentPosition { SINGLE, FIRST, MIDDLE, LAST }

private fun segmentShape(position: SegmentPosition): Shape = when (position) {
    SegmentPosition.SINGLE -> RoundedCornerShape(20.dp)
    SegmentPosition.FIRST -> RoundedCornerShape(
        topStart = 20.dp, topEnd = 20.dp,
        bottomStart = 4.dp, bottomEnd = 4.dp
    )
    SegmentPosition.MIDDLE -> RoundedCornerShape(4.dp)
    SegmentPosition.LAST -> RoundedCornerShape(
        topStart = 4.dp, topEnd = 4.dp,
        bottomStart = 20.dp, bottomEnd = 20.dp
    )
}

@Composable
private fun SettingsSection(
    title: String,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(start = 4.dp, bottom = 8.dp)
        )
        Column(verticalArrangement = Arrangement.spacedBy(2.dp), content = content)
    }
}

@Composable
private fun SettingsSegment(
    position: SegmentPosition,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable () -> Unit
) {
    val shape = segmentShape(position)
    val color = LocalMojingCardColor.current
    if (onClick != null) {
        Surface(
            onClick = onClick,
            modifier = modifier.fillMaxWidth(),
            shape = shape,
            color = color,
            tonalElevation = 0.dp,
            content = content
        )
    } else {
        Surface(
            modifier = modifier.fillMaxWidth(),
            shape = shape,
            color = color,
            tonalElevation = 0.dp,
            content = content
        )
    }
}

@Composable
private fun EmptyState(
    icon: ImageVector,
    title: String,
    description: String,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            icon,
            contentDescription = null,
            modifier = Modifier.size(56.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
        )
        Spacer(Modifier.height(12.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
        Spacer(Modifier.height(4.dp))
        Text(
            description,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MojingApp(vm: MainViewModel) {
    var currentScreen by remember { mutableStateOf(AppScreen.WORKBENCH) }
    var backProgress by remember { mutableFloatStateOf(0f) }
    val snackbarHostState = remember { SnackbarHostState() }
    val scrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior()

    PredictiveBackHandler(enabled = currentScreen != AppScreen.WORKBENCH) { progressFlow ->
        try {
            progressFlow.collect { event ->
                backProgress = event.progress
            }
            backProgress = 0f
            currentScreen = AppScreen.WORKBENCH
        } catch (_: CancellationException) {
            backProgress = 0f
        }
    }

    LaunchedEffect(vm.statusMessage) {
        vm.statusMessage?.let {
            snackbarHostState.showSnackbar(it)
            vm.clearStatusMessage()
        }
    }

    val pickFilesLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) vm.importFiles(uris)
    }
    val pickFolderLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        uri?.let { vm.importFolder(it) }
    }
    val exportFolderLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        uri?.let { vm.exportAllToFolder(it) }
    }

    val hasBooks = vm.books.isNotEmpty()
    val hasDoneBooks = vm.books.any { it.status == "done" }
    val hasPendingBooks = vm.books.any { it.status != "done" }
    val useDark = vm.isDarkMode ?: isSystemInDarkTheme()
    val pageHasCards = currentScreen == AppScreen.SETTINGS || (currentScreen == AppScreen.WORKBENCH && hasBooks)
    val pageBackground = when {
        pageHasCards && !useDark -> MaterialTheme.colorScheme.surfaceContainerLow
        pageHasCards -> MaterialTheme.colorScheme.surface
        useDark -> MaterialTheme.colorScheme.surface
        else -> Color.White
    }

    Scaffold(
        containerColor = pageBackground,
        modifier = (if (currentScreen == AppScreen.REPORT) Modifier.nestedScroll(scrollBehavior.nestedScrollConnection) else Modifier)
            .graphicsLayer {
                if (backProgress > 0f) {
                    val scale = 1f - backProgress * 0.06f
                    scaleX = scale
                    scaleY = scale
                    translationX = backProgress * 64f
                }
            },
        topBar = {
            TopAppBar(
                scrollBehavior = if (currentScreen == AppScreen.REPORT) scrollBehavior else null,
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = pageBackground,
                    scrolledContainerColor = pageBackground
                ),
                navigationIcon = {
                    if (currentScreen != AppScreen.WORKBENCH) {
                        IconButton(onClick = { currentScreen = AppScreen.WORKBENCH }) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回")
                        }
                    }
                },
                title = {
                    when (currentScreen) {
                        AppScreen.SETTINGS -> Text("规则与设置", fontWeight = FontWeight.SemiBold)
                        AppScreen.REPORT -> Text("精校体检报告", fontWeight = FontWeight.SemiBold)
                        else -> {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(MaterialTheme.colorScheme.primaryContainer),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        Icons.Rounded.AutoFixHigh,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                Column {
                                    Text("精校处理", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                    Text("本地极速精校 · MD3", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                },
                actions = {
                    if (currentScreen == AppScreen.WORKBENCH) {
                        IconButton(onClick = { currentScreen = AppScreen.SETTINGS }) {
                            Icon(Icons.Rounded.Settings, contentDescription = "设置")
                        }
                    } else if (currentScreen == AppScreen.REPORT && vm.activeBookId != null) {
                        IconButton(onClick = { vm.openInExternalReader(vm.activeBookId!!) }) {
                            Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = "用外部阅读器打开")
                        }
                    }
                }
            )
        },
        floatingActionButton = {
            if (currentScreen == AppScreen.WORKBENCH && hasBooks) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (hasDoneBooks) {
                        ExtendedFloatingActionButton(
                            onClick = { exportFolderLauncher.launch(null) },
                            containerColor = if (hasPendingBooks) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.primaryContainer,
                            contentColor = if (hasPendingBooks) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onPrimaryContainer,
                            icon = { Icon(Icons.Rounded.DownloadDone, contentDescription = null) },
                            text = { Text("批量导出") }
                        )
                    }
                    if (hasPendingBooks || !hasDoneBooks) {
                        ExtendedFloatingActionButton(
                            onClick = { vm.cleanAll() },
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            icon = {
                                if (vm.isProcessing) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(20.dp),
                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                } else {
                                    Icon(Icons.Rounded.CleaningServices, contentDescription = null)
                                }
                            },
                            text = { Text(if (vm.isProcessing) "精校中..." else "一键精校") }
                        )
                    } else {
                        SmallFloatingActionButton(
                            onClick = { vm.cleanAll() },
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = "重新精校")
                        }
                    }
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbarHostState, modifier = Modifier.imePadding()) }
    ) { innerPadding ->
        AnimatedContent(
            targetState = currentScreen,
            modifier = Modifier
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding),
            transitionSpec = {
                if (targetState != AppScreen.WORKBENCH) {
                    (slideInHorizontally { it / 4 } + fadeIn()) togetherWith (slideOutHorizontally { -it / 6 } + fadeOut())
                } else {
                    (slideInHorizontally { -it / 4 } + fadeIn()) togetherWith (slideOutHorizontally { it / 4 } + fadeOut())
                }
            },
            label = "screen_transition"
        ) { screen ->
            when (screen) {
                AppScreen.WORKBENCH -> WorkbenchScreen(
                    vm = vm,
                    onPickFiles = { pickFilesLauncher.launch(arrayOf("text/plain")) },
                    onPickFolder = { pickFolderLauncher.launch(null) },
                    onOpenReport = { bookId ->
                        vm.selectBook(bookId)
                        currentScreen = AppScreen.REPORT
                    },
                    onOpenReader = { bookId ->
                        vm.selectBook(bookId)
                        vm.openInExternalReader(bookId)
                    }
                )
                AppScreen.REPORT -> ReportScreen(vm = vm)
                AppScreen.SETTINGS -> SettingsScreen(vm = vm)
            }
        }
    }

    vm.pendingReaderPickerBookId?.let { targetBookId ->
        var rememberChoice by remember(targetBookId) { mutableStateOf(true) }
        AlertDialog(
            onDismissRequest = { vm.dismissReaderPicker() },
            title = { Text("选择外部阅读器") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    vm.availableReaders.forEach { reader ->
                        Surface(
                            onClick = { vm.selectReaderAndOpen(targetBookId, reader, rememberChoice) },
                            modifier = Modifier.fillMaxWidth(),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            shape = RoundedCornerShape(12.dp),
                            tonalElevation = 0.dp
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(reader.label, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                                Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .toggleable(
                                value = rememberChoice,
                                role = Role.Checkbox,
                                onValueChange = { rememberChoice = it }
                            )
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(checked = rememberChoice, onCheckedChange = null)
                        Spacer(Modifier.width(4.dp))
                        Text("记住我的选择，下次直接打开", style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { vm.selectReaderAndOpen(targetBookId, null, false) }) {
                    Text("用系统默认方式")
                }
            },
            dismissButton = {
                TextButton(onClick = { vm.dismissReaderPicker() }) { Text("取消") }
            }
        )
    }

    if (vm.aiLoading || vm.aiPreviewResult != null) {
        AlertDialog(
            onDismissRequest = { vm.dismissAiDialog() },
            title = { Text("AI 局部精校预览") },
            text = {
                if (vm.aiLoading) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        CircularProgressIndicator(modifier = Modifier.size(28.dp))
                        Text("正在请求 AI 精校本章节...")
                    }
                } else {
                    Text(vm.aiPreviewResult ?: "", modifier = Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState()))
                }
            },
            confirmButton = {
                if (!vm.aiLoading && vm.aiPreviewResult != null && vm.activeBookId != null) {
                    Button(onClick = { vm.applyAiFix(vm.activeBookId!!) }) {
                        Text("应用修改")
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { vm.dismissAiDialog() }) { Text("关闭") }
            }
        )
    }
}

@Composable
fun WorkbenchScreen(
    vm: MainViewModel,
    onPickFiles: () -> Unit,
    onPickFolder: () -> Unit,
    onOpenReport: (String) -> Unit,
    onOpenReader: (String) -> Unit
) {
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            FilledTonalButton(
                onClick = onPickFiles,
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.AutoMirrored.Rounded.NoteAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("选择 Txt")
            }
            FilledTonalButton(
                onClick = onPickFolder,
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("导入文件夹")
            }
        }

        if (vm.books.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val doneCount = vm.books.count { it.status == "done" }
                Text(
                    "队列 ${vm.books.size} 本 · 已完成 $doneCount",
                    style = MaterialTheme.typography.labelLarge.tabular(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                TextButton(onClick = { vm.clearBooks() }, enabled = !vm.isProcessing) {
                    Text("清空")
                }
            }
        }

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            if (vm.books.isEmpty()) {
                EmptyState(
                    icon = Icons.AutoMirrored.Rounded.LibraryBooks,
                    title = "暂无待处理小说",
                    description = "点击上方按钮批量导入本地 Txt",
                    modifier = Modifier.align(Alignment.Center)
                )
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(vm.books, key = { it.id }) { book ->
                        BookQueueCard(
                            book = book,
                            onOpenReport = { onOpenReport(book.id) },
                            onOpenReader = { onOpenReader(book.id) },
                            onRemove = { vm.removeBook(book.id) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun BookQueueCard(
    book: BookTask,
    onOpenReport: () -> Unit,
    onOpenReader: () -> Unit,
    onRemove: () -> Unit
) {
    Surface(
        onClick = onOpenReader,
        enabled = book.status == "done",
        modifier = Modifier.fillMaxWidth().animateContentSize(),
        shape = RoundedCornerShape(16.dp),
        color = LocalMojingCardColor.current,
        tonalElevation = 0.dp
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        when (book.status) {
                            "done" -> MaterialTheme.colorScheme.primaryContainer
                            "error" -> MaterialTheme.colorScheme.errorContainer
                            else -> MaterialTheme.colorScheme.surfaceContainerHighest
                        }
                    ),
                contentAlignment = Alignment.Center
            ) {
                when (book.status) {
                    "processing" -> CircularProgressIndicator(modifier = Modifier.size(24.dp))
                    "done" -> Icon(Icons.AutoMirrored.Rounded.MenuBook, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    "error" -> Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                    else -> Icon(Icons.Rounded.Description, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    book.name,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(3.dp))
                val res = book.result
                when {
                    book.status == "processing" -> {
                        Text("正在转码与去噪清洗...", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                    }
                    res != null -> {
                        Text(
                            "${res.encoding} · ${res.elapsedMs}ms · ${res.chapters.size}章 · 删广告${res.removedAds.size}条",
                            style = MaterialTheme.typography.bodySmall.tabular(),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    book.errorMsg != null -> {
                        Text(book.errorMsg, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    }
                    else -> {
                        val mb = String.format("%.2f MB", book.sizeBytes / (1024f * 1024f))
                        Text("$mb · 等待精校", style = MaterialTheme.typography.bodySmall.tabular(), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }

            if (book.status == "done") {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    FilledTonalButton(
                        onClick = onOpenReader,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp)
                    ) {
                        Text("阅读")
                    }
                    TextButton(
                        onClick = onOpenReport,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                    ) {
                        Text("报告")
                    }
                }
            } else if (book.status != "processing") {
                IconButton(onClick = onRemove) {
                    Icon(Icons.Rounded.Close, contentDescription = "移除", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReportScreen(vm: MainViewModel) {
    val book = vm.books.find { it.id == vm.activeBookId } ?: vm.books.firstOrNull { it.status == "done" }
    val res = book?.result
    if (book == null || res == null) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            EmptyState(
                icon = Icons.Rounded.Description,
                title = "暂无可查看的体检报告",
                description = "完成精校后可在此查看章节异常与已删广告"
            )
        }
        return
    }

    val pagerState = rememberPagerState(pageCount = { 3 })
    val scope = rememberCoroutineScope()

    var headerHeightPx by remember { mutableFloatStateOf(0f) }
    var headerOffsetPx by remember { mutableFloatStateOf(0f) }

    val nestedScrollConnection = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (headerHeightPx <= 0f) return Offset.Zero
                val delta = available.y
                val newOffset = (headerOffsetPx + delta).coerceIn(-headerHeightPx, 0f)
                val consumed = newOffset - headerOffsetPx
                headerOffsetPx = newOffset
                return Offset(0f, consumed)
            }
        }
    }

    val collapsedFraction = if (headerHeightPx > 0f) (-headerOffsetPx / headerHeightPx).coerceIn(0f, 1f) else 0f

    Column(modifier = Modifier.fillMaxSize().nestedScroll(nestedScrollConnection)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .let { mod ->
                    if (headerHeightPx > 0f) {
                        val visibleHeightDp = with(LocalDensity.current) {
                            (headerHeightPx + headerOffsetPx).coerceAtLeast(0f).toDp()
                        }
                        mod.height(visibleHeightDp)
                    } else mod
                }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .onSizeChanged { size ->
                        if (headerHeightPx == 0f && size.height > 0) {
                            headerHeightPx = size.height.toFloat()
                        }
                    }
                    .padding(horizontal = 16.dp, vertical = 10.dp)
            ) {
                Text(book.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(10.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatPill("章节", "${res.chapters.size}", Modifier.weight(1f))
                    StatPill("清广告", "${res.removedAds.size}", Modifier.weight(1f))
                    StatPill("合并换行", "${res.linesMerged}", Modifier.weight(1f))
                    StatPill("预警", "${res.warnings.size}", Modifier.weight(1f))
                }
            }
        }

        Surface(
            color = if (collapsedFraction > 0.5f) MaterialTheme.colorScheme.surfaceContainerLow else Color.Transparent,
            modifier = Modifier.fillMaxWidth()
        ) {
            PrimaryTabRow(
                selectedTabIndex = pagerState.currentPage,
                divider = {}
            ) {
                Tab(
                    selected = pagerState.currentPage == 0,
                    onClick = { scope.launch { pagerState.animateScrollToPage(0) } },
                    text = { Text("异常 (${res.warnings.size})", style = MaterialTheme.typography.titleSmall.tabular()) }
                )
                Tab(
                    selected = pagerState.currentPage == 1,
                    onClick = { scope.launch { pagerState.animateScrollToPage(1) } },
                    text = { Text("已删广告 (${res.removedAds.size})", style = MaterialTheme.typography.titleSmall.tabular()) }
                )
                Tab(
                    selected = pagerState.currentPage == 2,
                    onClick = { scope.launch { pagerState.animateScrollToPage(2) } },
                    text = { Text("标准目录", style = MaterialTheme.typography.titleSmall) }
                )
            }
        }

        HorizontalPager(
            state = pagerState,
            modifier = Modifier.weight(1f).fillMaxWidth()
        ) { page ->
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(vertical = 8.dp)
            ) {
                when (page) {
                    0 -> {
                        if (res.warnings.isEmpty()) {
                            item {
                                Box(modifier = Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                                    Text("章节序号连贯、字数正常，未检测到明显缺章或防盗章。", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        } else {
                            items(res.warnings) { w ->
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Surface(
                                                color = MaterialTheme.colorScheme.errorContainer,
                                                shape = RoundedCornerShape(6.dp)
                                            ) {
                                                Text(
                                                    w.type,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onErrorContainer
                                                )
                                            }
                                            Text(w.chapterTitle, fontWeight = FontWeight.Medium, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                        Spacer(Modifier.height(4.dp))
                                        Text(w.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Spacer(Modifier.width(8.dp))
                                    TextButton(onClick = { vm.runAiFix(book.id, w.chapterIndex) }) {
                                        Text("AI 精校")
                                    }
                                }
                            }
                        }
                    }
                    1 -> {
                        if (res.removedAds.isEmpty()) {
                            item {
                                Box(modifier = Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                                    Text("未检测到广告或杂音。", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        } else {
                            items(res.removedAds.take(200)) { ad ->
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(ad.line, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                                        Spacer(Modifier.height(2.dp))
                                        Text("${ad.reason} · ${ad.chapterTitle}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    TextButton(onClick = { vm.restoreAdLine(book.id, ad.line) }) { Text("恢复") }
                                }
                            }
                        }
                    }
                    2 -> items(res.chapters) { ch ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 11.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(ch.title, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Spacer(Modifier.width(12.dp))
                            Text("${ch.charCount} 字", style = MaterialTheme.typography.labelSmall.tabular(), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun StatPill(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(12.dp),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(vertical = 8.dp, horizontal = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(value, style = MaterialTheme.typography.titleMedium.tabular(), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** 将 drawable 资源保存为 PNG 到系统相册，返回是否成功。 */
private fun saveQrToGallery(context: Context, resId: Int): Boolean {
    return try {
        val drawable = ContextCompat.getDrawable(context, resId) ?: return false
        val bitmap: Bitmap = drawable.toBitmap()
        val displayName = "jingjiao_sponsor_${System.currentTimeMillis()}.png"
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, displayName)
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/Jingjiao")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        }
        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        } else {
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        }
        val uri = context.contentResolver.insert(collection, values) ?: return false
        val ok = context.contentResolver.openOutputStream(uri)?.use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        } ?: false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            context.contentResolver.update(uri, values, null, null)
        }
        ok
    } catch (e: Exception) {
        false
    }
}

@Composable
private fun SettingsScreen(vm: MainViewModel) {
    var localRules by remember(vm.rulesText) { mutableStateOf(vm.rulesText) }
    var endpoint by remember { mutableStateOf(vm.aiEndpoint) }
    var apiKey by remember { mutableStateOf(vm.aiApiKey) }
    var model by remember { mutableStateOf(vm.aiModel) }
    var showSponsor by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val githubUrl = "https://github.com/fantasy467/jingjiao"
    val openGithub = {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(githubUrl)))
    }
    val saveRequest = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val qrId = context.resources.getIdentifier("sponsor_qr", "drawable", context.packageName)
        if (granted && qrId != 0) {
            val ok = saveQrToGallery(context, qrId)
            vm.showMessage(if (ok) "收款码已保存到相册" else "保存失败")
        } else {
            vm.showMessage("需要存储权限才能保存图片")
        }
    }
    val onSaveQr = {
        val qrId = context.resources.getIdentifier("sponsor_qr", "drawable", context.packageName)
        if (qrId == 0) {
            vm.showMessage("收款码未配置")
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
        ) {
            val ok = saveQrToGallery(context, qrId)
            vm.showMessage(if (ok) "收款码已保存到相册" else "保存失败")
        } else {
            saveRequest.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        }
    }

    if (showSponsor) {
        val qrId = context.resources.getIdentifier("sponsor_qr", "drawable", context.packageName)
        AlertDialog(
            onDismissRequest = { showSponsor = false },
            title = { Text("赞助支持", style = MaterialTheme.typography.headlineSmall) },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    if (qrId != 0) {
                        Image(
                            painter = painterResource(id = qrId),
                            contentDescription = "微信收款码",
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 200.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("收款码未配置", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Text("感谢你的支持！", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
            confirmButton = {
                Button(onClick = onSaveQr) {
                    Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("保存图片")
                }
            },
            dismissButton = {
                TextButton(onClick = { showSponsor = false }) { Text("关闭") }
            }
        )
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .imePadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 40.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        item {
            SettingsSection(title = "外观与排版设置") {
                SettingSwitchRow("深色模式", vm.isDarkMode ?: false, SegmentPosition.FIRST) {
                    vm.setDarkMode(it)
                }
                SettingSwitchRow("统一章节标题格式", vm.options.normalizeChapters, SegmentPosition.MIDDLE) {
                    vm.updateOptions(vm.options.copy(normalizeChapters = it))
                }
                SettingSwitchRow("智能合并错误硬换行", vm.options.mergeHardWraps, SegmentPosition.MIDDLE) {
                    vm.updateOptions(vm.options.copy(mergeHardWraps = it))
                }
                SettingSwitchRow("段首统一两全角空格", vm.options.indentTwoSpaces, SegmentPosition.MIDDLE) {
                    vm.updateOptions(vm.options.copy(indentTwoSpaces = it))
                }
                SettingSwitchRow("跨章节高频重复广告挖掘", vm.options.enableFreqMining, SegmentPosition.MIDDLE) {
                    vm.updateOptions(vm.options.copy(enableFreqMining = it))
                }
                SettingSwitchRow("导出时额外生成 EPUB（可选）", vm.options.exportEpub, SegmentPosition.MIDDLE) {
                    vm.updateOptions(vm.options.copy(exportEpub = it))
                }
                SettingsSegment(position = SegmentPosition.LAST) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("默认外部阅读器", style = MaterialTheme.typography.bodyLarge)
                            Text(
                                if (vm.preferredReaderLabel.isNotEmpty()) vm.preferredReaderLabel else "未设置（首次点击时询问）",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (vm.preferredReaderPkg.isNotEmpty()) {
                            TextButton(onClick = { vm.clearPreferredReader() }) {
                                Text("重选")
                            }
                        }
                    }
                }
            }
        }

        item {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "抗变形去广告规则库",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier
                            .weight(1f)
                            .padding(start = 4.dp, end = 8.dp)
                    )
                    TextButton(onClick = { vm.resetRules() }) { Text("恢复默认") }
                }
                SettingsSegment(position = SegmentPosition.SINGLE) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        OutlinedTextField(
                            value = localRules,
                            onValueChange = { localRules = it },
                            modifier = Modifier.fillMaxWidth(),
                            minLines = 4,
                            maxLines = 6,
                            label = { Text("每行一条关键词") }
                        )
                        Spacer(Modifier.height(10.dp))
                        Button(onClick = { vm.saveRules(localRules) }, modifier = Modifier.align(Alignment.End)) {
                            Text("保存规则")
                        }
                    }
                }
            }
        }

        item {
            SettingsSection(title = "可选 AI 局部精校（默认不调用）") {
                SettingsSegment(position = SegmentPosition.SINGLE) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = endpoint, onValueChange = { endpoint = it }, label = { Text("API Endpoint") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                        OutlinedTextField(value = apiKey, onValueChange = { apiKey = it }, label = { Text("API Key") }, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth(), singleLine = true)
                        OutlinedTextField(value = model, onValueChange = { model = it }, label = { Text("模型名") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                        Button(onClick = { vm.saveAiConfig(endpoint, apiKey, model) }, modifier = Modifier.align(Alignment.End)) {
                            Text("保存 AI 配置")
                        }
                    }
                }
            }
        }

        item {
            SettingsSection(title = "关于") {
                SettingsSegment(position = SegmentPosition.FIRST) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("版本", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            BuildConfig.VERSION_NAME,
                            style = MaterialTheme.typography.bodyLarge.tabular(),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                SettingsSegment(position = SegmentPosition.MIDDLE, onClick = openGithub) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("GitHub 仓库", style = MaterialTheme.typography.bodyLarge)
                            Text(githubUrl, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                        }
                        Spacer(Modifier.width(8.dp))
                        Icon(
                            Icons.AutoMirrored.Rounded.OpenInNew,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                SettingsSegment(position = SegmentPosition.LAST, onClick = { showSponsor = true }) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("赞助支持", style = MaterialTheme.typography.bodyLarge)
                            Text("如果对你有帮助，可以请作者喝杯咖啡", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Spacer(Modifier.width(8.dp))
                        Icon(
                            Icons.Rounded.Favorite,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingSwitchRow(
    title: String,
    checked: Boolean,
    position: SegmentPosition = SegmentPosition.SINGLE,
    onCheckedChange: (Boolean) -> Unit
) {
    SettingsSegment(position = position) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .toggleable(
                    value = checked,
                    role = Role.Switch,
                    onValueChange = onCheckedChange
                )
                .padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Switch(checked = checked, onCheckedChange = null)
        }
    }
}
