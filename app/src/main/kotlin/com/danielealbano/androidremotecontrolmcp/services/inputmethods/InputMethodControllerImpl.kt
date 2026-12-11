package com.danielealbano.androidremotecontrolmcp.services.inputmethods

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.os.Build
import android.provider.Settings
import android.view.inputmethod.InputMethodInfo
import android.view.inputmethod.InputMethodManager
import com.danielealbano.androidremotecontrolmcp.services.accessibility.AccessibilityServiceProvider
import com.danielealbano.androidremotecontrolmcp.utils.Logger
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject

class InputMethodControllerImpl
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
        private val accessibilityServiceProvider: AccessibilityServiceProvider,
    ) : InputMethodController {
        private val manager: InputMethodManager?
            get() = context.getSystemService(InputMethodManager::class.java)

        override fun list(): List<InputMethodEntry> {
            val imm = manager ?: return emptyList()
            val enabled = imm.enabledInputMethodList.map { it.id }.toSet()
            val current = currentId()
            return imm.inputMethodList.map { info -> entryOf(info, info.id in enabled, info.id == current) }
        }

        override fun currentId(): String? {
            val reported =
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    manager?.currentInputMethodInfo?.id
                } else {
                    null
                }
            return reported ?: Settings.Secure.getString(context.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)
        }

        override fun switchWithAccessibility(id: String): Boolean {
            val service = accessibilityServiceProvider.getContext() as? AccessibilityService ?: return false
            return service.softKeyboardController.switchToInputMethod(id)
        }

        override suspend fun showPicker(): Boolean {
            val outcome = InputMethodPickerSignal.begin()
            val intent =
                Intent(context, InputMethodPickerActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
            val started =
                runCatching { context.startActivity(intent) }
                    .onFailure { Logger.w(TAG, "The keyboard picker screen did not start", it) }
                    .isSuccess
            if (!started) {
                InputMethodPickerSignal.report(false)
                return false
            }
            return withTimeoutOrNull(PICKER_TIMEOUT_MS) { outcome.await() } ?: false
        }

        private fun entryOf(
            info: InputMethodInfo,
            enabled: Boolean,
            current: Boolean,
        ): InputMethodEntry =
            InputMethodEntry(
                id = info.id,
                packageName = info.packageName,
                label = info.loadLabel(context.packageManager).toString(),
                enabled = enabled,
                current = current,
                system = info.serviceInfo.applicationInfo.flags and ApplicationInfo.FLAG_SYSTEM != 0,
            )

        companion object {
            private const val TAG = "MCP:InputMethods"

            /** How long the picker screen has to start and show Android's keyboard picker. */
            const val PICKER_TIMEOUT_MS = 5_000L
        }
    }
