package com.example.fram.ui.viewer

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import coil3.request.ImageRequest
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.launch
import kotlin.math.max
import kotlin.math.min

/**
 * Zoom / pan state of one image.
 *
 * The image is drawn "fit" inside the container, then scaled around the
 * container centre and shifted by [offset]. Offsets are clamped so the image
 * edges never move inside the screen edges.
 */
@Stable
class ZoomState {
    var scale by mutableFloatStateOf(1f)
        private set
    var offset by mutableStateOf(Offset.Zero)
        private set

    /** Container size and the image's size once fitted into it. */
    private var container = Size.Zero
    private var intrinsic = Size.Zero
    private var content = Size.Zero

    val isZoomed: Boolean get() = scale > 1.01f

    fun setContainer(size: IntSize) {
        container = Size(size.width.toFloat(), size.height.toFloat())
        updateContent()
    }

    /** Image pixel size; may arrive before or after the container size. */
    fun setImageSize(size: Size) {
        if (size.width <= 0f || size.height <= 0f || !size.width.isFinite() || !size.height.isFinite()) return
        intrinsic = size
        updateContent()
    }

    /** The image's fitted (ContentScale.Fit) size inside the container. */
    private fun updateContent() {
        if (intrinsic != Size.Zero && container != Size.Zero) {
            val fit = min(container.width / intrinsic.width, container.height / intrinsic.height)
            content = Size(intrinsic.width * fit, intrinsic.height * fit)
        }
        clamp()
    }

    /**
     * Applies a pinch: zoom by [zoom] around [centroid] and move by [pan].
     * Keeps the point under the fingers stationary while zooming.
     */
    fun transform(zoom: Float, pan: Offset, centroid: Offset) {
        // Ignore invalid input: a NaN offset would move the image off-screen (black screen).
        if (!zoom.isFinite() || zoom <= 0f || !pan.isFinite() || !centroid.isFinite()) return
        val newScale = (scale * zoom).coerceIn(MIN_SCALE, MAX_SCALE)
        val center = Offset(container.width / 2f, container.height / 2f)
        val fromCenter = centroid - center
        offset = (offset - fromCenter) * (newScale / scale) + fromCenter + pan
        scale = newScale
        clamp()
    }

    /** Sets scale/offset directly (used by the double-tap animation). */
    fun snapTo(newScale: Float, newOffset: Offset) {
        scale = newScale.coerceIn(MIN_SCALE, MAX_SCALE)
        offset = newOffset
        clamp()
    }

    /** Offset that zooms to [target] keeping [tap] under the finger. */
    fun offsetFor(target: Float, tap: Offset): Offset {
        val center = Offset(container.width / 2f, container.height / 2f)
        val fromCenter = tap - center
        return (offset - fromCenter) * (target / scale) + fromCenter
    }

    fun reset() {
        scale = 1f
        offset = Offset.Zero
    }

    private fun clamp() {
        if (!offset.isFinite()) offset = Offset.Zero
        if (!scale.isFinite()) scale = 1f
        val size = if (content == Size.Zero) container else content
        val maxX = max(0f, (size.width * scale - container.width) / 2f)
        val maxY = max(0f, (size.height * scale - container.height) / 2f)
        offset = Offset(offset.x.coerceIn(-maxX, maxX), offset.y.coerceIn(-maxY, maxY))
    }

    companion object {
        const val MIN_SCALE = 1f
        const val MAX_SCALE = 5f
        const val DOUBLE_TAP_SCALE = 2.5f
    }
}

/**
 * Full-screen image with pinch-zoom, pan and double-tap zoom.
 *
 * Gesture rules (so it cooperates with the surrounding HorizontalPager):
 *  - two fingers: zoom + pan (always handled here);
 *  - one finger while zoomed: pan;
 *  - one finger at 1x: NOT consumed, so the pager swipes to the next photo;
 *  - double-tap: 1x <-> 2.5x at the tapped point;  single tap: [onTap].
 *
 * @param isCurrentPage when false (swiped away) the zoom resets.
 */
@Composable
fun ZoomableImage(
    model: Any?,
    contentDescription: String?,
    state: ZoomState,
    isCurrentPage: Boolean,
    onTap: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val anim = remember { Animatable(0f) }
    val context = LocalContext.current
    // Decode bigger than the screen so zoomed-in detail stays sharp (capped to limit memory).
    val request = remember(model) {
        ImageRequest.Builder(context).data(model).size(ZOOM_DECODE_PX, ZOOM_DECODE_PX).build()
    }

    LaunchedEffect(isCurrentPage) { if (!isCurrentPage) state.reset() }

    Box(
        modifier
            .fillMaxSize()
            .onSizeChanged(state::setContainer)
            // Taps: single toggles the overlay, double zooms in / out.
            .pointerInput(state) {
                detectTapGestures(
                    onTap = { onTap() },
                    onDoubleTap = { tap ->
                        val fromScale = state.scale
                        val fromOffset = state.offset
                        val toScale = if (state.isZoomed) 1f else ZoomState.DOUBLE_TAP_SCALE
                        val toOffset = if (toScale == 1f) Offset.Zero else state.offsetFor(toScale, tap)
                        scope.launch {
                            anim.snapTo(0f)
                            anim.animateTo(1f, tween(220)) {
                                val t = value
                                state.snapTo(
                                    fromScale + (toScale - fromScale) * t,
                                    fromOffset + (toOffset - fromOffset) * t,
                                )
                            }
                        }
                    },
                )
            }
            // Pinch / pan.
            .pointerInput(state) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val event = awaitPointerEvent()
                        val fingers = event.changes.count { it.pressed }
                        // fingers == 0 is the "lift" event: its pan/centroid are undefined
                        // (NaN), so skip it – the image keeps its zoom and position.
                        if (fingers > 0 && (fingers >= 2 || state.isZoomed)) {
                            state.transform(
                                zoom = event.calculateZoom(),
                                pan = event.calculatePan(),
                                centroid = event.calculateCentroid(useCurrent = false),
                            )
                            // Consume so the pager doesn't also scroll.
                            event.changes.forEach { if (it.positionChanged()) it.consume() }
                        }
                    } while (event.changes.any { it.pressed })
                }
            },
    ) {
        AsyncImage(
            model = request,
            contentDescription = contentDescription,
            contentScale = ContentScale.Fit,
            onState = { s ->
                if (s is AsyncImagePainter.State.Success) state.setImageSize(s.painter.intrinsicSize)
            },
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = state.scale
                    scaleY = state.scale
                    translationX = state.offset.x
                    translationY = state.offset.y
                },
        )
    }
}

/** Max decoded side for the viewer (a 12 MP photo decodes at ~2560 x 1920). */
private const val ZOOM_DECODE_PX = 2560

/** True when both coordinates are real numbers (not NaN / infinite / unspecified). */
private fun Offset.isFinite(): Boolean = isSpecified && x.isFinite() && y.isFinite()
