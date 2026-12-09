package app.foyer.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.foyer.R
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

internal sealed interface EnterWebSearchBannerState {
    data object Hidden : EnterWebSearchBannerState
    data object Prompt : EnterWebSearchBannerState
    data class Confirmed(val enabled: Boolean) : EnterWebSearchBannerState
}

internal fun resolveEnterWebSearchBannerState(
    query: String,
    hasHits: Boolean,
    enterWebSearch: Boolean?,
    choiceFeedback: Boolean?,
    promptReady: Boolean = true,
): EnterWebSearchBannerState = when {
    query.isBlank() || hasHits -> EnterWebSearchBannerState.Hidden
    enterWebSearch == null -> if (promptReady) EnterWebSearchBannerState.Prompt else EnterWebSearchBannerState.Hidden
    choiceFeedback != null -> EnterWebSearchBannerState.Confirmed(enabled = choiceFeedback)
    else -> EnterWebSearchBannerState.Hidden
}

@Composable
internal fun EnterWebSearchBanner(
    state: EnterWebSearchBannerState,
    nudgeTick: Int,
    onEnable: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val motion = LocalFoyerMotion.current
    val visible = state != EnterWebSearchBannerState.Hidden
    var lastVisibleState by remember {
        mutableStateOf<EnterWebSearchBannerState>(
            if (visible) state else EnterWebSearchBannerState.Prompt,
        )
    }
    val activeState = if (visible) state else lastVisibleState
    SideEffect {
        if (visible) {
            lastVisibleState = state
        }
    }

    val visibleState = remember { MutableTransitionState(false) }
    visibleState.targetState = visible

    AnimatedVisibility(
        visibleState = visibleState,
        enter = fadeIn(motion.fastEffectsSpec()) +
            scaleIn(
                animationSpec = motion.defaultSpatialSpec(),
                initialScale = 0.90f,
                transformOrigin = TransformOrigin(0.5f, 1f),
            ) +
            expandVertically(
                animationSpec = motion.defaultSpatialSpec(),
                expandFrom = Alignment.Bottom,
                clip = true,
            ),
        exit = fadeOut(motion.fastEffectsSpec()) +
            scaleOut(
                animationSpec = motion.fastSpatialSpec(),
                targetScale = 0.90f,
                transformOrigin = TransformOrigin(0.5f, 1f),
            ) +
            shrinkVertically(
                animationSpec = motion.defaultSpatialSpec(),
                shrinkTowards = Alignment.Bottom,
                clip = true,
            ),
        label = "enter_web_banner_visibility",
        modifier = modifier.fillMaxWidth(),
    ) {
        MorphingEnterWebSearchCard(
            state = activeState,
            interactive = state is EnterWebSearchBannerState.Prompt,
            nudgeTick = nudgeTick,
            onEnable = onEnable,
            onDismiss = onDismiss,
        )
    }
}

