package com.cue.pocketappbuilder.core.noncoder

import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.File
import java.io.StringReader

data class StringResEntry(
    val name: String,
    val value: String,
)

object IconAndResourceTools {

    fun applyAdaptiveIconAndSplash(
        projectRoot: File,
        bgHex: String,
        ringHex: String,
        glyphType: String,
        includeSplashTheme: Boolean = true,
    ) {
        val glyphPath = when (glyphType) {
            "star" -> "M54,28L61,45L79,45L64,56L70,74L54,63L38,74L44,56L29,45L47,45Z"
            "bolt" -> "M58,26L34,58L52,58L48,82L74,48L56,48Z"
            "spark" -> "M54,24L60,48L84,54L60,60L54,84L48,60L24,54L48,48Z"
            else -> "M43,42L31,54L43,66L46,63L37,54L46,45ZM65,42L62,45L71,54L62,63L65,66L77,54ZM56,39L49,69L53,69L60,39Z"
        }

        val resDir = File(projectRoot, "app/src/main/res")
        val drawableDir = File(resDir, "drawable").apply { mkdirs() }
        val mipmapV26 = File(resDir, "mipmap-anydpi-v26").apply { mkdirs() }

        File(drawableDir, "ic_launcher_background.xml").writeText(
            """
            <?xml version="1.0" encoding="utf-8"?>
            <vector xmlns:android="http://schemas.android.com/apk/res/android"
                android:width="108dp"
                android:height="108dp"
                android:viewportWidth="108"
                android:viewportHeight="108">
                <path android:fillColor="$bgHex" android:pathData="M0,0h108v108h-108z" />
            </vector>
            """.trimIndent(),
        )

        val fgXml = """
            <?xml version="1.0" encoding="utf-8"?>
            <vector xmlns:android="http://schemas.android.com/apk/res/android"
                android:width="108dp"
                android:height="108dp"
                android:viewportWidth="108"
                android:viewportHeight="108">
                <path android:fillColor="$ringHex" android:pathData="M54,18A36,36 0 1,0 54,90A36,36 0 1,0 54,18Z" />
                <path android:fillColor="$bgHex" android:pathData="M54,26A28,28 0 1,0 54,82A28,28 0 1,0 54,26Z" />
                <path android:fillColor="#FFFFFF" android:pathData="$glyphPath" />
            </vector>
        """.trimIndent()
        File(drawableDir, "ic_launcher_foreground.xml").writeText(fgXml)
        File(drawableDir, "ic_launcher.xml").writeText(fgXml)

        File(drawableDir, "ic_launcher_monochrome.xml").writeText(
            """
            <?xml version="1.0" encoding="utf-8"?>
            <vector xmlns:android="http://schemas.android.com/apk/res/android"
                android:width="108dp"
                android:height="108dp"
                android:viewportWidth="108"
                android:viewportHeight="108">
                <path android:fillColor="#000000" android:pathData="$glyphPath" />
            </vector>
            """.trimIndent(),
        )

        val adaptiveXml = """
            <?xml version="1.0" encoding="utf-8"?>
            <adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">
                <background android:drawable="@drawable/ic_launcher_background" />
                <foreground android:drawable="@drawable/ic_launcher_foreground" />
                <monochrome android:drawable="@drawable/ic_launcher_monochrome" />
            </adaptive-icon>
        """.trimIndent()
        File(mipmapV26, "ic_launcher.xml").writeText(adaptiveXml)
        File(mipmapV26, "ic_launcher_round.xml").writeText(adaptiveXml)

        if (includeSplashTheme) {
            val valuesV31 = File(resDir, "values-v31").apply { mkdirs() }
            File(valuesV31, "themes.xml").writeText(
                """
                <?xml version="1.0" encoding="utf-8"?>
                <resources>
                    <style name="Theme.GeneratedApp" parent="android:Theme.Material.Light.NoActionBar">
                        <item name="android:windowSplashScreenBackground">$bgHex</item>
                        <item name="android:windowSplashScreenAnimatedIcon">@drawable/ic_launcher_foreground</item>
                    </style>
                </resources>
                """.trimIndent(),
            )
        }
    }

