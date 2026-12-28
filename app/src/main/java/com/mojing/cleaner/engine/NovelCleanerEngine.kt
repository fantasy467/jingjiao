package com.mojing.cleaner.engine

import org.mozilla.universalchardet.UniversalDetector
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

data class CleanOptions(
    val normalizeChapters: Boolean = true,
    val mergeHardWraps: Boolean = true,
    val indentTwoSpaces: Boolean = true,
    val enableFreqMining: Boolean = true,
    val exportEpub: Boolean = false
)

data class CleanedChapter(
    val index: Int,
    val volNum: Int?,
    val num: Int?,
    val title: String,
    var paragraphs: List<String>,
    var bodyText: String,
    var charCount: Int,
    val isSpecial: Boolean = false
)

data class RemovedAd(
    val line: String,
    val reason: String,
    val chapterTitle: String
)

data class ChapterWarning(
    val type: String,
    val chapterIndex: Int,
    val chapterTitle: String,
    val detail: String
)

data class CleanResult(
    val encoding: String,
    val elapsedMs: Long,
    val chapters: List<CleanedChapter>,
    val removedAds: List<RemovedAd>,
    val warnings: List<ChapterWarning>,
    val linesMerged: Int,
    val outputTxt: String
)

object NovelCleanerEngine {

    val DEFAULT_RULES = listOf(
        "biquge", "笔趣阁", "顶点小说", "飘天文学", "xbiquge", "quanben",
        "上一章", "下一章", "加入书签", "投推荐票", "投月票", "章节报错",
        "最新章节", "最新网址", "请记住本书域名", "手机阅读", "天才一秒记住",
        "一秒记住", "免费阅读", "无弹窗", "更新最快", "章节错误请点此",
        "点此举报", "推荐阅读", "本章未完", "点击下一页继续阅读",
        "本书由", "拒绝盗版", "24小时内删除", "支持订阅正版",
        "合理安排阅读时间", "杜绝沉迷", "更多全网小说尽在",
        "ps求月票", "求订阅", "求打赏", "qq群", "微信公众号"
    )

    private val SHORT_NAV_RULES = setOf(
        "上一章", "下一章", "加入书签", "投推荐票", "投月票", "章节报错",
        "最新章节", "推荐阅读", "本章未完", "求订阅", "求打赏", "手机阅读"
    )

    private val AUTHOR_NOTE_PREFIX = Regex("""^\s*(作者的话|作者注|作者有话说|作者ps|作者感言|ps[：:])""", RegexOption.IGNORE_CASE)
    private val LEADING_DECOR_REGEX = Regex("""^[\s\*=#~☆◆●■【\[『「（\(—\-·]+""")
    private val TRAILING_DECOR_REGEX = Regex("""[\s\*=#~☆◆●■】\]』」\)）—\-·]+$""")

    // Group-ad prefix/line: e.g. "【月漪免费外群1号】—— 176132292" or "【月漪中转群2号】 —— 617128448..."
    private val GROUP_AD_PREFIX_REGEX = Regex("""^\s*【[^】]{1,24}(?:群|整理|首发|独家|小说|资源)[^】]{0,12}】\s*[—\-:：]*\s*\d{5,12}\s*""")

    private val VOL_PREFIX_REGEX = Regex(
        """^(?:第\s*([零〇一二两三四五六七八九十百千万0-9]+)\s*([卷季])|卷\s*([零〇一二两三四五六七八九十百千万0-9]+)|正文卷?|VIP卷|作品相关)\s*([^：:\-第\d\n]*)[：:\-\s]*(.*)$""",
        RegexOption.IGNORE_CASE
    )
    private val STD_CHAPTER_REGEX = Regex(
        """^(?:第\s*([零〇一二两三四五六七八九十百千万0-9]+)\s*([章节回话集篇])(?![分])|(?:Chapter|Section|Part)\s+(\d+))(?:\s*[】:：\-\s])?\s*(.*)$""",
        RegexOption.IGNORE_CASE
    )
    private val CN_NUM_TITLE_REGEX = Regex(
        """^([零〇一二两三四五六七八九十百千万]+)\s*(?:章|回|节|话)?\s*[\s、\.．:：\-]+\s*([^\s].*)$"""
    )
    private val ARABIC_NUM_TITLE_REGEX = Regex(
        """^(\d{1,4})\s*[\s、\.．:：\-]+\s*([^\d\s].*)$"""
    )
    private val PURE_NUM_REGEX = Regex("""^(?:(\d{1,4})|([零〇一二两三四五六七八九十百千万]{1,7}))$""")
    private val SPECIAL_CHAPTER_REGEX = Regex("""^(前言/序|前言|序言|序章|序幕|序|楔子|引子|内容简介|作者简介|简介|作品相关|题记|卷首语|目录|关于本书|人物卡|致谢|感言|尾声|终章|后记|大结局|番外.*)$""")
    private val SYMBOL_HEADING_REGEX = Regex("""^(?:[☆★◆●■※✦]+[\s、\.．:：]+(.{2,35})|={2,}\s*(.{2,35}?)\s*={2,}|-{3,}\s*(.{2,35}?)\s*-{3,}|【([^】]{2,35})】)$""")
    private val TRAILING_NUM_REGEX = Regex("""^([^\d]{2,24}?)\s*(?:[\(（](\d{1,4})[\)）]|(\d{1,4}))$""")

    private val DOMAIN_REGEX = Regex("""(?:https?://)?(?:www\.)?[a-z0-9\-]{2,20}\.(?:com|cn|net|org|cc|la|me|xyz|info|tv|tw)""", RegexOption.IGNORE_CASE)
    private val INVISIBLE_REGEX = Regex("""[\u200B-\u200D\uFEFF\u00AD\u2060]""")
    private val END_PUNCT_REGEX = Regex("""[。？！…”』」】\)\.\?!]$""")
    private val START_QUOTE_REGEX = Regex("""^[“『「【（\(]""")
    private val GARBLED_CHARS_REGEX = Regex("""[\uFFFD\u25A0\u25A1\u25CF\u25CB\u00A4\u00A7]+""")
    private val ROMAN_NUM_REGEX = Regex("""^[IVXLCDM]{2,}$""")

