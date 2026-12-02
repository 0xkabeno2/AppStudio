package com.cue.pocketappbuilder.deps

import org.w3c.dom.Document
import org.w3c.dom.Element
import org.w3c.dom.Node
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Manifest merger that only uses the platform DOM (org.w3c.dom + javax.xml.parsers), which ART ships.
 * Fallback for devices where ManifestMerger2/PositionXmlParser cannot initialise (DECISIONS D15).
 * Rules: app manifest wins; library elements are added when their key is new; tools:node="remove" in the
 * app drops matching library elements; relative library class names become fully qualified with the
 * library package; placeholders are substituted; tools:* attributes are stripped.
 */
object DomManifestMerger {
    private const val ANDROID_NS = "http://schemas.android.com/apk/res/android"
    private const val TOOLS_NS = "http://schemas.android.com/tools"

    private val manifestLevel = setOf(
        "uses-permission", "uses-permission-sdk-23", "uses-feature", "permission",
        "permission-group", "permission-tree", "supports-screens", "compatible-screens",
        "uses-configuration", "supports-gl-texture",
    )
    private val applicationLevel = setOf(
        "activity", "activity-alias", "service", "receiver", "provider", "meta-data",
        "uses-library", "uses-native-library", "profileable", "property",
    )
    private val classNameAttrs = setOf("name", "targetActivity", "backupAgent", "manageSpaceActivity", "permission")

    fun mergeToString(
        appManifestFile: File,
        libraryManifests: List<File>,
        applicationId: String,
        minSdkVersion: Int,
        targetSdkVersion: Int,
        placeholders: Map<String, String>,
    ): String {
        val values = placeholders.filterKeys { it.isNotBlank() } + ("applicationId" to applicationId)
        val app = parse(appManifestFile)
        val appRoot = app.documentElement
        substitute(appRoot, values)
        appRoot.setAttribute("package", applicationId)

        val removed = mutableSetOf<String>()
        collectRemoved(appRoot, removed)
        removeToolsRemoved(appRoot)

        val appApplication = child(appRoot, "application") ?: app.createElement("application").also { appRoot.appendChild(it) }
        val existing = mutableSetOf<String>()
        children(appRoot).forEach { existing += key(it) }
        children(appApplication).forEach { existing += key(it) }

        for (libFile in libraryManifests.filter { it.exists() }) {
            val lib = parse(libFile)
            val libRoot = lib.documentElement
            substitute(libRoot, values)
            val libPkg = libRoot.getAttribute("package")
            qualify(libRoot, libPkg)
            for (el in children(libRoot)) {
                when {
                    el.tagName in manifestLevel -> addIfNew(app, appRoot, appApplication, el, existing, removed)
                    el.tagName == "queries" -> mergeQueries(app, appRoot, appApplication, el)
                }
            }
            child(libRoot, "application")?.let { libApp ->
                for (el in children(libApp)) {
                    if (el.tagName in applicationLevel) addIfNew(app, appApplication, null, el, existing, removed)
                }
            }
        }

        // uses-sdk: exactly one, first child, with the build's values.
        children(appRoot).filter { it.tagName == "uses-sdk" }.forEach { appRoot.removeChild(it) }
        val usesSdk = app.createElement("uses-sdk")
        usesSdk.setAttributeNS(ANDROID_NS, "android:minSdkVersion", minSdkVersion.toString())
        usesSdk.setAttributeNS(ANDROID_NS, "android:targetSdkVersion", targetSdkVersion.toString())
        appRoot.insertBefore(usesSdk, appRoot.firstChild)

        stripTools(appRoot)
        return serialize(appRoot)
    }

    private fun parse(file: File): Document {
        val f = DocumentBuilderFactory.newInstance()
        f.isNamespaceAware = true
        f.isValidating = false
        return file.inputStream().use { f.newDocumentBuilder().parse(it) }
    }

    private fun children(el: Element): List<Element> {
        val out = ArrayList<Element>()
        var n = el.firstChild
        while (n != null) { if (n is Element) out += n; n = n.nextSibling }
        return out
    }

    private fun child(el: Element, tag: String) = children(el).firstOrNull { it.tagName == tag }

    private fun androidAttr(el: Element, name: String): String =
        el.getAttributeNS(ANDROID_NS, name).ifEmpty { el.getAttribute("android:$name") }

    private fun key(el: Element): String = el.tagName + "|" + androidAttr(el, "name")

    private fun collectRemoved(el: Element, out: MutableSet<String>) {
        for (c in children(el)) {
            val node = c.getAttributeNS(TOOLS_NS, "node")
            if (node == "remove" || node == "removeAll") out += if (node == "removeAll") c.tagName + "|*" else key(c)
            collectRemoved(c, out)
        }
    }

