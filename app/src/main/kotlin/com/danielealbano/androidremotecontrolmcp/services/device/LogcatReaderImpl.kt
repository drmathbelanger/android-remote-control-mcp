package com.danielealbano.androidremotecontrolmcp.services.device

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import com.danielealbano.androidremotecontrolmcp.di.IoDispatcher
import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject

private const val LOGCAT = "/system/bin/logcat"
private const val DUMP_TIMEOUT_MS = 15_000L
private const val DUMP_TIMEOUT_SECONDS = DUMP_TIMEOUT_MS / 1_000

/**
 * [LogcatReader] running `/system/bin/logcat` directly (no shell, the arguments as the process's argv), reading its
 * output as it comes and keeping only the newest lines, and stopping it after [DUMP_TIMEOUT_MS].
 */
class LogcatReaderImpl
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    ) : LogcatReader {
        override val packageName: String get() = context.packageName

        override fun hasReadLogs(): Boolean =
            context.checkSelfPermission(Manifest.permission.READ_LOGS) == PackageManager.PERMISSION_GRANTED

        override fun uidOf(packageName: String): Int? =
            try {
                context.packageManager.getPackageUid(packageName, 0)
            } catch (_: PackageManager.NameNotFoundException) {
                null
            }

        override suspend fun dump(
            args: List<String>,
            maxLines: Int,
            maxBytes: Int,
        ): LogTail =
            withContext(ioDispatcher) {
                val process = start(args)
                try {
                    process.outputStream.close()
                    readWithDeadline(process, maxLines, maxBytes)
                } finally {
                    process.destroyForcibly()
                }
            }

        private suspend fun readWithDeadline(
            process: Process,
            maxLines: Int,
            maxBytes: Int,
        ): LogTail {
            val timedOut = AtomicBoolean(false)
            val tail =
                coroutineScope {
                    val watchdog =
                        launch {
                            delay(DUMP_TIMEOUT_MS)
                            timedOut.set(true)
                            process.destroyForcibly()
                        }
                    val read = runInterruptible { readTail(process, maxLines, maxBytes) }
                    watchdog.cancel()
                    read
                }
            if (timedOut.get()) {
                throw McpToolException.ActionFailed(
                    "logcat did not end within $DUMP_TIMEOUT_SECONDS seconds: narrow the filters",
                )
            }
            return tail
        }

        private fun readTail(
            process: Process,
            maxLines: Int,
            maxBytes: Int,
        ): LogTail = process.inputStream.bufferedReader().useLines { LogTails.of(it, maxLines, maxBytes) }

        private fun start(args: List<String>): Process =
            try {
                ProcessBuilder(listOf(LOGCAT) + args).redirectErrorStream(true).start()
            } catch (e: IOException) {
                throw McpToolException.ActionFailed("logcat could not start: ${e.message}", e)
            }
    }
