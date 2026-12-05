package app.foyer.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import app.foyer.R

@Composable
internal fun WithUpdateBridge(
    onChoice: (Boolean) -> Unit,
    content: @Composable (UpdateBridge?) -> Unit,
) {
    UpdateSettings(onChoice = onChoice) { state, actions ->
        val pageTitle = stringResource(R.string.updates_title)
        val bridge = object : UpdateBridge {
            override val pageTitle: String = pageTitle

            @Composable
            override fun ConsentBanner(modifier: Modifier) {
                UpdateConsentBanner(actions.choose, modifier)
            }

            @Composable
            override fun PreferenceRow(enabled: Boolean, onOpen: () -> Unit) {
                UpdatePreference(enabled, onOpen, actions.choose)
            }

            @Composable
            override fun SubpageContent(enabled: Boolean, modifier: Modifier) {
                UpdateSettingsContent(
                    enabled = enabled,
                    state = state,
                    onChoice = actions.choose,
                    onCheck = actions.check,
                    onUpdate = actions.download,
                    onNotifications = actions.notifications,
                    modifier = modifier,
                )
            }
        }
        content(bridge)
    }
}