    fun convertSvgToVectorXml(svgContent: String, defaultSizeDp: Int = 24): String {
        val factory = XmlPullParserFactory.newInstance()
        val parser = factory.newPullParser()
        parser.setInput(StringReader(svgContent))

        var viewW = defaultSizeDp.toString()
        var viewH = defaultSizeDp.toString()
        val paths = mutableListOf<Pair<String, String>>() // color to pathData

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG) {
                when (parser.name.lowercase()) {
                    "svg" -> {
                        val vb = parser.getAttributeValue(null, "viewBox")?.trim()?.split(Regex("[\\s,]+"))
                        if (vb != null && vb.size >= 4) {
                            viewW = vb[2]
                            viewH = vb[3]
                        } else {
                            viewW = parser.getAttributeValue(null, "width")?.removeSuffix("px")?.removeSuffix("dp") ?: viewW
                            viewH = parser.getAttributeValue(null, "height")?.removeSuffix("px")?.removeSuffix("dp") ?: viewH
                        }
                    }
                    "path" -> {
                        val d = parser.getAttributeValue(null, "d").orEmpty()
                        val fill = normalizeColor(parser.getAttributeValue(null, "fill"))
                        if (d.isNotBlank()) paths += fill to d
                    }
                    "rect" -> {
                        val x = parser.getAttributeValue(null, "x")?.toFloatOrNull() ?: 0f
                        val y = parser.getAttributeValue(null, "y")?.toFloatOrNull() ?: 0f
                        val w = parser.getAttributeValue(null, "width")?.toFloatOrNull() ?: 0f
                        val h = parser.getAttributeValue(null, "height")?.toFloatOrNull() ?: 0f
                        val fill = normalizeColor(parser.getAttributeValue(null, "fill"))
                        if (w > 0f && h > 0f) {
                            paths += fill to "M$x,${y}h${w}v${h}h-${w}z"
                        }
                    }
                    "circle" -> {
                        val cx = parser.getAttributeValue(null, "cx")?.toFloatOrNull() ?: 0f
                        val cy = parser.getAttributeValue(null, "cy")?.toFloatOrNull() ?: 0f
                        val r = parser.getAttributeValue(null, "r")?.toFloatOrNull() ?: 0f
                        val fill = normalizeColor(parser.getAttributeValue(null, "fill"))
                        if (r > 0f) {
                            val d = "M${cx - r},$cy a$r,$r 0 1,0 ${r * 2},0 a$r,$r 0 1,0 -${r * 2},0"
                            paths += fill to d
                        }
                    }
                }
            }
            event = parser.next()
        }

        return buildString {
            appendLine("""<?xml version="1.0" encoding="utf-8"?>""")
            appendLine("""<vector xmlns:android="http://schemas.android.com/apk/res/android"""")
            appendLine("""    android:width="${defaultSizeDp}dp"""")
            appendLine("""    android:height="${defaultSizeDp}dp"""")
            appendLine("""    android:viewportWidth="$viewW"""")
            appendLine("""    android:viewportHeight="$viewH">""")
            paths.forEach { (fill, d) ->
                appendLine("""    <path android:fillColor="$fill" android:pathData="$d" />""")
            }
            appendLine("</vector>")
        }
    }

    fun parseStringsXml(xml: String): List<StringResEntry> {
        val entries = mutableListOf<StringResEntry>()
        runCatching {
            val parser = XmlPullParserFactory.newInstance().newPullParser()
            parser.setInput(StringReader(xml))
            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                if (event == XmlPullParser.START_TAG && parser.name == "string") {
                    val key = parser.getAttributeValue(null, "name").orEmpty()
                    val text = parser.nextText()
                    if (key.isNotBlank()) entries += StringResEntry(key, text)
                }
                event = parser.next()
            }
        }
        return entries
    }

    fun buildStringsXml(entries: List<StringResEntry>): String = buildString {
        appendLine("""<?xml version="1.0" encoding="utf-8"?>""")
        appendLine("<resources>")
        entries.forEach { e ->
            val cleanKey = e.name.trim().replace(Regex("[^A-Za-z0-9_]+"), "_")
            val escaped = e.value
                .replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
            appendLine("""    <string name="$cleanKey">$escaped</string>""")
        }
        appendLine("</resources>")
    }

    fun injectAboutAndLicenses(projectRoot: File, packageName: String, appName: String): String {
        val pkgDir = packageName.replace('.', '/')
        val javaDir = File(projectRoot, "app/src/main/java/$pkgDir").apply { mkdirs() }
        val file = File(javaDir, "AboutHelper.java")
        file.writeText(
            """
            package $packageName;

            import android.app.AlertDialog;
            import android.content.Context;

            public final class AboutHelper {
                private AboutHelper() {}
                public static void showAboutDialog(Context context) {
                    new AlertDialog.Builder(context)
                        .setTitle("About $appName")
                        .setMessage("$appName\nBuilt on Android device.\nAll open-source libraries are attributed under Apache-2.0 / MIT.")
                        .setPositiveButton("Close", null)
                        .show();
                }
            }
            """.trimIndent(),
        )
        return "app/src/main/java/$pkgDir/AboutHelper.java"
    }

    private fun normalizeColor(raw: String?): String {
        val v = raw?.trim().orEmpty()
        return when {
            v.isEmpty() || v == "currentColor" || v == "none" -> "#FF0F172A"
            v.startsWith("#") && (v.length == 7 || v.length == 9) -> v
            else -> "#FF0F172A"
        }
    }
}
