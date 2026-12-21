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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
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

/** Beat, band and song-energy data shared between the audio capture thread and the render loop. */
class MusicSignal {
    @Volatile var live: Boolean = false
    @Volatile var level: Float = 0f
    @Volatile var bass: Float = 0f
    @Volatile var low: Float = 0f
    @Volatile var mid: Float = 0f
    @Volatile var high: Float = 0f
    @Volatile var lastBeatNanos: Long = 0L
    @Volatile var lastMidBeatNanos: Long = 0L
    @Volatile var lastHighBeatNanos: Long = 0L
    @Volatile var lastDropNanos: Long = 0L

    /** 0..1 rise of recent energy over the song's longer-term average (a build-up). */
    @Volatile var build: Float = 0f
    val spectrum = FloatArray(BANDS)

    private val prevRaw = FloatArray(BANDS)
    private val fluxAverage = FloatArray(GROUPS)
    private val lastGroupBeat = LongArray(GROUPS)
    private var energyFast = 0f
    private var energyMedium = 0f
    private var energySlow = 0f
    private var lastQuietNanos = 0L

    fun onSpectrum(fft: ByteArray) {
        val bins = fft.size / 2
        if (bins < 8) return
        fun mag(k: Int): Float = hypot(fft[2 * k].toFloat(), fft[2 * k + 1].toFloat()) / 128f

        var bassSum = 0f
        for (k in 1..3) bassSum += mag(k)
        bass = (bassSum / 3f).coerceIn(0f, 1f)

        val groupFlux = FloatArray(GROUPS)
        val groupLevel = FloatArray(GROUPS)
        val groupSize = IntArray(GROUPS)
        var total = 0f
        for (band in 0 until BANDS) {
            val from = max(1, (bins.toFloat().pow(band / BANDS.toFloat())).toInt())
            val to = max(from + 1, (bins.toFloat().pow((band + 1) / BANDS.toFloat())).toInt())
            var sum = 0f
            for (k in from until min(to, bins)) sum += mag(k)
            val raw = (sum / (to - from)).coerceIn(0f, 1f)

            val group = groupOf(band)
            groupFlux[group] += max(0f, raw - prevRaw[band])
            groupLevel[group] += raw
            groupSize[group]++
            prevRaw[band] = raw

            val prev = spectrum[band]
            spectrum[band] = if (raw > prev) raw else prev * 0.85f + raw * 0.15f
            total += spectrum[band]
        }
        level = (total / BANDS * 2.5f).coerceIn(0f, 1f)
        low = (groupLevel[0] / groupSize[0] * 3f).coerceIn(0f, 1f)
        mid = (groupLevel[1] / groupSize[1] * 3f).coerceIn(0f, 1f)
        high = (groupLevel[2] / groupSize[2] * 3f).coerceIn(0f, 1f)

        val now = System.nanoTime()
        // Each band group fires on its own spectral flux so vocals, snares and hats register too.
        for (g in 0 until GROUPS) {
            val flux = groupFlux[g] / groupSize[g]
            val cooldown = GROUP_COOLDOWN_NANOS[g]
            val fired = flux > fluxAverage[g] * 1.6f + 0.015f && now - lastGroupBeat[g] > cooldown
            if (fired) {
                lastGroupBeat[g] = now
                when (g) {
                    0 -> lastBeatNanos = now
                    1 -> lastMidBeatNanos = now
                    else -> lastHighBeatNanos = now
                }
            }
            fluxAverage[g] = fluxAverage[g] * 0.9f + flux * 0.1f
        }

        // Fast/medium/slow energy averages expose builds and drops across several seconds.
        energyFast += (level - energyFast) * 0.3f
        energyMedium += (level - energyMedium) * 0.06f
        energySlow += (level - energySlow) * 0.012f
        build = ((energyMedium - energySlow) * 5f).coerceIn(0f, 1f)

        if (energyFast < energySlow * 0.8f) lastQuietNanos = now
        val recentlyQuiet = now - lastQuietNanos < 3_000_000_000L
        if (recentlyQuiet && energySlow > 0.04f && energyFast > energySlow * 1.5f + 0.04f &&
            now - lastDropNanos > 6_000_000_000L
        ) {
            lastDropNanos = now
        }
        live = true
    }

    private fun groupOf(band: Int): Int = when {
        band < 3 -> 0
        band < 10 -> 1
        else -> 2
    }

