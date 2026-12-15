package io.github.comenia.som.ui.storedetail

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.comenia.som.platform.ItemAction
import io.github.comenia.som.sync.EntryStatus
import io.github.comenia.som.sync.LoadState
import io.github.comenia.som.data.ItemKind
import io.github.comenia.som.sync.ProcessRun
import io.github.comenia.som.ui.theme.SomColors
import io.github.comenia.som.ui.theme.SomIcons
import io.github.comenia.som.ui.components.Dot
import io.github.comenia.som.ui.components.LightStatusBarIcons
import io.github.comenia.som.ui.components.Pill
import io.github.comenia.som.ui.components.TopBar
import io.github.comenia.som.ui.components.TopIcon
import io.github.comenia.som.ui.components.TopPillButton
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 매장 화면: 여러 플랫폼의 같은 메뉴/옵션을 한 줄로 묶어 보여 주고, 초성 검색과 상태별 필터를 제공한다.
 * 품목을 짧게 누르면 처리(품절/숨김) 선택, 길게 누르면 묶음 정보(빼기/다른 품목과 묶기)가 나온다.
 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
fun StoreDetailScreen(viewModel: StoreDetailViewModel, onBack: () -> Unit, onReconnect: (accountId: Long) -> Unit) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    // 다시 연결 화면에 다녀오면 메뉴를 다시 불러온다
    // 다시 연결한 계정 (돌아오면 그 계정의 플랫폼 매장만 다시 불러온다)
    var reconnectedAccount by rememberSaveable { mutableStateOf<Long?>(null) }
    androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
        reconnectedAccount?.let { accountId ->
            reconnectedAccount = null
            viewModel.refreshAccount(accountId)
        }
    }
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
    LightStatusBarIcons()

    val platformStores = ui.platformStores
    val items = if (tab == 0) ui.menus else ui.options
    val counts = if (tab == 0) ui.menuCounts else ui.optionCounts

    Scaffold(
        containerColor = SomColors.Background,
        topBar = {
            when {
                merging -> TopBar(color = SomColors.Blue, title = "묶을 품목 선택 (${selection.size}개)") {
                    TopIcon(SomIcons.Close, "선택 취소", viewModel::clearSelection)
                    Spacer(Modifier.weight(1f))
                    TopPillButton("묶기", viewModel::mergeSelected)
                }
                selecting -> TopBar(color = SomColors.Blue, title = "${selection.size}개 선택") {
                    TopIcon(SomIcons.Close, "선택 취소", viewModel::clearSelection)
                    Spacer(Modifier.weight(1f))
                    TopPillButton("전체 선택") { viewModel.selectAll(items) }
                }
                else -> TopBar(color = SomColors.Navy, title = ui.store?.name ?: "") {
                    TopIcon(SomIcons.Back, "뒤로", onBack)
                    Spacer(Modifier.weight(1f))
                    TopIcon(SomIcons.Refresh, "새로고침", viewModel::refresh)
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            if (merging) {
                Surface(color = Color.White, shadowElevation = 8.dp) {
                    Text(
                        "함께 묶을 품목을 눌러 고른 뒤 위의 [묶기]를 누르세요. 같은 플랫폼 품목은 하나만 묶을 수 있어요.",
                        fontSize = 13.sp,
                        color = SomColors.TextSub,
                        modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp),
                    )
                }
            } else if (selecting) {
                ActionBar(onAction = { confirmAction = it })
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (platformStores.isEmpty()) {
                Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                    Text(
                        "연결된 플랫폼 매장이 없어요.\n계정 관리에서 플랫폼 계정의 '연결'을 눌러 주세요.",
                        fontSize = 15.sp,
                        color = SomColors.TextSub,
                        textAlign = TextAlign.Center,
                    )
                }
                return@Column
            }

            // 플랫폼 요약 (접기/펼치기)
            PlatformSummary(platformStores, platformsExpanded) { platformsExpanded = !platformsExpanded }
            if (platformsExpanded) {
                Column(
                    Modifier.fillMaxWidth().background(Color.White).padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
                ) {
                    platformStores.forEach { ps -> PlatformDetailRow(
                            ps,
                            onMove = { moving = ps.store.id },
                            onReconnect = {
                                reconnectedAccount = ps.store.accountId
                                onReconnect(ps.store.accountId)
                            },
                        )
                    }
                }
                HorizontalDivider(color = SomColors.Line)
            }

            process?.let { run ->
                if (processHidden || run.finished) {
                    Surface(
                        color = if (run.finished && run.failedCount > 0) SomColors.SoldOutBg else SomColors.BlueSoft,
                        modifier = Modifier.fillMaxWidth().clickable { processHidden = false },
                    ) {
                        Text(
                            processTitle(run) + " · 눌러서 보기",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            color = if (run.finished && run.failedCount > 0) SomColors.SoldOutText else SomColors.Blue,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                        )
                    }
                }
            }

            Column(
                Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                SearchField(query, onChange = { viewModel.query.value = it })
                Segmented(
                    labels = listOf("메뉴 ${ui.menuTotal}", "옵션 ${ui.optionTotal}"),
                    selected = tab,
                    onSelect = {
                        tab = it
                        viewModel.clearSelection()
                    },
                )
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ItemFilter.entries.forEach { f ->
                        val label = when (f) {
                            ItemFilter.SOLD_OUT, ItemFilter.HIDDEN, ItemFilter.PARTIAL -> "${f.label} ${counts[f] ?: 0}"
                            else -> f.label
                        }
                        FilterPill(label, selected = f == filter) { viewModel.filter.value = f }
                    }
                }
            }

            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (items.isEmpty()) {
                    item {
                        Text(
                            if (query.isNotBlank()) "'$query' 검색 결과가 없어요." else "해당하는 품목이 없어요.",
                            fontSize = 14.sp,
                            color = SomColors.TextSub,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp),
                        )
                    }
                }
                items(items, key = { it.key }) { item ->
                    ItemCard(
                        item = item,
                        platformStores = platformStores.forKind(item.kind),
                        selected = item.key in selection,
                        onClick = { viewModel.toggleSelect(item) },
                        onLongClick = { if (selecting) viewModel.toggleSelect(item) else detailKey = item.key },
                    )
                }
                if (items.isNotEmpty() && !selecting) {
                    item {
                        Text(
                            "품목을 길게 누르면 묶기 / 빼기",
                            fontSize = 12.sp,
                            color = SomColors.TextSub,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                        )
                    }
                }
            }
        }
    }

    confirmAction?.let { action ->
        val plan = viewModel.planFor(selection)
        AlertDialog(
            onDismissRequest = { confirmAction = null },
            containerColor = Color.White,
            title = { Text("${action.label} 처리", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("선택한 ${selection.size}개 품목을 ${action.label} 처리할까요?", fontSize = 16.sp)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        platformStores.filter { (plan[it.store.id] ?: 0) > 0 }.forEach {
                            Pill("${it.store.platform.shortName} ${plan[it.store.id]}건", SomColors.HiddenBg, SomColors.Hidden, SomColors.Border)
                        }
                    }
                    Text(
                        "플랫폼끼리는 동시에, 한 플랫폼 안에서는 1건씩 1~2초 간격으로 처리해요." +
                            if (action == ItemAction.SOLD_OUT) "\n품절은 '오늘만 품절'로 처리돼요." else "",
                        fontSize = 13.sp,
                        color = SomColors.TextSub,
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.runAction(action)
                        confirmAction = null
                        processHidden = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = actionStyle(action).bg, contentColor = actionStyle(action).fg),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.heightIn(min = 48.dp),
                ) { Text("${action.label} 처리", fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { confirmAction = null }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text("취소", color = SomColors.TextSub)
                }
            },
        )
    }

    process?.let { run ->
        if (!processHidden) {
            ProcessSheet(
                run = run,
                onHide = { processHidden = true },
                onRetryFailed = { viewModel.retryFailed() },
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
                platformStores = platformStores.forKind(item.kind),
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
            containerColor = Color.White,
            title = { Text("연결할 매장 선택", fontWeight = FontWeight.Bold) },
            text = {
                Column {
                    Text(
                        "같은 플랫폼 매장이 이미 있는 곳으로 옮기면 두 매장의 자리를 서로 바꿔요.",
                        fontSize = 13.sp,
                        color = SomColors.TextWeak,
                        modifier = Modifier.padding(bottom = 4.dp),
                    )
                    Text(
                        "+ 새 매장으로 분리",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = SomColors.Blue,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                viewModel.splitToNewStore(psId)
                                moving = null
                            }
                            .padding(vertical = 14.dp),
                    )
                    ui.allStores.forEach { store ->
                        Text(
                            store.name + if (store.id == ui.store?.id) " (현재)" else "",
                            fontSize = 16.sp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    viewModel.moveToStore(psId, store.id)
                                    moving = null
                                }
                                .padding(vertical = 14.dp),
                        )
                    }
                }
            },
            confirmButton = { TextButton(onClick = { moving = null }) { Text("취소") } },
        )
    }
}

