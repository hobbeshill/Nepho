package com.example.ui

import android.media.audiofx.Visualizer
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.launcher.MediaPlaybackState
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

enum class MusicMood(
    val bpm: Float,
    val intensity: Float,
    val beatStrength: Float,
    val primary: Color,
    val secondary: Color,
    val tertiary: Color
) {
    METAL(150f, 1.0f, 1.0f, Color(0xFFE03A2F), Color(0xFFFF8A1F), Color(0xFFFFD27A)),
    ROCK(120f, 0.8f, 0.85f, Color(0xFFFF6B35), Color(0xFFF7B32B), Color(0xFFE63946)),
    ELECTRONIC(128f, 0.9f, 0.95f, Color(0xFF22D3EE), Color(0xFFE879F9), Color(0xFF818CF8)),
    HIPHOP(90f, 0.8f, 0.9f, Color(0xFFA78BFA), Color(0xFFFBBF24), Color(0xFFF472B6)),
    POP(110f, 0.7f, 0.75f, Color(0xFFF472B6), Color(0xFF22D3EE), Color(0xFFFBBF24)),
    CHRISTMAS(100f, 0.6f, 0.6f, Color(0xFFE5383B), Color(0xFF2DC653), Color(0xFFFFD166)),
    COUNTRY(96f, 0.55f, 0.55f, Color(0xFFE9A23B), Color(0xFFC1773B), Color(0xFFFFE0A3)),
    LOFI(75f, 0.35f, 0.3f, Color(0xFFB69CFA), Color(0xFF7FB7BE), Color(0xFFF5C6AA)),
    CLASSICAL(70f, 0.35f, 0.3f, Color(0xFFE2C275), Color(0xFF9B2C3F), Color(0xFFF1E3C6)),
    DEFAULT(100f, 0.5f, 0.5f, Color(0xFF22D3EE), Color(0xFF818CF8), Color(0xFFFBBF24));

    companion object {
        private val rules: List<Pair<MusicMood, List<String>>> = listOf(
            CHRISTMAS to listOf(
                "christmas", "xmas", "jingle", "santa", "noel", "sleigh", "holiday", "silent night",
                "winter wonderland", "rudolph", "carol", "frosty", "mistletoe", "nutcracker"
            ),
            METAL to listOf(
                "metal", "thrash", "slayer", "metallica", "megadeth", "iron maiden", "black sabbath",
                "pantera", "sabaton", "slipknot", "gojira", "mastodon", "dethklok", "hardcore",
                "deathcore", "doom", "sepultura", "judas priest", "motorhead", "motörhead"
            ),
            COUNTRY to listOf(
                "country", "bluegrass", "honky", "americana", "nashville", "outlaw", "luke combs",
                "morgan wallen", "george strait", "dolly parton", "johnny cash", "chris stapleton",
                "zach bryan", "willie nelson", "kenny chesney", "luke bryan", "tim mcgraw"
            ),
            LOFI to listOf(
                "lofi", "lo-fi", "lo fi", "chillhop", "ambient", "chill", "downtempo", "study",
                "sleep", "relax", "meditation", "calm", "drone", "new age"
            ),
            ELECTRONIC to listOf(
                "electronic", "edm", "house", "techno", "trance", "dubstep", "drum and bass", "dnb",
                "synthwave", "electro", "remix", "daft punk", "deadmau5", "skrillex"
            ),
            HIPHOP to listOf("hip hop", "hip-hop", "hiphop", "rap", "trap", "r&b", "drill"),
            CLASSICAL to listOf(
                "classical", "orchestra", "symphony", "piano", "concerto", "sonata", "jazz", "baroque",
                "opera", "blues", "swing"
            ),
            ROCK to listOf(
                "rock", "punk", "grunge", "alternative", "indie", "emo", "hard rock", "metalcore"
            ),
            POP to listOf("pop", "dance", "disco", "k-pop", "kpop")
        )

        /** Genre tags win over title/artist/album; the first matching rule decides the mood. */
        fun classify(state: MediaPlaybackState): MusicMood {
            val genre = state.genre.lowercase()
            val other = "${state.title} ${state.artist} ${state.album}".lowercase()
            for (haystack in listOf(genre, other)) {
                if (haystack.isBlank()) continue
                for ((mood, keys) in rules) {
                    if (keys.any { haystack.contains(it) }) return mood
                }
            }
            return DEFAULT
        }
    }
}

/** Beat/loudness data shared between the audio capture thread and the render loop. */
class MusicSignal {
    @Volatile var live: Boolean = false
    @Volatile var level: Float = 0f
    @Volatile var bass: Float = 0f
    @Volatile var lastBeatNanos: Long = 0L
    val spectrum = FloatArray(BANDS)

    private var bassAverage = 0f

