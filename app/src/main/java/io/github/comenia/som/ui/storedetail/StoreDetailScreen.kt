package io.github.comenia.som.ui.storedetail

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import io.github.comenia.som.data.db.PlatformItemEntity
import io.github.comenia.som.sync.LoadState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 매장 화면 (이번 단계): 플랫폼별로 불러온 메뉴/옵션을 확인한다.
 * 플랫폼 간 같은 품목 통합과 품절/숨김 처리는 다음 단계에서 붙는다.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StoreDetailScreen(viewModel: StoreDetailViewModel, onBack: () -> Unit) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var selectedPlatformStore by rememberSaveable { mutableStateOf<Long?>(null) }
    var moving by rememberSaveable { mutableStateOf<Long?>(null) }

    val platformStores = ui.platformStores
    val currentId = selectedPlatformStore?.takeIf { id -> platformStores.any { it.store.id == id } }
        ?: platformStores.firstOrNull()?.store?.id
    val items = (if (tab == 0) ui.menus else ui.options)[currentId].orEmpty()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(ui.store?.name ?: "", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = { TextButton(onClick = onBack) { Text("〈") } },
                actions = { TextButton(onClick = viewModel::refresh) { Text("새로고침") } },
            )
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

            // 플랫폼별 상태
            Column(Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) {
                platformStores.forEach { ps ->
                    PlatformStatusRow(ps, onMove = { moving = ps.store.id })
                }
            }

            // 플랫폼 선택
            Row(
                Modifier.padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                platformStores.forEach { ps ->
                    FilterChip(
                        selected = ps.store.id == currentId,
                        onClick = { selectedPlatformStore = ps.store.id },
                        label = { Text(ps.store.platform.shortName) },
                    )
                }
            }

            TabRow(selectedTabIndex = tab) {
                Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("메뉴 ${ui.menus[currentId]?.size ?: 0}") })
                Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("옵션 ${ui.options[currentId]?.size ?: 0}") })
            }

            LazyColumn(Modifier.fillMaxSize()) {
                items(items, key = { it.id }) { item ->
                    ItemRow(item)
                    HorizontalDivider()
                }
            }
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

@Composable
private fun ItemRow(item: PlatformItemEntity) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(item.name, style = MaterialTheme.typography.bodyLarge)
            Text(
                "${item.groupName} · ${"%,d".format(item.price)}원",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (item.soldOut) Badge("품절", Color(0xFFD32F2F))
        if (item.hidden) Badge("숨김", Color(0xFF616161))
        if (!item.soldOut && !item.hidden) Badge("판매중", Color(0xFF2E7D32))
        if (item.locked) Badge("변경불가", Color(0xFF8D6E63))
    }
}

@Composable
private fun Badge(text: String, color: Color) {
    Card(
        shape = RoundedCornerShape(6.dp),
        modifier = Modifier.padding(start = 4.dp),
    ) {
        Text(
            text,
            color = Color.White,
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.background(color).padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}