// ───────── 플랫폼 요약 ─────────

private val timeFormat = SimpleDateFormat("M/d HH:mm", Locale.KOREA)

private fun dotColor(state: LoadState) = when (state) {
    is LoadState.Failed -> SomColors.SoldOut
    LoadState.Loading, LoadState.Checking -> SomColors.Warn
    else -> SomColors.Ok
}

/** 옵션 탭에서는 옵션을 지원하지 않는 플랫폼(네이버)을 뺀다 */
private fun List<PlatformStoreStatus>.forKind(kind: ItemKind) =
    if (kind == ItemKind.OPTION) filter { it.store.platform.hasOptions } else this

@Composable
private fun PlatformSummary(platformStores: List<PlatformStoreStatus>, expanded: Boolean, onToggle: () -> Unit) {
    val failed = platformStores.count { it.state is LoadState.Failed }
    val loading = platformStores.count { it.state is LoadState.Loading || it.state is LoadState.Checking }
    val status = when {
        expanded -> "접기"
        failed > 0 -> "실패 $failed"
        loading > 0 -> "불러오는 중"
        else -> "모두 정상"
    }
    Column(Modifier.fillMaxWidth().background(Color.White)) {
        Row(
            Modifier.fillMaxWidth().clickable(onClick = onToggle).heightIn(min = 48.dp).padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                platformStores.forEach { ps ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        Dot(dotColor(ps.state))
                        Text(ps.store.platform.shortName, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = SomColors.Hidden)
                    }
                }
            }
            Text(
                status,
                fontSize = 13.sp,
                color = if (failed > 0 && !expanded) SomColors.SoldOutText else SomColors.TextSub,
                fontWeight = if (failed > 0 && !expanded) FontWeight.Bold else FontWeight.Normal,
            )
            Icon(
                if (expanded) SomIcons.ChevronUp else SomIcons.ChevronDown,
                contentDescription = if (expanded) "플랫폼 목록 접기" else "플랫폼 목록 펼치기",
                tint = SomColors.TextSub,
                modifier = Modifier.size(18.dp),
            )
        }
        if (!expanded) HorizontalDivider(color = SomColors.Line)
    }
}