    companion object {
        const val BANDS = 16
        private const val GROUPS = 3
        private val GROUP_COOLDOWN_NANOS = longArrayOf(220_000_000L, 180_000_000L, 120_000_000L)
    }
}

/** Smoothed, decaying values the renderer reads each frame. */
private class VisualDynamics {
    var pulse = 0f
    var midPulse = 0f
    var highPulse = 0f
    var dropFlash = 0f
    var build = 0f
    var level = 0f
    var low = 0f
    var mid = 0f
    var high = 0f
}

/** Long-lived bokeh orb; [depth] 0 (far, small, dim, slow) to 1 (near, large, soft, fast). */
private class BokehOrb(
    var x: Float,
    var y: Float,
    val depth: Float,
    val radius: Float,
    val speed: Float,
    val color: Color,
    val phase: Float
)

private fun buildOrbs(mood: MusicMood, accent: Color, size: Size, density: Float, rng: Random): List<BokehOrb> {
    val palette = listOf(mood.primary, mood.secondary, mood.tertiary, accent)
    val count = (48 * density).toInt()
    return List(count) { i ->
        val depth = when {
            i % 3 == 0 -> 0.15f + rng.nextFloat() * 0.2f
            i % 3 == 1 -> 0.45f + rng.nextFloat() * 0.2f
            else -> 0.8f + rng.nextFloat() * 0.2f
        }
        BokehOrb(
            x = rng.nextFloat() * size.width,
            y = rng.nextFloat() * size.height,
            depth = depth,
            radius = (6f + depth * depth * 70f) * (0.7f + rng.nextFloat() * 0.6f),
            speed = 4f + depth * 22f,
            color = palette[rng.nextInt(palette.size)],
            phase = rng.nextFloat() * 6.28f
        )
    }.sortedBy { it.depth }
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
    modifier: Modifier = Modifier,
    isPlaying: Boolean = true
) {
    val playing by rememberUpdatedState(isPlaying)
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
    val dyn = remember { VisualDynamics() }
    val orbs = remember { ArrayList<BokehOrb>() }

    LaunchedEffect(mood, accent) {
        particles.clear()
        orbs.clear()
        val rng = Random(System.nanoTime())
        var last = 0L
        var seenBeat = signal.lastBeatNanos
        var seenMid = signal.lastMidBeatNanos
        var seenHigh = signal.lastHighBeatNanos
        var seenDrop = signal.lastDropNanos
        var syntheticBeatNanos = 0L
        var syntheticBeatCount = 0
        while (true) {
            androidx.compose.runtime.withFrameNanos { now ->
                val dt = if (last == 0L) 0.016f else ((now - last) / 1e9f).coerceIn(0f, 0.05f)
                last = now

                val live = signal.live && playing
                val wall = System.nanoTime()
                var beat = false
                var highBeat = false
                var drop = false
                if (live) {
                    if (signal.lastBeatNanos != seenBeat) {
                        seenBeat = signal.lastBeatNanos
                        beat = true
                    }
                    if (signal.lastMidBeatNanos != seenMid) {
                        seenMid = signal.lastMidBeatNanos
                        dyn.midPulse = 0.8f
                    }
                    if (signal.lastHighBeatNanos != seenHigh) {
                        seenHigh = signal.lastHighBeatNanos
                        highBeat = true
                        dyn.highPulse = 1f
                    }
                    if (signal.lastDropNanos != seenDrop) {
                        seenDrop = signal.lastDropNanos
                        drop = true
                        dyn.dropFlash = 1f
                    }
                } else {
                    val interval = (60e9f / mood.bpm).toLong()
                    if (playing && wall - syntheticBeatNanos >= interval) {
                        syntheticBeatNanos = wall
                        beat = true
                        syntheticBeatCount++
                        if (syntheticBeatCount % 2 == 0) dyn.midPulse = 0.5f
                    }
                }
                if (beat) dyn.pulse = mood.beatStrength
                // Decay keeps flashes soft and well under photosensitive strobe rates.
                dyn.pulse *= exp(-dt * 5f)
                dyn.midPulse *= exp(-dt * 7f)
                dyn.highPulse *= exp(-dt * 10f)
                dyn.dropFlash *= exp(-dt * 1.6f)

                val follow = min(1f, dt * 4f)
                dyn.level += ((if (live) signal.level else if (playing) 0.35f + 0.25f * mood.intensity else 0.18f) - dyn.level) * follow
                dyn.low += ((if (live) signal.low else 0f) - dyn.low) * follow
                dyn.mid += ((if (live) signal.mid else 0f) - dyn.mid) * follow
                dyn.high += ((if (live) signal.high else 0f) - dyn.high) * follow
                dyn.build += ((if (live) signal.build else 0f) - dyn.build) * min(1f, dt * 1.5f)

                val sz = canvasSize.value
                if (orbs.isEmpty() && sz.width > 0f) {
                    orbs.addAll(buildOrbs(mood, accent, sz, 1f, rng))
                }
                for (o in orbs) {
                    val v = o.speed * (1f + 0.8f * dyn.build + 0.5f * dyn.mid)
                    o.y -= v * dt * 0.5f
                    o.x += sin(o.phase + last / 1e9f * 0.2f * (0.3f + o.depth)) * v * dt * 0.6f
                    val margin = o.radius * 2f
                    if (o.y < -margin) { o.y = sz.height + margin; o.x = rng.nextFloat() * sz.width }
                    if (o.x < -margin) o.x = sz.width + margin
                    if (o.x > sz.width + margin) o.x = -margin
                }
                stepParticles(particles, mood, sz, dt, beat, highBeat, drop, dyn, rng, accent)
                frameNanos = now
            }
        }
    }

    val tiltPhase = LocalCalmLightingPhase.current
    Canvas(modifier.fillMaxSize()) {
        canvasSize.value = size
        val t = frameNanos / 1e9f
        drawMood(mood, particles, orbs, dyn, t, accent, tiltPhase.tiltX, tiltPhase.tiltY)
    }
}

