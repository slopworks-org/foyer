package app.foyer.updates

import android.content.Context

internal fun Context.installedVersion(): String =
    packageManager.getPackageInfo(packageName, 0).versionName ?: "0.0.0"
