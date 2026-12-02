package com.cue.pocketappbuilder.core.noncoder

import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.StringReader
import java.util.UUID

enum class ScreenBlockType(val label: String) {
    TITLE("Heading"),
    SUBTITLE("Subtitle"),
    CARD("Info Card"),
    BUTTON("Action Button"),
    INPUT("Text Input"),
    COUNTER("Counter"),
    SPACER("Spacer"),
}

data class ScreenBlock(
    val id: String = UUID.randomUUID().toString().take(8),
    val type: ScreenBlockType,
    val text: String,
    val secondaryText: String = "",
)

object VisualScreenBuilder {

    fun defaultBlocks(appName: String): List<ScreenBlock> = listOf(
        ScreenBlock(type = ScreenBlockType.TITLE, text = appName),
        ScreenBlock(type = ScreenBlockType.SUBTITLE, text = "Built visually on your Android device"),
        ScreenBlock(type = ScreenBlockType.CARD, text = "Tap the button below to test your screen"),
        ScreenBlock(type = ScreenBlockType.BUTTON, text = "Get Started"),
    )

    fun parseLayoutXml(xml: String): List<ScreenBlock> {
        val result = mutableListOf<ScreenBlock>()
        runCatching {
            val factory = XmlPullParserFactory.newInstance().apply { isNamespaceAware = true }
            val parser = factory.newPullParser()
            parser.setInput(StringReader(xml))
            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                if (event == XmlPullParser.START_TAG) {
                    val tag = parser.name.substringAfterLast('.')
                    val text = parser.getAttributeValue("http://schemas.android.com/apk/res/android", "text").orEmpty()
                    val hint = parser.getAttributeValue("http://schemas.android.com/apk/res/android", "hint").orEmpty()
                    val size = parser.getAttributeValue("http://schemas.android.com/apk/res/android", "textSize").orEmpty()
                    val idAttr = parser.getAttributeValue("http://schemas.android.com/apk/res/android", "id").orEmpty()
                    when (tag) {
                        "TextView" -> {
                            val blockType = when {
                                idAttr.contains("counter", ignoreCase = true) -> ScreenBlockType.COUNTER
                                size.removeSuffix("sp").toIntOrNull()?.let { it >= 22 } == true -> ScreenBlockType.TITLE
                                text.isNotBlank() && size.removeSuffix("sp").toIntOrNull()?.let { it <= 14 } == true -> ScreenBlockType.SUBTITLE
                                else -> ScreenBlockType.CARD
                            }
                            if (text.isNotBlank()) {
                                result += ScreenBlock(type = blockType, text = text)
                            }
                        }
                        "Button" -> result += ScreenBlock(type = ScreenBlockType.BUTTON, text = text.ifBlank { "Action" })
                        "EditText" -> result += ScreenBlock(type = ScreenBlockType.INPUT, text = hint.ifBlank { "Enter text..." })
                        "Space" -> result += ScreenBlock(type = ScreenBlockType.SPACER, text = "Spacer")
                    }
                }
                event = parser.next()
            }
        }
        return result
    }

    fun generateLayoutXml(blocks: List<ScreenBlock>, uiStyle: String = "material_you"): String {
        val isMiuix = uiStyle == "miuix"
        val bgHex = if (isMiuix) "#F7F7F7" else "#F4F7FC"
        val cardHex = "#FFFFFF"
        val accentHex = if (isMiuix) "#0D84FF" else "#0284C7"
        val titleHex = "#0F172A"
        val subHex = "#475569"

        val sb = StringBuilder()
        sb.appendLine("""<?xml version="1.0" encoding="utf-8"?>""")
        sb.appendLine("""<ScrollView xmlns:android="http://schemas.android.com/apk/res/android"""")
        sb.appendLine("""    android:layout_width="match_parent"""")
        sb.appendLine("""    android:layout_height="match_parent"""")
        sb.appendLine("""    android:background="$bgHex">""")
        sb.appendLine("""    <LinearLayout""")
        sb.appendLine("""        android:layout_width="match_parent"""")
        sb.appendLine("""        android:layout_height="wrap_content"""")
        sb.appendLine("""        android:orientation="vertical"""")
        sb.appendLine("""        android:padding="20dp">""")

        var btnIdx = 0
        var inputIdx = 0
        var counterIdx = 0
        blocks.forEach { block ->
            val safe = esc(block.text)
            when (block.type) {
                ScreenBlockType.TITLE -> sb.appendLine(
                    """
                    |        <TextView
                    |            android:layout_width="match_parent"
                    |            android:layout_height="wrap_content"
                    |            android:layout_marginTop="8dp"
                    |            android:text="$safe"
                    |            android:textSize="26sp"
                    |            android:textStyle="bold"
                    |            android:textColor="$titleHex" />
                    """.trimMargin(),
                )
                ScreenBlockType.SUBTITLE -> sb.appendLine(
                    """
                    |        <TextView
                    |            android:layout_width="match_parent"
                    |            android:layout_height="wrap_content"
                    |            android:layout_marginTop="6dp"
                    |            android:text="$safe"
                    |            android:textSize="14sp"
                    |            android:textColor="$subHex" />
                    """.trimMargin(),
                )
                ScreenBlockType.CARD -> sb.appendLine(
                    """
                    |        <TextView
                    |            android:layout_width="match_parent"
                    |            android:layout_height="wrap_content"
                    |            android:layout_marginTop="12dp"
                    |            android:background="$cardHex"
                    |            android:padding="16dp"
                    |            android:text="$safe"
                    |            android:textSize="16sp"
                    |            android:textColor="$titleHex" />
                    """.trimMargin(),
                )
                ScreenBlockType.BUTTON -> {
                    btnIdx++
                    sb.appendLine(
                        """
                        |        <Button
                        |            android:id="@+id/visual_btn_$btnIdx"
                        |            android:layout_width="match_parent"
                        |            android:layout_height="wrap_content"
                        |            android:layout_marginTop="12dp"
                        |            android:backgroundTint="$accentHex"
                        |            android:text="$safe"
                        |            android:textColor="#FFFFFF" />
                        """.trimMargin(),
                    )
                }
                ScreenBlockType.INPUT -> {
                    inputIdx++
                    sb.appendLine(
                        """
                        |        <EditText
                        |            android:id="@+id/visual_input_$inputIdx"
                        |            android:layout_width="match_parent"
                        |            android:layout_height="wrap_content"
                        |            android:layout_marginTop="12dp"
                        |            android:background="$cardHex"
                        |            android:hint="$safe"
                        |            android:padding="14dp"
                        |            android:textColor="$titleHex" />
                        """.trimMargin(),
                    )
                }
                ScreenBlockType.COUNTER -> {
                    counterIdx++
                    sb.appendLine(
                        """
                        |        <TextView
                        |            android:id="@+id/counter_value_$counterIdx"
                        |            android:layout_width="match_parent"
                        |            android:layout_height="wrap_content"
                        |            android:layout_marginTop="12dp"
                        |            android:background="$cardHex"
                        |            android:gravity="center"
                        |            android:padding="20dp"
                        |            android:text="$safe"
                        |            android:textSize="28sp"
                        |            android:textStyle="bold"
                        |            android:textColor="$titleHex" />
                        """.trimMargin(),
                    )
                }
                ScreenBlockType.SPACER -> sb.appendLine(
                    """
                    |        <Space
                    |            android:layout_width="match_parent"
                    |            android:layout_height="16dp" />
                    """.trimMargin(),
                )
            }
        }

        sb.appendLine("    </LinearLayout>")
        sb.appendLine("</ScrollView>")
        return sb.toString()
    }

    private fun esc(s: String): String = s
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
}
