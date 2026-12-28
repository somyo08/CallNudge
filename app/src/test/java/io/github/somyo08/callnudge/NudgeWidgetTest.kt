package io.github.somyo08.callnudge

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element

class NudgeWidgetTest {
    private fun state(state: HeadlineState, style: BuzzStyle = BuzzStyle.MEDIUM) =
        widgetState(Headline(state, Phrase.Raw(""), Phrase.Raw("")), style)

    private fun words(shown: WidgetState) = WidgetSize.entries.associateWith { it.words(shown).english }
    private val strong = setOf(WidgetSize.WIDE_STRENGTH, WidgetSize.WIDE_LOW_STRENGTH)

    @Test fun strengthOnlyWhereItFits() =
        words(state(HeadlineState.READY)).forEach { (size, words) -> assertEquals(if (size in strong) "On · Medium" else "On", words) }

    @Test fun longAlertOnlyOnWide() =
        words(state(HeadlineState.PERMISSION)).forEach { (size, words) -> assertEquals(if (size.wide) "Needs permission" else "Set up", words) }

    @Test fun switchAndTaps() = WidgetSize.entries.forEach { size ->
        HeadlineState.entries.map(::state).forEach { shown ->
            assertEquals(size.wide && !shown.alert, size.hasSwitch(shown))
            assertEquals(if (size.wide && !shown.alert) WidgetTap.OPEN_APP else shown.tap, size.tap(shown))
        }
    }

    /** What is read out has to be what a tap does. */
    @Test fun descriptionsNameTheTap() = WidgetSize.entries.forEach { size ->
        HeadlineState.entries.map(::state).forEach { shown ->
            val end = when (size.tap(shown)) {
                WidgetTap.OPEN_APP -> "Opens the app."
                WidgetTap.BLUETOOTH_SETTINGS -> "Opens Bluetooth settings."
                WidgetTap.TURN_ON -> "Turns it on."
                WidgetTap.TURN_OFF -> "Turns it off."
            }
            assertTrue(size.description(shown).english.endsWith(end))
        }
    }

    private fun xml(path: String): Element =
        DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(File("src/main/res/$path")).documentElement
    private fun Element.all(): List<Element> = getElementsByTagName("*").let { nodes -> listOf(this) + (0 until nodes.length).map { nodes.item(it) as Element } }

    /** The launcher refuses a whole layout for one view that it does not allow in widgets. */
    @Test fun layoutsUseOnlyWhatWidgetsMay() = File("src/main/res/layout").listFiles { file -> file.name.startsWith("widget_") }!!.forEach { file ->
        val views = xml("layout/${file.name}").all()
        assertTrue(file.name, views.all { it.tagName in setOf("FrameLayout", "LinearLayout", "ImageView", "TextView", "Switch") })
        assertEquals("@android:id/background", views.first().getAttribute("android:id"))
        assertEquals("polite", views.first().getAttribute("android:accessibilityLiveRegion"))
    }

    @Test fun onlyTheLockScreenDiffers() {
        fun info(folder: String) = xml("$folder/widget_info.xml").attributes.let { all -> (0 until all.length).associate { all.item(it).nodeName to all.item(it).nodeValue } }
        val category = "android:widgetCategory"
        assertEquals("home_screen", info("xml")[category])
        assertEquals("home_screen|not_keyguard", info("xml-v36")[category])
        assertEquals(info("xml") - category, info("xml-v36") - category)
        assertEquals("0", info("xml")["android:updatePeriodMillis"])
    }

    /** A launcher that restores the switch would set off a tap. */
    @Test fun switchIsNotSaved() {
        val items = xml("values/widget.xml").all().filter { it.tagName == "item" && (it.parentNode as Element).getAttribute("name") == "Control.WidgetSwitch" }
        assertEquals("false", items.single { it.getAttribute("name") == "android:saveEnabled" }.textContent)
        assertFalse(items.any { it.textContent.startsWith("#") })
    }
}
