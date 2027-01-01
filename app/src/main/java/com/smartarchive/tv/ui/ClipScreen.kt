package com.smartarchive.tv.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.smartarchive.tv.data.ClipCaptions
import com.smartarchive.tv.data.ClipCut
import com.smartarchive.tv.data.ClipItem
import com.smartarchive.tv.data.ClipJobRow
import com.smartarchive.tv.data.ClipLook
import com.smartarchive.tv.data.ClipMotion
import com.smartarchive.tv.data.ClipSource
import com.smartarchive.tv.data.ClipTransition
import java.util.Locale

@Composable
fun ClipSectionView(
    clip: ClipViewModel,
    collections: List<com.smartarchive.tv.data.ArchiveCollection>,
    onPickMusic: () -> Unit,
    onPickDestination: (((android.net.Uri) -> Unit) -> Unit)
) {
    val state by clip.state.collectAsState()
    val focus = remember { FocusRequester() }
    var showSourcePicker by remember { mutableStateOf(false) }
    var showTransitionPicker by remember { mutableStateOf(false) }
    var showLookPicker by remember { mutableStateOf(false) }
    var editingCut by remember { mutableStateOf<Int?>(null) }

    LaunchedEffect(Unit) {
        clip.refreshJobs()
        runCatching { focus.requestFocus() }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        state.message.ifBlank { null }?.let { message ->
            AppCard(modifier = Modifier.fillMaxWidth()) {
                Text(
                    message,
                    color = AppGold,
                    fontSize = 14.sp,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                )
            }
        }

        // ---------- ۱) منبع ----------
        SectionCard(
            title = "۱ · منبع کلیپ",
            subtitle = "${state.candidateCount} رسانه در منبع · ${state.items.size} رسانه در کلیپ"
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                TvButton(
                    text = "انتخاب منبع: ${state.draft.source.label}",
                    onClick = { showSourcePicker = true },
                    style = TvButtonStyle.Secondary,
                    dense = true
                )
                TvButton(
                    text = "ساخت خودکار کلیپ",
                    onClick = { clip.autoPick() },
                    dense = true,
                    enabled = state.candidateCount > 0
                )
            }
            if (state.loadingItems) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CircularProgressIndicator(color = AppAccent, strokeWidth = 3.dp, modifier = Modifier.size(18.dp))
                    Text("در حال خواندن منبع…", color = AppMuted, fontSize = 13.sp)
                }
            }
        }

        // ---------- ۲) رسانه‌ها ----------
        if (state.items.isNotEmpty()) {
            SectionCard(
                title = "۲ · رسانه‌ها و ترتیب",
                subtitle = "حذف، جابه‌جایی یا ترتیب تاریخ/تصادفی"
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    TvButton(
                        text = if (state.draft.orderDate) "ترتیب: تاریخ" else "ترتیب: تصادفی",
                        onClick = { clip.setOrderDate(!state.draft.orderDate) },
                        style = TvButtonStyle.Secondary,
                        dense = true
                    )
                    TvButton(
                        text = if (state.draft.includeVideos) "ویدیوها داخل کلیپ" else "فقط عکس‌ها",
                        onClick = { clip.setIncludeVideos(!state.draft.includeVideos) },
                        style = TvButtonStyle.Secondary,
                        dense = true
                    )
                }
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    itemsIndexed(state.items.take(60), key = { _, item -> item.mediaUri }) { index, item ->
                        ClipItemCard(
                            item = item,
                            onRemove = { clip.removeItem(item.mediaUri) },
                            onMove = { delta -> clip.moveItem(item.mediaUri, delta) },
                            onTrim = { deltaStart, deltaEnd -> clip.trimItem(item.mediaUri, deltaStart, deltaEnd) }
                        )
                    }
                }
                if (state.items.size > 60) {
                    Text(
                        "… و ${state.items.size - 60} رسانهٔ دیگر (فهرست کامل در خروجی استفاده می‌شود)",
                        color = AppMuted,
                        fontSize = 12.sp
                    )
                }
            }
        }

        // ---------- ۳) موسیقی و ضربان ----------
        SectionCard(
            title = "۳ · موسیقی و ریتم",
            subtitle = state.beatMessage.ifBlank { "آهنگی انتخاب نشده" }
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                TvButton(
                    text = if (state.draft.musicUri.isBlank()) "انتخاب آهنگ" else "آهنگ: ${state.draft.musicName}",
                    onClick = onPickMusic,
                    style = TvButtonStyle.Secondary,
                    dense = true,
                    focusRequester = focus
                )
                if (state.draft.musicUri.isNotBlank()) {
                    TvButton(text = "بدون موسیقی", onClick = { clip.setMusic(null, "") }, style = TvButtonStyle.Ghost, dense = true)
                }
            }
            if (state.beatLoading) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CircularProgressIndicator(color = AppAccent, strokeWidth = 3.dp, modifier = Modifier.size(18.dp))
                    Text("تحلیل ضربان آهنگ…", color = AppMuted, fontSize = 13.sp)
                }
            }
            state.beat?.let { analysis ->
                BeatWaveform(analysis)
            }
            if (state.draft.musicUri.isNotBlank()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        "حساسیت ضربان: ${(state.draft.beatSensitivity * 100).toInt()}٪" +
                            if (state.beat != null) " · ${state.beat!!.bpm} ضرب در دقیقه" else "",
                        color = AppText,
                        fontSize = 14.sp
                    )
                    Slider(
                        value = state.draft.beatSensitivity,
                        onValueChange = { clip.setBeatSensitivity(it) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("بلندی موسیقی: ${(state.draft.musicGain * 100).toInt()}٪", color = AppText, fontSize = 14.sp)
                    Slider(
                        value = state.draft.musicGain,
                        onValueChange = { clip.setMusicGain(it) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    TvButton(
                        text = if (state.draft.musicFade) "محو ابتدا/انتها: روشن" else "محو ابتدا/انتها: خاموش",
                        onClick = { clip.setMusicFade(!state.draft.musicFade) },
                        style = TvButtonStyle.Secondary,
                        dense = true
                    )
                    TvButton(
                        text = if (state.draft.beatSync) "هم‌نوازی با ضربان: روشن" else "هم‌نوازی با ضربان: خاموش",
                        onClick = { clip.setBeatSync(!state.draft.beatSync) },
                        style = TvButtonStyle.Secondary,
                        dense = true
                    )
                    TvButton(
                        text = if (state.draft.useVideoAudio) "صدای ویدیوها: کم" else "صدای ویدیوها: قطع",
                        onClick = { clip.setUseVideoAudio(!state.draft.useVideoAudio) },
                        style = TvButtonStyle.Secondary,
                        dense = true
                    )
                }
            }
        }

        // ---------- ۴) خط زمان برش‌ها ----------
        if (state.cuts.isNotEmpty()) {
            SectionCard(
                title = "۴ · نقشهٔ برش روی ضربان",
                subtitle = "${state.cuts.size} نما · ${formatClipDuration(totalClipDuration(state.cuts))}"
            ) {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(300.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    itemsIndexed(state.cuts, key = { index, cut -> "$index-${cut.mediaUri}" }) { index, cut ->
                        CutRow(
                            index = index,
                            cut = cut,
                            beatCount = state.beat?.beats?.size ?: 0,
                            onMoveBoundary = { delta -> clip.moveCutBoundary(index, delta) },
                            onChangeTransition = { editingCut = index }
                        )
                    }
                }
            }
        }

        // ---------- ۵) گذر و ظاهر سینمایی ----------
        SectionCard(
            title = "۵ · گذر و ظاهر سینمایی",
            subtitle = "محو، وایپ نوری، نشتی نور، سوختن، لغزش، ضربهٔ زوم"
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                TvButton(
                    text = "گذر: ${state.draft.transition.label}",
                    onClick = { showTransitionPicker = true },
                    style = TvButtonStyle.Secondary,
                    dense = true
                )
                TvButton(
                    text = "ظاهر: ${state.draft.look.label}",
                    onClick = { showLookPicker = true },
                    style = TvButtonStyle.Secondary,
                    dense = true
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    "مدت گذر: ${(state.draft.transitionMs / 100f).toInt() * 100} میلی‌ثانیه",
                    color = AppText,
                    fontSize = 14.sp
                )
                Slider(
                    value = state.draft.transitionMs.toFloat(),
                    onValueChange = { clip.setTransitionMs(it.toInt()) },
                    valueRange = 150f..900f,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (state.draft.look != ClipLook.NONE) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("شدت ظاهر: ${(state.draft.lookIntensity * 100).toInt()}٪", color = AppText, fontSize = 14.sp)
                    Slider(
                        value = state.draft.lookIntensity,
                        onValueChange = { clip.setLookIntensity(it) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                TvButton(
                    text = if (state.draft.vignette) "وینیت: روشن" else "وینیت: خاموش",
                    onClick = { clip.setVignette(!state.draft.vignette) },
                    style = TvButtonStyle.Secondary,
                    dense = true
                )
                TvButton(
                    text = if (state.draft.grain) "دانهٔ فیلم: روشن" else "دانهٔ فیلم: خاموش",
                    onClick = { clip.setGrain(!state.draft.grain) },
                    style = TvButtonStyle.Secondary,
                    dense = true
                )
                TvButton(
                    text = if (state.draft.letterbox) "نوار سینمایی: روشن" else "نوار سینمایی: خاموش",
                    onClick = { clip.setLetterbox(!state.draft.letterbox) },
                    style = TvButtonStyle.Secondary,
                    dense = true
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                TvButton(
                    text = "حرکت دوربین: ${state.draft.motion.label}",
                    onClick = {
                        val entries = ClipMotion.entries
                        val next = entries[(entries.indexOf(state.draft.motion) + 1) % entries.size]
                        clip.setMotion(next)
                    },
                    style = TvButtonStyle.Secondary,
                    dense = true
                )
            }
        }

        // ---------- ۶) عنوان و نوشته‌ها ----------
        SectionCard(
            title = "۶ · عنوان و نوشته‌ها",
            subtitle = "کارت عنوان آغازین و پایانی، برچسب و تاریخ روی تصویر"
        ) {
            CaptionField(
                label = "عنوان آغازین",
                value = state.draft.captions.openingTitle,
                onValue = { clip.setCaptions(state.draft.captions.copy(openingTitle = it)) }
            )
            CaptionField(
                label = "زیرنویس آغازین (مثلاً نام مناسبت)",
                value = state.draft.captions.openingSubtitle,
                onValue = { clip.setCaptions(state.draft.captions.copy(openingSubtitle = it)) }
            )
            CaptionField(
                label = "عنوان پایانی",
                value = state.draft.captions.endingTitle,
                onValue = { clip.setCaptions(state.draft.captions.copy(endingTitle = it)) }
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                TvButton(
                    text = if (state.draft.captions.perMediaLabels) "برچسب روی تصویر: روشن" else "برچسب روی تصویر: خاموش",
                    onClick = {
                        clip.setCaptions(
                            state.draft.captions.copy(perMediaLabels = !state.draft.captions.perMediaLabels)
                        )
                    },
                    style = TvButtonStyle.Secondary,
                    dense = true
                )
                TvButton(
                    text = if (state.draft.captions.perMediaDate) "تاریخ روی تصویر: روشن" else "تاریخ روی تصویر: خاموش",
                    onClick = {
                        clip.setCaptions(
                            state.draft.captions.copy(perMediaDate = !state.draft.captions.perMediaDate)
                        )
                    },
                    style = TvButtonStyle.Secondary,
                    dense = true
                )
            }
        }

        // ---------- ۷) خروجی و ساخت ----------
        SectionCard(
            title = "۷ · خروجی و ساخت",
            subtitle = "MP4 با کیفیت بالا · ۱۰۸۰p · ۳۰ فریم · H.264 · نرخ بیت ۲۰ مگابیت" +
                if (state.draft.destinationTreeUri.isNotBlank()) " · مقصد: ${state.draft.destinationLabel}" else " · مقصد: حافظهٔ دستگاه"
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                TvButton(
                    text = if (state.draft.destinationTreeUri.isBlank()) "مقصد: حافظهٔ دستگاه" else "مقصد: ${state.draft.destinationLabel}",
                    onClick = { onPickDestination { uri -> clip.setDestination(uri) } },
                    style = TvButtonStyle.Secondary,
                    dense = true
                )
                TvButton(
                    text = "ساخت کلیپ",
                    onClick = { clip.startRender() },
                    style = TvButtonStyle.Primary,
                    dense = true,
                    enabled = state.items.isNotEmpty() && state.jobs.none { it.isActive }
                )
            }
            Text(
                "ساخت روی همین دستگاه انجام می‌شود؛ کیفیت بر سرعت اولویت دارد و در صورت کندی فقط طولانی‌تر می‌شود، نه کم‌کیفیت‌تر.",
                color = AppMuted,
                fontSize = 12.sp
            )
        }

        state.jobs.firstOrNull { it.isActive }?.let { job ->
            SectionCard(title = "در حال ساخت", subtitle = job.phase.ifBlank { "آماده‌سازی" }) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    LinearProgressIndicator(
                        progress = { job.progress / 100f },
                        modifier = Modifier
                            .weight(1f)
                            .height(6.dp)
                            .clip(RoundedCornerShape(50)),
                        color = AppAccent,
                        trackColor = AppBorder
                    )
                    Text(
                        if (job.status == "cancel_requested") "در حال لغو…" else "${job.progress}٪",
                        color = AppText,
                        fontSize = 14.sp
                    )
                    TvButton(text = "لغو", onClick = { clip.cancelRender(job.id) }, style = TvButtonStyle.Danger, dense = true)
                }
            }
        }

        if (state.jobs.any { !it.isActive }) {
            SectionCard(title = "کلیپ‌های ساخته‌شده", subtitle = "خروجی‌ها در گالری دستگاه یا پوشهٔ انتخابی USB") {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.height(240.dp)) {
                    items(state.jobs.filter { !it.isActive }, key = { it.id }) { job ->
                        JobRow(job = job, onDelete = { clip.deleteJob(job.id) })
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
    }

    if (showSourcePicker) {
        ClipSourceDialog(
            collections = collections.map { Triple(it.id, it.name, it.itemCount) },
            onDismiss = { showSourcePicker = false },
            onSelect = { source ->
                clip.setSource(source)
                showSourcePicker = false
            }
        )
    }
    if (showTransitionPicker) {
        ClipOptionDialog(
            title = "انتخاب گذر پیش‌فرض",
            options = ClipTransition.entries.map { it.name to it.label },
            onDismiss = { showTransitionPicker = false },
            onSelect = { name ->
                ClipTransition.entries.firstOrNull { it.name == name }?.let { clip.setTransition(it) }
                showTransitionPicker = false
            }
        )
    }
    if (showLookPicker) {
        ClipOptionDialog(
            title = "انتخاب ظاهر سینمایی",
            options = ClipLook.entries.map { it.name to it.label },
            onDismiss = { showLookPicker = false },
            onSelect = { name ->
                ClipLook.entries.firstOrNull { it.name == name }?.let { clip.setLook(it) }
                showLookPicker = false
            }
        )
    }
    editingCut?.let { cutIndex ->
        ClipOptionDialog(
            title = "گذر آغاز این نما",
            options = ClipTransition.entries.map { it.name to it.label },
            onDismiss = { editingCut = null },
            onSelect = { name ->
                ClipTransition.entries.firstOrNull { it.name == name }?.let { clip.setCutTransition(cutIndex, it) }
                editingCut = null
            }
        )
    }
}

// ---------- اجزای کوچک ----------

private fun totalClipDuration(cuts: List<ClipCut>): Long = cuts.sumOf { it.durationMs }

private fun formatClipDuration(ms: Long): String {
    val totalSeconds = ms / 1000
    return "%d:%02d".format(Locale.ROOT, totalSeconds / 60, totalSeconds % 60)
}

@Composable
private fun SectionCard(title: String, subtitle: String, content: @Composable () -> Unit) {
    AppCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(title, color = AppText, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Text(
                    subtitle,
                    color = AppMuted,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            content()
        }
    }
}

@Composable
private fun CaptionField(label: String, value: String, onValue: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onValue,
        label = { Text(label) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth()
    )
}

@Composable
private fun ClipItemCard(
    item: ClipItem,
    onRemove: () -> Unit,
    onMove: (Int) -> Unit,
    onTrim: (Long, Long) -> Unit = { _, _ -> }
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(14.dp)
    Column(
        modifier = Modifier
            .width(150.dp)
            .clip(shape)
            .background(AppSurfaceRaised, shape)
            .border(
                width = if (focused) 2.dp else 1.dp,
                color = if (focused) AppAccent else AppBorder,
                shape = shape
            )
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(84.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(AppBackgroundAlt),
            contentAlignment = Alignment.Center
        ) {
            ClipThumbnail(item)
        }
        Text(
            item.name,
            color = AppText,
            fontSize = 12.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            TvButton(text = "←", onClick = { onMove(1) }, style = TvButtonStyle.Ghost, dense = true, modifier = Modifier.width(40.dp))
            TvButton(text = "→", onClick = { onMove(-1) }, style = TvButtonStyle.Ghost, dense = true, modifier = Modifier.width(40.dp))
            TvButton(text = "حذف", onClick = onRemove, style = TvButtonStyle.Danger, dense = true)
        }
        if (item.isVideo) {
            val trimLabel = if (item.shotLengthMs > 0) {
                "بازه: ${item.trimStartMs / 1000L} تا ${if (item.trimEndMs > 0) item.trimEndMs / 1000L else item.durationMs / 1000L} ثانیه"
            } else {
                "بازه: کل ویدیو"
            }
            Text(trimLabel, color = AppMuted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TvButton(text = "شروع−", onClick = { onTrim(-1000L, 0L) }, style = TvButtonStyle.Ghost, dense = true, modifier = Modifier.weight(1f))
                TvButton(text = "شروع+", onClick = { onTrim(1000L, 0L) }, style = TvButtonStyle.Ghost, dense = true, modifier = Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TvButton(text = "پایان−", onClick = { onTrim(0L, -1000L) }, style = TvButtonStyle.Ghost, dense = true, modifier = Modifier.weight(1f))
                TvButton(text = "پایان+", onClick = { onTrim(0L, 1000L) }, style = TvButtonStyle.Ghost, dense = true, modifier = Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun ClipThumbnail(item: ClipItem) {
    val context = LocalContext.current
    AsyncImage(
        model = remember(item.mediaUri) {
            ImageRequest.Builder(context)
                .data(android.net.Uri.parse(item.mediaUri))
                .crossfade(false)
                .build()
        },
        contentDescription = item.name,
        contentScale = ContentScale.Crop,
        modifier = Modifier.fillMaxSize()
    )
}

/** شکل موج آهنگ با نشانگر ضربان‌ها و ضربه‌های بیس. */
@Composable
private fun BeatWaveform(analysis: com.smartarchive.tv.clip.AudioAnalysis) {
    val curve = analysis.energyCurve
    if (curve.isEmpty()) return
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(72.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(AppBackgroundAlt)
    ) {
        val width = size.width
        val height = size.height
        val points = curve.size.coerceAtLeast(1)
        // منحنی انرژی
        for (x in 0 until width.toInt()) {
            val index = (x.toFloat() / width * points).toInt().coerceIn(0, points - 1)
            val value = curve[index].coerceIn(0f, 1f)
            val barHeight = value * height * 0.82f
            drawLine(
                color = AppAccent.copy(alpha = 0.55f),
                start = androidx.compose.ui.geometry.Offset(x.toFloat(), height - barHeight / 2f),
                end = androidx.compose.ui.geometry.Offset(x.toFloat(), height / 2f + barHeight / 2f),
                strokeWidth = 2f
            )
        }
        // ضربان‌ها
        val duration = analysis.durationMs.coerceAtLeast(1L)
        analysis.beats.forEach { beat ->
            val x = (beat.toFloat() / duration * width).coerceIn(0f, width)
            drawLine(
                color = AppText.copy(alpha = 0.35f),
                start = androidx.compose.ui.geometry.Offset(x, height * 0.12f),
                end = androidx.compose.ui.geometry.Offset(x, height * 0.88f),
                strokeWidth = 1.4f
            )
        }
        // ضربه‌های بیس
        analysis.bassHits.forEach { bass ->
            val x = (bass.toFloat() / duration * width).coerceIn(0f, width)
            drawLine(
                color = AppGold,
                start = androidx.compose.ui.geometry.Offset(x, height * 0.06f),
                end = androidx.compose.ui.geometry.Offset(x, height * 0.94f),
                strokeWidth = 2.6f
            )
        }
    }
}

@Composable
private fun CutRow(
    index: Int,
    cut: ClipCut,
    beatCount: Int,
    onMoveBoundary: (Int) -> Unit,
    onChangeTransition: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(AppBackgroundAlt.copy(alpha = 0.6f))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(AppAccent.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center
        ) {
            Text("${index + 1}", color = AppAccent, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                cut.name,
                color = AppText,
                fontSize = 14.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "آغاز: ${formatClipDuration(cut.startMs)} · طول: ${(cut.durationMs / 100f).toInt() / 10f} ثانیه" +
                    (if (cut.snappedToBeat) " · چفت روی ضربان" else "") +
                    (if (cut.isVideo) " · ویدیو" else ""),
                color = AppMuted,
                fontSize = 12.sp
            )
        }
        TvButton(
            text = cut.transitionIn.label,
            onClick = onChangeTransition,
            style = TvButtonStyle.Secondary,
            dense = true
        )
        if (!cut.isVideo && index > 0) {
            TvButton(text = "−۲ ضربان", onClick = { onMoveBoundary(-2) }, style = TvButtonStyle.Ghost, dense = true)
            TvButton(text = "+۲ ضربان", onClick = { onMoveBoundary(2) }, style = TvButtonStyle.Ghost, dense = true)
        }
    }
}

@Composable
private fun JobRow(job: ClipJobRow, onDelete: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(AppBackgroundAlt.copy(alpha = 0.6f))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                job.outputName.ifBlank { "کلیپ #${job.id}" },
                color = AppText,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                when (job.status) {
                    "done" -> "آماده · ${job.itemCount} رسانه · ${formatClipDuration(job.durationMs)} · " +
                        "%.1f مگابایت".format(Locale.ROOT, job.outputSizeBytes / 1_000_000.0)
                    "failed" -> "ناموفق: ${job.error.ifBlank { "خطای نامشخص" }}"
                    "canceled" -> "لغو شد"
                    else -> job.status
                },
                color = when (job.status) {
                    "done" -> AppAccent
                    "failed" -> AppDanger
                    else -> AppMuted
                },
                fontSize = 12.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        TvButton(text = "حذف ردیف", onClick = onDelete, style = TvButtonStyle.Ghost, dense = true)
    }
}

@Composable
private fun ClipOptionDialog(
    title: String,
    options: List<Pair<String, String>>,
    onDismiss: () -> Unit,
    onSelect: (String) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            LazyColumn(
                modifier = Modifier.height(360.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(options, key = { it.first }) { option ->
                    androidx.compose.material3.OutlinedButton(
                        onClick = { onSelect(option.first) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(option.second, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("بستن") } }
    )
}

/** انتخاب منبع: کل آرشیو، مجموعه‌ها، علاقه‌مندی‌ها، در همین روز، جست‌وجوی اخیر. */
@Composable
private fun ClipSourceDialog(
    collections: List<Triple<Long, String, Int>>,
    onDismiss: () -> Unit,
    onSelect: (ClipSource) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("منبع کلیپ") },
        text = {
            LazyColumn(
                modifier = Modifier.height(400.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item {
                    androidx.compose.material3.OutlinedButton(
                        onClick = { onSelect(ClipSource.gallery()) },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("کل آرشیو") }
                }
                item {
                    androidx.compose.material3.OutlinedButton(
                        onClick = { onSelect(ClipSource.favorites()) },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("علاقه‌مندی‌ها") }
                }
                item {
                    androidx.compose.material3.OutlinedButton(
                        onClick = { onSelect(ClipSource.memories(java.util.Calendar.getInstance().get(java.util.Calendar.YEAR) - 1)) },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("در همین روزِ سال پیش") }
                }
                itemsIndexed(collections, key = { _, item -> item.first }) { _, item ->
                    androidx.compose.material3.OutlinedButton(
                        onClick = { onSelect(ClipSource.collection(item.first)) },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("${item.second} · ${item.third} فایل") }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("بستن") } }
    )
}
