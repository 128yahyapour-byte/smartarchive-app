package com.smartarchive.tv.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.smartarchive.tv.data.ArrangePlanRow
import com.smartarchive.tv.data.ArrangePreviewPage
import com.smartarchive.tv.data.ArrangeRules
import com.smartarchive.tv.data.ArrangeUiState
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val Ink = Color(0xFF0D1920)
private val Panel = Color(0xFF14262F)
private val Raised = Color(0xFF1B333D)
private val Mint = Color(0xFF68D8C5)
private val Gold = Color(0xFFF1B66A)
private val Paper = Color(0xFFE7F0ED)
private val Muted = Color(0xFFA5B8B8)

@Composable
fun ArrangeView(
    state: ArrangeUiState,
    treeSources: List<Pair<String, String>>,
    onBuild: (ArrangeRules) -> Unit,
    onDiscard: (Long) -> Unit,
    loadPreview: suspend (Long, Int) -> ArrangePreviewPage,
    onOpened: () -> Unit
) {
    var scopeSource by remember { mutableStateOf<String?>(null) }
    var scopeLabel by remember { mutableStateOf("همهٔ منابع درختی") }
    var suffixTag by remember { mutableStateOf(true) }
    var suffixPlace by remember { mutableStateOf(false) }
    var showScopePicker by remember { mutableStateOf(false) }
    var selectedPlan by remember { mutableStateOf<ArrangePlanRow?>(null) }
    var preview by remember { mutableStateOf<ArrangePreviewPage?>(null) }
    var previewLoading by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        onOpened()
    }
    LaunchedEffect(state.revision) {
        val plans = state.plans
        val current = selectedPlan
        if (current != null) {
            val still = plans.firstOrNull { it.id == current.id }
            if (still == null || still.status != "preview") selectedPlan = null
        }
    }
    LaunchedEffect(selectedPlan?.id, state.revision) {
        val plan = selectedPlan ?: run {
            preview = null
            return@LaunchedEffect
        }
        previewLoading = true
        try {
            preview = loadPreview(plan.id, 0)
        } finally {
            previewLoading = false
        }
    }

    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text("چینش فایل‌ها در پوشه‌های هزارتایی", color = Paper, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    "هیچ فایلی جابه‌جا نمی‌شود؛ فقط فهرست جابه‌جایی‌ها ساخته و پیش‌نمایش می‌شود.",
                    color = Muted,
                    fontSize = 14.sp
                )
            }
        }

        Surface(color = Panel, shape = RoundedCornerShape(12.dp)) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(onClick = { showScopePicker = true }, enabled = !state.building) {
                        Text("دامنه: $scopeLabel")
                    }
                    OutlinedButton(
                        onClick = { suffixTag = !suffixTag },
                        enabled = !state.building
                    ) {
                        Text(if (suffixTag) "پسوند برچسب غالب: روشن" else "پسوند برچسب غالب: خاموش")
                    }
                    OutlinedButton(
                        onClick = { suffixPlace = !suffixPlace },
                        enabled = !state.building
                    ) {
                        Text(if (suffixPlace) "پسوند مکان: روشن" else "پسوند مکان: خاموش")
                    }
                    Button(
                        onClick = {
                            onBuild(
                                ArrangeRules(
                                    scopeSourceUri = scopeSource,
                                    suffixTag = suffixTag,
                                    suffixPlace = suffixPlace
                                )
                            )
                        },
                        enabled = !state.building && treeSources.isNotEmpty(),
                        colors = ButtonDefaults.buttonColors(containerColor = Mint, contentColor = Ink)
                    ) {
                        Text("ساخت پیش‌نمایش")
                    }
                }
                Text(
                    "پایهٔ نام پوشه، ماه گرفتن عکس است؛ با قاعدهٔ پسوند، برچسب یا مکان غالب به نام پوشه اضافه می‌شود. هر پوشه حداکثر ۱۰۰۰ فایل می‌گیرد و ادامه در پوشه‌های شماره‌دار می‌رود. فقط منابع درختی (USB) و فایل‌های حساس‌نشده وارد فهرست می‌شوند.",
                    color = Muted,
                    fontSize = 13.sp
                )
                if (state.building) {
                    val total = state.buildTotal.coerceAtLeast(1)
                    LinearProgressIndicator(
                        progress = { (state.buildDone.toFloat() / total).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth().height(6.dp),
                        color = Mint,
                        trackColor = Raised
                    )
                    Text(
                        "بررسی فایل‌ها: ${state.buildDone} از ${state.buildTotal}",
                        color = Muted,
                        fontSize = 14.sp
                    )
                }
                if (state.buildError.isNotBlank()) {
                    Text(state.buildError, color = Gold, fontSize = 14.sp)
                }
            }
        }

        when {
            selectedPlan != null && preview != null -> {
                val page = preview!!
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(onClick = { selectedPlan = null }) { Text("بازگشت به پیش‌نمایش‌ها") }
                    Text(
                        "${page.totalFiles} فایل در ${page.totalFolders} پوشه · هنوز هیچ فایلی جابه‌جا نشده است",
                        color = Mint,
                        fontSize = 15.sp
                    )
                }
                val gridState = rememberLazyGridState()
                var loadingMore by remember { mutableStateOf(false) }
                val rows = page.rows
                fun loadMore() {
                    val plan = selectedPlan ?: return
                    if (loadingMore || !page.hasMore) return
                    loadingMore = true
                    scope.launch {
                        try {
                            val more = loadPreview(plan.id, rows.size)
                            if (more.rows.isEmpty()) {
                                preview = page.copy(hasMore = false)
                            } else {
                                preview = page.copy(rows = rows + more.rows, hasMore = more.hasMore)
                            }
                        } finally {
                            loadingMore = false
                        }
                    }
                }
                LaunchedEffect(gridState, rows.size, page.hasMore) {
                    if (!page.hasMore) return@LaunchedEffect
                    snapshotFlow {
                        val layout = gridState.layoutInfo
                        (layout.visibleItemsInfo.lastOrNull()?.index ?: -1) to layout.totalItemsCount
                    }.collect { (lastVisible, totalItems) ->
                        if (totalItems > 0 && lastVisible >= totalItems - 4) loadMore()
                    }
                }
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    state = gridState,
                    contentPadding = PaddingValues(vertical = 6.dp, horizontal = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(rows, key = { it.targetFolder + "→" + it.originDir }) { row ->
                        Surface(color = Panel, shape = RoundedCornerShape(12.dp)) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    "به: ${row.targetFolder}",
                                    color = Mint,
                                    fontSize = 16.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    "از: ${row.originDir}",
                                    color = Muted,
                                    fontSize = 13.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text("${row.fileCount} فایل", color = Paper, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                            }
                        }
                    }
                    if (page.hasMore) {
                        item(key = "more-preview-rows") {
                            Box(Modifier.fillMaxWidth().height(64.dp), contentAlignment = Alignment.Center) {
                                Text(if (loadingMore) "در حال بارگذاری…" else "برای دیدن بیشتر پایین بروید", color = Muted, fontSize = 14.sp)
                            }
                        }
                    }
                }
            }
            state.plans.isEmpty() && !state.building ->
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        if (treeSources.isEmpty()) "منبع درختی (USB) برای چینش ثبت نشده است"
                        else "هنوز پیش‌نمایشی ساخته نشده؛ قواعد بالا را انتخاب و «ساخت پیش‌نمایش» را بزن.",
                        color = Muted,
                        fontSize = 19.sp
                    )
                }
            else -> {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 16.dp)
                ) {
                    items(state.plans, key = { it.id }) { plan ->
                        Surface(color = Panel, shape = RoundedCornerShape(12.dp)) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(
                                            "پیش‌نمایش ${formatPlanTime(plan.createdMs)}",
                                            color = Paper,
                                            fontSize = 17.sp,
                                            fontWeight = FontWeight.Medium
                                        )
                                        Text(
                                            "${plan.scopeLabel} · ${plan.fileCount} فایل در ${plan.folderCount} پوشه",
                                            color = Muted,
                                            fontSize = 14.sp
                                        )
                                    }
                                    when (plan.status) {
                                        "preview" -> {
                                            OutlinedButton(onClick = { selectedPlan = plan }) { Text("دیدن پیش‌نمایش") }
                                            TextButton(onClick = { onDiscard(plan.id) }) { Text("کنار گذاشتن") }
                                        }
                                        else -> Text(
                                            if (plan.status == "building") "در حال ساخت… (ناتمام)" else plan.status,
                                            color = Gold,
                                            fontSize = 14.sp
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showScopePicker) {
        AlertDialog(
            onDismissRequest = { showScopePicker = false },
            title = { Text("دامنهٔ چینش") },
            text = {
                LazyColumn(
                    modifier = Modifier.heightIn(max = 420.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(listOf(null to "همهٔ منابع درختی") + treeSources, key = { it.first ?: "all" }) { (uri, label) ->
                        OutlinedButton(
                            onClick = {
                                scopeSource = uri
                                scopeLabel = label
                                showScopePicker = false
                            },
                            modifier = Modifier.fillMaxWidth(),
                            border = if (uri == scopeSource) BorderStroke(2.dp, Mint) else null
                        ) { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showScopePicker = false }) { Text("بستن") } },
            containerColor = Panel,
            titleContentColor = Paper,
            textContentColor = Paper
        )
    }
}

private fun formatPlanTime(time: Long): String =
    SimpleDateFormat("yyyy/MM/dd HH:mm", Locale.forLanguageTag("fa-IR")).format(Date(time))
