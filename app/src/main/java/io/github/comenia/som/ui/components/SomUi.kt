package io.github.comenia.som.ui.components

import android.app.Activity
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import io.github.comenia.som.ui.theme.SomColors
import io.github.comenia.som.ui.theme.SomIcons

// 여러 화면에서 같이 쓰는 디자인 부품 (매장 화면 시안 기준)

/** 이 화면에 있는 동안 상태 표시줄 아이콘을 흰색으로 (남색 상단바 위) */
@Composable
fun LightStatusBarIcons() {
    val view = LocalView.current
    DisposableEffect(view) {
        val window = (view.context as? Activity)?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        val before = controller?.isAppearanceLightStatusBars
        controller?.isAppearanceLightStatusBars = false
        onDispose { if (before != null) controller.isAppearanceLightStatusBars = before }
    }
}

@Composable
fun TopBar(color: Color, title: String, content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) {
    Surface(color = color, contentColor = Color.White) {
        Box(Modifier.fillMaxWidth().statusBarsPadding().height(56.dp)) {
            Row(
                Modifier.fillMaxSize().padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                content = content,
            )
            Text(
                title,
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.align(Alignment.CenterStart).padding(start = 56.dp, end = 112.dp),
            )
        }
    }
}

@Composable
fun TopIcon(icon: ImageVector, label: String, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.size(48.dp)) {
        Icon(icon, contentDescription = label, tint = Color.White, modifier = Modifier.size(24.dp))
    }
}

@Composable
fun TopPillButton(label: String, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.6f)),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
        contentPadding = PaddingValues(horizontal = 16.dp),
        modifier = Modifier.padding(end = 8.dp).height(40.dp),
    ) { Text(label, fontSize = 14.sp, fontWeight = FontWeight.Medium) }
}

@Composable
fun Dot(color: Color) {
    Box(Modifier.size(8.dp).clip(CircleShape).background(color))
}

@Composable
fun Pill(text: String, bg: Color, fg: Color, border: Color, bold: Boolean = false) {
    Text(
        text,
        fontSize = 12.sp,
        fontWeight = if (bold) FontWeight.Bold else FontWeight.Medium,
        color = fg,
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(bg)
            .border(1.dp, border, RoundedCornerShape(10.dp))
            .padding(horizontal = 8.dp, vertical = 2.dp),
    )
}


/** 흰 카드 (둥근 모서리 14) */
@Composable
fun SomCard(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Surface(color = Color.White, shape = RoundedCornerShape(14.dp), modifier = modifier.fillMaxWidth(), content = content)
}

/** 안내 상자 (연한 배경 + 아이콘) */
@Composable
fun NoticeBox(
    text: String,
    modifier: Modifier = Modifier,
    icon: ImageVector = SomIcons.Lock,
    bg: Color = SomColors.BlueSoft,
    fg: Color = SomColors.Blue,
) {
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(bg).padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(18.dp))
        Text(text, fontSize = 13.sp, color = fg, modifier = Modifier.weight(1f))
    }
}

/** 큰 기본 버튼 (남색, 높이 52) */
@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    color: Color = SomColors.Navy,
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        colors = ButtonDefaults.buttonColors(containerColor = color, contentColor = Color.White),
        shape = RoundedCornerShape(14.dp),
        modifier = modifier.fillMaxWidth().height(52.dp),
    ) { Text(text, fontSize = 16.sp, fontWeight = FontWeight.Bold) }
}

/** 작은 테두리 버튼 (높이 36) */
@Composable
fun SmallOutlinedButton(text: String, onClick: () -> Unit, color: Color = SomColors.Blue) {
    OutlinedButton(
        onClick = onClick,
        border = BorderStroke(1.dp, SomColors.Border),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = color),
        contentPadding = PaddingValues(horizontal = 12.dp),
        modifier = Modifier.height(36.dp),
    ) { Text(text, fontSize = 13.sp) }
}

/** 작은 채운 버튼 (높이 36) */
@Composable
fun SmallFilledButton(text: String, onClick: () -> Unit, color: Color = SomColors.Navy) {
    Button(
        onClick = onClick,
        colors = ButtonDefaults.buttonColors(containerColor = color, contentColor = Color.White),
        contentPadding = PaddingValues(horizontal = 14.dp),
        modifier = Modifier.height(36.dp),
    ) { Text(text, fontSize = 13.sp, fontWeight = FontWeight.Bold) }
}

/** 아래쪽 떠 있는 추가 버튼 */
@Composable
fun AddFab(text: String, onClick: () -> Unit) {
    ExtendedFloatingActionButton(
        onClick = onClick,
        containerColor = SomColors.Navy,
        contentColor = Color.White,
        shape = RoundedCornerShape(16.dp),
        icon = { Icon(SomIcons.Plus, contentDescription = null, modifier = Modifier.size(20.dp)) },
        text = { Text(text, fontSize = 15.sp, fontWeight = FontWeight.Bold) },
    )
}

/** 입력칸 색 (둥근 테두리, 흰 배경) */
@Composable
fun somFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedContainerColor = Color.White,
    unfocusedContainerColor = Color.White,
    disabledContainerColor = Color.White,
    focusedBorderColor = SomColors.Blue,
    unfocusedBorderColor = SomColors.Border,
    focusedLabelColor = SomColors.Blue,
    cursorColor = SomColors.Blue,
)

val SomFieldShape = RoundedCornerShape(12.dp)
