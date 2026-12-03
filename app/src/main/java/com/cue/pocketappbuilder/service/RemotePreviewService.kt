package com.cue.pocketappbuilder.service

import android.app.Service
import android.content.Intent
import android.graphics.Color
import android.graphics.Rect
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.view.Gravity
import android.view.MotionEvent
import android.view.SurfaceControlViewHost
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.OnBackPressedDispatcherOwner
import androidx.activity.setViewTreeOnBackPressedDispatcherOwner
import androidx.annotation.RequiresApi
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import java.io.File

/**
 * Live preview host in the `:preview` process (requirement K). The Studio embeds the preview with a SurfaceView
 * (SurfaceControlViewHost, API 30+), so the built app's code never runs in the Studio process: a crash here only
 * kills `:preview`, the Studio shows it in plain words and offers "Fix with AI". Not device-tested.
 */
@RequiresApi(Build.VERSION_CODES.R)
class RemotePreviewService : Service() {

    private var viewHost: SurfaceControlViewHost? = null
    private var owners: PreviewOwners? = null
    private var root: InspectFrame? = null
    private var client: Messenger? = null

    private val handler = object : Handler(Looper.getMainLooper()) {
        override fun handleMessage(msg: Message) {
            msg.replyTo?.let { client = it }
            when (msg.what) {
                MSG_SHOW -> show(msg.data)
                MSG_RESIZE -> viewHost?.relayout(msg.arg1, msg.arg2)
                MSG_INSPECT -> root?.inspect = msg.arg1 == 1
                MSG_BACK -> owners?.onBackPressedDispatcher?.let { if (it.hasEnabledCallbacks()) it.onBackPressed() }
            }
        }
    }
    private val messenger = Messenger(handler)

