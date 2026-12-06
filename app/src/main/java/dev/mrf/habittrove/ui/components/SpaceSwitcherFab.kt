package dev.mrf.habittrove.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.offset
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/**
 * Tracks scroll direction so the FAB stack can hide while scrolling down and
 * spring back when scrolling up. Attach it to the screen's scroll container
 * with [nestedScroll] and pass it to [SpaceFabStack].
 */
class FabHideBehavior : NestedScrollConnection {
    var isHidden by mutableStateOf(false)
        private set

    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        if (available.y < -ScrollDirectionThreshold) {
            isHidden = true
        } else if (available.y > ScrollDirectionThreshold) {
            isHidden = false
        }
        // Never consume; only observe.
        return Offset.Zero
    }

    private companion object {
        /** Deltas smaller than this (in px) are treated as noise. */
        const val ScrollDirectionThreshold = 2f
    }
}

@Composable
fun rememberFabHideBehavior(): FabHideBehavior = remember { FabHideBehavior() }

/** Extra distance (beyond the stack height) to push the FABs off-screen. */
private val FabSlideClearance = 32.dp

/** Spring used for the hide/show motion. */
private val FabSlideSpec = spring<Float>(
    dampingRatio = Spring.DampingRatioMediumBouncy,
    stiffness = Spring.StiffnessMediumLow,
    visibilityThreshold = 0.1f,
)

@Composable
fun SpaceSwitcherFab(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    ExtendedFloatingActionButton(
        onClick = onClick,
        modifier = modifier,
        icon = { Icon(Icons.Rounded.SwapVert, contentDescription = null) },
        text = { Text("Switch space") },
        containerColor = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
    )
}

/** The requested layout: "switch space" above the add button, hiding on scroll. */
@Composable
fun SpaceFabStack(
    onSwitchSpace: () -> Unit,
    addLabel: String,
    onAdd: () -> Unit,
    showAdd: Boolean = true,
    hideBehavior: FabHideBehavior? = null,
) {
    val hidden = hideBehavior?.isHidden == true
    val density = LocalDensity.current

    var stackHeightPx by remember { mutableIntStateOf(0) }
    val slideOffset = remember { Animatable(0f) }
    var slideSettled by remember { mutableStateOf(true) }
    LaunchedEffect(hidden, stackHeightPx) {
        slideSettled = false
        val target = if (hidden) {
            stackHeightPx + with(density) { FabSlideClearance.toPx() }
        } else {
            0f
        }
        slideOffset.animateTo(target, FabSlideSpec)
        slideSettled = true
    }

    val alpha by animateFloatAsState(
        targetValue = if (hidden) 0f else 1f,
        animationSpec = tween(durationMillis = 150),
        label = "fabStackAlpha",
    )

    // While fully hidden and settled, drop the FABs from composition so they
    // can no longer intercept touches (e.g. on the navigation bar below).
    if (hidden && slideSettled) return

    Column(
        modifier = Modifier
            .onSizeChanged { stackHeightPx = it.height }
            .offset { IntOffset(0, slideOffset.value.roundToInt()) }
            .graphicsLayer { this.alpha = alpha },
        horizontalAlignment = Alignment.End,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SpaceSwitcherFab(onClick = onSwitchSpace)
        if (showAdd) {
            ExtendedFloatingActionButton(
                onClick = onAdd,
                icon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                text = { Text(addLabel) },
            )
        }
    }
}
