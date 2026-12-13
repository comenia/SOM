package io.github.comenia.som.ui.storedetail

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
 * 품절/숨김 처리는 다음 단계에서 붙는다.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun StoreDetailScreen(viewModel: StoreDetailViewModel, onBack: () -> Unit) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var moving by rememberSaveable { mutableStateOf<Long?>(null) }
    val query by viewModel.query.collectAsStateWithLifecycle()
    val filter by viewModel.filter.collectAsStateWithLifecycle()

    val platformStores = ui.platformStores
    val items = if (tab == 0) ui.menus else ui.options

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
                Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text(countLabel("메뉴", ui.menus.size, ui.menuTotal)) })
                Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text(countLabel("옵션", ui.options.size, ui.optionTotal)) })
            }

            LazyColumn(Modifier.fillMaxSize()) {
                items(items, key = { it.key }) { item ->
                    ItemRow(item, platformStores)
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

private fun countLabel(label: String, shown: Int, total: Int) =
    if (shown == total) "$label $total" else "$label $shown / $total"

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ItemRow(item: UnifiedItem, platformStores: List<PlatformStoreStatus>) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(item.name, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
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
