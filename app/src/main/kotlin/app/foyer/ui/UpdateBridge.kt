package app.foyer.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

internal interface UpdateBridge {
    val pageTitle: String

    @Composable
    fun ConsentBanner(modifier: Modifier)

    @Composable
    fun PreferenceRow(enabled: Boolean, onOpen: () -> Unit)

    @Composable
    fun SubpageContent(enabled: Boolean, modifier: Modifier)
}
