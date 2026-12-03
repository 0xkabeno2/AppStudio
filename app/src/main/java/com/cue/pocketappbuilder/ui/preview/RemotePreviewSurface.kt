package com.cue.pocketappbuilder.ui.preview

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.view.SurfaceControlViewHost
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.cue.pocketappbuilder.service.LivePreviewHost
import com.cue.pocketappbuilder.service.RemotePreviewService
import java.io.File

/**
 * Shows the built app running. API 30+: in the `:preview` process through SurfaceControlViewHost, so a crash in the
 * app never closes the Studio ([onCrash] gets the stack). Below 30: in-process fallback. Not device-tested.
 */
@Composable
fun RemotePreviewSurface(
    apkPath: String,
    pkg: String,
    tick: Long,
    dark: Boolean,
    inspect: Boolean,
    onTapped: (TappedElement) -> Unit,
    onCrash: (String) -> Unit,
    modifier: Modifier = Modifier,
    backSignal: Long = 0,
) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
        InProcessPreview(apkPath, pkg, tick, dark, modifier)
        return
    }
    val context = LocalContext.current
    val tapped by rememberUpdatedState(onTapped)
    val crashed by rememberUpdatedState(onCrash)
    val client = remember { PreviewClient(context.applicationContext, { tapped(it) }, { crashed(it) }) }
    DisposableEffect(client) {
        client.bind()
        onDispose { client.unbind() }
    }
    LaunchedEffect(apkPath, pkg, tick, dark) { client.show(apkPath, pkg, dark, inspect) }
    LaunchedEffect(inspect) { client.setInspect(inspect) }
    LaunchedEffect(backSignal) { if (backSignal > 0) client.back() }
    AndroidView(
        factory = { ctx -> SurfaceView(ctx).also { client.attach(it) } },
        modifier = modifier.fillMaxSize(),
    )
}

@RequiresApi(Build.VERSION_CODES.R)
private class PreviewClient(
    private val context: Context,
    private val onTapped: (TappedElement) -> Unit,
    private val onCrash: (String) -> Unit,
) : ServiceConnection, SurfaceHolder.Callback {
    private var service: Messenger? = null
    private var surface: SurfaceView? = null
    private var pending: Bundle? = null
    private var lastShow: Bundle? = null
    private var inspect = false
    private var bound = false

    private val incoming = Messenger(object : Handler(Looper.getMainLooper()) {
        override fun handleMessage(msg: Message) {
            when (msg.what) {
                RemotePreviewService.MSG_SURFACE -> {
                    @Suppress("DEPRECATION")
                    val pkg = msg.data.getParcelable<SurfaceControlViewHost.SurfacePackage>(RemotePreviewService.KEY_SURFACE)
                    if (pkg != null) surface?.setChildSurfacePackage(pkg)
                }
                RemotePreviewService.MSG_TAPPED -> onTapped(TappedElement.from(msg.data))
                RemotePreviewService.MSG_ERROR -> msg.data.getString(RemotePreviewService.KEY_ERROR)?.let(onCrash)
            }
        }
    })

    fun bind() {
        if (bound) return
        bound = context.bindService(Intent(context, RemotePreviewService::class.java), this, Context.BIND_AUTO_CREATE)
    }

    fun unbind() {
        if (bound) runCatching { context.unbindService(this) }
        bound = false
        service = null
    }

    fun attach(view: SurfaceView) {
        surface = view
        view.holder.addCallback(this)
    }

    fun show(apk: String, pkg: String, dark: Boolean, inspectOn: Boolean) {
        inspect = inspectOn
        pending = Bundle().apply {
            putString(RemotePreviewService.KEY_APK, apk)
            putString(RemotePreviewService.KEY_PKG, pkg)
            putBoolean(RemotePreviewService.KEY_DARK, dark)
        }
        flush()
    }

    fun setInspect(on: Boolean) {
        inspect = on
        send(Message.obtain(null, RemotePreviewService.MSG_INSPECT, if (on) 1 else 0, 0))
    }

    fun back() = send(Message.obtain(null, RemotePreviewService.MSG_BACK))

    private fun flush() {
        val sv = surface ?: return
        val s = service ?: return
        val req = pending ?: return
        val token = sv.hostToken ?: return
        if (sv.width == 0 || sv.height == 0) return
        val data = Bundle(req).apply {
            putBinder(RemotePreviewService.KEY_HOST_TOKEN, token)
            putInt(RemotePreviewService.KEY_DISPLAY, sv.display?.displayId ?: 0)
            putInt(RemotePreviewService.KEY_WIDTH, sv.width)
            putInt(RemotePreviewService.KEY_HEIGHT, sv.height)
            putBoolean(RemotePreviewService.KEY_INSPECT, inspect)
        }
        lastShow = req
        pending = null
        runCatching { s.send(Message.obtain(null, RemotePreviewService.MSG_SHOW).apply { this.data = data; replyTo = incoming }) }
    }

    private fun send(msg: Message) {
        msg.replyTo = incoming
        runCatching { service?.send(msg) }
    }

    override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
        service = Messenger(binder)
        if (pending == null) pending = lastShow
        flush()
    }

    override fun onServiceDisconnected(name: ComponentName?) {
        service = null
        val stack = runCatching { RemotePreviewService.crashFile(context).readText() }.getOrNull()
        onCrash(stack?.takeIf { it.isNotBlank() } ?: "The preview stopped unexpectedly.")
        // BIND_AUTO_CREATE restarts the service; the next show() reloads once the user taps Reload.
        lastShow = null
    }

    override fun surfaceCreated(holder: SurfaceHolder) = flush()

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
        if (pending == null && lastShow != null) {
            send(Message.obtain(null, RemotePreviewService.MSG_RESIZE, width, height))
        } else flush()
    }

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        if (pending == null) pending = lastShow
    }
}

@Composable
private fun InProcessPreview(apkPath: String, pkg: String, tick: Long, dark: Boolean, modifier: Modifier) {
    val context = LocalContext.current
    val loaded = remember(apkPath, pkg, tick, dark) { LivePreviewHost(context).load(File(apkPath), pkg, dark) }
    val view = loaded.view
    if (view == null) {
        Box(modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            Text("Preview unavailable: ${loaded.error ?: "unknown error"}", textAlign = TextAlign.Center)
        }
        return
    }
    key(view) {
        AndroidView(
            factory = { ctx ->
                FrameLayout(ctx).apply {
                    (view.parent as? ViewGroup)?.removeView(view)
                    addView(view, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
                }
            },
            modifier = modifier.fillMaxSize(),
        )
    }
}