    private fun removeToolsRemoved(el: Element) {
        for (c in children(el)) {
            val node = c.getAttributeNS(TOOLS_NS, "node")
            if (node == "remove" || node == "removeAll") el.removeChild(c) else removeToolsRemoved(c)
        }
    }

    private fun addIfNew(doc: Document, parent: Element, before: Element?, el: Element, existing: MutableSet<String>, removed: Set<String>) {
        val k = key(el)
        if (k in existing || k in removed || (el.tagName + "|*") in removed) return
        existing += k
        val imported = doc.importNode(el, true)
        if (before != null && before.parentNode == parent) parent.insertBefore(imported, before) else parent.appendChild(imported)
    }

    private fun mergeQueries(doc: Document, root: Element, appApplication: Element, libQueries: Element) {
        val target = child(root, "queries") ?: doc.createElement("queries").also { root.insertBefore(it, appApplication) }
        val seen = children(target).map { serialize(it) }.toMutableSet()
        for (c in children(libQueries)) {
            val s = serialize(c)
            if (seen.add(s)) target.appendChild(doc.importNode(c, true))
        }
    }

    private fun substitute(el: Element, values: Map<String, String>) {
        val attrs = el.attributes
        for (i in 0 until attrs.length) {
            val a = attrs.item(i)
            var v = a.nodeValue ?: continue
            if (!v.contains("\${")) continue
            values.forEach { (k, value) -> v = v.replace("\${$k}", value) }
            a.nodeValue = v
        }
        children(el).forEach { substitute(it, values) }
    }

    private fun qualify(el: Element, pkg: String) {
        if (pkg.isNotEmpty() && el.tagName != "uses-permission" && el.tagName != "permission") {
            for (attr in classNameAttrs) {
                if (attr == "permission") continue
                val a = el.getAttributeNodeNS(ANDROID_NS, attr) ?: continue
                val v = a.value
                if (v.startsWith(".")) a.value = pkg + v
                else if (attr == "name" && el.tagName in applicationLevel && el.tagName != "meta-data" &&
                    el.tagName != "uses-library" && el.tagName != "uses-native-library" && el.tagName != "property" &&
                    v.isNotEmpty() && !v.contains('.')) a.value = "$pkg.$v"
            }
        }
        children(el).forEach { qualify(it, pkg) }
    }

    private fun stripTools(el: Element) {
        val attrs = el.attributes
        val drop = ArrayList<Node>()
        for (i in 0 until attrs.length) {
            val a = attrs.item(i)
            if (a.namespaceURI == TOOLS_NS || a.nodeValue == TOOLS_NS && a.nodeName.startsWith("xmlns")) drop += a
        }
        drop.forEach { el.removeAttributeNode(it as org.w3c.dom.Attr) }
        children(el).forEach { stripTools(it) }
    }

    private fun esc(s: String) = buildString {
        for (ch in s) when (ch) {
            '&' -> append("&amp;"); '<' -> append("&lt;"); '>' -> append("&gt;"); '"' -> append("&quot;")
            else -> append(ch)
        }
    }

    /** Small serializer so no javax.xml.transform is needed on device. */
    fun serialize(root: Element): String {
        val sb = StringBuilder()
        if (root.parentNode is Document) sb.append("<?xml version=\"1.0\" encoding=\"utf-8\"?>\n")
        write(root, sb, 0, root.parentNode is Document)
        return sb.toString()
    }

    private fun write(el: Element, sb: StringBuilder, depth: Int, isRoot: Boolean) {
        val pad = "    ".repeat(depth)
        sb.append(pad).append('<').append(el.tagName)
        val attrs = el.attributes
        val names = ArrayList<Pair<String, String>>()
        for (i in 0 until attrs.length) { val a = attrs.item(i); names += a.nodeName to (a.nodeValue ?: "") }
        if (isRoot && names.none { it.first == "xmlns:android" }) names.add(0, "xmlns:android" to ANDROID_NS)
        for ((n, v) in names) {
            val name = if (!n.contains(':') && attrs.getNamedItem(n)?.namespaceURI == ANDROID_NS) "android:$n" else n
            sb.append(' ').append(name).append("=\"").append(esc(v)).append('"')
        }
        val kids = ArrayList<Node>()
        var n = el.firstChild
        while (n != null) {
            if (n is Element || (n.nodeType == Node.TEXT_NODE && !n.nodeValue.isNullOrBlank()) || n.nodeType == Node.CDATA_SECTION_NODE) kids += n
            n = n.nextSibling
        }
        if (kids.isEmpty()) { sb.append(" />\n"); return }
        sb.append(">\n")
        for (k in kids) {
            when (k) {
                is Element -> write(k, sb, depth + 1, false)
                else -> sb.append(pad).append("    ").append(esc(k.nodeValue.trim())).append('\n')
            }
        }
        sb.append(pad).append("</").append(el.tagName).append(">\n")
    }
}
