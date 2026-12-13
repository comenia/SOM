package io.github.comenia.som.ui.accounts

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
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.MaterialTheme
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
import io.github.comenia.som.data.db.AccountSummary
import io.github.comenia.som.ui.stores.ConfirmDialog

/** 플랫폼 계정 목록. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountsScreen(
    viewModel: AccountsViewModel,
    onBack: () -> Unit,
    onAdd: () -> Unit,
    onEdit: (Long) -> Unit,
    onConnect: (Long) -> Unit,
) {
    val accounts by viewModel.accounts.collectAsStateWithLifecycle()
    var deleting by rememberSaveable { mutableStateOf<Long?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("계정 관리") },
                navigationIcon = { TextButton(onClick = onBack) { Text("〈 뒤로") } },
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(onClick = onAdd) { Text("+ 계정 추가") }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            Text(
                "로그인 정보는 이 휴대폰에만 암호화되어 저장돼요.",
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            if (accounts.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("등록된 계정이 없어요.", style = MaterialTheme.typography.titleMedium)
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(accounts, key = { it.id }) { account ->
                        AccountRow(
                            account = account,
                            onEdit = { onEdit(account.id) },
                            onDelete = { deleting = account.id },
                            onConnect = { onConnect(account.id) },
                        )
                    }
                }
            }
        }
    }

    deleting?.let { id ->
        val account = accounts.find { it.id == id }
        if (account != null) {
            ConfirmDialog(
                title = "계정 삭제",
                message = "${account.platform.displayName} 계정 '${account.loginId}'을(를) 삭제할까요?\n저장된 비밀번호와 이 계정에서 불러온 매장·메뉴 정보도 함께 지워져요.",
                onConfirm = { viewModel.delete(id); deleting = null },
                onDismiss = { deleting = null },
            )
        }
    }
}

@Composable
private fun AccountRow(account: AccountSummary, onEdit: () -> Unit, onDelete: () -> Unit, onConnect: () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Row(
            Modifier.padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(account.platform.displayName, style = MaterialTheme.typography.labelMedium)
                Text(account.loginId, style = MaterialTheme.typography.titleMedium)
                if (account.alias.isNotEmpty()) {
                    Text(account.alias, style = MaterialTheme.typography.bodySmall)
                }
            }
            if (account.platform.supported) {
                TextButton(onClick = onConnect) { Text("연결") }
            } else {
                Text("준비 중", style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 8.dp))
            }
            TextButton(onClick = onEdit) { Text("수정") }
            TextButton(onClick = onDelete) { Text("삭제") }
        }
    }
}
