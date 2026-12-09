package app.foyer.ui

import android.app.WallpaperColors
import android.app.WallpaperManager
import android.os.Handler
import android.os.Looper
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import app.foyer.data.Icon
import kotlinx.coroutines.delay
import java.util.Calendar

/** How text drawn straight on the wallpaper should look. */
@Immutable
data class OnWallpaper(val darkText: Boolean) {
    val text: Color get() = if (darkText) Color(0xFF1F1F1F) else Color.White
}

/**
 * Material 3 Expressive motion physics tokens.
 * Spatial springs allow gentle overshoot for movement, size, and shape;
 * effects springs are critically damped (zero overshoot) for color and opacity.
 */
@Immutable
class FoyerMotion(
    private val defaultSpatialDamping: Float = 0.8f,
    private val defaultSpatialStiffness: Float = 380f,
    private val fastSpatialDamping: Float = 0.6f,
    private val fastSpatialStiffness: Float = 800f,
    private val slowSpatialDamping: Float = 0.8f,
    private val slowSpatialStiffness: Float = 200f,
    private val defaultEffectsStiffness: Float = 1600f,
    private val fastEffectsStiffness: Float = 3800f,
    private val slowEffectsStiffness: Float = 800f,
) {
    fun <T> defaultSpatialSpec(): FiniteAnimationSpec<T> = spring(defaultSpatialDamping, defaultSpatialStiffness)
    fun <T> fastSpatialSpec(): FiniteAnimationSpec<T> = spring(fastSpatialDamping, fastSpatialStiffness)
    fun <T> slowSpatialSpec(): FiniteAnimationSpec<T> = spring(slowSpatialDamping, slowSpatialStiffness)
    fun <T> defaultEffectsSpec(): FiniteAnimationSpec<T> = spring(1f, defaultEffectsStiffness)
    fun <T> fastEffectsSpec(): FiniteAnimationSpec<T> = spring(1f, fastEffectsStiffness)
    fun <T> slowEffectsSpec(): FiniteAnimationSpec<T> = spring(1f, slowEffectsStiffness)

    companion object {
        val Expressive = FoyerMotion()
    }
}

val LocalOnWallpaper = staticCompositionLocalOf { OnWallpaper(darkText = false) }
val LocalThemedIcons = staticCompositionLocalOf { false }
val LocalFoyerMotion = staticCompositionLocalOf { FoyerMotion.Expressive }

@Composable
fun FoyerTheme(themedIcons: Boolean, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val dark = isSystemInDarkTheme()
    val scheme: ColorScheme = if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)

    var darkText by remember { mutableStateOf(false) }
    DisposableEffect(Unit) {
        val wm = WallpaperManager.getInstance(context)
        fun update(colors: WallpaperColors?) {
            darkText = colors != null && colors.colorHints and WallpaperColors.HINT_SUPPORTS_DARK_TEXT != 0
        }
        update(wm.getWallpaperColors(WallpaperManager.FLAG_SYSTEM))
        val listener = WallpaperManager.OnColorsChangedListener { colors, which ->
            if (which and WallpaperManager.FLAG_SYSTEM != 0) update(colors)
        }
        wm.addOnColorsChangedListener(listener, Handler(Looper.getMainLooper()))
        onDispose { wm.removeOnColorsChangedListener(listener) }
    }

    MaterialTheme(colorScheme = scheme) {
        CompositionLocalProvider(
            LocalOnWallpaper provides OnWallpaper(darkText),
            LocalThemedIcons provides themedIcons,
            LocalFoyerMotion provides FoyerMotion.Expressive,
            content = content,
        )
    }
}

@Composable
fun AppIcon(icon: Icon?, size: Dp, modifier: Modifier = Modifier, themed: Boolean = LocalThemedIcons.current) {
    val current = if (icon?.dynamic != null) tickingIcon(icon) else icon
    val mono = current?.mono
    when {
        current == null -> Box(modifier.size(size).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHighest))
        themed && mono != null -> {
            val dark = isSystemInDarkTheme()
            val c = MaterialTheme.colorScheme
            Box(modifier.size(size).clip(CircleShape).background(if (dark) c.surfaceContainerHighest else c.primaryContainer)) {
                Image(
                    bitmap = mono,
                    contentDescription = null,
                    colorFilter = ColorFilter.tint(if (dark) c.primary else c.onPrimaryContainer),
                    filterQuality = FilterQuality.High,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        else -> Image(current.full, contentDescription = null, filterQuality = FilterQuality.High, modifier = modifier.size(size))
    }
}

@Composable
private fun tickingIcon(icon: Icon): Icon {
    val owner = LocalLifecycleOwner.current
    val current by produceState(icon, icon, owner) {
        val dynamic = requireNotNull(icon.dynamic)
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                // Broken or outdated package resources must never take down the launcher.
                value = runCatching { dynamic.at(Calendar.getInstance()) }.getOrDefault(icon)
                delay(dynamic.intervalMillis - System.currentTimeMillis().mod(dynamic.intervalMillis))
            }
        }
    }
    return current
}
