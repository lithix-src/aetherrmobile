package aetherrf.app.ui

import aetherrf.app.R
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp

/** The colors of the station's page, by the same names. */
object Ink {
    val ground = Color(0xFF090D10)
    val card = Color(0xFF10171C)
    val raised = Color(0xFF17222A)
    val line = Color(0xFF223038)
    val line2 = Color(0xFF31444E)
    val ink = Color(0xFFF1F6F7)
    val soft = Color(0xFFB4C2C8)
    val dim = Color(0xFF8698A0)
    val lime = Color(0xFFBEF684)
    val limeInk = Color(0xFF11180B)
    val limeGround = Color(0xFF1C2A18)
    val limeLine = Color(0xFF4B6A35)
    val limeOn = Color(0xFF44612C)
    val frame = Color(0xFF22333D)
    val frame2 = Color(0xFF1A272F)
    val near = Color(0xFF7FB4D6)
    val teal = Color(0xFF2DD4BF)
    val amber = Color(0xFFF59E0B)
    val amberInk = Color(0xFFFBC56D)
    val amberGround = Color(0xFF2B2010)
    val amberLine = Color(0xFF6B4B16)
    val state = Color(0xFF8FA9B8)
    val redInk = Color(0xFFFFA28F)
    val redLine = Color(0xFF7C3A33)
    val redGround = Color(0xFF33191A)
    val purple = Color(0xFFA855F7)
    val purpleInk = Color(0xFFD3ADFF)
}

/** The station's three typefaces. Each is one file with every weight. */
object Type {
    @OptIn(ExperimentalTextApi::class)
    private fun family(file: Int, vararg weights: Int) = FontFamily(weights.map { w ->
        Font(file, FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w)))
    })

    private val inter = family(R.font.inter, 400, 500, 600)
    private val grotesk = family(R.font.space_grotesk, 500, 600)
    private val mono = family(R.font.jetbrains_mono, 500, 600)

    fun text(size: Number = 14, weight: Int = 400, color: Color = Ink.ink) = style(inter, size, weight, color, 1.45f)
    fun head(size: Number = 18, weight: Int = 600, color: Color = Ink.ink) = style(grotesk, size, weight, color, 1.2f)
    fun mono(size: Number = 12, weight: Int = 500, color: Color = Ink.ink) = style(mono, size, weight, color, 1.35f)

    private fun style(family: FontFamily, size: Number, weight: Int, color: Color, line: Float): TextStyle {
        val sp: TextUnit = size.toFloat().sp
        return TextStyle(color = color, fontSize = sp, fontWeight = FontWeight(weight), fontFamily = family, lineHeight = sp * line)
    }
}
