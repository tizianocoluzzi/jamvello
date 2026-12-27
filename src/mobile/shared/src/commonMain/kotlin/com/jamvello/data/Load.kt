package com.jamvello.data

import com.jamvello.data.remote.ApiException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** Something that has to be fetched before it can be shown. */
sealed interface Load<out T> {
    data object Loading : Load<Nothing>
    data class Failed(val message: String) : Load<Nothing>

    /** [refreshError] is set when [value] is old because the last refresh failed. */
    data class Ready<T>(val value: T, val refreshError: String? = null) : Load<T>
}

val <T> Load<T>.valueOrNull: T? get() = (this as? Load.Ready)?.value

inline fun <T, R> Load<T>.map(transform: (T) -> R): Load<R> = when (this) {
    Load.Loading -> Load.Loading
    is Load.Failed -> this
    is Load.Ready -> Load.Ready(transform(value), refreshError)
}

/** Runs [fetch] on demand and keeps the last good result when a refresh fails. */
class Refreshable<T>(private val fetch: suspend () -> T) {
    private val _state = MutableStateFlow<Load<T>>(Load.Loading)
    val state: StateFlow<Load<T>> = _state.asStateFlow()

    suspend fun refresh() {
        _state.update { if (it is Load.Failed) Load.Loading else it }
        try {
            _state.value = Load.Ready(fetch())
        } catch (e: ApiException) {
            _state.update {
                if (it is Load.Ready) it.copy(refreshError = e.userMessage) else Load.Failed(e.userMessage)
            }
        }
    }
}
