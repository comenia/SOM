package io.github.comenia.som.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/** 선으로 그린 아이콘 (24×24, 아이콘 라이브러리 없이 경로로 정의) */
object SomIcons {
    private fun icon(name: String, vararg paths: String, width: Float = 2f): ImageVector =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
            paths.forEach { d ->
                addPath(
                    pathData = addPathNodes(d),
                    fill = null,
                    stroke = SolidColor(Color.Black),
                    strokeLineWidth = width,
                    strokeLineCap = StrokeCap.Round,
                    strokeLineJoin = StrokeJoin.Round,
                )
            }
        }.build()

    val Back = icon("back", "M15 18l-6-6 6-6")
    val Refresh = icon("refresh", "M21 12a9 9 0 1 1-2.64-6.36", "M21 4v5h-5")
    val Close = icon("close", "M6 6l12 12M18 6L6 18")
    val Search = icon("search", "M11 4a7 7 0 1 0 0 14a7 7 0 0 0 0-14z", "M20 20l-3.5-3.5")
    val ChevronDown = icon("chevronDown", "M6 9l6 6 6-6")
    val ChevronUp = icon("chevronUp", "M6 15l6-6 6 6")
    val Check = icon("check", "M5 12l5 5 9-10", width = 3.5f)
    val SoldOut = icon("soldOut", "M5 5l14 14", "M12 3a9 9 0 1 0 0 18a9 9 0 0 0 0-18z", width = 2.2f)
    val Restock = icon("restock", "M5 12l5 5 9-10", width = 2.2f)
    val Hide = icon(
        "hide",
        "M3 3l18 18",
        "M10.6 6.1A9.8 9.8 0 0 1 12 6c5 0 9 6 9 6a15 15 0 0 1-2.4 3",
        "M6.4 7.6C4.2 9.2 3 12 3 12s4 6 9 6c1.4 0 2.7-.3 3.8-.9",
        width = 2.2f,
    )
    val Show = icon("show", "M3 12s4-6 9-6 9 6 9 6-4 6-9 6-9-6-9-6z", "M12 9.5a2.5 2.5 0 1 0 0 5a2.5 2.5 0 0 0 0-5z", width = 2.2f)
    val More = icon("more", "M12 5h.01M12 12h.01M12 19h.01", width = 3f)
    val Link = icon("link", "M10 14a4 4 0 0 0 5.66 0l3-3a4 4 0 0 0-5.66-5.66l-1 1", "M14 10a4 4 0 0 0-5.66 0l-3 3a4 4 0 0 0 5.66 5.66l1-1")
}
