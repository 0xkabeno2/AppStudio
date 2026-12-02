package com.cue.pocketappbuilder.kotlinc

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Message
import android.os.Messenger
import com.cue.pocketappbuilder.buildtools.BuildIssue
import com.cue.pocketappbuilder.buildtools.IssueSeverity
import com.cue.pocketappbuilder.buildtools.KotlinCompileRequest
import com.cue.pocketappbuilder.buildtools.KotlinCompileResult
import com.cue.pocketappbuilder.buildtools.KotlinCompilerHook
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Client-side KotlinCompilerHook communicating with KotlinCompilerService (:kotlinc process)
 * over Android Messenger IPC. Keeps the compiler service warmly bound across builds for speed.
 */
class ServiceKotlinCompilerHook(
    context: Context,
    private val compileTimeoutMs: Long = 180_000L,
) : KotlinCompilerHook {

    private val appContext = context.applicationContext
    private val mutex = Mutex()
    private val pendingReplies = ConcurrentHashMap<String, CompletableDeferred<KotlinCompileResult>>()

    @Volatile
    private var serviceMessenger: Messenger? = null

    @Volatile
    private var bound = false

    @Volatile
    private var connectDeferred: CompletableDeferred<Messenger>? = null

    private val replyThread = HandlerThread("kotlinc-ipc-reply").apply { start() }
    private val replyMessenger = Messenger(
        Handler(replyThread.looper) { msg ->
            if (msg.what == KotlincIpcContract.MSG_COMPILE_RESPONSE) {
                val (requestId, result) = KotlincIpcContract.decodeResponse(msg.data)
                pendingReplies.remove(requestId)?.complete(result)
                true
            } else {
                false
            }
        },
    )

    private val deathRecipient = IBinder.DeathRecipient {
        handleRemoteDeath("Kotlin compiler service (:kotlinc) terminated unexpectedly")
    }

    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            if (service == null) {
                connectDeferred?.completeExceptionally(IllegalStateException("Null IBinder from KotlinCompilerService"))
                return
            }
            runCatching { service.linkToDeath(deathRecipient, 0) }
            val messenger = Messenger(service)
            serviceMessenger = messenger
            connectDeferred?.complete(messenger)
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            handleRemoteDeath("Kotlin compiler service (:kotlinc) disconnected during compilation")
        }

        override fun onBindingDied(name: ComponentName?) {
            handleRemoteDeath("Kotlin compiler service (:kotlinc) binding died")
        }
    }

    private fun handleRemoteDeath(reason: String) {
        serviceMessenger = null
        bound = false
        connectDeferred?.completeExceptionally(IllegalStateException(reason))
        connectDeferred = null
        val failure = KotlinCompileResult(
            ok = false,
            issues = listOf(
                BuildIssue(
                    file = "kotlin",
                    line = 1,
                    col = 1,
                    severity = IssueSeverity.ERROR,
                    message = reason,
                ),
            ),
            logs = listOf(reason),
        )
        pendingReplies.keys.toList().forEach { id ->
            pendingReplies.remove(id)?.complete(failure)
        }
    }

    private suspend fun ensureConnected(onLog: (String) -> Unit): Messenger {
        serviceMessenger?.takeIf { it.binder.isBinderAlive }?.let { return it }

        val deferred = CompletableDeferred<Messenger>()
        connectDeferred = deferred
        val intent = Intent(appContext, KotlinCompilerService::class.java)
        val ok = appContext.bindService(intent, serviceConnection, Context.BIND_AUTO_CREATE)
        if (!ok) {
            connectDeferred = null
            error("Unable to bind KotlinCompilerService (:kotlinc)")
        }
        bound = true
        onLog("kotlinc: connecting to :kotlinc compiler process...")
        return withTimeout(15_000L) {
            deferred.await()
        }
    }

    override suspend fun compileKotlin(
        request: KotlinCompileRequest,
        onLog: (String) -> Unit,
    ): KotlinCompileResult = mutex.withLock {
        val requestId = UUID.randomUUID().toString()
        val deferred = CompletableDeferred<KotlinCompileResult>()
        pendingReplies[requestId] = deferred

        return@withLock try {
            val remote = ensureConnected(onLog)
            val msg = Message.obtain(null, KotlincIpcContract.MSG_COMPILE_REQUEST).apply {
                data = KotlincIpcContract.encodeRequest(requestId, request)
                replyTo = replyMessenger
            }
            remote.send(msg)
            val result = withTimeout(compileTimeoutMs) {
                deferred.await()
            }
            result.logs.forEach(onLog)
            result
        } catch (t: Throwable) {
            pendingReplies.remove(requestId)
            val msg = t.message ?: t.javaClass.simpleName
            onLog("kotlinc IPC error: $msg")
            KotlinCompileResult(
                ok = false,
                issues = listOf(
                    BuildIssue(
                        file = "kotlin",
                        line = 1,
                        col = 1,
                        severity = IssueSeverity.ERROR,
                        message = "Kotlin compilation failed: $msg",
                    ),
                ),
                logs = listOf("kotlinc IPC error: $msg"),
            )
        }
    }

    fun release() {
        if (bound) {
            runCatching { appContext.unbindService(serviceConnection) }
            bound = false
        }
        serviceMessenger = null
        replyThread.quitSafely()
    }
}
