package io.github.comenia.som.ui.accounts

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.comenia.som.data.Platform
import io.github.comenia.som.ui.components.LightStatusBarIcons
import io.github.comenia.som.ui.components.NoticeBox
import io.github.comenia.som.ui.components.PrimaryButton
import io.github.comenia.som.ui.components.SomCard
import io.github.comenia.som.ui.components.SomFieldShape
import io.github.comenia.som.ui.components.TopBar
import io.github.comenia.som.ui.components.TopIcon
import io.github.comenia.som.ui.components.somFieldColors
import io.github.comenia.som.ui.theme.SomColors
import io.github.comenia.som.ui.theme.SomIcons

/** 계정 추가/수정. [accountId] 가 null 이면 새 계정. */
@Composable
fun AccountEditScreen(
    viewModel: AccountsViewModel,
    accountId: Long?,
    onDone: () -> Unit,
) {
    val isNew = accountId == null
    var loaded by rememberSaveable { mutableStateOf(isNew) }
    var platform by rememberSaveable { mutableStateOf(Platform.active.first()) }
    var alias by rememberSaveable { mutableStateOf("") }
    var loginId by rememberSaveable { mutableStateOf("") }
    // 비밀번호는 화면 회전 등으로 저장 상태(Bundle)에 남지 않도록 rememberSaveable 을 쓰지 않는다.
    var password by remember { mutableStateOf("") }
    var showPassword by rememberSaveable { mutableStateOf(false) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    var saving by rememberSaveable { mutableStateOf(false) }
    LightStatusBarIcons()

    LaunchedEffect(accountId) {
        if (accountId != null && !loaded) {
            viewModel.load(accountId)?.let {
                platform = it.platform
                alias = it.alias
                loginId = it.loginId
            }
            loaded = true
        }
    }

    Scaffold(
        containerColor = SomColors.Background,
        topBar = {
            TopBar(color = SomColors.Navy, title = if (isNew) "계정 추가" else "계정 수정") {
                TopIcon(SomIcons.Close, "취소", onDone)
            }
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SomCard {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("플랫폼", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = SomColors.Hidden)
                    PlatformPicker(selected = platform, onSelect = { platform = it })
                }
            }

            SomCard {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("로그인 정보", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = SomColors.Hidden)
                    OutlinedTextField(
                        value = loginId,
                        onValueChange = { loginId = it },
                        label = { Text("아이디") },
                        singleLine = true,
                        shape = SomFieldShape,
                        colors = somFieldColors(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text("비밀번호") },
                        placeholder = { if (!isNew) Text("바꿀 때만 입력") },
                        singleLine = true,
                        visualTransformation =
                            if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        trailingIcon = {
                            TextButton(onClick = { showPassword = !showPassword }) {
                                Text(if (showPassword) "숨기기" else "보기", color = SomColors.Blue)
                            }
                        },
                        shape = SomFieldShape,
                        colors = somFieldColors(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = alias,
                        onValueChange = { alias = it },
                        label = { Text("메모 (선택)") },
                        placeholder = { Text("예: 춘천 매장용") },
                        singleLine = true,
                        shape = SomFieldShape,
                        colors = somFieldColors(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            error?.let {
                NoticeBox(it, icon = SomIcons.Alert, bg = SomColors.SoldOutBg, fg = SomColors.SoldOutText)
            }

            PrimaryButton(
                text = if (saving) "저장 중…" else "저장",
                enabled = loaded && !saving,
                onClick = {
                    saving = true
                    error = null
                    viewModel.save(accountId, platform, alias, loginId, password) { message ->
                        saving = false
                        if (message == null) onDone() else error = message
                    }
                },
            )

            NoticeBox("로그인 정보는 이 휴대폰에만 암호화되어 저장되고, 앱 밖으로 나가지 않아요. 백업 파일에도 들어가지 않아요.")
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PlatformPicker(selected: Platform, onSelect: (Platform) -> Unit) {
    FlowRow(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Platform.active.forEach { p ->
            val on = p == selected
            val shape = RoundedCornerShape(12.dp)
            Box(
                Modifier
                    .heightIn(min = 48.dp)
                    .clip(shape)
                    .background(if (on) SomColors.Navy else Color.White)
                    .border(1.dp, if (on) SomColors.Navy else SomColors.Border, shape)
                    .clickable { onSelect(p) }
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(p.displayName, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = if (on) Color.White else SomColors.Text)
                    if (!p.supported) {
                        Text("연동 준비 중", fontSize = 11.sp, color = if (on) Color.White.copy(alpha = 0.8f) else SomColors.TextSub)
                    }
                }
            }
        }
    }
}
