package io.github.comenia.som.ui.stores

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.comenia.som.BuildConfig
import io.github.comenia.som.data.db.StoreEntity
import io.github.comenia.som.data.db.StorePlatformCount
import io.github.comenia.som.ui.components.AddFab
import io.github.comenia.som.ui.components.LightStatusBarIcons
import io.github.comenia.som.ui.components.Pill
import io.github.comenia.som.ui.components.PrimaryButton
import io.github.comenia.som.ui.components.SomCard
import io.github.comenia.som.ui.components.SomFieldShape
import io.github.comenia.som.ui.components.TopBar
import io.github.comenia.som.ui.components.TopIcon
import io.github.comenia.som.ui.components.somFieldColors
import io.github.comenia.som.ui.theme.SomColors
import io.github.comenia.som.ui.theme.SomIcons
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 첫 화면: 통합 매장 목록. */
@Composable
fun StoresScreen(
    viewModel: StoresViewModel,
    onOpenAccounts: () -> Unit,
    onOpenStore: (Long) -> Unit,
) {
    val stores by viewModel.stores.collectAsStateWithLifecycle()
    var showHidden by rememberSaveable { mutableStateOf(false) }
    val counts by viewModel.counts.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val update by viewModel.update.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    var menuOpen by remember { mutableStateOf(false) }
    var confirmImport by remember { mutableStateOf<Uri?>(null) }
    var showAdd by rememberSaveable { mutableStateOf(false) }
    var renaming by rememberSaveable { mutableStateOf<Long?>(null) }
    var deleting by rememberSaveable { mutableStateOf<Long?>(null) }

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        uri?.let { viewModel.exportBackup(context.contentResolver, it) }
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        confirmImport = uri
    }

    LaunchedEffect(Unit) { viewModel.checkUpdateOnce() }
    LaunchedEffect(message) {
        message?.let {
            snackbar.showSnackbar(it, withDismissAction = true)
            viewModel.message.value = null
        }
    }
    LightStatusBarIcons()

    Scaffold(
        containerColor = SomColors.Background,
        topBar = {
            TopBar(color = SomColors.Navy, title = "") {
                Text(
                    "품절매니저",
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    modifier = Modifier.padding(start = 12.dp),
                )
                Spacer(Modifier.weight(1f))
                TopIcon(SomIcons.Person, "계정 관리", onOpenAccounts)
                Box {
                    TopIcon(SomIcons.More, "더보기") { menuOpen = true }
                    DropdownMenu(
                        expanded = menuOpen,
                        onDismissRequest = { menuOpen = false },
                        containerColor = Color.White,
                    ) {
                        DropdownMenuItem(
                            text = { Text("계정 관리", fontSize = 15.sp) },
                            onClick = {
                                menuOpen = false
                                onOpenAccounts()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("백업 내보내기", fontSize = 15.sp) },
                            onClick = {
                                menuOpen = false
                                val day = SimpleDateFormat("yyyyMMdd", Locale.KOREA).format(Date())
                                exportLauncher.launch("품절매니저-백업-$day.json")
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("백업 가져오기", fontSize = 15.sp) },
                            onClick = {
                                menuOpen = false
                                importLauncher.launch(arrayOf("application/json", "application/octet-stream", "text/plain"))
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("업데이트 확인 (현재 ${BuildConfig.VERSION_NAME})", fontSize = 15.sp) },
                            onClick = {
                                menuOpen = false
                                viewModel.checkUpdate(manual = true)
                            },
                        )
                    }
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbar) },
        floatingActionButton = { AddFab("매장 추가") { showAdd = true } },
    ) { padding ->
        if (stores.isEmpty()) {
            EmptyStores(Modifier.padding(padding), onOpenAccounts)
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val shown = stores.filter { !it.hidden }
                val hiddenStores = stores.filter { it.hidden }
                items(shown, key = { it.id }) { store ->
                    StoreCard(
                        store = store,
                        counts = counts[store.id].orEmpty(),
                        onOpen = { onOpenStore(store.id) },
                        onRename = { renaming = store.id },
                        onDelete = { deleting = store.id },
                        onToggleHidden = { viewModel.setHidden(store.id, true) },
                    )
                }
                if (hiddenStores.isNotEmpty()) {
                    item(key = "hidden-toggle") {
                        Text(
                            if (showHidden) "숨긴 매장 접기" else "숨긴 매장 ${hiddenStores.size}개 보기",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            color = SomColors.Blue,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { showHidden = !showHidden }
                                .padding(vertical = 12.dp),
                        )
                    }
                    if (showHidden) {
                        items(hiddenStores, key = { it.id }) { store ->
                            StoreCard(
                                store = store,
                                counts = counts[store.id].orEmpty(),
                                onOpen = { onOpenStore(store.id) },
                                onRename = { renaming = store.id },
                                onDelete = { deleting = store.id },
                                onToggleHidden = { viewModel.setHidden(store.id, false) },
                            )
                        }
                    }
                }
                item {
                    Text(
                        "버전 ${BuildConfig.VERSION_NAME}",
                        fontSize = 12.sp,
                        color = SomColors.TextSub,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    )
                }
            }
        }
    }

    if (showAdd) {
        NameDialog(
            title = "매장 추가",
            initial = "",
            onConfirm = { viewModel.add(it); showAdd = false },
            onDismiss = { showAdd = false },
        )
    }
    confirmImport?.let { uri ->
        AlertDialog(
            onDismissRequest = { confirmImport = null },
            containerColor = Color.White,
            title = { Text("백업 가져오기", fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "백업의 매장 이름, 플랫폼 매장 연결, 품목 묶음을 가져와요. 지금 있는 내용은 지우지 않고 합쳐요.\n\n" +
                        "로그인 정보는 백업에 없으니, 계정 관리에서 계정을 등록하고 '연결'해 주세요.",
                    fontSize = 15.sp,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.importBackup(context.contentResolver, uri)
                    confirmImport = null
                }) { Text("가져오기", fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { confirmImport = null }) { Text("취소", color = SomColors.TextSub) } },
        )
    }

    update?.let { release ->
        AlertDialog(
            onDismissRequest = { viewModel.update.value = null },
            containerColor = Color.White,
            title = { Text("새 버전 ${release.version}", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("지금 버전은 ${BuildConfig.VERSION_NAME}이에요. 다운로드한 APK를 열어 설치해 주세요.", fontSize = 15.sp)
                    if (release.notes.isNotBlank()) {
                        Text(
                            release.notes.take(500),
                            fontSize = 13.sp,
                            color = SomColors.TextSub,
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(SomColors.Background).padding(12.dp),
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(release.apkUrl ?: release.pageUrl)))
                    viewModel.update.value = null
                }) { Text("다운로드", fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { viewModel.update.value = null }) { Text("나중에", color = SomColors.TextSub) } },
        )
    }

    renaming?.let { id ->
        val store = stores.find { it.id == id }
        if (store != null) {
            NameDialog(
                title = "매장 이름 변경",
                initial = store.name,
                onConfirm = { viewModel.rename(id, it); renaming = null },
                onDismiss = { renaming = null },
            )
        }
    }
    deleting?.let { id ->
        val store = stores.find { it.id == id }
        if (store != null) {
            ConfirmDialog(
                title = "매장 삭제",
                message = "'${store.name}' 매장을 삭제할까요?\n연결된 플랫폼 매장은 연결만 풀려요.",
                onConfirm = { viewModel.delete(id); deleting = null },
                onDismiss = { deleting = null },
            )
        }
    }
}

