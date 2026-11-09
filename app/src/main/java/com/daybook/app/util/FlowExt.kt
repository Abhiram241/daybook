package com.daybook.app.util

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.stateIn

/**
 * `stateIn` with a terminal `.catch`: an upstream failure (Room, DataStore, a mapper) used to
 * propagate into viewModelScope and crash the process. Now it is recorded and the StateFlow keeps
 * its last value. CancellationException is never swallowed by `catch`.
 */
fun <T> Flow<T>.stateInSafe(
    scope: CoroutineScope,
    started: SharingStarted,
    initialValue: T
): StateFlow<T> = catch { recordUnhandledException(it) }.stateIn(scope, started, initialValue)