    fun onSpectrum(fft: ByteArray) {
        val bins = fft.size / 2
        if (bins < 8) return
        fun mag(k: Int): Float = hypot(fft[2 * k].toFloat(), fft[2 * k + 1].toFloat()) / 128f

        var bassSum = 0f
        for (k in 1..3) bassSum += mag(k)
        val bassNow = (bassSum / 3f).coerceIn(0f, 1f)

        var total = 0f
        for (band in 0 until BANDS) {
            val from = max(1, (bins.toFloat().pow(band / BANDS.toFloat())).toInt())
            val to = max(from + 1, (bins.toFloat().pow((band + 1) / BANDS.toFloat())).toInt())
            var sum = 0f
            for (k in from until min(to, bins)) sum += mag(k)
            val v = (sum / (to - from)).coerceIn(0f, 1f)
            val prev = spectrum[band]
            spectrum[band] = if (v > prev) v else prev * 0.85f + v * 0.15f
            total += spectrum[band]
        }
        level = (total / BANDS * 2.5f).coerceIn(0f, 1f)
        bass = bassNow

        val now = System.nanoTime()
        if (bassNow > 0.12f && bassNow > bassAverage * 1.4f && now - lastBeatNanos > 220_000_000L) {
            lastBeatNanos = now
        }
        bassAverage = bassAverage * 0.9f + bassNow * 0.1f
        live = true
    }

    companion object {
        const val BANDS = 16
    }
}

private class VisualParticle {
    var x = 0f
    var y = 0f
    var vx = 0f
    var vy = 0f
    var size = 1f
    var life = 0f
    var maxLife = 1f
    var color = Color.White
    var phase = 0f
}

/**
 * Full-app, touch-transparent overlay that reacts to the beat, loudness and genre-derived mood of
 * the current song. Uses real audio analysis when microphone access is granted and falls back to a
 * mood-tempo pulse otherwise.
 */
@Composable
fun MusicVisualOverlay(
    mediaState: MediaPlaybackState,
    accent: Color,
    audioPermissionGranted: Boolean,
    modifier: Modifier = Modifier
) {
    val mood = remember(mediaState.genre, mediaState.title, mediaState.artist, mediaState.album) {
        MusicMood.classify(mediaState)
    }
    val signal = remember { MusicSignal() }

    DisposableEffect(audioPermissionGranted) {
        var visualizer: Visualizer? = null
        if (audioPermissionGranted) {
            visualizer = runCatching {
                Visualizer(0).apply {
                    captureSize = Visualizer.getCaptureSizeRange()[0].coerceAtLeast(256)
                    setDataCaptureListener(
                        object : Visualizer.OnDataCaptureListener {
                            override fun onWaveFormDataCapture(v: Visualizer?, w: ByteArray?, r: Int) = Unit
                            override fun onFftDataCapture(v: Visualizer?, fft: ByteArray?, r: Int) {
                                if (fft != null) signal.onSpectrum(fft)
                            }
                        },
                        Visualizer.getMaxCaptureRate() / 2,
                        false,
                        true
                    )
                    enabled = true
                }
            }.getOrNull()
        }
        onDispose {
            runCatching {
                visualizer?.enabled = false
                visualizer?.release()
            }
            signal.live = false
        }
    }

    val particles = remember { ArrayList<VisualParticle>() }
    var frameNanos by remember { mutableLongStateOf(0L) }
    val canvasSize = remember { SizeHolder() }
    val pulse = remember { FloatHolder() }
    val smoothLevel = remember { FloatHolder() }

    LaunchedEffect(mood, accent) {
        particles.clear()
        val rng = Random(System.nanoTime())
        var last = 0L
        var seenBeat = signal.lastBeatNanos
        var syntheticBeatNanos = 0L
        while (true) {
            androidx.compose.runtime.withFrameNanos { now ->
                val dt = if (last == 0L) 0.016f else ((now - last) / 1e9f).coerceIn(0f, 0.05f)
                last = now

                val live = signal.live
                val wall = System.nanoTime()
                var beat = false
                if (live) {
                    if (signal.lastBeatNanos != seenBeat) {
                        seenBeat = signal.lastBeatNanos
                        beat = true
                    }
                } else {
                    val interval = (60e9f / mood.bpm).toLong()
                    if (wall - syntheticBeatNanos >= interval) {
                        syntheticBeatNanos = wall
                        beat = true
                    }
                }
                if (beat) pulse.value = mood.beatStrength
                // Decay keeps flashes soft and well under photosensitive strobe rates.
                pulse.value *= exp(-dt * 5f)

                val targetLevel = if (live) signal.level else 0.35f + 0.25f * mood.intensity
                smoothLevel.value += (targetLevel - smoothLevel.value) * min(1f, dt * 4f)

                stepParticles(particles, mood, canvasSize.value, dt, beat, pulse.value, smoothLevel.value, rng, accent)
                frameNanos = now
            }
        }
    }

    Canvas(modifier.fillMaxSize()) {
        canvasSize.value = size
        val t = frameNanos / 1e9f
        drawMood(mood, particles, pulse.value, smoothLevel.value, signal, t, accent)
    }
}

