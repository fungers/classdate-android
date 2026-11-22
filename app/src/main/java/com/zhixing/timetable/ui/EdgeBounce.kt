package com.zhixing.timetable.ui

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs

/** 只接收列表和筛选区都未消费的越界距离；正常滚动时不移动内容。 */
@Stable
internal class EdgeBounceState(private val scope: CoroutineScope, private val limit: Float, private val horizontal: Boolean) {
    var offset by mutableFloatStateOf(0f)
        private set
    private var settling: Job? = null

    private fun release() {
        settling?.cancel()
        if (abs(offset) < 0.5f) { offset = 0f; return }
        settling = scope.launch {
            animate(offset, 0f, animationSpec = spring(
                dampingRatio = 0.78f,
                stiffness = Spring.StiffnessMediumLow,
                visibilityThreshold = 0.5f
            )) { value, _ -> offset = value }
            offset = 0f
        }
    }

    private fun Offset.axis() = if (horizontal) x else y
    private fun delta(value: Float) = if (horizontal) Offset(value, 0f) else Offset(0f, value)

    val connection: NestedScrollConnection = object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
            if (source != NestedScrollSource.UserInput || available.axis() == 0f) return Offset.Zero
            settling?.cancel()
            // 反向拖动先消除越界位移，剩余距离再交给筛选区和列表，避免留下空隙。
            val old = offset
            if (old * available.axis() >= 0f) return Offset.Zero
            offset = if (old > 0f) (old + available.axis()).coerceAtLeast(0f)
                else (old + available.axis()).coerceAtMost(0f)
            return delta(offset - old)
        }

        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
            if (available.axis() == 0f) return Offset.Zero
            settling?.cancel()
            val strength = if (source == NestedScrollSource.UserInput) 0.32f else 0.16f
            val resistance = strength * (1f - abs(offset) / limit).coerceIn(0f, 1f)
            offset = (offset + available.axis() * resistance).coerceIn(-limit, limit)
            // 惯性触边不消费剩余滚动，让列表停止惯性后马上回弹，避免顶住边界等待衰减。
            return if (source == NestedScrollSource.UserInput) delta(available.axis()) else Offset.Zero
        }

        override suspend fun onPreFling(available: Velocity): Velocity {
            release()
            return Velocity.Zero
        }

        override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
            release()
            return Velocity.Zero
        }
    }
}

@Composable
internal fun rememberEdgeBounce(horizontal: Boolean = false): EdgeBounceState {
    val scope = rememberCoroutineScope()
    val limit = with(LocalDensity.current) { 56.dp.toPx() }
    return remember(scope, limit, horizontal) { EdgeBounceState(scope, limit, horizontal) }
}

/** 放在滚动修饰符之前：外层裁剪固定窗口，内层仅在边界移动内容。 */
internal fun Modifier.edgeBounce(horizontal: Boolean = false, clip: Boolean = true): Modifier = composed {
    val bounce = rememberEdgeBounce(horizontal)
    val viewport = if (clip) this.clipToBounds() else this
    viewport.nestedScroll(bounce.connection).graphicsLayer {
        if (horizontal) translationX = bounce.offset else translationY = bounce.offset
    }
}
