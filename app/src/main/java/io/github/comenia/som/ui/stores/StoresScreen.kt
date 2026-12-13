package io.github.comenia.som.ui.stores

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.content.Intent
import android.net.Uri
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.comenia.som.BuildConfig
import io.github.comenia.som.data.db.StoreEntity

/** 첫 화면: 통합 매장 목록. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StoresScreen(
    viewModel: StoresViewModel,
    onOpenAccounts: () -> Unit,
    onOpenStore: (Long) -> Unit,
) {
    val stores by viewModel.stores.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val update by viewModel.update.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    var menuOpen by remember { mutableStateOf(false) }
    var confirmImport by remember { mutableStateOf<Uri?>(null) }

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
    var showAdd by rememberSaveable { mutableStateOf(false) }
    var renaming by rememberSaveable { mutableStateOf<Long?>(null) }
    var deleting by rememberSaveable { mutableStateOf<Long?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("품절매니저") },
                actions = {
                    TextButton(onClick = onOpenAccounts) { Text("계정 관리") }
                    Box {
                        TextButton(onClick = { menuOpen = true }) { Text("⋮") }
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            DropdownMenuItem(
                                text = { Text("백업 내보내기") },
                                onClick = {
                                    menuOpen = false
                                    val day = SimpleDateFormat("yyyyMMdd", Locale.KOREA).format(Date())
                                    exportLauncher.launch("품절매니저-백업-$day.json")
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("백업 가져오기") },
                                onClick = {
                                    menuOpen = false
                                    importLauncher.launch(arrayOf("application/json", "application/octet-stream", "text/plain"))
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("업데이트 확인 (현재 ${BuildConfig.VERSION_NAME})") },
                                onClick = {
                                    menuOpen = false
                                    viewModel.checkUpdate(manual = true)
                                },
                            )
                        }
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
        floatingActionButton = {
            ExtendedFloatingActionButton(onClick = { showAdd = true }) { Text("+ 매장 추가") }
        },
    ) { padding ->
        if (stores.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("등록된 매장이 없어요.", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "계정 관리에서 플랫폼 계정을 '연결'하면 매장이 자동으로 만들어져요.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(
                        "버전 ${BuildConfig.VERSION_NAME}",
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(top = 24.dp),
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(stores, key = { it.id }) { store ->
                    StoreRow(
                        store = store,
                        onOpen = { onOpenStore(store.id) },
                        onRename = { renaming = store.id },
                        onDelete = { deleting = store.id },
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
            title = { Text("백업 가져오기") },
            text = {
                Text(
                    "백업의 매장 이름, 플랫폼 매장 연결, 품목 묶음을 가져와요. 지금 있는 내용은 지우지 않고 합쳐요.\n" +
                        "로그인 정보는 백업에 없으니, 계정 관리에서 계정을 등록하고 '연결'해 주세요.",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.importBackup(context.contentResolver, uri)
                    confirmImport = null
                }) { Text("가져오기") }
            },
            dismissButton = { TextButton(onClick = { confirmImport = null }) { Text("취소") } },
        )
    }

    update?.let { release ->
        AlertDialog(
            onDismissRequest = { viewModel.update.value = null },
            title = { Text("새 버전 ${release.version}") },
            text = {
                Column {
                    Text("지금 버전은 ${BuildConfig.VERSION_NAME}이에요. 다운로드한 APK를 열어 설치해 주세요.")
                    if (release.notes.isNotBlank()) {
                        Text(
                            release.notes.take(500),
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(release.apkUrl ?: release.pageUrl)))
                    viewModel.update.value = null
                }) { Text("다운로드") }
            },
            dismissButton = { TextButton(onClick = { viewModel.update.value = null }) { Text("나중에") } },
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
private fun StoreRow(store: StoreEntity, onOpen: () -> Unit, onRename: () -> Unit, onDelete: () -> Unit) {
    Card(onClick = onOpen, modifier = Modifier.fillMaxWidth()) {
        Row(
            Modifier.padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(store.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            TextButton(onClick = onRename) { Text("이름 변경") }
            TextButton(onClick = onDelete) { Text("삭제") }
        }
    }
}

@Composable
fun NameDialog(title: String, initial: String, onConfirm: (String) -> Unit, onDismiss: () -> Unit) {
    var text by rememberSaveable { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                label = { Text("매장 이름") },
                singleLine = true,
            )
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(text) }, enabled = text.isNotBlank()) { Text("저장") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("취소") } },
    )
}

@Composable
fun ConfirmDialog(title: String, message: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(message) },
        confirmButton = { TextButton(onClick = onConfirm) { Text("삭제") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("취소") } },
    )
}
