package app.foyer.updates

import android.app.Application
import app.foyer.Graph
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

internal fun startUpdateChecks(app: Application, graph: Graph) {
    graph.scope.launch {
        graph.layout.layout.map { it.settings.updateChecks == true }.distinctUntilChanged().collect {
            UpdateWorker.schedule(app, it)
        }
    }
}