private fun stepParticles(
    list: ArrayList<VisualParticle>,
    mood: MusicMood,
    size: Size,
    dt: Float,
    beat: Boolean,
    highBeat: Boolean,
    drop: Boolean,
    dyn: VisualDynamics,
    rng: Random,
    accent: Color
) {
    if (size.width <= 0f || size.height <= 0f) return
    val it = list.iterator()
    while (it.hasNext()) {
        val p = it.next()
        p.life -= dt
        // Mids and build-ups speed up everything already in flight.
        val speed = 1f + 1.2f * dyn.mid + 0.8f * dyn.build
        p.x += p.vx * dt * speed + sin(p.phase + p.life * 2f) * 6f * dt
        p.y += p.vy * dt * speed
        if (p.life <= 0f) it.remove()
    }

    val cap = 260
    val rate = mood.intensity * (0.6f + dyn.level) * (1f + dyn.build) // particles per frame budget scale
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
    if (highBeat) {
        repeat(2) {
            spawn(
                rng.nextFloat() * w, rng.nextFloat() * h, 0f, 0f,
                1.5f + rng.nextFloat() * 1.5f, 0.35f + rng.nextFloat() * 0.25f, mood.tertiary
            )
        }
    }
    if (drop) {
        repeat(36) {
            spawn(
                rng.nextFloat() * w, h * (0.5f + rng.nextFloat() * 0.5f), (rng.nextFloat() - 0.5f) * 260f,
                -(200f + rng.nextFloat() * 420f), 2f + rng.nextFloat() * 4f, 1.2f + rng.nextFloat() * 1.2f, pick()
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
    orbs: List<BokehOrb>,
    dyn: VisualDynamics,
    t: Float,
    accent: Color,
    tiltX: Float,
    tiltY: Float
) {
    val pulse = dyn.pulse
    val level = dyn.level
    val w = size.width
    val h = size.height
    val glowColor = when (mood) {
        MusicMood.METAL, MusicMood.CHRISTMAS, MusicMood.COUNTRY, MusicMood.ROCK -> mood.primary
        else -> accent
    }

    // Beat-synced edge glow across the whole screen.
    val glowAlpha = ((0.05f + 0.07f * level + 0.08f * dyn.build) * mood.intensity +
        0.2f * pulse * mood.intensity + 0.12f * dyn.dropFlash).coerceAtMost(0.4f)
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
                val twinkle = 0.45f + 0.35f * sin(t * 2f + i * 1.7f) + 0.25f * pulse + 0.3f * dyn.highPulse
                val c = colors[i % 3].copy(alpha = twinkle.coerceIn(0.15f, 0.95f))
                drawCircle(c.copy(alpha = c.alpha * 0.35f), 9.dp.toPx(), Offset(x, y))
                drawCircle(c, 3.5.dp.toPx(), Offset(x, y))
            }
        }
        else -> Unit
    }

    drawMist(mood, dyn, t)
    drawOrbs(orbs, dyn, t, near = false, tiltX = tiltX, tiltY = tiltY)

    translate(left = -tiltX * w * 0.05f, top = tiltY * w * 0.05f) {
        for (p in particles) {
            val age = (p.life / p.maxLife).coerceIn(0f, 1f)
            val fade = min(age * 3f, 1f) * min((1f - age) * 6f + 0.2f, 1f)
            val alpha = fade * when (mood) {
                MusicMood.LOFI, MusicMood.CLASSICAL -> 0.16f
                MusicMood.COUNTRY -> (0.35f + 0.4f * (0.5f + 0.5f * sin(t * 3f + p.phase)) + 0.3f * dyn.highPulse).coerceAtMost(1f)
                else -> 0.75f
            }
            when (mood) {
                MusicMood.LOFI, MusicMood.CLASSICAL -> {
                    val r = p.size * (1f + 0.5f * dyn.low)
                    drawCircle(
                        brush = Brush.radialGradient(
                            listOf(p.color.copy(alpha = (alpha * (1f + dyn.low)).coerceAtMost(0.4f)), Color.Transparent),
                            center = Offset(p.x, p.y), radius = r
                        ),
                        radius = r, center = Offset(p.x, p.y)
                    )
                }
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

    drawOrbs(orbs, dyn, t, near = true, tiltX = tiltX, tiltY = tiltY)
}

/** Slow, wide haze bands behind the content that add atmospheric depth. */
private fun DrawScope.drawMist(mood: MusicMood, dyn: VisualDynamics, t: Float) {
    val w = size.width
    val h = size.height
    val layers = listOf(
        Triple(0.30f, mood.secondary, 0.020f),
        Triple(0.62f, mood.primary, 0.030f),
        Triple(0.90f, mood.tertiary, 0.025f),
        Triple(0.12f, mood.primary, 0.017f)
    )
    layers.forEachIndexed { i, (yFrac, color, speed) ->
        val cx = w * (0.5f + 0.35f * sin(t * speed * 6.28f + i * 2f))
        val cy = h * (yFrac + 0.03f * sin(t * 0.2f + i))
        val radius = w * (0.9f + 0.1f * dyn.low)
        val alpha = 0.07f + 0.06f * dyn.level + 0.04f * dyn.pulse
        drawCircle(
            brush = Brush.radialGradient(
                listOf(color.copy(alpha = alpha), Color.Transparent),
                center = Offset(cx, cy), radius = radius
            ),
            radius = radius, center = Offset(cx, cy)
        )
    }
}

/** Far orbs are small and dim; near orbs are large, soft and ringed, which reads as depth of field. */
private fun DrawScope.drawOrbs(
    orbs: List<BokehOrb>,
    dyn: VisualDynamics,
    t: Float,
    near: Boolean,
    tiltX: Float,
    tiltY: Float
) {
    for (o in orbs) {
        if ((o.depth >= 0.75f) != near) continue
        val swell = 1f + 0.15f * dyn.low * o.depth + 0.08f * dyn.pulse
        val r = o.radius.dp.toPx() / 2.2f * swell
        val twinkle = 0.75f + 0.25f * sin(t * (0.6f + o.depth) + o.phase)
        val base = 0.13f + 0.16f * (1f - o.depth)
        val alpha = ((base + 0.10f * dyn.pulse * o.depth + 0.05f * dyn.build) * twinkle).coerceAtMost(0.4f)
        val shift = size.width * 0.09f * (0.2f + o.depth)
        val c = Offset(o.x - tiltX * shift, o.y + tiltY * shift)
        drawCircle(
            brush = Brush.radialGradient(
                listOf(o.color.copy(alpha = alpha), o.color.copy(alpha = alpha * 0.35f), Color.Transparent),
                center = c, radius = r
            ),
            radius = r, center = c
        )
        if (o.depth >= 0.45f) {
            drawCircle(
                color = o.color.copy(alpha = alpha * 0.9f),
                radius = r * 0.82f, center = c,
                style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.2.dp.toPx())
            )
        }
    }
}

private class FloatHolder { var value = 0f }

private class SizeHolder { var value: Size = Size.Zero }