private fun stepParticles(
    list: ArrayList<VisualParticle>,
    mood: MusicMood,
    size: Size,
    dt: Float,
    beat: Boolean,
    pulse: Float,
    level: Float,
    rng: Random,
    accent: Color
) {
    if (size.width <= 0f || size.height <= 0f) return
    val it = list.iterator()
    while (it.hasNext()) {
        val p = it.next()
        p.life -= dt
        p.x += p.vx * dt + sin(p.phase + p.life * 2f) * 6f * dt
        p.y += p.vy * dt
        if (p.life <= 0f) it.remove()
    }

    val cap = 110
    val rate = mood.intensity * (0.6f + level) // particles per frame budget scale
    fun spawn(x: Float, y: Float, vx: Float, vy: Float, sz: Float, life: Float, c: Color) {
        if (list.size >= cap) return
        list.add(VisualParticle().apply {
            this.x = x; this.y = y; this.vx = vx; this.vy = vy
            this.size = sz; this.life = life; maxLife = life; color = c
            phase = rng.nextFloat() * 6.28f
        })
    }
    fun pick(): Color = when (rng.nextInt(3)) {
        0 -> mood.primary
        1 -> mood.secondary
        else -> mood.tertiary
    }

    val w = size.width
    val h = size.height
    val chance = (rate * dt * 14f)
    if (rng.nextFloat() < chance) {
        when (mood) {
            MusicMood.METAL, MusicMood.ROCK -> spawn(
                rng.nextFloat() * w, h, (rng.nextFloat() - 0.5f) * 80f,
                -(160f + rng.nextFloat() * 260f), 2f + rng.nextFloat() * 3f, 1.4f + rng.nextFloat(), pick()
            )
            MusicMood.CHRISTMAS -> spawn(
                rng.nextFloat() * w, -10f, (rng.nextFloat() - 0.5f) * 30f,
                50f + rng.nextFloat() * 70f, 2f + rng.nextFloat() * 4f, 6f + rng.nextFloat() * 3f, Color.White
            )
            MusicMood.LOFI, MusicMood.CLASSICAL -> spawn(
                rng.nextFloat() * w, rng.nextFloat() * h, (rng.nextFloat() - 0.5f) * 12f,
                -(6f + rng.nextFloat() * 14f), 24f + rng.nextFloat() * 40f, 5f + rng.nextFloat() * 4f, pick()
            )
            MusicMood.COUNTRY -> spawn(
                rng.nextFloat() * w, h * (0.4f + rng.nextFloat() * 0.6f), (rng.nextFloat() - 0.5f) * 20f,
                -(8f + rng.nextFloat() * 18f), 3f + rng.nextFloat() * 3f, 3f + rng.nextFloat() * 3f, mood.tertiary
            )
            else -> spawn(
                rng.nextFloat() * w, h, (rng.nextFloat() - 0.5f) * 40f,
                -(60f + rng.nextFloat() * 120f), 2f + rng.nextFloat() * 3f, 2f + rng.nextFloat() * 2f,
                if (rng.nextBoolean()) accent else pick()
            )
        }
    }
    if (beat) {
        val burst = when (mood) {
            MusicMood.METAL -> 10
            MusicMood.ROCK, MusicMood.ELECTRONIC, MusicMood.HIPHOP -> 6
            MusicMood.POP, MusicMood.CHRISTMAS -> 4
            else -> 1
        }
        repeat(burst) {
            spawn(
                rng.nextFloat() * w, h * (0.7f + rng.nextFloat() * 0.3f), (rng.nextFloat() - 0.5f) * 120f,
                -(120f + rng.nextFloat() * 240f), 2f + rng.nextFloat() * 3f, 1f + rng.nextFloat(), pick()
            )
        }
    }
}