    private val NAV_TOKENS = listOf(
        "点击下一页继续阅读", "下一页继续阅读", "加入书签", "加入书架", "投推荐票", "章节报错",
        "上一章", "下一章", "上一页", "下一页", "章节目录", "返回目录", "返回书页", "返回首页",
        "最新章节", "推荐阅读", "本章未完", "手机阅读", "求订阅", "求打赏", "目录", "书架", "首页"
    ).map { normalizeForMatch(it) }.filter { it.isNotEmpty() }

    private fun isPureNavigationLine(line: String): Boolean {
        val norm = normalizeForMatch(line)
        if (norm.isEmpty()) return false
        var rest = norm
        var matched = false
        for (tok in NAV_TOKENS) {
            if (rest.contains(tok)) {
                rest = rest.replace(tok, "")
                matched = true
            }
        }
        return matched && rest.isEmpty()
    }

    private val AD_HINT_KEYWORDS = listOf(
        "www", "http", ".com", ".cn", ".net", ".cc",
        "qq群", "加群", "外群", "中转群", "群主", "私聊",
        "最新章节", "投推荐票", "推荐票", "投月票", "求月票", "求订阅", "求打赏",
        "加入书签", "章节报错", "最新网址", "请记住本书", "域名",
        "免费阅读", "无弹窗", "更新最快", "本章未完", "待续", "下一页继续阅读",
        "txt下载", "公众号", "微信公众号", "vip章节",
        "本书由", "版权归", "拒绝盗版", "试读", "支持订阅正版", "24小时内删除",
        "提取", "月漪", "杜绝沉迷", "合理安排阅读时间"
    )

    // CJK radicals, strokes, and isolated component chars that never appear standalone in normal Chinese prose
    private val gb2312Charset: Charset? = runCatching { Charset.forName("GB2312") }.getOrNull()
    // 0 = uncached, 1 = common GB2312 Level-1, 2 = rare/traditional/variant (zero boxing, O(1))
    private val rareCjkTable = ByteArray(65536)
    private val MULTI_SPACE_REGEX = Regex("""\s{2,}""")

    private fun isRareOrObfuscatedCjk(c: Char): Boolean {
        val code = c.code
        if (code !in 0x4E00..0x9FA5) return false
        val cached = rareCjkTable[code].toInt()
        if (cached != 0) return cached == 2
        if (c in RARE_OR_OBFUSCATED_CJK) {
            rareCjkTable[code] = 2
            return true
        }
        val cs = gb2312Charset ?: return false
        // Full GB2312 (Level-1 0xB0..0xD7 + Level-2 0xD8..0xF7 = 6,763 chars) covers everyday prose,
        // names, and literary words (e.g. 尴尬/嘀咕/眸蹙/黛/氤氲). Only chars completely outside
        // GB2312 (rare/traditional/variant chars like 隩/劙/鑐/燐/俬/叄/貳/爾/兒/漻/倆/飼/鄔) are flagged.
        val isRare = try {
            val bytes = c.toString().toByteArray(cs)
            !(bytes.size == 2 && (bytes[0].toInt() and 0xFF) in 0xB0..0xF7)
        } catch (_: Exception) {
            true
        }
        rareCjkTable[code] = if (isRare) 2 else 1
        return isRare
    }

    private fun isNonStandardObfuscationUnicode(c: Char): Boolean {
        val code = c.code
        // Legitimate ranges in Chinese web novels:
        if (code in 0x4E00..0x9FA5) return false // Common CJK
        if (code in 0x0020..0x007E) return false // Printable ASCII (handled separately)
        if (c.isWhitespace()) return false
        // Standard CJK & fullwidth punctuation allowed in Chinese prose
        if (c in "，。？！；：“”‘’（）《》【】『』「」—…·、～﹏￥") return false
        if (code in 0xFF01..0xFF5E) {
            // Fullwidth ASCII letters/digits/punct are okay except rare halfwidth katakana (0xFF65..0xFF9F)
            return false
        }
        // Decorative heading stars/bullets sometimes used by authors (single chars, won't trigger alone unless clustered)
        if (c in "☆★◆●■※✦℃°×÷±") return false
        // Standard emoji / misc symbols / dingbats (hearts, stars, faces, etc.) are legitimate expressive content.
        if (code in 0x2600..0x27BF) return false
        if (code in 0xD800..0xDFFF) return false // UTF-16 surrogate pairs used by emoji
        if (code in 0xFE00..0xFE0F) return false // Variation selectors (emoji presentation)
        if (code == 0x200D) return false // Zero-width joiner
        // Anything else (Circled digits, Kana, Halfwidth Kana, CJK Strokes, Radicals, Number Forms Ⅹ, Cyrillic, Greek, Box Drawing, CJK Ext-A, etc.) is obfuscation!
        return true
    }

    private val STANDALONE_RADICALS_AND_STROKES = setOf(
        '氵', '丿', '乁', '亅', '乄', '乀', '乛', '亻', '讠', '饣', '纟', '犭', '忄', '扌', '阝', '礻', '衤', '钅',
        '艹', '竹', '疒', '广', '厂', '匚', '凵', '冂', '冖', '宀', '尸', '廴', '彳', '彡',
        '々', '〆', '〃', 'ヶ', 'ヵ', 'ノ', 'ﾉ'
    )

    // Only genuine rare/obfuscation variants outside normal Simplified Chinese prose
    private val RARE_OR_OBFUSCATED_CJK = setOf(
        '貳', '叄', '陸', '鄔', '劙', '鑐', '燐', '俬', '隩', '爾', '兒', '漻', '倆', '飼', '齊'
    )

