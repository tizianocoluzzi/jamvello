package com.jamvello

import androidx.compose.runtime.Composable

/** iOS asks by itself on the first connection. */
@Composable
actual fun rememberLocalNetworkPermission(): ((Boolean) -> Unit) -> Unit = { onResult -> onResult(true) }
