package io.github.comenia.som.ui.accounts

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.comenia.som.data.Platform
import io.github.comenia.som.data.db.AccountSummary
import io.github.comenia.som.ui.components.AddFab
import io.github.comenia.som.ui.components.Dot
import io.github.comenia.som.ui.components.LightStatusBarIcons
import io.github.comenia.som.ui.components.NoticeBox
import io.github.comenia.som.ui.components.Pill
import io.github.comenia.som.ui.components.SmallFilledButton
import io.github.comenia.som.ui.components.SomCard
import io.github.comenia.som.ui.components.TopBar
import io.github.comenia.som.ui.components.TopIcon
import io.github.comenia.som.ui.stores.ConfirmDialog
import io.github.comenia.som.ui.theme.SomColors
import io.github.comenia.som.ui.theme.SomIcons

/** 플랫폼 계정 목록. */
@Composable
fun AccountsScreen(
    viewModel: AccountsViewModel,
    onBack: () -> Unit,
    onAdd: () -> Unit,
    onEdit: (Long) -> Unit,
    onConnect: (Long) -> Unit,
) {
    val accounts by viewModel.accounts.collectAsStateWithLifecycle()
    val storeCounts by viewModel.storeCounts.collectAsStateWithLifecycle()
    val statuses by viewModel.statuses.collectAsStateWithLifecycle()
    var deleting by rememberSaveable { mutableStateOf<Long?>(null) }
    LightStatusBarIcons()

    Scaffold(
        containerColor = SomColors.Background,
        topBar = {
            TopBar(color = SomColors.Navy, title = "계정 관리") {
                TopIcon(SomIcons.Back, "뒤로", onBack)
            }
        },
        floatingActionButton = { AddFab("계정 추가", onAdd) },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                NoticeBox("로그인 정보는 이 휴대폰에만 암호화되어 저장돼요. 플랫폼마다 계정은 하나씩 등록할 수 있어요.")
            }
            if (accounts.isEmpty()) {
                item {
                    Text(
                        "등록된 계정이 없어요.\n아래 [계정 추가]를 눌러 시작하세요.",
                        fontSize = 15.sp,
                        color = SomColors.TextSub,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 40.dp),
                    )
                }
            }
            items(accounts, key = { it.id }) { account ->
                AccountCard(
                    account = account,
                    storeCount = storeCounts[account.id] ?: 0,
                    status = statuses[account.id],
                    onEdit = { onEdit(account.id) },
                    onDelete = { deleting = account.id },
                    onConnect = { onConnect(account.id) },
                )
            }
            val missing = Platform.entries.filter { p -> accounts.none { it.platform == p } }
            if (accounts.isNotEmpty() && missing.isNotEmpty()) {
                item {
                    Text(
                        "아직 등록 안 한 플랫폼: " + missing.joinToString(", ") { it.displayName },
                        fontSize = 12.sp,
                        color = SomColors.TextSub,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
                    )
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
private fun AccountCard(
    account: AccountSummary,
    storeCount: Int,
    status: AccountStatus?,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onConnect: () -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    SomCard {
        Row(
            Modifier.padding(start = 16.dp, top = 14.dp, bottom = 14.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Dot(
                        when {
                            storeCount == 0 -> SomColors.Border
                            status == AccountStatus.NEEDS_LOGIN -> SomColors.SoldOut
                            status == AccountStatus.CHECKING -> SomColors.Warn
                            else -> SomColors.Ok
                        },
                    )
                    Text(account.platform.displayName, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = SomColors.Hidden)
                }
                Text(account.loginId, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = SomColors.Text)
                if (account.alias.isNotEmpty()) Text(account.alias, fontSize = 13.sp, color = SomColors.TextSub)
                when {
                    !account.platform.supported -> Pill("연동 준비 중", SomColors.HiddenBg, SomColors.Hidden, SomColors.Border)
                    storeCount > 0 && status == AccountStatus.NEEDS_LOGIN ->
                        Pill("로그인 필요", SomColors.SoldOutBg, SomColors.SoldOutText, SomColors.SoldOutBorder)
                    storeCount > 0 && status == AccountStatus.CHECKING ->
                        Pill("로그인 확인 중", SomColors.PartlyBg, SomColors.PartlyText, SomColors.PartlyBorder)
                    storeCount > 0 -> Pill("매장 ${storeCount}개 연결됨", SomColors.OnSaleBg, SomColors.OnSaleText, SomColors.OnSaleBorder)
                    else -> Pill("아직 연결 안 함", SomColors.PartlyBg, SomColors.PartlyText, SomColors.PartlyBorder)
                }
            }
            if (account.platform.supported) {
                SmallFilledButton(
                    if (storeCount > 0) "다시 연결" else "연결",
                    onConnect,
                    color = if (status == AccountStatus.NEEDS_LOGIN) SomColors.SoldOutText else SomColors.Navy,
                )
            }
            Box {
                IconButton(onClick = { menuOpen = true }, modifier = Modifier.size(44.dp)) {
                    Icon(SomIcons.More, contentDescription = "계정 메뉴", tint = SomColors.TextSub, modifier = Modifier.size(22.dp))
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }, containerColor = Color.White) {
                    DropdownMenuItem(text = { Text("수정", fontSize = 15.sp) }, onClick = { menuOpen = false; onEdit() })
                    DropdownMenuItem(
                        text = { Text("삭제", fontSize = 15.sp, color = SomColors.SoldOutText) },
                        onClick = { menuOpen = false; onDelete() },
                    )
                }
            }
        }
    }
}
