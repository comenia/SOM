package io.github.comenia.som.ui.connect

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.comenia.som.sync.ConnectResult
import io.github.comenia.som.web.WebSession

/**
 * 플랫폼 연결 화면: 사장님 사이트를 화면에 띄워 자동 로그인을 시도하고,
 * 본인인증 등이 필요하면 사장님이 직접 처리할 수 있게 한다.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConnectScreen(
    viewModel: ConnectViewModel,
    onDone: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val session by viewModel.session.collectAsStateWithLifecycle()
    val title by viewModel.title.collectAsStateWithLifecycle()
    val detail by viewModel.detail.collectAsStateWithLifecycle()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("$title 연결") },
                navigationIcon = { TextButton(onClick = onDone) { Text("〈 닫기") } },
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            when (val s = state) {
                ConnectUiState.Working -> {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    Text(
                        "로그인 중이에요. 자동으로 안 되면 아래 화면에서 직접 로그인해 주세요.\n" +
                            "(본인인증·비밀번호 변경 안내 등이 나오면 직접 처리해 주세요)",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 12.dp),
                    )
                    if (detail.isNotEmpty()) {
                        Text(
                            "진행: $detail",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                        )
                    }
                }
                is ConnectUiState.Done -> ResultPanel(s.result, onRetry = viewModel::start, onDone = onDone)
            }
            session?.let { WebSessionView(it, Modifier.fillMaxWidth().weight(1f)) }
        }
    }
}

@Composable
private fun ResultPanel(result: ConnectResult, onRetry: () -> Unit, onDone: () -> Unit) {
    Column(Modifier.padding(12.dp)) {
        when (result) {
            is ConnectResult.Success -> {
                Text("연결 완료", style = MaterialTheme.typography.titleMedium)
                Text(
                    "매장 ${result.storeCount}개를 불러왔어요." +
                        (if (result.newlyLinked > 0) " 새로 연결 ${result.newlyLinked}개" else "") +
                        (if (result.createdStores > 0) " (새 통합 매장 ${result.createdStores}개 생성)" else ""),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Button(onClick = onDone, modifier = Modifier.padding(top = 8.dp)) { Text("확인") }
            }
            is ConnectResult.Failed -> {
                Text("연결 실패", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.error)
                Text(result.message, style = MaterialTheme.typography.bodyMedium)
                Button(onClick = onRetry, modifier = Modifier.padding(top = 8.dp)) { Text("다시 시도") }
            }
        }
    }
}

/** 계정의 웹뷰를 화면에 붙인다. 화면을 떠나면 떼어내서 다른 곳에서 재사용할 수 있게 한다. */
@Composable
fun WebSessionView(session: WebSession, modifier: Modifier = Modifier) {
    AndroidView(
        factory = {
            session.detachFromParent()
            session.webView
        },
        modifier = modifier,
    )
    DisposableEffect(session) {
        onDispose { session.detachFromParent() }
    }
}
