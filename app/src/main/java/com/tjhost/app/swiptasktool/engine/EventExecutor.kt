package com.tjhost.app.swiptasktool.engine

import android.app.ActivityManager
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import com.tjhost.app.swiptasktool.R
import com.tjhost.app.swiptasktool.data.model.ActionStep
import com.tjhost.app.swiptasktool.data.model.StepType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

object EventExecutor {

    suspend fun executeSequence(
        context: Context,
        packageName: String,
        steps: List<ActionStep>,
        onSnackbarMessage: ((String) -> Unit)? = null
    ) {
        for (step in steps) {
            when (step.type) {
                StepType.DELAY -> {
                    val timeToDelay = if (step.delayMs > 0) step.delayMs else 1000L
                    delay(timeToDelay)
                }

                StepType.TOAST -> {
                    val msg = step.message.ifEmpty { context.getString(R.string.default_toast_msg) }
                    withContext(Dispatchers.Main) {
                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                    }
                }

                StepType.SNACKBAR -> {
                    val msg = step.message.ifEmpty { context.getString(R.string.default_snackbar_msg) }
                    withContext(Dispatchers.Main) {
                        if (onSnackbarMessage != null) {
                            onSnackbarMessage(msg)
                        } else {
                            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                        }
                    }
                }

                StepType.FORCE_STOP -> {
                    forceStopPackage(context, packageName)
                }
            }
        }
    }

    fun executeSequenceBlocking(
        context: Context,
        packageName: String,
        steps: List<ActionStep>
    ) {
        for (step in steps) {
            when (step.type) {
                StepType.DELAY -> {
                    val timeToDelay = if (step.delayMs > 0) step.delayMs else 1000L
                    try {
                        Thread.sleep(timeToDelay)
                    } catch (e: InterruptedException) {
                        e.printStackTrace()
                    }
                }

                StepType.TOAST -> {
                    val msg = step.message.ifEmpty { context.getString(R.string.default_toast_msg) }
                    Handler(Looper.getMainLooper()).post {
                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                    }
                }

                StepType.SNACKBAR -> {
                    val msg = step.message.ifEmpty { context.getString(R.string.default_snackbar_msg) }
                    Handler(Looper.getMainLooper()).post {
                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                    }
                }

                StepType.FORCE_STOP -> {
                    forceStopPackage(context, packageName)
                }
            }
        }
    }

    private fun forceStopPackage(context: Context, packageName: String) {
        try {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            am?.killBackgroundProcesses(packageName)

            try {
                val method = am?.javaClass?.getMethod("forceStopPackage", String::class.java)
                method?.isAccessible = true
                method?.invoke(am, packageName)
            } catch (e: Exception) {
                // Fallback shell command if permitted
                try {
                    Runtime.getRuntime().exec("am force-stop $packageName")
                } catch (ignored: Exception) {
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }
}
