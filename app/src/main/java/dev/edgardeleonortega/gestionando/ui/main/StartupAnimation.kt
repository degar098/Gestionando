package dev.edgardeleonortega.gestionando.ui.main

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import dev.edgardeleonortega.gestionando.R
import kotlin.math.floor

// Timeline in milliseconds, 1.5 s in total, like LeemosTodos and TeLoAnoto.
private const val TOTAL_MS = 1_500f
private const val BACK_MS = 220f
private const val DROP_MS = 280f
private const val CABINET_MS = 160f
private const val FIRST_FILE_MS = 420f
private const val FILE_GAP_MS = 140f
private const val STARS_MS = 1_120f
private const val FADE_OUT_MS = 1_300f

/** When a fall touches the ground, as a part of [DROP_MS]. */
private const val LANDING = 0.7f

/** How long the cabinet stays pushed down when a file lands in it. */
private const val BUMP_MS = 50f

/** Icon pixels each object falls from. */
private const val DROP_PIXELS = 10

/** Back to front, the order they fall into the cabinet. */
private val FILES = listOf(
    R.drawable.splash_file_blue,
    R.drawable.splash_file_red,
    R.drawable.splash_file_yellow,
    R.drawable.splash_file_paper,
)

// Shown like the Android 12 launch screen: 288 dp, cropped to a 192 dp circle. The layers are 108
// units wide, like any adaptive icon, and each pixel of the cabinet takes 1.8.
private val LAYER_SIZE = 288.dp
private val CIRCLE_SIZE = 192.dp
private const val UNITS_PER_ICON_PIXEL = 1.8f / 108f

/**
 * The launch screen: the filing cabinet drops in, three folders and a sheet of paper fall into it
 * one by one, the stars blink in and the screen fades into the app. Moves in whole icon pixels, to
 * match the pixel art. Calls [onFinished] at the end; touches are blocked until then.
 */
@Composable
fun StartupAnimation(onFinished: () -> Unit) {
    val time = remember { Animatable(0f) }
    val finished by rememberUpdatedState(onFinished)
    LaunchedEffect(Unit) {
        time.animateTo(TOTAL_MS, tween(TOTAL_MS.toInt(), easing = LinearEasing))
        finished()
    }
    val pixel = with(LocalDensity.current) { LAYER_SIZE.toPx() } * UNITS_PER_ICON_PIXEL

    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = 1f - phase(time.value, FADE_OUT_MS, TOTAL_MS - FADE_OUT_MS) }
            .background(MaterialTheme.colorScheme.background)
            .pointerInput(Unit) { detectTapGestures { } },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(CIRCLE_SIZE)
                .graphicsLayer {
                    // Pops in slightly larger, then settles.
                    val p = phase(time.value, 0f, BACK_MS)
                    val scale = 0.7f + 0.3f * easeOutBack(p)
                    scaleX = scale
                    scaleY = scale
                    alpha = p
                }
                .clip(CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Layer(R.drawable.splash_back)
            // Behind the cabinet, which hides their lower part.
            FILES.forEachIndexed { index, file ->
                Layer(file, Modifier.falling({ time.value }, fileStart(index), pixel, index))
            }
            Layer(R.drawable.splash_cabinet, Modifier.falling({ time.value }, CABINET_MS, pixel))
            Layer(
                R.drawable.splash_stars,
                Modifier.graphicsLayer {
                    // Two quick blinks, then stays on.
                    val t = time.value - STARS_MS
                    alpha = if (t < 0f || t in 60f..110f) 0f else 1f
                },
            )
        }
    }
}

@Composable
private fun Layer(drawable: Int, modifier: Modifier = Modifier) {
    Image(
        painter = painterResource(drawable),
        contentDescription = null,
        modifier = Modifier.requiredSize(LAYER_SIZE).then(modifier),
    )
}

private fun fileStart(index: Int): Float = FIRST_FILE_MS + index * FILE_GAP_MS

/**
 * Hidden until [start], then drops into place. The cabinet, and the files already inside, go down
 * one pixel each time another file lands; [index] is the file's own position, null for the cabinet.
 */
private fun Modifier.falling(time: () -> Float, start: Float, pixel: Float, index: Int? = null) = graphicsLayer {
    val now = time()
    val p = phase(now, start, DROP_MS)
    val pushed = FILES.indices.any { file ->
        val landing = fileStart(file) + DROP_MS * LANDING
        (index == null || file > index) && now >= landing && now < landing + BUMP_MS
    }
    alpha = if (p > 0f) 1f else 0f
    translationY = ((if (pushed) 1f else 0f) - dropPixels(p)) * pixel
}

/** 0 before [start], 1 after [start] + [length], linear in between. */
private fun phase(time: Float, start: Float, length: Float): Float =
    ((time - start) / length).coerceIn(0f, 1f)

/**
 * Height above its resting place, in whole icon pixels: falls faster and faster, lands, hops one
 * pixel and settles.
 */
private fun dropPixels(p: Float): Float {
    val height = when {
        p < LANDING -> {
            val f = p / LANDING
            DROP_PIXELS * (1f - f * f)
        }
        p < 0.85f -> (p - LANDING) / 0.15f // up one pixel
        else -> 1f - (p - 0.85f) / 0.15f // and back down
    }
    return floor(height + 0.5f)
}

private fun easeOutBack(p: Float): Float {
    val c = 1.70158f
    val x = p - 1f
    return 1f + (c + 1f) * x * x * x + c * x * x
}