@Composable
private fun MorphingEnterWebSearchCard(
    state: EnterWebSearchBannerState,
    interactive: Boolean,
    nudgeTick: Int,
    onEnable: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val motion = LocalFoyerMotion.current
    val density = LocalDensity.current

    val isPrompt = state is EnterWebSearchBannerState.Prompt
    val confirmedEnabled = (state as? EnterWebSearchBannerState.Confirmed)?.enabled == true

    var handledNudge by remember { mutableIntStateOf(0) }
    val nudgeScale = remember { Animatable(1f) }
    val nudgeOffsetY = remember { Animatable(0f) }
    LaunchedEffect(nudgeTick) {
        if (nudgeTick == handledNudge) return@LaunchedEffect
        handledNudge = nudgeTick
        if (nudgeTick > 0) {
            val hopPx = with(density) { 7.dp.toPx() }
            coroutineScope {
                launch {
                    nudgeScale.animateTo(1.028f, motion.fastSpatialSpec())
                    nudgeScale.animateTo(1f, spring(dampingRatio = 0.52f, stiffness = Spring.StiffnessMedium))
                }
                launch {
                    nudgeOffsetY.animateTo(-hopPx, motion.fastSpatialSpec())
                    nudgeOffsetY.animateTo(0f, spring(dampingRatio = 0.52f, stiffness = Spring.StiffnessMedium))
                }
            }
        } else {
            coroutineScope {
                launch { nudgeScale.animateTo(1f, motion.fastSpatialSpec()) }
                launch { nudgeOffsetY.animateTo(0f, motion.fastSpatialSpec()) }
            }
        }
    }

    val cornerRadius by animateDpAsState(
        targetValue = if (isPrompt) 28.dp else 22.dp,
        animationSpec = motion.defaultSpatialSpec(),
        label = "banner_corner",
    )
    val horizontalPad by animateDpAsState(
        targetValue = if (isPrompt) 20.dp else 16.dp,
        animationSpec = motion.defaultSpatialSpec(),
        label = "banner_hpad",
    )
    val verticalPad by animateDpAsState(
        targetValue = if (isPrompt) 20.dp else 12.dp,
        animationSpec = motion.defaultSpatialSpec(),
        label = "banner_vpad",
    )
    val containerColor by animateColorAsState(
        targetValue = when {
            isPrompt -> colors.surfaceContainerHigh
            confirmedEnabled -> colors.secondaryContainer
            else -> colors.surfaceContainerHighest
        },
        animationSpec = motion.defaultEffectsSpec(),
        label = "banner_container_color",
    )
    val contentColor by animateColorAsState(
        targetValue = if (!isPrompt && confirmedEnabled) colors.onSecondaryContainer else colors.onSurface,
        animationSpec = motion.defaultEffectsSpec(),
        label = "banner_content_color",
    )
    val badgeSize by animateDpAsState(
        targetValue = if (isPrompt) 44.dp else 34.dp,
        animationSpec = motion.defaultSpatialSpec(),
        label = "banner_badge_size",
    )
    val badgeBgColor by animateColorAsState(
        targetValue = when {
            isPrompt -> colors.secondaryContainer
            confirmedEnabled -> colors.onSecondaryContainer.copy(alpha = 0.14f)
            else -> colors.surfaceContainerHigh
        },
        animationSpec = motion.defaultEffectsSpec(),
        label = "banner_badge_bg",
    )
    val badgeIconTint by animateColorAsState(
        targetValue = when {
            isPrompt || confirmedEnabled -> colors.onSecondaryContainer
            else -> colors.onSurfaceVariant
        },
        animationSpec = motion.defaultEffectsSpec(),
        label = "banner_badge_tint",
    )

    val cardTag = if (isPrompt) "enter_web_search_prompt" else "enter_web_search_confirmation"

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
            .graphicsLayer {
                scaleX = nudgeScale.value
                scaleY = nudgeScale.value
                translationY = nudgeOffsetY.value
                transformOrigin = TransformOrigin(0.5f, 1f)
            }
            .testTag(cardTag),
        shape = RoundedCornerShape(cornerRadius),
        color = containerColor,
        contentColor = contentColor,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = horizontalPad, vertical = verticalPad),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(badgeSize)
                        .clip(CircleShape)
                        .background(badgeBgColor),
                    contentAlignment = Alignment.Center,
                ) {
                    AnimatedContent(
                        targetState = state,
                        transitionSpec = {
                            (scaleIn(motion.fastSpatialSpec(), initialScale = 0.4f) +
                                fadeIn(motion.fastEffectsSpec()))
                                .togetherWith(
                                    scaleOut(motion.fastSpatialSpec(), targetScale = 0.4f) +
                                        fadeOut(motion.fastEffectsSpec()),
                                )
                        },
                        contentKey = { target ->
                            when (target) {
                                EnterWebSearchBannerState.Prompt -> "prompt_icon"
                                is EnterWebSearchBannerState.Confirmed -> "confirmed_icon_${target.enabled}"
                                EnterWebSearchBannerState.Hidden -> "hidden_icon"
                            }
                        },
                        label = "banner_icon",
                    ) { target ->
                        when (target) {
                            EnterWebSearchBannerState.Prompt, EnterWebSearchBannerState.Hidden -> Icon(
                                MenuIcons.Public,
                                contentDescription = null,
                                modifier = Modifier.size(22.dp),
                                tint = badgeIconTint,
                            )
                            is EnterWebSearchBannerState.Confirmed -> Icon(
                                if (target.enabled) MenuIcons.Check else MenuIcons.Info,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                                tint = badgeIconTint,
                            )
                        }
                    }
                }

                AnimatedContent(
                    targetState = state,
                    transitionSpec = {
                        (fadeIn(motion.defaultEffectsSpec()) +
                            slideInVertically(motion.defaultSpatialSpec()) { it / 4 })
                            .togetherWith(
                                fadeOut(motion.fastEffectsSpec()) +
                                    slideOutVertically(motion.fastSpatialSpec()) { -it / 4 },
                            )
                            .using(SizeTransform(clip = false) { _, _ -> motion.defaultSpatialSpec() })
                    },
                    contentKey = { target ->
                        when (target) {
                            EnterWebSearchBannerState.Prompt -> "prompt_text"
                            is EnterWebSearchBannerState.Confirmed -> "confirmed_text_${target.enabled}"
                            EnterWebSearchBannerState.Hidden -> "hidden_text"
                        }
                    },
                    label = "banner_copy",
                    modifier = Modifier.weight(1f),
                ) { target ->
                    when (target) {
                        EnterWebSearchBannerState.Prompt, EnterWebSearchBannerState.Hidden -> Column(
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                stringResource(R.string.search_enter_web_prompt_title),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.onSurface,
                            )
                            Text(
                                stringResource(R.string.search_enter_web_prompt_body),
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.onSurfaceVariant,
                            )
                        }
                        is EnterWebSearchBannerState.Confirmed -> Text(
                            stringResource(
                                if (target.enabled) R.string.search_enter_web_enabled_hint
                                else R.string.search_enter_web_disabled_hint,
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = contentColor,
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        )
                    }
                }
            }

            AnimatedVisibility(
                visible = isPrompt,
                enter = fadeIn(motion.defaultEffectsSpec()) +
                    expandVertically(
                        animationSpec = motion.defaultSpatialSpec(),
                        expandFrom = Alignment.Top,
                    ),
                exit = fadeOut(motion.fastEffectsSpec()) +
                    shrinkVertically(
                        animationSpec = motion.defaultSpatialSpec(),
                        shrinkTowards = Alignment.Top,
                    ),
                label = "banner_actions",
            ) {
                val dismissInteraction = remember { MutableInteractionSource() }
                val enableInteraction = remember { MutableInteractionSource() }
                val (dismissShape, dismissScale) = rememberExpressiveButtonMotion(dismissInteraction, motion)
                val (enableShape, enableScale) = rememberExpressiveButtonMotion(enableInteraction, motion)

                Column(Modifier.fillMaxWidth()) {
                    Spacer(Modifier.height(14.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        OutlinedButton(
                            onClick = { if (interactive) onDismiss() },
                            shape = dismissShape,
                            interactionSource = dismissInteraction,
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp).scale(dismissScale),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.onSurface),
                            border = BorderStroke(1.dp, colors.outline),
                        ) {
                            Text(stringResource(R.string.search_enter_web_prompt_no))
                        }
                        Button(
                            onClick = { if (interactive) onEnable() },
                            shape = enableShape,
                            interactionSource = enableInteraction,
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp).scale(enableScale),
                        ) {
                            Text(stringResource(R.string.search_enter_web_prompt_yes))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun rememberExpressiveButtonMotion(
    interactionSource: MutableInteractionSource,
    motion: FoyerMotion,
): Pair<Shape, Float> {
    val pressed by interactionSource.collectIsPressedAsState()
    val corner by animateDpAsState(
        targetValue = if (pressed) 12.dp else 24.dp,
        animationSpec = motion.fastSpatialSpec(),
        label = "button_press_corner",
    )
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.97f else 1f,
        animationSpec = motion.fastSpatialSpec(),
        label = "button_press_scale",
    )
    return RoundedCornerShape(corner) to scale
}
