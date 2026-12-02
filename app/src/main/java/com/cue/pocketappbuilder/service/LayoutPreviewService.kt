package com.cue.pocketappbuilder.service

import android.app.Service
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.StringReader

data class PreviewNode(
    val tag: String,
    val id: String = "",
    val text: String = "",
    val hint: String = "",
    val backgroundHex: String = "",
    val orientation: String = "vertical",
    val children: List<PreviewNode> = emptyList(),
)

object LayoutPreviewParser {

    private const val ANDROID_NS = "http://schemas.android.com/apk/res/android"

    fun parseXml(xml: String): PreviewNode? {
        return runCatching {
            val factory = XmlPullParserFactory.newInstance()
            val parser = factory.newPullParser()
            parser.setInput(StringReader(xml))

            val stack = ArrayDeque<MutableNode>()
            var root: MutableNode? = null

            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                when (event) {
                    XmlPullParser.START_TAG -> {
                        val simpleTag = parser.name.substringAfterLast('.')
                        val node = MutableNode(
                            tag = simpleTag,
                            id = parser.getAttributeValue(ANDROID_NS, "id").orEmpty(),
                            text = parser.getAttributeValue(ANDROID_NS, "text").orEmpty(),
                            hint = parser.getAttributeValue(ANDROID_NS, "hint").orEmpty(),
                            backgroundHex = parser.getAttributeValue(ANDROID_NS, "background").orEmpty(),
                            orientation = parser.getAttributeValue(ANDROID_NS, "orientation") ?: "vertical",
                        )
                        if (stack.isNotEmpty()) {
                            stack.last().children += node
                        } else {
                            root = node
                        }
                        stack.addLast(node)
                    }
                    XmlPullParser.END_TAG -> {
                        if (stack.isNotEmpty()) stack.removeLast()
                    }
                }
                event = parser.next()
            }
            root?.toImmutable()
        }.getOrNull()
    }

    private data class MutableNode(
        val tag: String,
        val id: String,
        val text: String,
        val hint: String,
        val backgroundHex: String,
        val orientation: String,
        val children: MutableList<MutableNode> = mutableListOf(),
    ) {
        fun toImmutable(): PreviewNode = PreviewNode(
            tag = tag,
            id = id,
            text = text,
            hint = hint,
            backgroundHex = backgroundHex,
            orientation = orientation,
            children = children.map { it.toImmutable() },
        )
    }
}

class LayoutPreviewService : Service() {

    private val incomingHandler = Handler(Looper.getMainLooper()) { msg ->
        if (msg.what == MSG_PARSE_LAYOUT) {
            val xml = msg.data.getString(KEY_XML).orEmpty()
            val parsed = LayoutPreviewParser.parseXml(xml)
            val reply = Message.obtain(null, MSG_PARSE_RESULT).apply {
                data = Bundle().apply {
                    putBoolean(KEY_OK, parsed != null)
                    putString(KEY_ROOT_TAG, parsed?.tag ?: "")
                    putInt(KEY_NODE_COUNT, countNodes(parsed))
                }
            }
            runCatching { msg.replyTo?.send(reply) }
            true
        } else {
            false
        }
    }

    private val messenger = Messenger(incomingHandler)

    override fun onBind(intent: Intent?): IBinder = messenger.binder

    private fun countNodes(node: PreviewNode?): Int {
        if (node == null) return 0
        return 1 + node.children.sumOf { countNodes(it) }
    }

    companion object {
        const val MSG_PARSE_LAYOUT = 1
        const val MSG_PARSE_RESULT = 2
        const val KEY_XML = "xml"
        const val KEY_OK = "ok"
        const val KEY_ROOT_TAG = "root_tag"
        const val KEY_NODE_COUNT = "node_count"
    }
}
