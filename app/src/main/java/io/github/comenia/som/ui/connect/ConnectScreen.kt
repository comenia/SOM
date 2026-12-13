package io.github.comenia.som.ui.connect

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.comenia.som.sync.ConnectResult
import io.github.comenia.som.ui.components.LightStatusBarIcons
import io.github.comenia.som.ui.components.NoticeBox
import io.github.comenia.som.ui.components.PrimaryButton
import io.github.comenia.som.ui.components.TopBar
import io.github.comenia.som.ui.components.TopIcon
import io.github.comenia.som.ui.theme.SomColors
import io.github.comenia.som.ui.theme.SomIcons
import io.github.comenia.som.web.WebSession


/**
 * 플랫폼 연결 화면: 사장님 사이트를 화면에 띄워 자동 로그인을 시도하고,
 * 본인인증 등이 필요하면 사장님이 직접 처리할 수 있게 한다.
 */
@Composable
fun ConnectScreen(
    viewModel: ConnectViewModel,
    onDone: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val session by viewModel.session.collectAsStateWithLifecycle()
    val title by viewModel.title.collectAsStateWithLifecycle()
    val detail by viewModel.detail.collectAsStateWithLifecycle()
    LightStatusBarIcons()

    Scaffold(
        containerColor = SomColors.Background,
        topBar = {
            TopBar(color = SomColors.Navy, title = "$title 연결") {
                TopIcon(SomIcons.Close, "닫기", onDone)
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            when (val s = state) {
                ConnectUiState.Working -> {
                    LinearProgressIndicator(
                        Modifier.fillMaxWidth(),
                        color = SomColors.Blue,
                        trackColor = SomColors.BlueTint,
                    )
                    Column(
                        Modifier.fillMaxWidth().background(Color.White).padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text("로그인하고 있어요", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                        Text(
                            "자동으로 안 되면 아래 화면에서 직접 로그인해 주세요. 본인인증·보안문자·비밀번호 변경 안내가 나오면 직접 처리해 주세요.",
                            fontSize = 13.sp,
                            color = SomColors.TextSub,
                        )
                        if (detail.isNotEmpty()) {
                            Text("진행: $detail", fontSize = 12.sp, color = SomColors.Blue)
                        }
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
    Column(
        Modifier.fillMaxWidth().background(Color.White).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        when (result) {
            is ConnectResult.Success -> {
                NoticeBox(
                    "연결 완료! 매장 ${result.storeCount}개를 불러왔어요." +
                        (if (result.newlyLinked > 0) " 새로 연결 ${result.newlyLinked}개" else "") +
                        (if (result.createdStores > 0) " (새 매장 ${result.createdStores}개 생성)" else ""),
                    icon = SomIcons.Check,
                    bg = SomColors.OnSaleBg,
                    fg = SomColors.OnSaleText,
                )
                PrimaryButton("확인", onDone)
            }
            is ConnectResult.Failed -> {
                NoticeBox(
                    "연결 실패: ${result.message}",
                    icon = SomIcons.Alert,
                    bg = SomColors.SoldOutBg,
                    fg = SomColors.SoldOutText,
                )
                PrimaryButton("다시 시도", onRetry)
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
