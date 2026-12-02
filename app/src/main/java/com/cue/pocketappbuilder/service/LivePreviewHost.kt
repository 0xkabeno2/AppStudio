package com.cue.pocketappbuilder.service

import android.content.Context
import android.content.res.AssetManager
import android.content.res.Resources
import android.view.View
import dalvik.system.DexClassLoader
import java.io.File

/**
 * Live preview of a freshly built (not installed) APK, for the live Starter page (requirement E).
 *
 * Approach: load the built APK's dex with DexClassLoader and its resources with a private AssetManager,
 * then ask a generated entry class for a root View. Generated apps get a tiny class
 * `<pkg>.PocketPreviewEntry` with `fun createView(context: Context): View` (template change, see VPS_TASKS.md).
 * Runs in the studio process for now; VPS agent should move it to an isolated `:preview` process
 * (android:process=":preview") so a crashing preview can't take the Studio down.
 *
 * NOT built or device-tested. Unverified skeleton for the VPS agent to finish.
 */
class LivePreviewHost(private val host: Context, private val slot: String = "preview_dex") {

    data class Loaded(val view: View?, val error: String?)

    fun load(apk: File, packageName: String): Loaded = try {
        val optDir = File(host.codeCacheDir, slot).apply { mkdirs() }
        // Android 14+: dynamically loaded dex files must be read-only.
        optDir.listFiles()?.filter { it.name.startsWith("preview-") }?.forEach { it.setWritable(true); it.delete() }
        val copy = File(optDir, "preview-${System.nanoTime()}.apk")
        apk.copyTo(copy, overwrite = true)
        copy.setReadOnly()
        val loader = DexClassLoader(copy.absolutePath, optDir.absolutePath, null, host.classLoader)
        val previewContext = PreviewContext(host, previewResources(copy), loader)
        val entry = loader.loadClass("$packageName.PocketPreviewEntry")
        val instance = entry.getDeclaredConstructor().newInstance()
        val view = entry.getMethod("createView", Context::class.java).invoke(instance, previewContext) as View
        Loaded(view, null)
    } catch (t: Throwable) {
        Loaded(null, t.cause?.message ?: t.message ?: t.javaClass.simpleName)
    }

    @Suppress("DEPRECATION")
    private fun previewResources(apk: File): Resources {
        // TODO(VPS): on API 30+ prefer ResourcesLoader/ResourcesProvider.loadFromApk.
        val am = AssetManager::class.java.getDeclaredConstructor().newInstance()
        AssetManager::class.java.getMethod("addAssetPath", String::class.java).invoke(am, apk.absolutePath)
        return Resources(am, host.resources.displayMetrics, host.resources.configuration)
    }

    private class PreviewContext(
        base: Context,
        private val res: Resources,
        private val loader: ClassLoader,
    ) : android.content.ContextWrapper(base) {
        override fun getResources(): Resources = res
        override fun getAssets(): AssetManager = res.assets
        override fun getClassLoader(): ClassLoader = loader
    }
}