private fun DrawScope.drawMood(
    mood: MusicMood,
    particles: List<VisualParticle>,
    pulse: Float,
    level: Float,
    signal: MusicSignal,
    t: Float,
    accent: Color
) {
    val w = size.width
    val h = size.height
    val glowColor = when (mood) {
        MusicMood.METAL, MusicMood.CHRISTMAS, MusicMood.COUNTRY, MusicMood.ROCK -> mood.primary
        else -> accent
    }

    // Beat-synced edge glow across the whole screen.
    val glowAlpha = ((0.05f + 0.07f * level) * mood.intensity + 0.2f * pulse * mood.intensity).coerceAtMost(0.34f)
    drawRect(
        brush = Brush.radialGradient(
            colors = listOf(Color.Transparent, glowColor.copy(alpha = glowAlpha)),
            center = Offset(w / 2f, h / 2f),
            radius = max(w, h) * 0.75f
        )
    )

    when (mood) {
        MusicMood.METAL -> {
            val fire = h * (0.06f + 0.16f * (0.4f * level + 0.6f * pulse))
            drawRect(
                brush = Brush.verticalGradient(
                    listOf(Color.Transparent, mood.secondary.copy(alpha = 0.28f), mood.primary.copy(alpha = 0.42f)),
                    startY = h - fire, endY = h
                ),
                topLeft = Offset(0f, h - fire), size = Size(w, fire)
            )
        }
        MusicMood.COUNTRY -> {
            val sway = 0.5f + 0.5f * sin(t * 0.6f)
            drawRect(
                brush = Brush.verticalGradient(
                    listOf(Color.Transparent, mood.primary.copy(alpha = 0.10f + 0.08f * sway + 0.08f * pulse)),
                    startY = h * 0.55f, endY = h
                ),
                topLeft = Offset(0f, h * 0.55f), size = Size(w, h * 0.45f)
            )
        }
        MusicMood.CHRISTMAS -> {
            val bulbs = 14
            val colors = listOf(mood.primary, mood.secondary, mood.tertiary)
            for (i in 0 until bulbs) {
                val x = w * (i + 0.5f) / bulbs
                val y = 6.dp.toPx() + 6.dp.toPx() * sin(i * 0.9f + t * 0.8f)
                val twinkle = 0.45f + 0.35f * sin(t * 2f + i * 1.7f) + 0.25f * pulse
                val c = colors[i % 3].copy(alpha = twinkle.coerceIn(0.15f, 0.95f))
                drawCircle(c.copy(alpha = c.alpha * 0.35f), 9.dp.toPx(), Offset(x, y))
                drawCircle(c, 3.5.dp.toPx(), Offset(x, y))
            }
        }
        MusicMood.LOFI, MusicMood.CLASSICAL -> Unit
        else -> drawSpectrum(mood, signal, pulse, level, t)
    }

    for (p in particles) {
        val age = (p.life / p.maxLife).coerceIn(0f, 1f)
        val fade = min(age * 3f, 1f) * min((1f - age) * 6f + 0.2f, 1f)
        val alpha = fade * when (mood) {
            MusicMood.LOFI, MusicMood.CLASSICAL -> 0.16f
            MusicMood.COUNTRY -> 0.35f + 0.4f * (0.5f + 0.5f * sin(t * 3f + p.phase))
            else -> 0.75f
        }
        when (mood) {
            MusicMood.LOFI, MusicMood.CLASSICAL -> drawCircle(
                brush = Brush.radialGradient(
                    listOf(p.color.copy(alpha = alpha), Color.Transparent),
                    center = Offset(p.x, p.y), radius = p.size
                ),
                radius = p.size, center = Offset(p.x, p.y)
            )
            MusicMood.METAL, MusicMood.ROCK -> drawLine(
                color = p.color.copy(alpha = alpha),
                start = Offset(p.x, p.y),
                end = Offset(p.x - p.vx * 0.05f, p.y - p.vy * 0.05f),
                strokeWidth = p.size
            )
            else -> {
                drawCircle(p.color.copy(alpha = alpha * 0.3f), p.size * 2.2f, Offset(p.x, p.y))
                drawCircle(p.color.copy(alpha = alpha), p.size, Offset(p.x, p.y))
            }
        }
    }
}

private fun DrawScope.drawSpectrum(
    mood: MusicMood,
    signal: MusicSignal,
    pulse: Float,
    level: Float,
    t: Float
) {
    val bands = MusicSignal.BANDS
    val barW = size.width / bands
    val maxH = size.height * 0.12f
    for (i in 0 until bands) {
        val v = if (signal.live) {
            signal.spectrum[i]
        } else {
            // Mood-tempo shimmer when real audio can't be analysed.
            val wobble = 0.5f + 0.5f * sin(t * (2f * PI.toFloat() * mood.bpm / 60f / 2f) + i * 0.7f)
            (0.25f + 0.55f * wobble) * (0.4f + 0.6f * pulse) * level
        }
        val bh = (maxH * v.coerceIn(0f, 1f)).coerceAtLeast(2f)
        val c = if (i % 2 == 0) mood.primary else mood.secondary
        drawRect(
            color = c.copy(alpha = 0.32f),
            topLeft = Offset(i * barW + barW * 0.15f, size.height - bh),
            size = Size(barW * 0.7f, bh)
        )
    }
}

private class FloatHolder { var value = 0f }

private class SizeHolder { var value: Size = Size.Zero }
