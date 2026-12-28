package com.smartarchive.tv.processing

import android.net.Uri
import android.provider.DocumentsContract
import com.smartarchive.tv.data.ArrangeCandidate
import com.smartarchive.tv.data.ArrangeItemRow
import com.smartarchive.tv.data.ArrangeRules
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object ArrangePlanner {
    const val MAX_FILES_PER_FOLDER = 1_000

    private val monthFormat = SimpleDateFormat("yyyy-MM", Locale.ROOT)
    private val unsafeCharacters = Regex("[\\\\/:*?\"<>|]+")

    /** پوشهٔ پایه از تحلیل: ماهِ گرفتن عکس و در صورت فعال بودن قاعده، برچسب یا مکان غالب. */
    fun baseFolder(candidate: ArrangeCandidate, rules: ArrangeRules): String {
        val month = if (candidate.dateTaken > 0) {
            monthFormat.format(Date(candidate.dateTaken))
        } else {
            "بدون-تاریخ"
        }
        val suffix = when {
            rules.suffixPlace && candidate.placeName.isNotBlank() -> sanitize(candidate.placeName)
            rules.suffixTag && candidate.dominantTag.isNotBlank() -> sanitize(candidate.dominantTag)
            else -> ""
        }
        return if (suffix.isNotBlank()) "$month - $suffix" else month
    }

    fun sanitize(name: String): String =
        unsafeCharacters.replace(name.trim(), "-").take(60).ifBlank { "بدون-نام" }

    /** نام پوشه برای ظرف شمارهٔ index: پوشهٔ اول بدون پسوند، بعدی‌ها با -۲ و -۳. */
    fun folderName(base: String, index: Int): String =
        if (index <= 1) base else "$base-$index"

    /**
     * سطرهای جابه‌جایی یک صفحه از رسانه‌ها را با شمارنده‌های ظرف هر پوشهٔ پایه می‌سازد؛
     * ترتیب بررسی، ترتیب تاریخ نزولی است و پوشه‌ها به‌ترتیب پرشدن شماره می‌خورند.
     */
    fun assign(page: List<ArrangeCandidate>, rules: ArrangeRules, counters: MutableMap<String, Int>): List<ArrangeItemRow> =
        page.filter { it.isTreeFile }.map { candidate ->
            val base = baseFolder(candidate, rules)
            val used = counters.getOrDefault(base, 0)
            val folderIndex = used / MAX_FILES_PER_FOLDER + 1
            counters[base] = used + 1
            ArrangeItemRow(
                mediaUri = candidate.uri,
                sourceTree = candidate.sourceTreeUri,
                originDir = originDirOf(candidate.uri),
                folderPosition = folderIndex,
                targetFolder = folderName(base, folderIndex)
            )
        }

    /** پوشهٔ مبدأ برای پیش‌نمایش: مسیر نسبی فایل درون درخت منبع. */
    fun originDirOf(mediaUri: String): String = runCatching {
        val documentId = DocumentsContract.getDocumentId(Uri.parse(mediaUri))
        val path = documentId.substringAfter(':', "")
        val parent = path.substringBeforeLast('/', "")
        if (parent.isBlank()) "ریشهٔ درایو" else parent
    }.getOrDefault("نامشخص")
}
