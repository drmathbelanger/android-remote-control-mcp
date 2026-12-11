package com.danielealbano.androidremotecontrolmcp.ui.viewmodels

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.danielealbano.androidremotecontrolmcp.data.repository.UnlockPinStore
import com.danielealbano.androidremotecontrolmcp.di.IoDispatcher
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Backs the Unlock PIN settings screen: whether a PIN is stored, storing the typed one and removing it. The typed
 * PIN is held only in the screen's field and in the array handed to [UnlockPinStore.setPin], wiped right after.
 */
@HiltViewModel
class UnlockPinViewModel
    @Inject
    constructor(
        private val unlockPinStore: UnlockPinStore,
        @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    ) : ViewModel() {
        /** Whether a PIN is stored. */
        val configured: StateFlow<Boolean> =
            unlockPinStore.configured.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), false)

        private val _saveFailed = MutableStateFlow(false)

        /** Whether the last attempt to store a PIN failed. */
        val saveFailed: StateFlow<Boolean> = _saveFailed.asStateFlow()

        /** Stores [pin] (validated by the screen with [isValidPin]); [saveFailed] tells whether it was refused. */
        fun save(pin: String) {
            val digits = pin.toCharArray()
            viewModelScope.launch(ioDispatcher) {
                try {
                    _saveFailed.value = unlockPinStore.setPin(digits).isFailure
                } finally {
                    digits.fill('\u0000')
                }
            }
        }

        /** Removes the stored PIN. */
        fun clear() {
            viewModelScope.launch(ioDispatcher) { unlockPinStore.clearPin() }
        }

        /** Whether [pin] is 4 to 16 digits. */
        fun isValidPin(pin: String): Boolean = UnlockPinStore.isValidPin(pin.toCharArray())

        private companion object {
            const val STOP_TIMEOUT_MS = 5_000L
        }
    }
