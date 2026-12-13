package io.github.comenia.som.ui.storedetail

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.activity.compose.BackHandler
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import io.github.comenia.som.platform.ItemAction
import io.github.comenia.som.sync.EntryStatus
import io.github.comenia.som.sync.ProcessRun
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.comenia.som.sync.LoadState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 매장 화면: 여러 플랫폼의 같은 메뉴/옵션을 한 줄로 묶어 보여 주고, 초성 검색과 상태별 필터를 제공한다.
 * 품목을 짧게 누르면 처리(품절/숨김) 선택, 길게 누르면 묶음 정보(빼기/다른 품목과 묶기)가 나온다.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
fun StoreDetailScreen(viewModel: StoreDetailViewModel, onBack: () -> Unit) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var moving by rememberSaveable { mutableStateOf<Long?>(null) }
    val query by viewModel.query.collectAsStateWithLifecycle()
    val filter by viewModel.filter.collectAsStateWithLifecycle()
    val selection by viewModel.selection.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    var detailKey by rememberSaveable { mutableStateOf<String?>(null) }
    val selecting = selection.isNotEmpty()
    val selectMode by viewModel.selectMode.collectAsStateWithLifecycle()
    val merging = selecting && selectMode == SelectMode.MERGE
    var platformsExpanded by rememberSaveable { mutableStateOf(false) }
    val process by viewModel.process.collectAsStateWithLifecycle()
    var confirmAction by rememberSaveable { mutableStateOf<ItemAction?>(null) }
    var processHidden by rememberSaveable { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }

    LaunchedEffect(message) {
        message?.let {
            snackbar.showSnackbar(it)
            viewModel.message.value = null
        }
    }
    BackHandler(enabled = selecting) { viewModel.clearSelection() }

    val platformStores = ui.platformStores
    val items = if (tab == 0) ui.menus else ui.options

    Scaffold(
        topBar = {
            if (merging) {
                TopAppBar(
                    title = { Text("묶을 품목 선택 (${selection.size}개)") },
                    navigationIcon = { TextButton(onClick = viewModel::clearSelection) { Text("취소") } },
                    actions = { TextButton(onClick = viewModel::mergeSelected) { Text("묶기") } },
                )
            } else if (selecting) {
                TopAppBar(
                    title = { Text("${selection.size}개 선택") },
                    navigationIcon = { TextButton(onClick = viewModel::clearSelection) { Text("취소") } },
                )
            } else {
                TopAppBar(
                    title = { Text(ui.store?.name ?: "", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    navigationIcon = { TextButton(onClick = onBack) { Text("〈") } },
                    actions = { TextButton(onClick = viewModel::refresh) { Text("새로고침") } },
                )
            }
        },
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            if (merging) {
                Surface(tonalElevation = 3.dp) {
                    Text(
                        "함께 묶을 품목을 눌러 고른 뒤 위의 [묶기]를 누르세요. 같은 플랫폼 품목은 하나만 묶을 수 있어요.",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(12.dp),
                    )
                }
            } else if (selecting) {
                Surface(tonalElevation = 3.dp) {
                    Row(
                        Modifier.fillMaxWidth().navigationBarsPadding().padding(8.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        ItemAction.entries.forEach { action ->
                            Button(
                                onClick = { confirmAction = action },
                                modifier = Modifier.weight(1f),
                                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = actionColor(action)),
                            ) { Text(action.label, maxLines = 1) }
                        }
                    }
                }
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (platformStores.isEmpty()) {
                Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                    Text(
                        "연결된 플랫폼 매장이 없어요.\n계정 관리에서 플랫폼 계정의 '연결'을 눌러 주세요.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                return@Column
            }

            // 플랫폼별 상태 (접기/펼치기)
            PlatformSummaryRow(platformStores, platformsExpanded) { platformsExpanded = !platformsExpanded }
            if (platformsExpanded) {
                Column(Modifier.padding(horizontal = 12.dp)) {
                    platformStores.forEach { ps ->
                        PlatformStatusRow(ps, onMove = { moving = ps.store.id })
                    }
                }
            }

            process?.let { run ->
                if (processHidden || run.finished) {
                    Surface(
                        color = if (run.finished && run.failedCount > 0) MaterialTheme.colorScheme.errorContainer
                        else MaterialTheme.colorScheme.secondaryContainer,
                        modifier = Modifier.fillMaxWidth().clickable { processHidden = false },
                    ) {
                        Text(
                            processTitle(run) + " · 눌러서 보기",
                            style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        )
                    }
                }
            }

            OutlinedTextField(
                value = query,
                onValueChange = { viewModel.query.value = it },
                placeholder = { Text("검색 (초성 가능: ㅇㅁㄹㅋㄴ)") },
                singleLine = true,
                trailingIcon = {
                    if (query.isNotEmpty()) TextButton(onClick = { viewModel.query.value = "" }) { Text("지움") }
                },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
            )

            Row(
                Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ItemFilter.entries.forEach { f ->
                    FilterChip(
                        selected = f == filter,
                        onClick = { viewModel.filter.value = f },
                        label = { Text(f.label) },
                    )
                }
            }

            TabRow(selectedTabIndex = tab) {
                Tab(selected = tab == 0, onClick = { tab = 0; viewModel.clearSelection() }, text = { Text(countLabel("메뉴", ui.menus.size, ui.menuTotal)) })
                Tab(selected = tab == 1, onClick = { tab = 1; viewModel.clearSelection() }, text = { Text(countLabel("옵션", ui.options.size, ui.optionTotal)) })
            }

            LazyColumn(Modifier.fillMaxSize()) {
                items(items, key = { it.key }) { item ->
                    ItemRow(
                        item = item,
                        platformStores = platformStores,
                        selected = item.key in selection,
                        modifier = Modifier.combinedClickable(
                            onClick = { viewModel.toggleSelect(item) },
                            onLongClick = { if (selecting) viewModel.toggleSelect(item) else detailKey = item.key },
                        ),
                    )
                    HorizontalDivider()
                }
            }
        }
    }

    confirmAction?.let { action ->
        val plan = viewModel.planFor(selection)
        AlertDialog(
            onDismissRequest = { confirmAction = null },
            title = { Text("${action.label} 처리") },
            text = {
                Column {
                    Text("선택한 ${selection.size}개 품목을 ${action.label} 처리할까요?")
                    Text(
                        platformStores.filter { (plan[it.store.id] ?: 0) > 0 }
                            .joinToString(", ") { "${it.store.platform.shortName} ${plan[it.store.id]}건" },
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                    Text(
                        "플랫폼끼리는 동시에, 한 플랫폼 안에서는 1건씩 1~2초 간격으로 처리해요." +
                            if (action == ItemAction.SOLD_OUT) "\n품절은 '오늘만 품절'로 처리돼요." else "",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.runAction(action)
                    confirmAction = null
                    processHidden = false
                }) { Text("처리") }
            },
            dismissButton = { TextButton(onClick = { confirmAction = null }) { Text("취소") } },
        )
    }

    process?.let { run ->
        if (!processHidden) {
            ProcessDialog(
                run = run,
                onHide = { processHidden = true },
                onClose = {
                    viewModel.dismissProcess()
                    processHidden = false
                },
            )
        }
    }

    detailKey?.let { key ->
        val item = (ui.menus + ui.options).firstOrNull { it.key == key }
        if (item == null) {
            detailKey = null
        } else {
            ItemDetailDialog(
                item = item,
                platformStores = platformStores,
                onDetach = { psId -> viewModel.detach(item, psId) },
                onMerge = {
                    viewModel.startMerge(item)
                    detailKey = null
                },
                onDismiss = { detailKey = null },
            )
        }
    }

    moving?.let { psId ->
        AlertDialog(
            onDismissRequest = { moving = null },
            title = { Text("연결할 매장 선택") },
            text = {
                Column {
                    ui.allStores.forEach { store ->
                        Text(
                            store.name + if (store.id == ui.store?.id) " (현재)" else "",
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    viewModel.moveToStore(psId, store.id)
                                    moving = null
                                }
                                .padding(vertical = 12.dp),
                        )
                    }
                }
            },
            confirmButton = { TextButton(onClick = { moving = null }) { Text("취소") } },
        )
    }
}

private val timeFormat = SimpleDateFormat("M/d HH:mm", Locale.KOREA)

/** 접었을 때 보이는 한 줄 요약: "플랫폼 3개 · 배민 ✓ 쿠팡 ✓ 땡겨요 !" */
@Composable
private fun PlatformSummaryRow(platformStores: List<PlatformStoreStatus>, expanded: Boolean, onToggle: () -> Unit) {
    val failed = platformStores.count { it.state is LoadState.Failed }
    val loading = platformStores.count { it.state is LoadState.Loading }
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onToggle).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                platformStores.joinToString("  ") { ps ->
                    ps.store.platform.shortName + when (ps.state) {
                        is LoadState.Failed -> " ✕"
                        LoadState.Loading -> " …"
                        else -> " ✓"
                    }
                },
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (failed > 0 || loading > 0) {
                Text(
                    listOfNotNull(
                        if (failed > 0) "실패 $failed" else null,
                        if (loading > 0) "불러오는 중 $loading" else null,
                    ).joinToString(" · ") + if (failed > 0 && !expanded) " — 눌러서 자세히" else "",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (failed > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Text(if (expanded) "접기 ▲" else "펼치기 ▼", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
    }
}

@Composable
private fun PlatformStatusRow(ps: PlatformStoreStatus, onMove: () -> Unit) {
    val store = ps.store
    val status = when (val s = ps.state) {
        LoadState.Idle -> store.itemsLoadedAt?.let { "마지막 불러옴 ${timeFormat.format(Date(it))}" } ?: "아직 불러오지 않음"
        LoadState.Loading -> "불러오는 중…"
        is LoadState.Done -> "불러옴 (메뉴 ${s.menuCount}, 옵션 ${s.optionCount}) ${store.itemsLoadedAt?.let { timeFormat.format(Date(it)) } ?: ""}"
        is LoadState.Failed -> "실패: ${s.message}"
    }
    val isError = ps.state is LoadState.Failed
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("${store.platform.displayName} · ${store.name}", style = MaterialTheme.typography.labelLarge)
            Text(
                status,
                style = MaterialTheme.typography.bodySmall,
                color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        TextButton(onClick = onMove) { Text("연결 변경") }
    }
}

private fun countLabel(label: String, shown: Int, total: Int) =
    if (shown == total) "$label $total" else "$label $shown / $total"

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ItemRow(
    item: UnifiedItem,
    platformStores: List<PlatformStoreStatus>,
    selected: Boolean,
    modifier: Modifier = Modifier,
) {
    val bg = if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent
    Column(modifier.fillMaxWidth().background(bg).padding(horizontal = 16.dp, vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                (if (selected) "✓ " else "") + item.name,
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f),
            )
            if (item.manual) Badge("직접 묶음", Color(0xFF1565C0))
            if (item.entries.any { it.locked }) Badge("변경불가", Color(0xFF8D6E63))
        }
        Text(
            listOf(item.groupName, if (item.price > 0) "%,d원".format(item.price) else "")
                .filter { it.isNotEmpty() }.joinToString(" · "),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        // 플랫폼마다 이름이 다르면 함께 보여 준다 (잘못 묶였는지 확인용)
        val otherNames = item.entries.map { it.name }.distinct().filter { it != item.name }
        if (otherNames.isNotEmpty()) {
            Text(
                "다른 이름: " + otherNames.joinToString(", "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        FlowRow(Modifier.padding(top = 4.dp)) {
            platformStores.forEach { ps ->
                val state = item.stateOn(ps.store.id)
                Badge("${ps.store.platform.shortName} ${state.label}", stateColor(state))
            }
        }
    }
}

private fun actionColor(action: ItemAction) = when (action) {
    ItemAction.SOLD_OUT -> Color(0xFFD32F2F)
    ItemAction.RESTOCK -> Color(0xFF2E7D32)
    ItemAction.HIDE -> Color(0xFF616161)
    ItemAction.SHOW -> Color(0xFF1565C0)
}

private fun processTitle(run: ProcessRun): String = when {
    !run.finished && run.verifying -> "${run.action.label} 처리 확인 중 (${run.finishedCount}/${run.entries.size})"
    !run.finished -> "${run.action.label} 처리 중 (${run.finishedCount}/${run.entries.size})"
    else -> "${run.action.label} 처리 끝: 완료 ${run.doneCount}, 건너뜀 ${run.skippedCount}, 실패 ${run.failedCount}"
}

/** 처리 진행/결과 창. 실패 → 처리 중 → 대기 → 완료 → 건너뜀 순으로 보여 준다. */
@Composable
private fun ProcessDialog(run: ProcessRun, onHide: () -> Unit, onClose: () -> Unit) {
    val order = listOf(EntryStatus.FAILED, EntryStatus.RUNNING, EntryStatus.WAITING, EntryStatus.DONE, EntryStatus.SKIPPED)
    val sorted = run.entries.sortedBy { order.indexOf(it.status) }
    val notes = run.entries.filter { it.status == EntryStatus.DONE }.mapNotNull { it.note }.distinct()
    AlertDialog(
        onDismissRequest = { if (run.finished) onClose() else onHide() },
        title = { Text(processTitle(run), style = MaterialTheme.typography.titleMedium) },
        text = {
            Column {
                if (!run.finished) {
                    LinearProgressIndicator(
                        progress = { if (run.entries.isEmpty()) 0f else run.finishedCount.toFloat() / run.entries.size },
                        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                    )
                }
                notes.forEach { note ->
                    Text(
                        "⚠ $note",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFFEF6C00),
                        modifier = Modifier.padding(bottom = 6.dp),
                    )
                }
                LazyColumn(Modifier.heightIn(max = 400.dp)) {
                    items(sorted, key = { it.key }) { e ->
                        Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    "${e.platform.shortName} · ${e.name}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.weight(1f),
                                )
                                Text(
                                    e.status.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = when (e.status) {
                                        EntryStatus.FAILED -> MaterialTheme.colorScheme.error
                                        EntryStatus.DONE -> Color(0xFF2E7D32)
                                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                )
                            }
                            e.message?.let {
                                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (run.finished) {
                TextButton(onClick = onClose) { Text("확인") }
            } else {
                TextButton(onClick = onHide) { Text("숨기기 (계속 진행)") }
            }
        },
    )
}

/** 품목을 누르면 나오는 창: 플랫폼별 항목과 [빼기] */
@Composable
private fun ItemDetailDialog(
    item: UnifiedItem,
    platformStores: List<PlatformStoreStatus>,
    onDetach: (Long) -> Unit,
    onMerge: () -> Unit,
    onDismiss: () -> Unit,
) {
    val canDetach = item.platformStoreIds.size > 1
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(item.name) },
        text = {
            Column {
                platformStores.forEach { ps ->
                    val mine = item.entries.filter { it.platformStoreId == ps.store.id }
                    val state = item.stateOn(ps.store.id)
                    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                "${ps.store.platform.shortName} · ${state.label}",
                                style = MaterialTheme.typography.labelLarge,
                                color = stateColor(state),
                            )
                            if (mine.isEmpty()) {
                                Text("이 플랫폼에는 없어요", style = MaterialTheme.typography.bodySmall)
                            } else {
                                val names = mine.map { it.name }.distinct().joinToString(", ")
                                val groups = mine.map { it.groupName }.filter { it.isNotEmpty() }.distinct().joinToString(", ")
                                Text(
                                    names + if (mine.size > 1) " (${mine.size}개)" else "",
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                                if (groups.isNotEmpty()) {
                                    Text(groups, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                        if (canDetach && mine.isNotEmpty()) {
                            TextButton(onClick = { onDetach(ps.store.id) }) { Text("빼기") }
                        }
                    }
                }
                if (item.platformStoreIds.size < platformStores.size) {
                    Text(
                        "다른 플랫폼에 이름이 다른 같은 품목이 있으면 [다른 품목과 묶기]로 묶어 주세요.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("닫기") } },
        dismissButton = { TextButton(onClick = onMerge) { Text("다른 품목과 묶기") } },
    )
}

private fun stateColor(state: ItemState) = when (state) {
    ItemState.SOLD_OUT -> Color(0xFFD32F2F)
    ItemState.PARTLY_SOLD_OUT -> Color(0xFFEF6C00)
    ItemState.HIDDEN -> Color(0xFF616161)
    ItemState.ON_SALE -> Color(0xFF2E7D32)
    ItemState.MISSING -> Color(0xFFBDBDBD)
}

@Composable
private fun Badge(text: String, color: Color) {
    Card(
        shape = RoundedCornerShape(6.dp),
        modifier = Modifier.padding(end = 4.dp, bottom = 2.dp),
    ) {
        Text(
            text,
            color = Color.White,
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.background(color).padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}