    // Weak supporting tokens: financial numerals & common obfuscation substitutes (never trigger alone)
    private val WEAK_FINANCIAL_CJK = setOf(
        '壹', '贰', '叁', '肆', '伍', '陆', '柒', '捌', '玖', '拾', '佰', '仟'
    )

    private val COMMON_TRADITIONAL_MARKERS = setOf(
        '這', '個', '來', '過', '還', '沒', '點', '樣', '經', '頭', '發',
        '變', '實', '現', '體', '對', '於', '從', '無', '與', '為', '們', '會', '裡', '邊', '後',
        '話', '說', '請', '讓', '國', '學', '門', '開', '關', '見', '氣', '長', '時', '間'
    )

    private fun isLikelyTraditionalBook(text: String): Boolean {
        val sampleLen = minOf(text.length, 4000)
        if (sampleLen < 100) return false
        var cjk = 0
        var trad = 0
        for (i in 0 until sampleLen) {
            val c = text[i]
            if (c.code in 0x4E00..0x9FA5) {
                cjk++
                if (c in COMMON_TRADITIONAL_MARKERS) trad++
            }
        }
        return cjk >= 60 && trad * 100 / cjk >= 5
    }

    private val NORMAL_ASCII_TERMS = setOf(
        "ac", "hp", "mp", "xp", "lv", "dc", "vs", "ps", "ok", "qq", "id", "no",
        "vip", "mvp", "dnd", "atk", "def", "str", "dex", "con", "int", "wis", "cha",
        "npc", "boss", "exp", "kg", "cm", "mm", "km", "ml"
    )

    fun isExecutableSpoof(bytes: ByteArray): Boolean {
        if (bytes.size < 4) return false
        if (bytes[0] == 0x4D.toByte() && bytes[1] == 0x5A.toByte()) return true
        if (bytes[0] == 0x7F.toByte() && bytes[1] == 0x45.toByte() && bytes[2] == 0x4C.toByte() && bytes[3] == 0x46.toByte()) return true
        return false
    }

    private fun scoreChineseText(text: String): Int {
        var cjk = 0
        var bad = 0
        val len = minOf(text.length, 8000)
        for (i in 0 until len) {
            val code = text[i].code
            if (code in 0x4E00..0x9FA5) cjk++
            else if (code == 0xFFFD) bad += 5
        }
        return cjk - bad * 10
    }

