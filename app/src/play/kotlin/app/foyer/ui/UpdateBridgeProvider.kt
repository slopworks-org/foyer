package app.foyer.ui

import androidx.compose.runtime.Composable

@Composable
internal fun WithUpdateBridge(
    onChoice: (Boolean) -> Unit,
    content: @Composable (UpdateBridge?) -> Unit,
) {
    content(null)
}
