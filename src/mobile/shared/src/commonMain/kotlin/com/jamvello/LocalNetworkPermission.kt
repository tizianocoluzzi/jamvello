package com.jamvello

import androidx.compose.runtime.Composable

/**
 * Returns a function that asks, where the system requires it, to contact devices on the same network, then calls back
 * with whether it is allowed.
 */
@Composable
expect fun rememberLocalNetworkPermission(): ((Boolean) -> Unit) -> Unit
