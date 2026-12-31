package aetherrf.app.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/** The icons of the screens, drawn as lines. */
object Icons {
    private fun circle(x: Double, y: Double, r: Double) = "M${x - r},${y}a$r,$r 0 1,0 ${2 * r},0a$r,$r 0 1,0 ${-2 * r},0"

    private fun drawn(name: String, vararg paths: String, box: Float = 24f, width: Float = 1.7f, color: Color = Color.White) =
        ImageVector.Builder(name, box.dp, box.dp, box, box).apply {
            for (one in paths) addPath(addPathNodes(one), stroke = SolidColor(color), strokeLineWidth = width, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
        }.build()

    val mark = drawn("mark", "M4 27 16 5l12 22", "M10 27l6-11 6 11", "M15 27l1-2 1 2", box = 32f, width = 2.6f)
    val now = drawn("now", "M3 12h4l3-8 4 16 3-8h4")
    val phone = drawn("phone", "M9 2.5h6a2 2 0 0 1 2 2v15a2 2 0 0 1-2 2H9a2 2 0 0 1-2-2v-15a2 2 0 0 1 2-2z", "M11 18.5h2")
    val place = drawn("place", "M12 21s7-6 7-11a7 7 0 0 0-14 0c0 5 7 11 7 11z", circle(12.0, 10.0, 2.4))
    val tower = drawn("tower", "M12 21V10M8 21h8", circle(12.0, 8.0, 1.6), "M8.2 11.8a5.4 5.4 0 0 1 0-7.6M15.8 4.2a5.4 5.4 0 0 1 0 7.6M5.4 14a9 9 0 0 1 0-12M18.6 2a9 9 0 0 1 0 12")
    val wifi = drawn("wifi", "M2.5 9a14 14 0 0 1 19 0M5.8 12.6a9.2 9.2 0 0 1 12.4 0M9 16a4.6 4.6 0 0 1 6 0", circle(12.0, 19.2, 0.8))
    val bluetooth = drawn("bluetooth", "m7 7 10 10-5 4V3l5 4L7 17")
    val magnet = drawn("magnet", "M5 4v8a7 7 0 0 0 14 0V4h-4v8a3 3 0 0 1-6 0V4zM5 8h4M15 8h4")
    val connection = drawn("connection", "M4 17h3M4 17a8 8 0 0 1 16 0M17 17h3M12 17l4-5")
    val yes = drawn("yes", "m5 12 5 5 9-10", width = 2.4f)
    val no = drawn("no", "M6 6l12 12M18 6 6 18", width = 2.4f)
    val list = drawn("list", "M8 6h12M8 12h12M8 18h12M4 6h.01M4 12h.01M4 18h.01")
    val chat = drawn("chat", "M4 5h16v11H9l-5 4z")
    val sound = drawn("sound", "M4 9.5v5h3.5L12 18.5v-13L7.5 9.5zM15.5 9a4 4 0 0 1 0 6M18 6.5a8 8 0 0 1 0 11")
    val television = drawn("television", "M4 5h16v11H4zM8 20h8M12 16v4")
    val search = drawn("search", circle(11.0, 11.0, 6.5), "m16 16 4.5 4.5")
    val microphone = drawn("microphone", "M12 3a2.5 2.5 0 0 1 2.5 2.5v6a2.5 2.5 0 0 1-5 0v-6A2.5 2.5 0 0 1 12 3zM6 11a6 6 0 0 0 12 0M12 17v4")
    val play = drawn("play", "M8 5.5v13l10-6.5z", width = 2.2f)
    val pause = drawn("pause", "M9 6v12M15 6v12", width = 2.6f)
    val plus = drawn("plus", "M12 5v14M5 12h14", width = 2f)
    val minus = drawn("minus", "M5 12h14", width = 2f)
    val aircraft = drawn("aircraft", "M12 3l1.6 6.4L21 14v1.6l-7.4-2.2-.5 4.6 2.3 1.6V21L12 20l-3.4 1v-1.400l2.3-1.6-.5-4.6L3 15.600V14l7.400-4.600z", width = 1.2f)
    val ship = drawn("ship", "M12 3l5 6v11H7V9z")
}