@Composable
private fun EmptyStores(modifier: Modifier, onOpenAccounts: () -> Unit) {
    Column(
        modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        SomCard {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Icon(SomIcons.Store, contentDescription = null, tint = SomColors.Navy, modifier = Modifier.size(36.dp))
                Text("등록된 매장이 없어요", fontSize = 19.sp, fontWeight = FontWeight.Bold)
                Step(1, "계정 관리에서 배민·쿠팡이츠·땡겨요 계정을 추가해요.")
                Step(2, "계정마다 [연결]을 누르면 매장과 메뉴를 자동으로 불러와요.")
                Step(3, "같은 매장은 하나로 묶여 여기에 나타나요.")
                PrimaryButton("계정 관리로 가기", onOpenAccounts)
            }
        }
        Text(
            "버전 ${BuildConfig.VERSION_NAME}",
            fontSize = 12.sp,
            color = SomColors.TextSub,
            modifier = Modifier.padding(top = 16.dp),
        )
    }
}

@Composable
private fun Step(n: Int, text: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(
            Modifier.size(24.dp).clip(CircleShape).background(SomColors.BlueTint),
            contentAlignment = Alignment.Center,
        ) { Text("$n", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = SomColors.Blue) }
        Text(text, fontSize = 15.sp, color = SomColors.Text, modifier = Modifier.weight(1f))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StoreCard(
    store: StoreEntity,
    counts: List<StorePlatformCount>,
    onOpen: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    onToggleHidden: () -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    SomCard(Modifier.clip(RoundedCornerShape(14.dp)).clickable(onClick = onOpen)) {
        Row(Modifier.padding(start = 16.dp, top = 14.dp, bottom = 14.dp, end = 4.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(store.name, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = if (store.hidden) SomColors.TextSub else SomColors.Text)
                    if (store.hidden) Pill("숨김", SomColors.HiddenBg, SomColors.Hidden, SomColors.Border)
                }
                if (counts.isEmpty()) {
                    Text("연결된 플랫폼이 없어요", fontSize = 13.sp, color = SomColors.TextSub)
                } else {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        counts.forEach { c ->
                            val name = c.platform.shortName
                            when {
                                c.total == 0 -> Pill("$name 불러오기 전", Color.White, SomColors.TextWeak, SomColors.Border)
                                c.soldOut > 0 -> Pill("$name 품절 ${c.soldOut}", SomColors.SoldOutBg, SomColors.SoldOutText, SomColors.SoldOutBorder)
                                else -> Pill("$name 품절 없음", SomColors.OnSaleBg, SomColors.OnSaleText, SomColors.OnSaleBorder)
                            }
                        }
                    }
                    val hidden = counts.maxOfOrNull { it.hidden } ?: 0
                    val total = counts.maxOfOrNull { it.total } ?: 0
                    if (total > 0) {
                        Text(
                            "품목 약 ${total}개" + if (hidden > 0) " · 숨김 최대 ${hidden}개" else "",
                            fontSize = 12.sp,
                            color = SomColors.TextSub,
                        )
                    }
                }
            }
            Box {
                IconButton(onClick = { menuOpen = true }, modifier = Modifier.size(44.dp)) {
                    Icon(SomIcons.More, contentDescription = "매장 메뉴", tint = SomColors.TextSub, modifier = Modifier.size(22.dp))
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }, containerColor = Color.White) {
                    DropdownMenuItem(text = { Text("이름 변경", fontSize = 15.sp) }, onClick = { menuOpen = false; onRename() })
                    DropdownMenuItem(
                        text = { Text(if (store.hidden) "다시 보이기" else "숨기기", fontSize = 15.sp) },
                        onClick = { menuOpen = false; onToggleHidden() },
                    )
                    DropdownMenuItem(
                        text = { Text("삭제", fontSize = 15.sp, color = SomColors.SoldOutText) },
                        onClick = { menuOpen = false; onDelete() },
                    )
                }
            }
        }
    }
}

@Composable
fun NameDialog(title: String, initial: String, onConfirm: (String) -> Unit, onDismiss: () -> Unit) {
    var text by rememberSaveable { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color.White,
        title = { Text(title, fontWeight = FontWeight.Bold) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                label = { Text("매장 이름") },
                singleLine = true,
                shape = SomFieldShape,
                colors = somFieldColors(),
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(text) }, enabled = text.isNotBlank()) { Text("저장", fontWeight = FontWeight.Bold) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("취소", color = SomColors.TextSub) } },
    )
}

@Composable
fun ConfirmDialog(title: String, message: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color.White,
        title = { Text(title, fontWeight = FontWeight.Bold) },
        text = { Text(message, fontSize = 15.sp) },
        confirmButton = {
            TextButton(onClick = onConfirm) { Text("삭제", color = SomColors.SoldOutText, fontWeight = FontWeight.Bold) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("취소", color = SomColors.TextSub) } },
    )
}
