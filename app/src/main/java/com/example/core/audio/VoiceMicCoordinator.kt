package com.example.core.audio

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class MicOwner {
    NONE,
    MAIN_APP,
    FLOATING_OVERLAY,
}

/**
 * Coordinates exclusive microphone & Vosk native model ownership between
 * MainActivity/JarvisViewModel and OnyxFloatingOverlayService so both never
 * fight over AudioRecord or double-load the offline speech model into RAM.
 */
object VoiceMicCoordinator {
    private val _owner = MutableStateFlow(MicOwner.NONE)
    val owner: StateFlow<MicOwner> = _owner.asStateFlow()

    fun claim(newOwner: MicOwner) {
        _owner.value = newOwner
    }

    fun release(releasingOwner: MicOwner) {
        if (_owner.value == releasingOwner) {
            _owner.value = MicOwner.NONE
        }
    }
}
