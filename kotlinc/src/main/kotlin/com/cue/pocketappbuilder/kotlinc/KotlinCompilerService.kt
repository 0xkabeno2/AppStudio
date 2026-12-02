package com.cue.pocketappbuilder.kotlinc

import android.app.Service
import android.content.Intent
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import com.cue.pocketappbuilder.buildtools.BuildIssue
import com.cue.pocketappbuilder.buildtools.IssueSeverity
import com.cue.pocketappbuilder.buildtools.KotlinCompileResult
import java.io.File

/**
 * Isolated compiler service bound in android:process=":kotlinc" with largeHeap="true".
 * A crash or OOM in this process only fails the current Kotlin build, never the IDE UI process.
 */
class KotlinCompilerService : Service() {

    private lateinit var workerThread: HandlerThread
    private lateinit var messenger: Messenger

    override fun onCreate() {
        super.onCreate()
        workerThread = HandlerThread("kotlinc-worker").apply { start() }
        KotlincRunner.ensureEnvironment(File(filesDir, "kotlinc-home"))
        messenger = Messenger(IncomingHandler(workerThread.looper))
    }

    override fun onBind(intent: Intent?): IBinder = messenger.binder

    override fun onDestroy() {
        if (::workerThread.isInitialized) {
            workerThread.quitSafely()
        }
        super.onDestroy()
    }

    private inner class IncomingHandler(looper: Looper) : Handler(looper) {
        override fun handleMessage(msg: Message) {
            val replyTo = msg.replyTo
            when (msg.what) {
                KotlincIpcContract.MSG_PING -> {
                    val pong = Message.obtain(null, KotlincIpcContract.MSG_PONG)
                    runCatching { replyTo?.send(pong) }
                }

                KotlincIpcContract.MSG_COMPILE_REQUEST -> {
                    val (requestId, request) = try {
                        KotlincIpcContract.decodeRequest(msg.data)
                    } catch (t: Throwable) {
                        val failResult = KotlinCompileResult(
                            ok = false,
                            issues = listOf(
                                BuildIssue(
                                    file = "kotlin",
                                    line = 1,
                                    col = 1,
                                    severity = IssueSeverity.ERROR,
                                    message = "Invalid kotlinc IPC request: ${t.message ?: t.javaClass.simpleName}",
                                ),
                            ),
                        )
                        val resp = Message.obtain(null, KotlincIpcContract.MSG_COMPILE_RESPONSE).apply {
                            data = KotlincIpcContract.encodeResponse("", failResult)
                        }
                        runCatching { replyTo?.send(resp) }
                        return
                    }

                    val homeDir = File(filesDir, "kotlinc-home")
                    val result = try {
                        KotlincRunner.compile(request, homeDir)
                    } catch (t: Throwable) {
                        val isOom = t is OutOfMemoryError
                        KotlinCompileResult(
                            ok = false,
                            issues = listOf(
                                BuildIssue(
                                    file = "kotlin",
                                    line = 1,
                                    col = 1,
                                    severity = IssueSeverity.ERROR,
                                    message = if (isOom) {
                                        "Kotlin compiler ran out of memory in :kotlinc process."
                                    } else {
                                        "Kotlin compiler crashed (${t.javaClass.simpleName}): ${t.message ?: "unknown error"}"
                                    },
                                ),
                            ),
                            logs = listOf("FATAL in :kotlinc: ${t.stackTraceToString().take(800)}"),
                        )
                    }

                    val resp = Message.obtain(null, KotlincIpcContract.MSG_COMPILE_RESPONSE).apply {
                        data = KotlincIpcContract.encodeResponse(requestId, result)
                    }
                    runCatching { replyTo?.send(resp) }
                }

                else -> super.handleMessage(msg)
            }
        }
    }
}