@Composable
private fun PlatformDetailRow(ps: PlatformStoreStatus, onMove: () -> Unit, onReconnect: () -> Unit) {
    val needsLogin = (ps.state as? LoadState.Failed)?.needsLogin == true
    val store = ps.store
    val loaded = store.itemsLoadedAt?.let { "불러옴 ${timeFormat.format(Date(it))}" } ?: "아직 불러오지 않음"
    val detail = when (val s = ps.state) {
        LoadState.Idle -> loaded
        LoadState.Loading -> "불러오는 중…"
        LoadState.Checking -> "$loaded · 로그인 확인 중…"
        LoadState.LoggedIn -> "$loaded · 로그인 확인됨"
        is LoadState.Done -> "$loaded · 메뉴 ${s.menuCount}" + if (store.platform.hasOptions) " · 옵션 ${s.optionCount}" else " · 옵션 미지원"
        is LoadState.Failed -> "실패: ${s.message}"
    }
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Dot(dotColor(ps.state))
        Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
            Text("${store.platform.displayName} · ${store.name}", fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(detail, fontSize = 12.sp, color = if (ps.state is LoadState.Failed) SomColors.SoldOutText else SomColors.TextSub)
        }
        if (needsLogin) {
            // 로그인이 풀린 경우: 그 계정의 연결(다시 연결) 화면을 바로 연다
            Button(
                onClick = onReconnect,
                colors = ButtonDefaults.buttonColors(containerColor = SomColors.Blue, contentColor = Color.White),
                contentPadding = PaddingValues(horizontal = 12.dp),
                modifier = Modifier.height(36.dp),
            ) { Text("다시 연결", fontSize = 13.sp) }
        } else {
            OutlinedButton(
                onClick = onMove,
                border = BorderStroke(1.dp, SomColors.Border),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = SomColors.Blue),
                contentPadding = PaddingValues(horizontal = 12.dp),
                modifier = Modifier.height(36.dp),
            ) { Text("연결 변경", fontSize = 13.sp) }
        }
    }
}

