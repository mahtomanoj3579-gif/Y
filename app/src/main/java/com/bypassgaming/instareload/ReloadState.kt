package com.bypassgaming.instareload

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class ReloadStatus(
    val running: Boolean = false,
    val count: Int = 0,
    val secondsLeft: Int = 0
)

/** Shared between AutoReloadService (writer) and MainActivity (reader). */
object ReloadState {
    private val _status = MutableStateFlow(ReloadStatus())
    val status: StateFlow<ReloadStatus> = _status.asStateFlow()

    fun set(newStatus: ReloadStatus) {
        _status.value = newStatus
    }
}