    fun decodeSmart(bytes: ByteArray): Pair<String, String> {
        if (bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()) {
            return String(bytes, 3, bytes.size - 3, Charsets.UTF_8) to "UTF-8-BOM"
        }
        if (bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) {
            return String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE) to "UTF-16LE"
        }
        if (bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
            return String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE) to "UTF-16BE"
        }

        try {
            val decoder = Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
            val decoded = decoder.decode(ByteBuffer.wrap(bytes)).toString()
            return decoded to "UTF-8"
        } catch (_: Exception) {
        }

        val detector = UniversalDetector(null)
        val sampleSize = minOf(bytes.size, 65536)
        detector.handleData(bytes, 0, sampleSize)
        if (bytes.size > 131072) {
            val mid = bytes.size / 2
            detector.handleData(bytes, mid, minOf(32768, bytes.size - mid))
        }
        detector.dataEnd()
        val detected = detector.detectedCharset
        detector.reset()

        val gbCharset = runCatching { Charset.forName("GB18030") }.getOrElse { Charset.forName("GBK") }
        val textGb = String(bytes, gbCharset)
        val textUtf = String(bytes, Charsets.UTF_8)

        if (detected != null && detected.equals("UTF-8", ignoreCase = true) && scoreChineseText(textUtf) > scoreChineseText(textGb)) {
            return textUtf to "UTF-8(混合修复)"
        }

        return if (scoreChineseText(textGb) >= scoreChineseText(textUtf)) {
            textGb to "GB18030/GBK"
        } else {
            textUtf to "UTF-8(混合修复)"
        }
    }

    private fun isNoiseChar(ch: Char): Boolean {
        return when (ch) {
            ' ', '\t', '\n', '\r', '*', '.', '-', '_', '~', '`', '!', '@', '#', '$', '%', '^', '&',
            '(', ')', '[', ']', '【', '】', '《', '》', '<', '>', '/', '\\', '|', '+', '=', '?',
            ',', '，', '。', '！', '？', '：', '；', '“', '”', '\'', '"', '、', '—', '…' -> true
            else -> false
        }
    }

    private fun normalizeForMatch(str: String): String {
        val sb = StringBuilder(str.length)
        for (i in 0 until str.length) {
            var c = str[i].code
            if (c == 0x3000) {
                continue
            } else if (c in 0xFF01..0xFF5E) {
                c -= 0xFEE0
            }
            var ch = c.toChar()
            if (ch in 'A'..'Z') ch = (c + 32).toChar()
            if (!isNoiseChar(ch)) {
                sb.append(ch)
            }
        }
        return sb.toString()
    }

    private fun chineseNumToInt(str: String): Int {
        str.toIntOrNull()?.let { return it }
        var total = 0
        var section = 0
        var num = 0
        for (ch in str) {
            val digit = when (ch) {
                '零', '〇' -> 0
                '一' -> 1
                '二', '两' -> 2
                '三' -> 3
                '四' -> 4
                '五' -> 5
                '六' -> 6
                '七' -> 7
                '八' -> 8
                '九' -> 9
                else -> -1
            }
            if (digit >= 0) {
                num = digit
            } else {
                val u = when (ch) {
                    '十' -> 10
                    '百' -> 100
                    '千' -> 1000
                    '万' -> 10000
                    else -> 0
                }
                if (u == 10000) {
                    section = (section + num) * 10000
                    total += section
                    section = 0
                    num = 0
                } else if (u > 0) {
                    if (num == 0 && u == 10 && section == 0) num = 1
                    section += num * u
                    num = 0
                }
            }
        }
        return total + section + num
    }

    /**
     * Generalized Bridged Sliding-Window Noise Stripper.
     * Detects clusters of non-standard characters (circled digits, kana/radicals/strokes, code/math symbols,
     * stray quotes/question marks, short lowercase pinyin, Roman numerals, rare/traditional CJK)
     * even when separated by spaces or brackets, and strips the entire bridged noise span.
     */
    private fun stripGarbledNoiseSpans(
        text: String,
        chapterTitle: String,
        removedAds: MutableList<RemovedAd>,
        isTraditionalBook: Boolean = false
    ): String {
        val n = text.length
        if (n < 4) return text

        // 单字重复的拟声/语气词（如 齁齁齁、哈哈哈哈、齁齁齁❤️）属于正常正文，不按乱码水印清理
        val repeatedCjk = text.filter { it.code in 0x4E00..0x9FA5 }
        if (repeatedCjk.length >= 2 && repeatedCjk.all { it == repeatedCjk[0] } &&
            text.none { it in STANDALONE_RADICALS_AND_STROKES || it.code in 0x3040..0x30FF }
        ) {
            return text
        }

        var hasAnyStrongAnchor = false
        for (i in 0 until n) {
            val c = text[i]
            if (
                isNonStandardObfuscationUnicode(c) ||
                c in STANDALONE_RADICALS_AND_STROKES ||
                c in "^~|{}_`@" ||
                (!isTraditionalBook && isRareOrObfuscatedCjk(c)) ||
                (c == '/' && i + 1 < n && text[i + 1] == '*') ||
                (c == '*' && i + 1 < n && text[i + 1] == '/') ||
                (c == '?' && i + 1 < n && (text[i + 1] == '"' || text[i + 1] == '\''))
            ) {
                hasAnyStrongAnchor = true
                break
            }
            if (c == '\'') {
                val prevAsciiLetter = i > 0 && (text[i - 1] in 'a'..'z' || text[i - 1] in 'A'..'Z')
                val nextAsciiLetter = i + 1 < n && (text[i + 1] in 'a'..'z' || text[i + 1] in 'A'..'Z')
                if (!(prevAsciiLetter && nextAsciiLetter)) {
                    hasAnyStrongAnchor = true
                    break
                }
            }
            if (c in 'A'..'Z' && i + 1 < n && text[i + 1] in 'A'..'Z') {
                val prevWord = i > 0 && (text[i - 1] in 'a'..'z' || text[i - 1] in 'A'..'Z')
                if (!prevWord) {
                    var j = i + 1
                    while (j < n && text[j] in 'A'..'Z') j++
                    if (ROMAN_NUM_REGEX.matches(text.substring(i, j))) {
                        hasAnyStrongAnchor = true
                        break
                    }
                }
            }
        }
        if (!hasAnyStrongAnchor) return text

        // cat: 1=nonStdUnicode/radical, 2=symbol, 4=ascii/roman, 8=digit, 16=rareCjk, 32=weakFinancialCjk
        data class SpanToken(val start: Int, val end: Int, val score: Int, val isStrong: Boolean, val cat: Int)
        val tokens = mutableListOf<SpanToken>()

        var i = 0
        while (i < n) {
            val c = text[i]
            val code = c.code

            // 1. Any non-standard Unicode (kana, halfwidth kana, CJK strokes/radicals, number forms, Cyrillic, circled digits, Ext-A) -> STRONG
            if (isNonStandardObfuscationUnicode(c) || c in STANDALONE_RADICALS_AND_STROKES) {
                tokens.add(SpanToken(i, i + 1, 3, true, 1))
                i++
                continue
            }

            // 2. Unnatural inline noise symbols (^ ~ | { } _ ` @ # $ % & \) -> STRONG
            if (c in "^~|{}_`@#\$%&\\") {
                var j = i + 1
                while (j < n && text[j] in "^~|{}_`@#\$%&\\*/=+.") j++
                tokens.add(SpanToken(i, j, 3, true, 2))
                i = j
                continue
            }

            // 3. Multi-symbol combos like /*, *., ?", '* -> STRONG; single +, =, *, / -> WEAK
            if (c in "*/=+?'\"" || (c == '-' && i + 1 < n && text[i + 1] != '-')) {
                if ((c == '/' && i + 1 < n && text[i + 1] == '*') ||
                    (c == '*' && i + 1 < n && text[i + 1] in "./") ||
                    (c == '?' && i + 1 < n && (text[i + 1] == '"' || text[i + 1] == '\''))) {
                    tokens.add(SpanToken(i, i + 2, 3, true, 2))
                    i += 2
                    continue
                }
                if (c == '\'' || c == '"') {
                    // 整行被同一对 ASCII 引号包裹时视为正常引述（如 '本道'、"椅面"、'本道'。），不把首尾引号当乱码锚点
                    val lastContentIdx = text.indexOfLast { it !in "。！？…，,.!?;； \t\u3000" }
                    val isWrappedLine = lastContentIdx > 0 && text[0] == c && text[lastContentIdx] == c
                    val isWrappingQuote = isWrappedLine && (i == 0 || i == lastContentIdx)
                    if (isWrappingQuote) {
                        i++
                        continue
                    }
                    val prevAscii = i > 0 && (text[i - 1] in 'a'..'z' || text[i - 1] in 'A'..'Z')
                    val nextAscii = i + 1 < n && (text[i + 1] in 'a'..'z' || text[i + 1] in 'A'..'Z')
                    if (!(c == '\'' && prevAscii && nextAscii)) {
                        val prevAdj = i > 0 && (text[i - 1].code in 0x4E00..0x9FA5 || text[i - 1] in "*/=+^~?!")
                        val nextAdj = i + 1 < n && (text[i + 1].code in 0x4E00..0x9FA5 || text[i + 1] in "*/=+^~?!")
                        if (prevAdj || nextAdj) {
                            tokens.add(SpanToken(i, i + 1, 3, true, 2))
                        }
                    }
                    i++
                    continue
                }
                tokens.add(SpanToken(i, i + 1, 1, false, 2))
                i++
                continue
            }

            // 4. ASCII letter runs (skip normal abbreviations like AC, dc, hp, dnd, and dice like 1d6)
            if (c in 'a'..'z' || c in 'A'..'Z') {
                var j = i + 1
                while (j < n && (text[j] in 'a'..'z' || text[j] in 'A'..'Z')) j++
                val word = text.substring(i, j)
                val prevIsDigit = i > 0 && text[i - 1] in '0'..'9'
                val nextIsDigit = j < n && text[j] in '0'..'9'
                if (ROMAN_NUM_REGEX.matches(word)) {
                    tokens.add(SpanToken(i, j, 3, true, 4))
                } else if (word.lowercase() !in NORMAL_ASCII_TERMS && !(prevIsDigit && nextIsDigit)) {
                    if (word.length in 1..4 && word.any { it in 'a'..'z' }) {
                        tokens.add(SpanToken(i, j, 2, false, 4))
                    }
                }
                i = j
                continue
            }

            // 5. Digits (weak supporting token only)
            if (c in '0'..'9') {
                var j = i + 1
                while (j < n && text[j] in '0'..'9') j++
                val numLen = j - i
                val nextChar = if (j < n) text[j] else ' '
                val hasDotAfter = nextChar == '.' && (j + 1 >= n || text[j + 1] !in '0'..'9')
                val isNormalUnit = nextChar in "年月日号章卷节回米克斤秒分时点倍级层岁名个只件条把座位尺"
                if (!isNormalUnit && numLen <= 3) {
                    val endIdx = if (hasDotAfter) j + 1 else j
                    tokens.add(SpanToken(i, endIdx, 1, false, 8))
                    i = endIdx
                    continue
                }
                i = j
                continue
            }

            // 6. Rare / Obfuscated CJK outside full GB2312 (L1+L2) or CJK Ext-A
            if (!isTraditionalBook && (isRareOrObfuscatedCjk(c) || code in 0x3400..0x4DBF)) {
                tokens.add(SpanToken(i, i + 1, 2, true, 16))
                i++
                continue
            }

            // 7. Weak financial numerals (壹..仟): never trigger alone
            if (c in WEAK_FINANCIAL_CJK) {
                tokens.add(SpanToken(i, i + 1, 1, false, 32))
                i++
                continue
            }

            i++
        }

        if (tokens.size < 2) return text

        val removeRanges = mutableListOf<IntRange>()
        var clusterStart = tokens[0].start
        var clusterEnd = tokens[0].end
        var clusterScore = tokens[0].score
        var strongCount = if (tokens[0].isStrong) 1 else 0
        var catMask = tokens[0].cat
        var tokenCount = 1

        fun flushCluster() {
            val catCount = Integer.bitCount(catMask)
            // Require >= 1 strong anchor AND mixed anomaly categories (>=2).
            // Never strip a run of only one category (e.g. repeated rare CJK onomatopoeia like 齁齁齁 or paired quotes).
            val validCluster = tokenCount >= 2 && strongCount >= 1 && catCount >= 2 && (
                clusterScore >= 6 || (tokenCount >= 3 && clusterScore >= 5)
            )
            if (validCluster) {
                var s = clusterStart
                var e = clusterEnd
                var expanded = true
                while (expanded) {
                    expanded = false
                    if (s > 0 && text[s - 1] in "【『（(" && e < n && text[e] in "】』）)}") {
                        s--; e++; expanded = true
                    } else if (s > 0 && text[s - 1] in "『【（" && !text.substring(e).contains(when (text[s - 1]) { '『' -> '』'; '【' -> '】'; else -> '）' })) {
                        s--; expanded = true
                    } else if (e < n && text[e] in "』】）}" && !text.substring(0, s).contains(when (text[e]) { '』' -> '『'; '】' -> '【'; '）' -> '（'; else -> '{' })) {
                        e++; expanded = true
                    } else if (e + 2 < n && text[e] == '（' && text[e + 1] in "一二三四五六七八九十0123456789" && text[e + 2] == '）') {
                        e += 3; expanded = true
                    }
                }
                removeRanges.add(s until e)
            }
        }

        for (tIdx in 1 until tokens.size) {
            val tok = tokens[tIdx]
            val gap = tok.start - clusterEnd
            val bridgeText = if (gap > 0) text.substring(clusterEnd, tok.start) else ""
            val hasSentenceBreak = bridgeText.any { it in "。？！…；：，" }
            val nonSpaceBridge = bridgeText.count { !it.isWhitespace() && it !in "（）()【】『』" }
            if (gap <= 5 && nonSpaceBridge <= 2 && !hasSentenceBreak) {
                clusterEnd = tok.end
                clusterScore += tok.score
                if (tok.isStrong) strongCount++
                catMask = catMask or tok.cat
                tokenCount++
            } else {
                flushCluster()
                clusterStart = tok.start
                clusterEnd = tok.end
                clusterScore = tok.score
                strongCount = if (tok.isStrong) 1 else 0
                catMask = tok.cat
                tokenCount = 1
            }
        }
        flushCluster()

        if (removeRanges.isEmpty()) return text

        val sb = StringBuilder(n)
        var cursor = 0
        for (r in removeRanges) {
            if (r.first > cursor) sb.append(text, cursor, r.first)
            val noisePiece = text.substring(r.first, r.last + 1).trim()
            if (noisePiece.isNotEmpty()) {
                removedAds.add(RemovedAd(noisePiece, "内联乱码/混淆水印", chapterTitle))
            }
            cursor = r.last + 1
        }
        if (cursor < n) sb.append(text, cursor, n)

        return MULTI_SPACE_REGEX.replace(sb.toString(), " ").trim()
    }

    private data class ChapterHeading(
        val raw: String,
        val volNum: Int?,
        val num: Int?,
        val prefix: String,
        val titlePart: String,
        val patternKind: String
    ) {
        fun buildNormalized(): String {
            return if (titlePart.isNotEmpty()) "$prefix $titlePart".trim() else prefix.trim()
        }
    }

    private fun parseChapterHeading(line: String, allowLoose: Boolean = true): ChapterHeading? {
        val rawTrimmed = line.trim()
        if (rawTrimmed.isEmpty() || rawTrimmed.length > 65) return null
        if (AUTHOR_NOTE_PREFIX.containsMatchIn(rawTrimmed)) return null
        if (START_QUOTE_REGEX.containsMatchIn(rawTrimmed)) return null
        val lastChar = rawTrimmed[rawTrimmed.length - 1]
        if (lastChar == '。' || lastChar == '？' || lastChar == '！' || lastChar == '…' || lastChar == '，' || lastChar == '；') return null
        val firstChar = rawTrimmed[0]
        if (firstChar !in "第卷正Vv作CcSsPp0123456789零〇一二两三四五六七八九十百千万前序楔引简尾终后大番☆★◆●■※✦=-【*#~—·") {
            return null
        }

        SYMBOL_HEADING_REGEX.matchEntire(rawTrimmed)?.let { sm ->
            val inner = sm.groupValues[1].ifEmpty { sm.groupValues[2] }.ifEmpty { sm.groupValues[3] }.ifEmpty { sm.groupValues[4] }.trim()
            if (inner.isNotEmpty() && !inner.contains("。")) {
                return ChapterHeading(rawTrimmed, null, null, inner, "", "SYMBOL")
            }
        }

        val cleanedLine = TRAILING_DECOR_REGEX.replace(LEADING_DECOR_REGEX.replace(rawTrimmed, ""), "").trim()
        if (cleanedLine.isEmpty()) return null

        SPECIAL_CHAPTER_REGEX.matchEntire(cleanedLine)?.let {
            return ChapterHeading(rawTrimmed, null, null, it.groupValues[1], "", "SPECIAL")
        }

        var volNum: Int? = null
        var volPrefixStr = ""
        var restToParse = cleanedLine

        VOL_PREFIX_REGEX.matchEntire(cleanedLine)?.let { vm ->
            val vNumStr = vm.groupValues[1].ifEmpty { vm.groupValues[3] }
            val vUnit = vm.groupValues[2].ifEmpty { "卷" }
            val vName = vm.groupValues[4].trim()
            val remainder = vm.groupValues[5].trim()
            if (vNumStr.isNotEmpty()) {
                val vNum = chineseNumToInt(vNumStr)
                if (remainder.isNotEmpty()) {
                    volNum = vNum
                    volPrefixStr = if (vName.isNotEmpty()) "第${vNum}${vUnit} ${vName}：" else "第${vNum}${vUnit} "
                    restToParse = remainder
                } else {
                    val norm = if (vName.isNotEmpty()) "第${vNum}${vUnit} $vName" else "第${vNum}${vUnit}"
                    return ChapterHeading(rawTrimmed, vNum, null, norm, "", "STD")
                }
            } else if (remainder.isNotEmpty()) {
                restToParse = remainder
            }
        }

        STD_CHAPTER_REGEX.matchEntire(restToParse)?.let { m ->
            if (m.groupValues[1].isNotEmpty()) {
                val num = chineseNumToInt(m.groupValues[1])
                val unit = m.groupValues[2]
                val title = m.groupValues[4].trim()
                return ChapterHeading(rawTrimmed, volNum, num, "${volPrefixStr}第${num}${unit}", title, "STD")
            }
            if (m.groupValues[3].isNotEmpty()) {
                val num = m.groupValues[3].toIntOrNull()
                val title = m.groupValues[4].trim()
                return ChapterHeading(rawTrimmed, volNum, num, "${volPrefixStr}第${num}章", title, "STD")
            }
        }

        CN_NUM_TITLE_REGEX.matchEntire(restToParse)?.let { m ->
            val numStr = m.groupValues[1]
            val title = m.groupValues[2].trim()
            if (title.length in 1..40 && !title.contains("，") && !title.contains("。")) {
                val num = chineseNumToInt(numStr)
                if (num > 0) {
                    return ChapterHeading(rawTrimmed, volNum, num, "${volPrefixStr}第${num}章", title, "CN_NUM")
                }
            }
        }

        if (!allowLoose) return null

        ARABIC_NUM_TITLE_REGEX.matchEntire(restToParse)?.let { m ->
            val num = m.groupValues[1].toIntOrNull() ?: return@let
            val title = m.groupValues[2].trim()
            if (title.length in 1..40 && !title.contains("，") && !title.contains("。")) {
                return ChapterHeading(rawTrimmed, volNum, num, "${volPrefixStr}第${num}章", title, "ARABIC_NUM")
            }
        }

        PURE_NUM_REGEX.matchEntire(restToParse)?.let { m ->
            val num = if (m.groupValues[1].isNotEmpty()) m.groupValues[1].toIntOrNull() else chineseNumToInt(m.groupValues[2])
            if (num != null && num > 0) {
                return ChapterHeading(rawTrimmed, volNum, num, "${volPrefixStr}第${num}章", "", "PURE_NUM")
            }
        }

        TRAILING_NUM_REGEX.matchEntire(restToParse)?.let { m ->
            val title = m.groupValues[1].trim()
            val numStr = m.groupValues[2].ifEmpty { m.groupValues[3] }
            val num = numStr.toIntOrNull()
            if (num != null && num > 0 && !title.contains("，")) {
                return ChapterHeading(rawTrimmed, volNum, num, "${volPrefixStr}第${num}章", title, "TRAILING_NUM")
            }
        }

        return null
    }

    fun clean(
        rawBytes: ByteArray,
        rules: List<String>,
        options: CleanOptions,
        restoredLines: Set<String> = emptySet()
    ): CleanResult {
        val t0 = System.currentTimeMillis()
        val (decoded, encoding) = decodeSmart(rawBytes)
        val cleanRaw = GARBLED_CHARS_REGEX.replace(
            INVISIBLE_REGEX.replace(decoded, ""),
            ""
        ).replace("\r\n", "\n").replace("\r", "\n")

        val rawLines = cleanRaw.split("\n")
        val isTraditionalBook = isLikelyTraditionalBook(cleanRaw)
        val normalizedRules = rules.map { it.trim() }.filter { it.isNotEmpty() }.map { it to normalizeForMatch(it) }

        var stdCount = 0
        for (line in rawLines) {
            val t = line.trim()
            if (t.length in 1..60) {
                val h = parseChapterHeading(t, allowLoose = true)
                if (h != null && (h.patternKind == "STD" || h.patternKind == "CN_NUM")) {
                    stdCount++
                    if (stdCount >= 15) break
                }
            }
        }
        val allowLoosePatterns = stdCount < 15

        val freqMap = HashMap<String, Int>(1024)
        if (options.enableFreqMining) {
            for (line in rawLines) {
                val t = line.trim()
                if (t.length in 5..140 && !START_QUOTE_REGEX.containsMatchIn(t) && !AUTHOR_NOTE_PREFIX.containsMatchIn(t)) {
                    val norm = normalizeForMatch(t)
                    if (norm.length >= 5) {
                        freqMap[norm] = (freqMap[norm] ?: 0) + 1
                    }
                }
            }
        }

        val removedAds = mutableListOf<RemovedAd>()
        val tempChapters = mutableListOf<Pair<ChapterHeading, MutableList<String>>>()
        var currentHeading = ChapterHeading("前言/序", null, null, "前言/序", "", "SPECIAL")
        var currentLines = mutableListOf<String>()
        tempChapters.add(currentHeading to currentLines)

        for (rawLine in rawLines) {
            var trimmed = rawLine.trim()
            if (trimmed.isEmpty()) continue

            if (restoredLines.isNotEmpty() && trimmed in restoredLines) {
                currentLines.add(trimmed)
                continue
            }

            // Strip glued group-ad prefix like "【月漪中转群2号】 —— 617128448..."
            val gm = if (trimmed[0] == '【') GROUP_AD_PREFIX_REGEX.find(trimmed) else null
            if (gm != null) {
                removedAds.add(RemovedAd(gm.value.trim(), "社群/整理组水印", currentHeading.buildNormalized()))
                trimmed = trimmed.removeRange(gm.range).trim()
                if (trimmed.isEmpty()) continue
            }

            val ch = parseChapterHeading(trimmed, allowLoose = allowLoosePatterns)
            if (ch != null) {
                // Also run generalized inline noise stripper on the chapter title!
                val cleanTitlePart = if (ch.titlePart.isNotEmpty()) {
                    stripGarbledNoiseSpans(ch.titlePart, ch.buildNormalized(), removedAds, isTraditionalBook)
                } else ""
                val finalCh = ch.copy(titlePart = cleanTitlePart)
                currentHeading = finalCh
                currentLines = mutableListOf()
                tempChapters.add(currentHeading to currentLines)
                continue
            }

            val isAuthorNote = AUTHOR_NOTE_PREFIX.containsMatchIn(trimmed)
            var hitReason: String? = null

            val isDialogue = START_QUOTE_REGEX.containsMatchIn(trimmed)
            if (!isAuthorNote && trimmed.length <= 160) {
                val normLine = normalizeForMatch(trimmed)
                for (i in normalizedRules.indices) {
                    val (rawRule, normRule) = normalizedRules[i]
                    if (normRule.isEmpty()) continue
                    if (rawRule in SHORT_NAV_RULES) {
                        if (trimmed.length > 35 || isDialogue) continue
                        // "下一章/上一章/投推荐票..."还经常出现在作者的话里；只有整行都是导航词时才按广告/导航删除
                        if (!isPureNavigationLine(trimmed)) continue
                    }
                    if (isDialogue && rawRule.length <= 4 && rawRule !in setOf("biquge", "笔趣阁", "顶点小说", "飘天文学", "xbiquge", "quanben")) continue
                    if (normLine.contains(normRule)) {
                        hitReason = "规则命中: $rawRule"
                        break
                    }
                }
                if (hitReason == null && DOMAIN_REGEX.containsMatchIn(trimmed)) {
                    hitReason = "疑似网站域名/链接"
                }
                if (hitReason == null && options.enableFreqMining && !isDialogue) {
                    val count = freqMap[normLine] ?: 0
                    val hasAdHint = AD_HINT_KEYWORDS.any { normLine.contains(it) }
                    val minRepeat = if (END_PUNCT_REGEX.containsMatchIn(trimmed)) 4 else 3
                    if (hasAdHint && count >= minRepeat) {
                        hitReason = "跨章节高频重复 (${count}次)"
                    }
                }
            }

            if (hitReason != null) {
                removedAds.add(RemovedAd(trimmed, hitReason, currentHeading.buildNormalized()))
                continue
            }

            val cleanedInline = stripGarbledNoiseSpans(trimmed, currentHeading.buildNormalized(), removedAds, isTraditionalBook)
            if (cleanedInline.isNotEmpty()) {
                currentLines.add(cleanedInline)
            }
        }

        if (tempChapters.size > 1 && tempChapters[0].second.isEmpty()) {
            tempChapters.removeAt(0)
        }

        var linesMerged = 0
        val indentStr = if (options.indentTwoSpaces) "\u3000\u3000" else ""
        val sep = if (options.indentTwoSpaces) "\n" else "\n\n"
        val formattedChapters = ArrayList<CleanedChapter>(tempChapters.size)

        for (idx in tempChapters.indices) {
            val (heading, lines) = tempChapters[idx]
            val merged = ArrayList<String>(lines.size)
            for (line in lines) {
                if (
                    options.mergeHardWraps &&
                    merged.isNotEmpty() &&
                    !END_PUNCT_REGEX.containsMatchIn(merged.last()) &&
                    !START_QUOTE_REGEX.containsMatchIn(line) &&
                    !AUTHOR_NOTE_PREFIX.containsMatchIn(line) &&
                    merged.last().length > 15
                ) {
                    merged[merged.lastIndex] = merged.last() + line
                    linesMerged++
                } else {
                    merged.add(line)
                }
            }
            val bodyText = merged.joinToString(sep) { indentStr + it }
            val charCount = merged.sumOf { it.length }
            val finalTitle = if (options.normalizeChapters) heading.buildNormalized() else heading.raw
            formattedChapters.add(
                CleanedChapter(
                    index = idx,
                    volNum = heading.volNum,
                    num = heading.num,
                    title = finalTitle,
                    paragraphs = merged,
                    bodyText = bodyText,
                    charCount = charCount,
                    isSpecial = (heading.patternKind == "SPECIAL" || heading.num == null)
                )
            )
        }

        val warnings = mutableListOf<ChapterWarning>()
        var lastVol: Int? = null
        var lastNum: Int? = null
        for (ch in formattedChapters) {
            if (ch.num != null) {
                val sameVolume = (ch.volNum == lastVol)
                if (lastNum != null && sameVolume) {
                    if (ch.num > lastNum + 1) {
                        warnings.add(ChapterWarning("缺章预警", ch.index, ch.title, "章节号从 $lastNum 跳至 ${ch.num}，疑似缺失 ${ch.num - lastNum - 1} 章"))
                    } else if (ch.num == lastNum) {
                        warnings.add(ChapterWarning("重复章节", ch.index, ch.title, "章节序号 ${ch.num} 与上一章重复"))
                    }
                }
                lastVol = ch.volNum
                lastNum = ch.num
            }
            if (!ch.isSpecial && ch.num != null && ch.charCount < 250 && formattedChapters.size > 1) {
                warnings.add(ChapterWarning("疑似防盗/抓空", ch.index, ch.title, "本章仅 ${ch.charCount} 字，疑似抓取失败或防盗章"))
            }
        }

        val sbOut = StringBuilder(cleanRaw.length)
        for (i in formattedChapters.indices) {
            if (i > 0) sbOut.append("\n\n\n")
            val ch = formattedChapters[i]
            sbOut.append(ch.title).append("\n\n").append(ch.bodyText)
        }
        val elapsedMs = maxOf(1L, System.currentTimeMillis() - t0)

        return CleanResult(
            encoding = encoding,
            elapsedMs = elapsedMs,
            chapters = formattedChapters,
            removedAds = removedAds,
            warnings = warnings,
            linesMerged = linesMerged,
            outputTxt = sbOut.toString()
        )
    }

    fun buildEpubBytes(bookTitle: String, chapters: List<CleanedChapter>): ByteArray {
        fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            fun addEntry(name: String, content: String) {
                zos.putNextEntry(ZipEntry(name))
                zos.write(content.toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }
            addEntry("mimetype", "application/epub+zip")
            addEntry(
                "META-INF/container.xml",
                """<?xml version="1.0" encoding="UTF-8"?><container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container"><rootfiles><rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/></rootfiles></container>"""
            )
            val manifest = StringBuilder()
            val spine = StringBuilder()
            val nav = StringBuilder()
            chapters.forEachIndexed { idx, ch ->
                val fname = "ch_$idx.xhtml"
                manifest.append("""<item id="ch_$idx" href="$fname" media-type="application/xhtml+xml"/>""")
                spine.append("""<itemref idref="ch_$idx"/>""")
                nav.append("""<navPoint id="nav_$idx" playOrder="${idx + 1}"><navLabel><text>${esc(ch.title)}</text></navLabel><content src="$fname"/></navPoint>""")
                val ps = ch.paragraphs.joinToString("\n") { "<p>${esc(it)}</p>" }
                addEntry("OEBPS/$fname", """<?xml version="1.0" encoding="UTF-8"?><html xmlns="http://www.w3.org/1999/xhtml"><head><title>${esc(ch.title)}</title></head><body><h2>${esc(ch.title)}</h2>$ps</body></html>""")
            }
            addEntry("OEBPS/toc.ncx", """<?xml version="1.0" encoding="UTF-8"?><ncx xmlns="http://www.daisy.org/z3986/2005/ncx/" version="2005-1"><head><meta name="dtb:uid" content="mojing-epub"/></head><docTitle><text>${esc(bookTitle)}</text></docTitle><navMap>$nav</navMap></ncx>""")
            addEntry("OEBPS/content.opf", """<?xml version="1.0" encoding="UTF-8"?><package xmlns="http://www.idpf.org/2007/opf" unique-identifier="BookId" version="2.0"><metadata xmlns:dc="http://purl.org/dc/elements/1.1/"><dc:title>${esc(bookTitle)}</dc:title><dc:language>zh-CN</dc:language><dc:identifier id="BookId">mojing-${System.currentTimeMillis()}</dc:identifier></metadata><manifest><item id="ncx" href="toc.ncx" media-type="application/x-dtbncx+xml"/>$manifest</manifest><spine toc="ncx">$spine</spine></package>""")
        }
        return baos.toByteArray()
    }
}
