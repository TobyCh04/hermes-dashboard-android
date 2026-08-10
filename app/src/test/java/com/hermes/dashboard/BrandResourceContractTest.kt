package com.hermes.dashboard

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element

class BrandResourceContractTest {
    @Test
    fun launcherUsesCoralAccentAndWarmInk() {
        val file = sequenceOf(
            File("src/main/res/drawable/ic_launcher.xml"),
            File("app/src/main/res/drawable/ic_launcher.xml"),
        ).firstOrNull(File::isFile)
        assertTrue("Missing launcher vector", file != null)

        val document = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file!!)
        val paths = document.getElementsByTagName("path")
        val fillColors = buildList {
            for (index in 0 until paths.length) {
                val path = paths.item(index) as Element
                add(path.getAttribute("android:fillColor"))
            }
        }

        assertEquals(listOf("#B5352D", "#FDF9F7"), fillColors)
    }
}