    override fun onCreate() {
        super.onCreate()
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            runCatching { crashFile(this).writeText(e.stackTraceToString().take(12_000)) }
            previous?.uncaughtException(t, e)
        }
    }

    override fun onBind(intent: Intent): IBinder = messenger.binder

    override fun onDestroy() {
        release()
        super.onDestroy()
    }

    private fun release() {
        owners?.destroy(); owners = null
        viewHost?.release(); viewHost = null
        root = null
    }

    private fun show(data: Bundle) {
        val token = data.getBinder(KEY_HOST_TOKEN) ?: return reply(MSG_ERROR, Bundle().apply { putString(KEY_ERROR, "No preview window") })
        val display = getSystemService(DisplayManager::class.java).getDisplay(data.getInt(KEY_DISPLAY))
            ?: return reply(MSG_ERROR, Bundle().apply { putString(KEY_ERROR, "No display") })
        val ctx = createDisplayContext(display)
        val apk = data.getString(KEY_APK).orEmpty()
        val pkg = data.getString(KEY_PKG).orEmpty()
        val loaded = LivePreviewHost(ctx, slot = "preview_dex_remote").load(File(apk), pkg, data.getBoolean(KEY_DARK))
        release()
        val o = PreviewOwners().also { owners = it }
        val frame = InspectFrame(ctx).also { root = it }
        frame.inspect = data.getBoolean(KEY_INSPECT)
        frame.setBackgroundColor(if (data.getBoolean(KEY_DARK)) Color.BLACK else Color.WHITE)
        frame.addView(
            loaded.view ?: TextView(ctx).apply {
                text = loaded.error ?: "Nothing to show yet"
                gravity = Gravity.CENTER
                setPadding(48, 48, 48, 48)
            },
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT),
        )
        frame.setViewTreeLifecycleOwner(o)
        frame.setViewTreeViewModelStoreOwner(o)
        frame.setViewTreeSavedStateRegistryOwner(o)
        frame.setViewTreeOnBackPressedDispatcherOwner(o)
        o.start()
        val vh = SurfaceControlViewHost(ctx, display, token).also { viewHost = it }
        vh.setView(frame, data.getInt(KEY_WIDTH), data.getInt(KEY_HEIGHT))
        reply(MSG_SURFACE, Bundle().apply {
            putParcelable(KEY_SURFACE, vh.surfacePackage)
            putString(KEY_KIND, loaded.kind)
            putString(KEY_ERROR, loaded.error)
        })
    }

    private fun reply(what: Int, data: Bundle) {
        runCatching { client?.send(Message.obtain(null, what).apply { this.data = data }) }
    }

    /** Root frame: in inspect mode a tap selects the element under the finger instead of pressing it. */
    private inner class InspectFrame(ctx: android.content.Context) : FrameLayout(ctx) {
        var inspect = false

        override fun onInterceptTouchEvent(ev: MotionEvent): Boolean = inspect

        override fun onTouchEvent(ev: MotionEvent): Boolean {
            if (!inspect) return super.onTouchEvent(ev)
            if (ev.actionMasked == MotionEvent.ACTION_UP) reply(MSG_TAPPED, describe(ev.x.toInt(), ev.y.toInt()))
            return true
        }

        private fun describe(x: Int, y: Int): Bundle {
            val out = Bundle()
            val hit = deepest(this, x, y) ?: this
            composeTextAt(hit, x, y)?.let { (text, _) ->
                out.putString(KEY_T_KIND, "compose"); out.putString(KEY_T_TEXT, text); out.putString(KEY_T_CLASS, "Compose"); return out
            }
            out.putString(KEY_T_KIND, "view")
            out.putString(KEY_T_CLASS, hit.javaClass.simpleName)
            if (hit.id != View.NO_ID) runCatching { out.putString(KEY_T_ID, hit.resources.getResourceEntryName(hit.id)) }
            val dm = resources.displayMetrics
            out.putInt(KEY_T_PADDING, (hit.paddingLeft / dm.density).toInt())
            (hit as? TextView)?.let { tv ->
                out.putString(KEY_T_TEXT, tv.text?.toString())
                out.putString(KEY_T_COLOR, String.format("#%06X", 0xFFFFFF and tv.currentTextColor))
                out.putFloat(KEY_T_SIZE, tv.textSize / (dm.density * resources.configuration.fontScale))
            }
            return out
        }

        private fun deepest(v: View, x: Int, y: Int): View? {
            if (v.visibility != View.VISIBLE) return null
            val loc = IntArray(2); v.getLocationInWindow(loc)
            if (!Rect(loc[0], loc[1], loc[0] + v.width, loc[1] + v.height).contains(x, y)) return null
            if (v is ViewGroup) for (i in v.childCount - 1 downTo 0) deepest(v.getChildAt(i), x, y)?.let { return it }
            return v
        }

        /** Compose screens have no views per element; read the text under the finger from the semantics tree. */
        private fun composeTextAt(v: View, x: Int, y: Int): Pair<String, Rect>? {
            val rootForTest = (v as? ViewRootForTest) ?: (v as? ViewGroup)?.let { g ->
                (0 until g.childCount).map { g.getChildAt(it) }.firstOrNull { it is ViewRootForTest } as? ViewRootForTest
            } ?: return null
            var best: Pair<String, Rect>? = null
            fun walk(n: SemanticsNode) {
                val b = n.boundsInWindow
                if (!b.contains(androidx.compose.ui.geometry.Offset(x.toFloat(), y.toFloat()))) return
                val text = n.config.getOrNull(SemanticsProperties.Text)?.joinToString(" ") { it.text }
                    ?: n.config.getOrNull(SemanticsProperties.EditableText)?.text
                    ?: n.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString(" ")
                if (!text.isNullOrBlank()) best = text to Rect(b.left.toInt(), b.top.toInt(), b.right.toInt(), b.bottom.toInt())
                n.children.forEach { walk(it) }
            }
            runCatching { walk(rootForTest.semanticsOwner.unmergedRootSemanticsNode) }
            return best
        }
    }

    private class PreviewOwners : LifecycleOwner, ViewModelStoreOwner, SavedStateRegistryOwner, OnBackPressedDispatcherOwner {
        private val registry = LifecycleRegistry(this)
        private val saved = SavedStateRegistryController.create(this)
        override val lifecycle: Lifecycle get() = registry
        override val viewModelStore = ViewModelStore()
        override val savedStateRegistry: SavedStateRegistry get() = saved.savedStateRegistry
        override val onBackPressedDispatcher = OnBackPressedDispatcher()

        fun start() {
            saved.performRestore(null)
            registry.currentState = Lifecycle.State.RESUMED
        }

        fun destroy() {
            registry.currentState = Lifecycle.State.DESTROYED
            viewModelStore.clear()
        }
    }

    companion object {
        const val MSG_SHOW = 1
        const val MSG_RESIZE = 2
        const val MSG_INSPECT = 3
        const val MSG_BACK = 4
        const val MSG_SURFACE = 10
        const val MSG_ERROR = 11
        const val MSG_TAPPED = 12

        const val KEY_HOST_TOKEN = "host"
        const val KEY_DISPLAY = "display"
        const val KEY_WIDTH = "w"
        const val KEY_HEIGHT = "h"
        const val KEY_APK = "apk"
        const val KEY_PKG = "pkg"
        const val KEY_DARK = "dark"
        const val KEY_INSPECT = "inspect"
        const val KEY_SURFACE = "surface"
        const val KEY_KIND = "kind"
        const val KEY_ERROR = "error"
        const val KEY_T_KIND = "t_kind"
        const val KEY_T_ID = "t_id"
        const val KEY_T_CLASS = "t_class"
        const val KEY_T_TEXT = "t_text"
        const val KEY_T_COLOR = "t_color"
        const val KEY_T_SIZE = "t_size"
        const val KEY_T_PADDING = "t_padding"

        fun crashFile(ctx: android.content.Context) = File(ctx.filesDir, "preview_crash.txt")
    }
}