// ───────── 검색 · 탭 · 필터 ─────────

@Composable
private fun SearchField(value: String, onChange: (String) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(44.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(Color.White)
            .border(1.dp, SomColors.Border, RoundedCornerShape(22.dp))
            .padding(start = 14.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(SomIcons.Search, contentDescription = null, tint = SomColors.TextSub, modifier = Modifier.size(18.dp))
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (value.isEmpty()) {
                Text("메뉴 검색 (초성 가능)", fontSize = 15.sp, color = SomColors.TextWeak, maxLines = 1)
            }
            BasicTextField(
                value = value,
                onValueChange = onChange,
                singleLine = true,
                textStyle = TextStyle(fontSize = 15.sp, color = SomColors.Text),
                cursorBrush = SolidColor(SomColors.Blue),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (value.isNotEmpty()) {
            IconButton(onClick = { onChange("") }, modifier = Modifier.size(40.dp)) {
                Icon(SomIcons.Close, contentDescription = "검색어 지우기", tint = SomColors.TextSub, modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
private fun Segmented(labels: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(SomColors.Line).padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        labels.forEachIndexed { i, label ->
            val on = i == selected
            Box(
                Modifier
                    .weight(1f)
                    .height(40.dp)
                    .then(if (on) Modifier.shadow(1.dp, RoundedCornerShape(9.dp)) else Modifier)
                    .clip(RoundedCornerShape(9.dp))
                    .background(if (on) Color.White else Color.Transparent)
                    .clickable { onSelect(i) },
                contentAlignment = Alignment.Center,
            ) {
                Text(label, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = if (on) SomColors.Text else SomColors.TextSub)
            }
        }
    }
}

@Composable
private fun FilterPill(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .height(36.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(if (selected) SomColors.Navy else Color.White)
            .border(1.dp, if (selected) SomColors.Navy else SomColors.Border, RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = if (selected) Color.White else SomColors.Hidden)
    }
}

// ───────── 품목 카드 ─────────

private data class BadgeStyle(val bg: Color, val fg: Color, val border: Color)

private fun styleOf(state: ItemState) = when (state) {
    ItemState.SOLD_OUT, ItemState.SOLD_OUT_HIDDEN -> BadgeStyle(SomColors.SoldOutBg, SomColors.SoldOutText, SomColors.SoldOutBorder)
    ItemState.PARTLY_SOLD_OUT -> BadgeStyle(SomColors.PartlyBg, SomColors.PartlyText, SomColors.PartlyBorder)
    ItemState.HIDDEN, ItemState.PARTLY_HIDDEN -> BadgeStyle(SomColors.HiddenBg, SomColors.Hidden, SomColors.Border)
    ItemState.ON_SALE -> BadgeStyle(SomColors.OnSaleBg, SomColors.OnSaleText, SomColors.OnSaleBorder)
    ItemState.MISSING -> BadgeStyle(Color.White, SomColors.TextWeak, SomColors.Border)
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
private fun ItemCard(
    item: UnifiedItem,
    platformStores: List<PlatformStoreStatus>,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val overall = when (item.rank) {
        0 -> if (item.anySoldOutAndHidden) ItemState.SOLD_OUT_HIDDEN else ItemState.SOLD_OUT
        1 -> ItemState.HIDDEN
        else -> ItemState.ON_SALE
    }
    val shape = RoundedCornerShape(14.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (selected) SomColors.BlueSoft else Color.White)
            .border(2.dp, if (selected) SomColors.Blue else Color.White, shape)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // 선택 표시
        Box(
            Modifier
                .padding(top = 2.dp)
                .size(24.dp)
                .clip(CircleShape)
                .background(if (selected) SomColors.Blue else Color.White)
                .border(2.dp, if (selected) SomColors.Blue else Color(0xFF9CA3AF), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) Icon(SomIcons.Check, contentDescription = "선택됨", tint = Color.White, modifier = Modifier.size(14.dp))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    item.name,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = SomColors.Text,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (item.manual) Pill("직접 묶음", SomColors.BlueTint, SomColors.Blue, SomColors.BlueTint)
                styleOf(overall).let { Pill(overall.label, it.bg, it.fg, it.bg, bold = true) }
            }
            val sub = listOf(item.groupName, if (item.price > 0) "%,d원".format(item.price) else "")
                .filter { it.isNotEmpty() }.joinToString(" · ")
            if (sub.isNotEmpty()) Text(sub, fontSize = 13.sp, color = SomColors.TextSub)
            val otherNames = item.entries.map { it.name }.distinct().filter { it != item.name }
            if (otherNames.isNotEmpty()) {
                Text("다른 이름: " + otherNames.joinToString(", "), fontSize = 12.sp, color = SomColors.TextSub)
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                platformStores.forEach { ps ->
                    val state = item.stateOn(ps.store.id)
                    val st = styleOf(state)
                    Pill("${ps.store.platform.shortName} ${state.label}", st.bg, st.fg, st.border)
                }
                if (item.entries.any { it.locked }) Pill("변경불가", SomColors.PartlyBg, SomColors.PartlyText, SomColors.PartlyBorder)
            }
        }
    }
}

// ───────── 처리 버튼 ─────────

private data class ActionStyle(val bg: Color, val fg: Color, val icon: ImageVector)

private fun actionStyle(action: ItemAction) = when (action) {
    ItemAction.SOLD_OUT -> ActionStyle(SomColors.SoldOut, Color.White, SomIcons.SoldOut)
    ItemAction.RESTOCK -> ActionStyle(SomColors.OnSaleBg, SomColors.OnSaleText, SomIcons.Restock)
    ItemAction.HIDE -> ActionStyle(SomColors.Hidden, Color.White, SomIcons.Hide)
    ItemAction.SHOW -> ActionStyle(SomColors.BlueTint, SomColors.Blue, SomIcons.Show)
}

@Composable
private fun ActionBar(onAction: (ItemAction) -> Unit) {
    Surface(color = Color.White, shadowElevation = 12.dp) {
        Row(
            Modifier.fillMaxWidth().navigationBarsPadding().padding(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ItemAction.entries.forEach { action ->
                val st = actionStyle(action)
                Column(
                    Modifier
                        .weight(1f)
                        .height(64.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(st.bg)
                        .clickable { onAction(action) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
                ) {
                    Icon(st.icon, contentDescription = null, tint = st.fg, modifier = Modifier.size(22.dp))
                    Text(action.label, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = st.fg, maxLines = 1)
                }
            }
        }
    }
}

// ───────── 처리 진행 창 ─────────

private fun processTitle(run: ProcessRun): String = when {
    !run.finished && run.verifying -> "${run.action.label} 처리 확인 중 (${run.finishedCount}/${run.entries.size})"
    !run.finished -> "${run.action.label} 처리 중 (${run.finishedCount}/${run.entries.size})"
    else -> "${run.action.label} 처리 끝: 완료 ${run.doneCount}, 건너뜀 ${run.skippedCount}, 실패 ${run.failedCount}"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ProcessSheet(run: ProcessRun, onHide: () -> Unit, onRetryFailed: () -> Unit, onClose: () -> Unit) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val order = listOf(EntryStatus.FAILED, EntryStatus.RUNNING, EntryStatus.WAITING, EntryStatus.DONE, EntryStatus.SKIPPED)
    val sorted = run.entries.sortedBy { order.indexOf(it.status) }
    val notes = run.entries.filter { it.status == EntryStatus.DONE }.mapNotNull { it.note }.distinct()
    val style = actionStyle(run.action)
    ModalBottomSheet(
        onDismissRequest = { if (run.finished) onClose() else onHide() },
        sheetState = sheetState,
        containerColor = Color.White,
        shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp),
    ) {
        Column(
            Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 24.dp).navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    if (run.finished) "${run.action.label} 처리 끝" else if (run.verifying) "${run.action.label} 확인 중" else "${run.action.label} 처리 중",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text("${run.finishedCount} / ${run.entries.size}", fontSize = 15.sp, color = SomColors.TextSub)
            }
            LinearProgressIndicator(
                progress = { if (run.entries.isEmpty()) 1f else run.finishedCount.toFloat() / run.entries.size },
                color = if (run.action == ItemAction.SOLD_OUT) SomColors.SoldOut else style.fg.takeIf { it != Color.White } ?: style.bg,
                trackColor = SomColors.Line,
                drawStopIndicator = {},
                gapSize = 0.dp,
                modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatBox("완료", run.doneCount, SomColors.OnSaleBg, SomColors.OnSaleText, Modifier.weight(1f))
                StatBox("건너뜀", run.skippedCount, SomColors.HiddenBg, SomColors.Hidden, Modifier.weight(1f))
                StatBox("실패", run.failedCount, SomColors.SoldOutBg, SomColors.SoldOutText, Modifier.weight(1f))
            }
            notes.forEach { note ->
                Text(
                    note,
                    fontSize = 13.sp,
                    color = SomColors.NoticeText,
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(SomColors.NoticeBg).padding(12.dp),
                )
            }
            LazyColumn(Modifier.heightIn(max = 320.dp)) {
                items(sorted, key = { it.key }) { e ->
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Text(e.platform.shortName, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = SomColors.Hidden, modifier = Modifier.width(44.dp).padding(top = 2.dp))
                        Column(Modifier.weight(1f)) {
                            Text(e.name, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                            e.message?.let {
                                Text(it, fontSize = 12.sp, color = if (e.status == EntryStatus.FAILED) SomColors.SoldOutText else SomColors.TextSub)
                            }
                        }
                        Text(
                            if (e.status == EntryStatus.RUNNING) "처리 중…" else e.status.label,
                            fontSize = 13.sp,
                            fontWeight = if (e.status == EntryStatus.WAITING) FontWeight.Normal else FontWeight.Bold,
                            color = when (e.status) {
                                EntryStatus.FAILED -> SomColors.SoldOutText
                                EntryStatus.DONE -> SomColors.OnSaleText
                                EntryStatus.RUNNING -> SomColors.Blue
                                else -> SomColors.TextSub
                            },
                        )
                    }
                    HorizontalDivider(color = Color(0xFFF0F1F4))
                }
            }
            if (!run.finished) {
                Text(
                    "다른 앱으로 넘어가도 계속 처리돼요. 끝나면 알림으로 알려 드려요.",
                    fontSize = 13.sp,
                    color = SomColors.NoticeText,
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(SomColors.NoticeBg).padding(12.dp),
                )
            }
            if (run.finished && run.failedCount > 0) {
                Button(
                    onClick = onRetryFailed,
                    colors = ButtonDefaults.buttonColors(containerColor = SomColors.SoldOutText),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                ) { Text("실패한 ${run.failedCount}개 다시 시도", fontSize = 16.sp, fontWeight = FontWeight.Bold) }
            }
            Button(
                onClick = if (run.finished) onClose else onHide,
                colors = ButtonDefaults.buttonColors(containerColor = SomColors.Navy),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().height(52.dp),
            ) { Text(if (run.finished) "확인" else "숨기고 계속 진행", fontSize = 16.sp, fontWeight = FontWeight.Bold) }
        }
    }
}

@Composable
private fun StatBox(label: String, count: Int, bg: Color, fg: Color, modifier: Modifier) {
    Column(
        modifier.clip(RoundedCornerShape(12.dp)).background(bg).padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("$count", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = fg)
        Text(label, fontSize = 12.sp, color = fg)
    }
}

// ───────── 묶음 정보 창 (길게 누르기) ─────────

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
        containerColor = Color.White,
        title = { Text(item.name, fontWeight = FontWeight.Bold) },
        text = {
            Column {
                platformStores.forEach { ps ->
                    val mine = item.entries.filter { it.platformStoreId == ps.store.id }
                    val state = item.stateOn(ps.store.id)
                    val st = styleOf(state)
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Pill("${ps.store.platform.shortName} ${state.label}", st.bg, st.fg, st.border)
                            if (mine.isEmpty()) {
                                Text("이 플랫폼에는 없어요", fontSize = 13.sp, color = SomColors.TextSub)
                            } else {
                                val names = mine.map { it.name }.distinct().joinToString(", ")
                                // 여러 그룹에 있으면 그룹마다 상태를 같이 보여 준다
                                val groups = if (mine.size > 1) {
                                    mine.joinToString(", ") { e ->
                                        val st = if (e.soldOut) "품절" else if (e.hidden) "숨김" else "판매중"
                                        "${e.groupName.ifEmpty { "그룹 없음" }}($st)"
                                    }
                                } else {
                                    mine.map { it.groupName }.filter { it.isNotEmpty() }.distinct().joinToString(", ")
                                }
                                Text(names + if (mine.size > 1) " (${mine.size}개)" else "", fontSize = 15.sp)
                                if (groups.isNotEmpty()) Text(groups, fontSize = 12.sp, color = SomColors.TextSub)
                            }
                        }
                        if (canDetach && mine.isNotEmpty()) {
                            OutlinedButton(
                                onClick = { onDetach(ps.store.id) },
                                border = BorderStroke(1.dp, SomColors.Border),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = SomColors.SoldOutText),
                                contentPadding = PaddingValues(horizontal = 12.dp),
                                modifier = Modifier.height(36.dp),
                            ) { Text("빼기", fontSize = 13.sp) }
                        }
                    }
                }
                if (item.platformStoreIds.size < platformStores.size) {
                    Text(
                        "다른 플랫폼에 이름이 다른 같은 품목이 있으면 [다른 품목과 묶기]로 묶어 주세요.",
                        fontSize = 12.sp,
                        color = SomColors.TextSub,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("닫기") } },
        dismissButton = {
            TextButton(onClick = onMerge) {
                Icon(SomIcons.Link, contentDescription = null, modifier = Modifier.size(18.dp).padding(end = 4.dp))
                Text("다른 품목과 묶기")
            }
        },
    )
}
