package ru.musixai.app.core.designsystem

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.musixai.app.core.model.Palette

class OklchTest {
    @Test fun parsesHexAndServerHslAccents() {
        val hex = hexColor("#ff8000")
        assertNotNull(hex)
        assertEquals(1f, hex!!.red, 0.01f)
        assertEquals(0.502f, hex.green, 0.01f)
        assertEquals(0f, hex.blue, 0.01f)

        val hsl = hexColor("hsl(120, 60%, 50%)")
        assertNotNull(hsl)
        assertEquals(0.2f, hsl!!.red, 0.01f)
        assertEquals(0.8f, hsl.green, 0.01f)
        assertEquals(0.2f, hsl.blue, 0.01f)
    }

    @Test fun coverAccentUsesHslAndTamesLightThemeLightness() {
        val fallback = Color(0xFF5B7CFF)
        val palette = Palette(
            dominant = "#223344",
            vibrant = "#ffe033",
            muted = "#445566",
            accentDark = "hsl(48, 80%, 66%)",
            accentLight = "hsl(54, 85%, 52%)",
        )
        val darkAcc = coverAccent(palette, dark = true, fallback = fallback)
        assertTrue("dark accent should be warm yellow, not blue fallback", darkAcc.red > darkAcc.blue + 0.3f)

        val lightAcc = coverAccent(palette, dark = false, fallback = fallback)
        assertTrue("light accent keeps warm hue, not blue fallback", lightAcc.red > lightAcc.blue)
        // Bright yellow hsl(54, 85%, 52%) has OKLCH L ~ 0.80; clamped to 0.46 it becomes deep readable gold
        assertTrue("light accent is darkened for readability on white", lightAcc.red < 0.55f && lightAcc.green < 0.48f)
    }
}
