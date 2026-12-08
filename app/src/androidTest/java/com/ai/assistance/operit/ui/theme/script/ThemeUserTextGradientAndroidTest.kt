package com.ai.assistance.operit.ui.theme.script

import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ai.assistance.operit.data.theme.script.MessageTextBlock
import com.ai.assistance.operit.data.theme.script.MessageTextType
import com.ai.assistance.operit.data.theme.script.ThemeScriptAppearance
import com.ai.assistance.operit.data.theme.script.ThemeTextDecorators
import com.ai.assistance.operit.ui.theme.script.text.ThemeUserMessageText
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ThemeUserTextGradientAndroidTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun userTextUsesTheTwoEndsOfTheGradientOnEverySoftWrappedLine() {
        val text = "HHHHHHHH"
        val rules = ThemeTextDecorators.decode(
            """[{"name":"gradient","type":"userMessage","match":{"source":"H+","flags":""},
                "style":{"colorGradient":{"stops":[{"offset":0,"color":"#FF0000"},{"offset":1,"color":"#0000FF"}],"end":{"x":1,"y":0}}}}]""",
            emptyMap(),
        )
        rules.match(MessageTextType.User, MessageTextBlock(text))
        compose.setContent {
            MaterialTheme {
                CompositionLocalProvider(
                    LocalThemeScriptState provides ThemeScriptState.Ready(ThemeScriptAppearance(apiVersion = 1), emptyMap(), rules),
                    LocalDensity provides Density(LocalDensity.current.density, fontScale = 1f),
                ) {
                    ThemeUserMessageText(
                        text, Color.Black, TextStyle(fontFamily = FontFamily.Monospace, fontSize = 30.sp, lineHeight = 36.sp),
                        Modifier.width(80.dp),
                    )
                }
            }
        }

        val image = compose.onNodeWithText(text).captureToImage().toPixelMap()
        for (line in 0..1) {
            var red = 0
            var blue = 0
            for (y in image.height * line / 2 until image.height * (line + 1) / 2) {
                for (x in 0 until image.width) {
                    val color = image[x, y]
                    if (color.alpha < 0.5f || color.green > 0.43f) continue
                    if (x < image.width / 2 && color.red - color.blue > 0.28f) red++
                    if (x >= image.width / 2 && color.blue - color.red > 0.28f) blue++
                }
            }
            assertTrue("第 $line 行应从红色重新过渡到蓝色：$red / $blue", red > 5 && blue > 5)
        }
    }
}
