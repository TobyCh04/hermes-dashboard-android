package com.hermes.dashboard

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element

class SystemBarThemeContractTest {
    @Test
    fun api26LightThemeKeepsNavigationBarDarkForLightIcons() {
        val theme = themeItems("values/themes.xml")

        assertEquals("android:style/Theme.Material.Light.NoActionBar", theme.parent)
        assertEquals("true", theme.items["android:windowLightStatusBar"])
        assertTrue(!theme.items.containsKey("android:windowLightNavigationBar"))
        assertEquals("#F6F2F0", theme.items["android:statusBarColor"])
        assertEquals("#16100E", theme.items["android:navigationBarColor"])
    }

    @Test
    fun api27LightThemeUsesDarkNavigationIconsOverWarmCoralBar() {
        val theme = themeItems("values-v27/themes.xml")

        assertEquals("android:style/Theme.Material.Light.NoActionBar", theme.parent)
        assertEquals("true", theme.items["android:windowLightStatusBar"])
        assertEquals("true", theme.items["android:windowLightNavigationBar"])
        assertEquals("#F6F2F0", theme.items["android:statusBarColor"])
        assertEquals("#EFEAE8", theme.items["android:navigationBarColor"])
    }

    @Test
    fun darkThemeUsesLightSystemIconsOverWarmCoralBars() {
        val theme = themeItems("values-night/themes.xml")

        assertEquals("android:style/Theme.Material.NoActionBar", theme.parent)
        assertEquals("false", theme.items["android:windowLightStatusBar"])
        assertTrue(!theme.items.containsKey("android:windowLightNavigationBar"))
        assertEquals("#16100E", theme.items["android:statusBarColor"])
        assertEquals("#0D0807", theme.items["android:navigationBarColor"])
    }

    private fun themeItems(relativePath: String): ParsedTheme {
        val file = sequenceOf(
            File("src/main/res/$relativePath"),
            File("app/src/main/res/$relativePath"),
        ).firstOrNull(File::isFile)
        assertTrue("Missing Android theme resource: $relativePath", file != null)

        val document = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file!!)
        val style = document.getElementsByTagName("style").item(0) as Element
        val items = buildMap {
            val nodes = style.getElementsByTagName("item")
            for (index in 0 until nodes.length) {
                val item = nodes.item(index) as Element
                put(item.getAttribute("name"), item.textContent.trim())
            }
        }
        return ParsedTheme(
            parent = style.getAttribute("parent"),
            items = items,
        )
    }

    private data class ParsedTheme(
        val parent: String,
        val items: Map<String, String>,
    )
}
