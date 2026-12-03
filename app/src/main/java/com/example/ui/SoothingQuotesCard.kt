package com.example.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.SelfImprovement
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.local.CalmLightingStyle
import com.example.data.local.HomeSectionId
import com.example.data.local.HomeSectionPrefs
import com.example.ui.theme.LocalNephoPalette
import kotlinx.coroutines.delay
import kotlin.random.Random

/** Semantic tone for each calming reflection message. */
enum class ReflectionCategory {
    WISDOM,
    BREATHE,
    CALM_NOTE
}

@Immutable
data class SoothingQuote(
    val text: String,
    val attribution: String,
    val category: ReflectionCategory = ReflectionCategory.WISDOM
)

object SoothingQuotesCatalog {
    val quotes: List<SoothingQuote> = listOf(
        // --- WISDOM (54 curated mindfulness, stoic, literary, and nature reflections) ---
        SoothingQuote(
            text = "Nature does not hurry, yet everything is accomplished.",
            attribution = "Lao Tzu",
            category = ReflectionCategory.WISDOM
        ),
        SoothingQuote(
            text = "You have power over your mind—not outside events. Realize this, and you will find strength.",
            attribution = "Marcus Aurelius",
            category = ReflectionCategory.WISDOM
        ),
        SoothingQuote(
            text = "Peace comes from within. Do not seek it without.",
            attribution = "Buddhist Proverb",
            category = ReflectionCategory.WISDOM
        ),
        SoothingQuote(
            text = "The quieter you become, the more you are able to hear.",
            attribution = "Rumi",
            category = ReflectionCategory.WISDOM
        ),
        SoothingQuote(
            text = "Smile, breathe, and go slowly.",
            attribution = "Thich Nhat Hanh",
            category = ReflectionCategory.WISDOM
        ),
        SoothingQuote(
            text = "Calm mind brings inner strength and self-confidence.",
            attribution = "Dalai Lama",
            category = ReflectionCategory.WISDOM
        ),
        SoothingQuote(
            text = "Still waters run deep.",
            attribution = "Traditional Proverb",
            category = ReflectionCategory.WISDOM
        ),
        SoothingQuote(
            text = "Be like water making its way through cracks—adjust to the object, and you shall find a way around or through it.",
            attribution = "Bruce Lee",
            category = ReflectionCategory.WISDOM
        ),
        SoothingQuote(
            text = "Nothing can bring you peace but yourself.",
            attribution = "Ralph Waldo Emerson",
            category = ReflectionCategory.WISDOM
        ),
        SoothingQuote(
            text = "Adopt the pace of nature: her secret is patience.",
            attribution = "Ralph Waldo Emerson",
            category = ReflectionCategory.WISDOM
        ),
        SoothingQuote(
            text = "Almost everything will work again if you unplug it for a few minutes, including you.",
            attribution = "Anne Lamott",
            category = ReflectionCategory.WISDOM
        ),
        SoothingQuote(
            text = "Within you, there is a stillness and a sanctuary to which you can retreat at any time.",
            attribution = "Hermann Hesse",
            category = ReflectionCategory.WISDOM
        ),
        SoothingQuote(
            text = "A smooth sea never made a skilled sailor.",
            attribution = "English Proverb",
            category = ReflectionCategory.WISDOM
        ),
        SoothingQuote(
            text = "The bamboo that bends is stronger than the oak that resists.",
            attribution = "Japanese Proverb",
            category = ReflectionCategory.WISDOM
        ),
        SoothingQuote(
            text = "Muddy water is best cleared by leaving it alone.",
            attribution = "Alan Watts",
            category = ReflectionCategory.WISDOM
        ),
        SoothingQuote(
            text = "To the mind that is still, the whole universe surrenders.",
            attribution = "Lao Tzu",
            category = ReflectionCategory.WISDOM
        ),
        SoothingQuote(
            text = "Feelings come and go like clouds in a windy sky. Conscious breathing is my anchor.",
            attribution = "Thich Nhat Hanh",
            category = ReflectionCategory.WISDOM
        ),
        SoothingQuote(
            text = "He who lives in harmony with himself lives in harmony with the universe.",
            attribution = "Marcus Aurelius",
            category = ReflectionCategory.WISDOM
        ),
        SoothingQuote(
            text = "Patience is bitter, but its fruit is sweet.",
            attribution = "Aristotle",
            category = ReflectionCategory.WISDOM
        ),
        SoothingQuote(
            text = "Even the darkest night will end and the sun will rise.",
            attribution = "Victor Hugo",
            category = ReflectionCategory.WISDOM
        ),
        SoothingQuote(
            text = "Fall seven times, stand up eight.",
            attribution = "Japanese Proverb",
            category = ReflectionCategory.WISDOM
        ),
        SoothingQuote(
            text = "Do not dwell in the past, do not dream of the future; concentrate the mind on the present moment.",
            attribution = "Zen Proverb",
            category = ReflectionCategory.WISDOM
        ),
        SoothingQuote(
            text = "When you realize nothing is lacking, the whole world belongs to you.",
            attribution = "Lao Tzu",
            category = ReflectionCategory.WISDOM
        ),
        SoothingQuote(
            text = "Let go, or be dragged.",
            attribution = "Zen Proverb",
            category = ReflectionCategory.WISDOM
        ),
        SoothingQuote(
            text = "No snowflake ever falls in the wrong place.",
            attribution = "Zen Proverb",
            category = ReflectionCategory.WISDOM
        ),
        SoothingQuote(
            text = "We suffer more often in imagination than in reality.",
            attribution = "Seneca",
            category = ReflectionCategory.WISDOM
        ),
        SoothingQuote(
            text = "If you want to go fast, go alone. If you want to go far, go together.",
            attribution = "African Proverb",
            category = ReflectionCategory.WISDOM
        ),
        SoothingQuote(
            text = "Keep your face always toward the sunshine—and shadows will fall behind you.",
            attribution = "Walt Whitman",
            category = ReflectionCategory.WISDOM
        ),
        SoothingQuote(
            text = "Happiness is not something ready made. It comes from your own actions.",
            attribution = "Dalai Lama",
            category = ReflectionCategory.WISDOM
        ),
        SoothingQuote(
            text = "In the midst of winter, I found there was, within me, an invincible summer.",
            attribution = "Albert Camus",
            category = ReflectionCategory.WISDOM
        ),
        SoothingQuote(
            text = "Every storm runs out of rain.",
            attribution = "Maya Angelou",
            category = ReflectionCategory.WISDOM
        ),
        SoothingQuote(
            text = "When we are no longer able to change a situation, we are challenged to change ourselves.",
            attribution = "Viktor Frankl",
            category = ReflectionCategory.WISDOM
        ),
        SoothingQuote(
            text = "Tension is who you think you should be. Relaxation is who you are.",
            attribution = "Chinese Proverb",
            category = ReflectionCategory.WISDOM
        ),
        SoothingQuote(
            text = "Out beyond ideas of wrongdoing and rightdoing, there is a field. I’ll meet you there.",
            attribution = "Rumi",
            category = ReflectionCategory.WISDOM
        ),
        SoothingQuote(
            text = "A journey of a thousand miles begins with a single step.",
            attribution = "Lao Tzu",
            category = ReflectionCategory.WISDOM
        ),
        SoothingQuote(
            text = "May the road rise up to meet you. May the wind be always at your back.",
            attribution = "Irish Proverb",
            category = ReflectionCategory.WISDOM
        ),
        SoothingQuote(
            text = "You cannot stop the waves, but you can learn to surf.",
            attribution = "Jon Kabat-Zinn",
            category = ReflectionCategory.WISDOM
        ),
        SoothingQuote(
            text = "Silence is not an absence but a presence.",
            attribution = "Anne D. LeClaire",
            category = ReflectionCategory.WISDOM
        ),
        SoothingQuote(
            text = "The soul always knows what to do to heal itself. The challenge is to silence the mind.",
            attribution = "Caroline Myss",
            category = ReflectionCategory.WISDOM
        ),
        SoothingQuote(
            text = "Do not anticipate trouble, or worry about what may never happen. Keep in the sunlight.",
            attribution = "Benjamin Franklin",
            category = ReflectionCategory.WISDOM
        ),
        SoothingQuote(
            text = "Quiet the mind, and the soul will speak.",
            attribution = "Ma Jaya Sati Bhagavati",
            category = ReflectionCategory.WISDOM
        ),
        SoothingQuote(
            text = "Rest is not idleness; sometimes lying on the grass under trees is the finest use of a day.",
            attribution = "John Lubbock",
            category = ReflectionCategory.WISDOM
        ),
        SoothingQuote(
            text = "He who is not contented with what he has, would not be contented with what he would like to have.",
            attribution = "Socrates",
            category = ReflectionCategory.WISDOM
        ),
        SoothingQuote(
            text = "Live in each season as it passes; breathe the air, drink the drink, taste the fruit.",
            attribution = "Henry David Thoreau",
            category = ReflectionCategory.WISDOM
        ),
        SoothingQuote(
            text = "How we spend our days is, of course, how we spend our lives.",
            attribution = "Annie Dillard",
            category = ReflectionCategory.WISDOM
        ),
        SoothingQuote(
            text = "Slow down and everything you are chasing will come around and catch you.",
            attribution = "John De Paola",
            category = ReflectionCategory.WISDOM
        ),
        SoothingQuote(
            text = "Do not let the behavior of others destroy your inner peace.",
            attribution = "Dalai Lama",
            category = ReflectionCategory.WISDOM
        ),
        SoothingQuote(
            text = "It is not because things are difficult that we do not dare; it is because we do not dare that they are difficult.",
            attribution = "Seneca",
            category = ReflectionCategory.WISDOM
        ),
        SoothingQuote(
            text = "No person has the power to have everything they want, but it is in their power not to want what they don’t have.",
            attribution = "Seneca",
            category = ReflectionCategory.WISDOM
        ),
        SoothingQuote(
            text = "Attention is the rarest and purest form of generosity.",
            attribution = "Simone Weil",
            category = ReflectionCategory.WISDOM
        ),
        SoothingQuote(
            text = "Tell me, what is it you plan to do with your one wild and precious life?",
            attribution = "Mary Oliver",
            category = ReflectionCategory.WISDOM
        ),
        SoothingQuote(
            text = "Be patient toward all that is unsolved in your heart and try to love the questions themselves.",
            attribution = "Rainer Maria Rilke",
            category = ReflectionCategory.WISDOM
        ),
        SoothingQuote(
            text = "Hope is the thing with feathers that perches in the soul.",
            attribution = "Emily Dickinson",
            category = ReflectionCategory.WISDOM
        ),
        SoothingQuote(
            text = "Wealth consists not in having great possessions, but in having few wants.",
            attribution = "Epictetus",
            category = ReflectionCategory.WISDOM
        ),

        // --- BREATHE (36 short somatic breath & physical grounding prompts) ---
        SoothingQuote(
            text = "Inhale softly for four counts. Exhale slowly for six. Let your shoulders drop with the breath.",
            attribution = "4–6 Breath Cue",
            category = ReflectionCategory.BREATHE
        ),
        SoothingQuote(
            text = "Unclench your jaw. Let your tongue rest gently away from the roof of your mouth.",
            attribution = "Body Softening",
            category = ReflectionCategory.BREATHE
        ),
        SoothingQuote(
            text = "Drop your shoulders two inches lower than where they are right now.",
            attribution = "Posture Reset",
            category = ReflectionCategory.BREATHE
        ),
        SoothingQuote(
            text = "Look away from the screen for twenty seconds and rest your gaze on the farthest point in the room.",
            attribution = "20-Second Eye Rest",
            category = ReflectionCategory.BREATHE
        ),
        SoothingQuote(
            text = "Take two quick sips of air in through your nose, then let one long, quiet sigh out through your mouth.",
            attribution = "Physiological Sigh",
            category = ReflectionCategory.BREATHE
        ),
        SoothingQuote(
            text = "Notice the weight of your hands resting on your phone. Relax your grip by ten percent.",
            attribution = "Gentle Grip Check",
            category = ReflectionCategory.BREATHE
        ),
        SoothingQuote(
            text = "Feel both feet resting against the floor. You are supported right where you are.",
            attribution = "Grounding Anchor",
            category = ReflectionCategory.BREATHE
        ),
        SoothingQuote(
            text = "Breathe in for four, hold softly for four, breathe out for four, rest empty for four.",
            attribution = "Box Breathing",
            category = ReflectionCategory.BREATHE
        ),
        SoothingQuote(
            text = "Soften the space right between your eyebrows. There is nothing you need to squint at right now.",
            attribution = "Brow Release",
            category = ReflectionCategory.BREATHE
        ),
        SoothingQuote(
            text = "Name three quiet sounds you can hear in this room right now, without judging any of them.",
            attribution = "Sound Grounding",
            category = ReflectionCategory.BREATHE
        ),
        SoothingQuote(
            text = "Let your next exhale be two seconds longer than your inhale. Your nervous system hears the signal.",
            attribution = "Slow Exhale",
            category = ReflectionCategory.BREATHE
        ),
        SoothingQuote(
            text = "Roll your shoulders back once, slowly, and let your arms hang heavy at your sides.",
            attribution = "Tension Release",
            category = ReflectionCategory.BREATHE
        ),
        SoothingQuote(
            text = "Place one hand over your chest and feel one calm, unhurried rise and fall.",
            attribution = "Heartbeat Check-In",
            category = ReflectionCategory.BREATHE
        ),
        SoothingQuote(
            text = "Notice the temperature of the air entering your nose, and how much warmer it feels leaving.",
            attribution = "Breath Awareness",
            category = ReflectionCategory.BREATHE
        ),
        SoothingQuote(
            text = "Stretch your fingers wide for three seconds, then let them curl naturally into stillness.",
            attribution = "Hand Reset",
            category = ReflectionCategory.BREATHE
        ),
        SoothingQuote(
            text = "Tilt your chin slightly back and lengthen the back of your neck away from the screen.",
            attribution = "Neck Relief",
            category = ReflectionCategory.BREATHE
        ),
        SoothingQuote(
            text = "Take a slow sip of water if some is nearby. Small kindnesses settle the body.",
            attribution = "Hydration Pause",
            category = ReflectionCategory.BREATHE
        ),
        SoothingQuote(
            text = "Close your eyes for three slow breaths. Nothing important will vanish in ten seconds.",
            attribution = "Ten-Second Dark Rest",
            category = ReflectionCategory.BREATHE
        ),
        SoothingQuote(
            text = "Let your belly soften on the inhale instead of holding it tight.",
            attribution = "Belly Breath",
            category = ReflectionCategory.BREATHE
        ),
        SoothingQuote(
            text = "Find one color in the room around you and notice three details about how light touches it.",
            attribution = "Visual Grounding",
            category = ReflectionCategory.BREATHE
        ),
        SoothingQuote(
            text = "Trace one slow breath in as the light brightens, and let go as the light softens.",
            attribution = "Light-Paced Breath",
            category = ReflectionCategory.BREATHE
        ),
        SoothingQuote(
            text = "Pause before unlocking the next thought. Let one quiet breath stand between tasks.",
            attribution = "Transition Breath",
            category = ReflectionCategory.BREATHE
        ),
        SoothingQuote(
            text = "Notice where your body feels most comfortable right now and let your attention rest there for five seconds.",
            attribution = "Ease Anchor",
            category = ReflectionCategory.BREATHE
        ),
        SoothingQuote(
            text = "Gently blink five times to refresh tired eyes, then let your eyelids feel light.",
            attribution = "Eye Comfort",
            category = ReflectionCategory.BREATHE
        ),
        SoothingQuote(
            text = "Inhale steadiness. Exhale hurry. Repeat once more at half the speed.",
            attribution = "Unhurried Rhythm",
            category = ReflectionCategory.BREATHE
        ),
        SoothingQuote(
            text = "Notice the chair or floor holding your weight so your muscles don’t have to do all the work.",
            attribution = "Gravity Rest",
            category = ReflectionCategory.BREATHE
        ),
        SoothingQuote(
            text = "Let your next sigh be completely audible. Letting air out helps let pressure out.",
            attribution = "Quiet Sigh",
            category = ReflectionCategory.BREATHE
        ),
        SoothingQuote(
            text = "Rest your thumbs for a moment. Your hands don’t always have to be scrolling or typing.",
            attribution = "Still Hands",
            category = ReflectionCategory.BREATHE
        ),
        SoothingQuote(
            text = "Turn your head gently to the left, breathe once, then gently to the right, and breathe once.",
            attribution = "Gentle Horizon Turn",
            category = ReflectionCategory.BREATHE
        ),
        SoothingQuote(
            text = "Feel the cool stillness of this moment. Right now, in this breath, you are safe.",
            attribution = "Present Anchor",
            category = ReflectionCategory.BREATHE
        ),
        SoothingQuote(
            text = "Count three unhurried breaths from start to finish before opening another app.",
            attribution = "Three-Breath Gate",
            category = ReflectionCategory.BREATHE
        ),
        SoothingQuote(
            text = "Let your gaze soften so you see the whole screen lightly instead of locking onto one pixel.",
            attribution = "Soft Focus",
            category = ReflectionCategory.BREATHE
        ),
        SoothingQuote(
            text = "Breathe in through the nose like smelling rain, and breathe out like fogging a quiet window.",
            attribution = "Rain Breath",
            category = ReflectionCategory.BREATHE
        ),
        SoothingQuote(
            text = "Wiggle your toes once inside your shoes or socks—a tiny reminder that you live in the physical world.",
            attribution = "Embodied Check",
            category = ReflectionCategory.BREATHE
        ),
        SoothingQuote(
            text = "Lower the volume of your inner rush. One breath, one step, one thing at a time.",
            attribution = "Single-Step Breath",
            category = ReflectionCategory.BREATHE
        ),
        SoothingQuote(
            text = "Exhale all the way to the gentle bottom of the breath, pause a beat, and let the next inhale arrive by itself.",
            attribution = "Natural Rhythm",
            category = ReflectionCategory.BREATHE
        ),

        // --- CALM_NOTE (36 gentle digital-peace & stress-relief reminders) ---
        SoothingQuote(
            text = "Most messages can wait ten quiet minutes. Your peace doesn’t have to.",
            attribution = "Digital Peace",
            category = ReflectionCategory.CALM_NOTE
        ),
        SoothingQuote(
            text = "You are allowed to be unreachable while you catch your breath.",
            attribution = "Quiet Boundary",
            category = ReflectionCategory.CALM_NOTE
        ),
        SoothingQuote(
            text = "Urgent people can still reach you through Priority Shield. Everything else can rest until you pull.",
            attribution = "Priority Calm",
            category = ReflectionCategory.CALM_NOTE
        ),
        SoothingQuote(
            text = "Checking your phone less often makes every real conversation feel richer when you return.",
            attribution = "Intentional Presence",
            category = ReflectionCategory.CALM_NOTE
        ),
        SoothingQuote(
            text = "An empty feed isn’t missing out—it is room to think your own thoughts.",
            attribution = "Mental Clarity",
            category = ReflectionCategory.CALM_NOTE
        ),
        SoothingQuote(
            text = "You don’t owe an instant reply to prove you care.",
            attribution = "Healthy Pace",
            category = ReflectionCategory.CALM_NOTE
        ),
        SoothingQuote(
            text = "Not every notification deserves to interrupt the person sitting right in front of you.",
            attribution = "Present Moment",
            category = ReflectionCategory.CALM_NOTE
        ),
        SoothingQuote(
            text = "Put the phone face down for five minutes if nothing here needs you right now.",
            attribution = "Gentle Invitation",
            category = ReflectionCategory.CALM_NOTE
        ),
        SoothingQuote(
            text = "Your attention is precious. Spend it where it leaves you steadier, not more scattered.",
            attribution = "Attention Care",
            category = ReflectionCategory.CALM_NOTE
        ),
        SoothingQuote(
            text = "Nothing is chasing you right now. You get to decide when to look.",
            attribution = "Pull on Your Terms",
            category = ReflectionCategory.CALM_NOTE
        ),
        SoothingQuote(
            text = "A calm morning starts before the first scroll, not after the last reply.",
            attribution = "Unhurried Start",
            category = ReflectionCategory.CALM_NOTE
        ),
        SoothingQuote(
            text = "You are allowed to leave a message for later when you have the energy to answer warmly.",
            attribution = "Kind Timing",
            category = ReflectionCategory.CALM_NOTE
        ),
        SoothingQuote(
            text = "Let the day be a little quieter than the noise trying to fill it.",
            attribution = "Quiet Choice",
            category = ReflectionCategory.CALM_NOTE
        ),
        SoothingQuote(
            text = "Every time you close a screen peacefully, you give your mind back to yourself.",
            attribution = "Clean Closure",
            category = ReflectionCategory.CALM_NOTE
        ),
        SoothingQuote(
            text = "Notice if you picked up your phone out of habit. It’s always okay to set it right back down.",
            attribution = "Mindful Pick-Up",
            category = ReflectionCategory.CALM_NOTE
        ),
        SoothingQuote(
            text = "Progress doesn’t require frantic speed. Steady and calm finishes the day intact.",
            attribution = "Steady Energy",
            category = ReflectionCategory.CALM_NOTE
        ),
        SoothingQuote(
            text = "What feels loud at noon often feels small by evening. Give it space to settle.",
            attribution = "Perspective",
            category = ReflectionCategory.CALM_NOTE
        ),
        SoothingQuote(
            text = "You do not have to carry every unread message in your head—Nepho is holding them safely for you.",
            attribution = "Held Quietly",
            category = ReflectionCategory.CALM_NOTE
        ),
        SoothingQuote(
            text = "Rest is part of the work, not a reward you have to earn at midnight.",
            attribution = "Permission to Rest",
            category = ReflectionCategory.CALM_NOTE
        ),
        SoothingQuote(
            text = "One calm task finished gently beats ten half-started interruptions.",
            attribution = "Single-Tasking",
            category = ReflectionCategory.CALM_NOTE
        ),
        SoothingQuote(
            text = "Silence on your lock screen is a feature, not an error.",
            attribution = "Calm Design",
            category = ReflectionCategory.CALM_NOTE
        ),
        SoothingQuote(
            text = "If today feels heavy, shrink the horizon to just the next kind, simple step.",
            attribution = "Small Horizon",
            category = ReflectionCategory.CALM_NOTE
        ),
        SoothingQuote(
            text = "Step outside for two minutes of real sky whenever the screen starts to feel too close.",
            attribution = "Open Sky",
            category = ReflectionCategory.CALM_NOTE
        ),
        SoothingQuote(
            text = "You can stay informed without letting the world buzz in your pocket all day.",
            attribution = "Balanced Awareness",
            category = ReflectionCategory.CALM_NOTE
        ),
        SoothingQuote(
            text = "Star what truly matters, clear what doesn’t, and let the rest fade out of sight.",
            attribution = "Light Inbox",
            category = ReflectionCategory.CALM_NOTE
        ),
        SoothingQuote(
            text = "Tonight, let your last ten minutes before sleep belong to stillness instead of feeds.",
            attribution = "Evening Unwind",
            category = ReflectionCategory.CALM_NOTE
        ),
        SoothingQuote(
            text = "Boredom for thirty seconds is where your best, quietest ideas usually sneak back in.",
            attribution = "Creative Quiet",
            category = ReflectionCategory.CALM_NOTE
        ),
        SoothingQuote(
            text = "You have already handled harder days than this one. Move through this hour gently.",
            attribution = "Quiet Assurance",
            category = ReflectionCategory.CALM_NOTE
        ),
        SoothingQuote(
            text = "No badge count measures your worth or your responsiveness.",
            attribution = "Zero Pressure",
            category = ReflectionCategory.CALM_NOTE
        ),
        SoothingQuote(
            text = "Give yourself the same patience you effortlessly offer to someone you love.",
            attribution = "Self-Kindness",
            category = ReflectionCategory.CALM_NOTE
        ),
        SoothingQuote(
            text = "Protect one small pocket of quiet today where nobody needs anything from you.",
            attribution = "Protected Quiet",
            category = ReflectionCategory.CALM_NOTE
        ),
        SoothingQuote(
            text = "Your phone is a tool you pick up—never a bell you have to jump for.",
            attribution = "Tool, Not Boss",
            category = ReflectionCategory.CALM_NOTE
        ),
        SoothingQuote(
            text = "Doing less with a clear mind often accomplishes more than rushing with a crowded one.",
            attribution = "Clear Focus",
            category = ReflectionCategory.CALM_NOTE
        ),
        SoothingQuote(
            text = "When everything asks for attention at once, choose the quietest essential thing first.",
            attribution = "Calm Priority",
            category = ReflectionCategory.CALM_NOTE
        ),
        SoothingQuote(
            text = "It is completely fine to end the day with a few small things waiting calmly for tomorrow.",
            attribution = "Evening Closure",
            category = ReflectionCategory.CALM_NOTE
        ),
        SoothingQuote(
            text = "Right now, all is clear. Take this quiet moment with you when you set the phone down.",
            attribution = "Carry the Calm",
            category = ReflectionCategory.CALM_NOTE
        )
    )

    fun initialIndex(seedMillis: Long = System.currentTimeMillis()): Int {
        if (quotes.isEmpty()) return 0
        val bucket = (seedMillis / 60_000L).toInt()
        return Math.floorMod(bucket, quotes.size)
    }

    fun nextIndex(currentIndex: Int): Int {
        if (quotes.size <= 1) return 0
        return (currentIndex + 1) % quotes.size
    }

    /**
     * Generates a deterministic non-repeating permutation of all catalog indices so
     * every reflection is shown once before the deck reshuffles.
     */
    fun shuffledDeck(
        seed: Long = System.currentTimeMillis(),
        avoidFirstIndex: Int? = null
    ): List<Int> {
        if (quotes.isEmpty()) return emptyList()
        val indices = MutableList(quotes.size) { it }
        val rng = Random(seed)
        for (i in indices.lastIndex downTo 1) {
            val j = rng.nextInt(i + 1)
            val tmp = indices[i]
            indices[i] = indices[j]
            indices[j] = tmp
        }
        if (avoidFirstIndex != null && indices.size > 1 && indices[0] == avoidFirstIndex) {
            val swapWith = 1 + rng.nextInt(indices.size - 1)
            val tmp = indices[0]
            indices[0] = indices[swapWith]
            indices[swapWith] = tmp
        }
        return indices
    }
}

/**
 * Returns true when all currently visible home sections are minimized.
 */
fun areAllVisibleSectionsMinimized(homeSections: HomeSectionPrefs): Boolean {
    val visibleSections = HomeSectionId.entries.filter { homeSections.isVisible(it) }
    return visibleSections.isNotEmpty() && visibleSections.all { homeSections.isMinimized(it) }
}

/**
 * Serene reflection card framed with Nepho's calming breathing glow and border light sweep.
 * Cycles through 126 local quotes, breath prompts, and calm notes using a non-repeating
 * shuffled deck by default, or deterministic sequential order when [initialQuoteIndex] is fixed.
 */
@Composable
fun SoothingQuotesCard(
    modifier: Modifier = Modifier,
    initialQuoteIndex: Int? = null,
    onStartMeditation: (() -> Unit)? = null
) {
    val palette = LocalNephoPalette.current
    val lightingPhase = LocalCalmLightingPhase.current
    val quotes = SoothingQuotesCatalog.quotes

    // Fixed sequential mode when caller provides an explicit initial index (e.g. deterministic UI tests);
    // otherwise use a non-repeating shuffled deck that reshuffles cleanly after visiting all 126 entries.
    val sequentialMode = initialQuoteIndex != null
    var sequentialIndex by rememberSaveable(initialQuoteIndex) {
        mutableIntStateOf((initialQuoteIndex ?: 0).coerceIn(0, (quotes.size - 1).coerceAtLeast(0)))
    }
    var deckSeed by rememberSaveable { mutableLongStateOf(System.currentTimeMillis()) }
    var deckCursor by rememberSaveable { mutableIntStateOf(0) }
    var avoidRepeatIndex by rememberSaveable { mutableIntStateOf(-1) }

    val shuffledOrder = remember(deckSeed, avoidRepeatIndex) {
        SoothingQuotesCatalog.shuffledDeck(
            seed = deckSeed,
            avoidFirstIndex = avoidRepeatIndex.takeIf { it >= 0 }
        )
    }

    val activeQuoteIndex = if (sequentialMode) {
        sequentialIndex
    } else {
        shuffledOrder[deckCursor.coerceIn(0, (shuffledOrder.size - 1).coerceAtLeast(0))]
    }
    val currentQuote = quotes[activeQuoteIndex]

    val categoryAccent = when (currentQuote.category) {
        ReflectionCategory.WISDOM -> palette.calmBlueBright
        ReflectionCategory.BREATHE -> palette.emerald
        ReflectionCategory.CALM_NOTE -> palette.secondaryAccent
    }
    val categoryLabelRes = when (currentQuote.category) {
        ReflectionCategory.WISDOM -> R.string.reflection_category_wisdom
        ReflectionCategory.BREATHE -> R.string.reflection_category_breathe
        ReflectionCategory.CALM_NOTE -> R.string.reflection_category_calm_note
    }
    val cardShape = RoundedCornerShape(20.dp)
    var showMeditationOption by rememberSaveable { mutableStateOf(false) }

    val cycleQuote = {
        if (sequentialMode) {
            sequentialIndex = SoothingQuotesCatalog.nextIndex(sequentialIndex)
        } else if (deckCursor + 1 < shuffledOrder.size) {
            deckCursor += 1
        } else {
            avoidRepeatIndex = activeQuoteIndex
            deckSeed += 7919L
            deckCursor = 0
        }
    }

    // Gently rotate reflections during quiet idle viewing unless the user chose Still mode.
    LaunchedEffect(activeQuoteIndex, lightingPhase.isMotionEnabled) {
        if (!lightingPhase.isMotionEnabled) return@LaunchedEffect
        delay(28_000L)
        cycleQuote()
    }

    Surface(
        shape = cardShape,
        color = palette.surface,
        modifier = modifier
            .fillMaxWidth()
            .clip(cardShape)
            .calmingLitBorder(
                accentColor = palette.calmBlue,
                cornerRadius = 20.dp,
                strokeWidth = 1.4.dp,
                intensity = CalmBorderIntensity.ACTIVE
            )
            .clickable {
                cycleQuote()
                // Tapping the reflection gently introduces the meditation session option
                if (onStartMeditation != null) showMeditationOption = true
            }
            .testTag("soothing_quotes_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .drawBehind {
                    if (size.width <= 0f || size.height <= 0f) return@drawBehind
                    val breath = lightingPhase.breath.coerceIn(0f, 1f)
                    // Draw-phase breathing surface tint (zero recompositions per frame)
                    drawRect(
                        color = lerp(
                            palette.surface,
                            palette.calmBlueSurface,
                            0.32f + breath * 0.28f
                        )
                    )
                    if (lightingPhase.style == CalmLightingStyle.OFF) return@drawBehind
                    val scale = lightingPhase.glowScale
                    val sweepCenterX = if (lightingPhase.style == CalmLightingStyle.STILL_MIST) {
                        size.width * 0.5f
                    } else {
                        (-0.25f + lightingPhase.sweep * 1.5f) * size.width
                    }
                    val halfSpan = size.width * 0.48f
                    val edgeAlpha = ((0.08f + breath * 0.08f) * scale).coerceIn(0f, 0.26f)
                    val peakAlpha = ((0.14f + breath * 0.10f) * scale).coerceIn(0f, 0.36f)
                    drawRect(
                        brush = Brush.horizontalGradient(
                            colorStops = arrayOf(
                                0.0f to Color.Transparent,
                                0.35f to palette.calmBlue.copy(alpha = edgeAlpha),
                                0.50f to palette.calmBlueBright.copy(alpha = peakAlpha),
                                0.65f to palette.calmBlue.copy(alpha = edgeAlpha),
                                1.0f to Color.Transparent
                            ),
                            startX = sweepCenterX - halfSpan,
                            endX = sweepCenterX + halfSpan
                        )
                    )
                }
                .padding(start = 18.dp, end = 10.dp, top = 12.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.AutoAwesome,
                        contentDescription = null,
                        tint = palette.calmBlueBright,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = stringResource(R.string.quotes_card_header),
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 0.8.sp
                        ),
                        color = palette.calmBlueBright
                    )
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(categoryAccent.copy(alpha = 0.14f))
                            .padding(horizontal = 8.dp, vertical = 2.dp)
                            .testTag("soothing_quote_category")
                    ) {
                        Text(
                            text = stringResource(categoryLabelRes),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Medium,
                                letterSpacing = 0.3.sp
                            ),
                            color = categoryAccent
                        )
                    }
                }
                IconButton(
                    onClick = cycleQuote,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("soothing_quote_next_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Refresh,
                        contentDescription = stringResource(R.string.quotes_card_next_desc),
                        tint = palette.calmBlueBright.copy(alpha = 0.88f),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            val enterDurationMs = if (lightingPhase.isMotionEnabled) {
                (lightingPhase.transitionDurationMs * 1.3f).toInt().coerceAtLeast(180)
            } else {
                0
            }
            val exitDurationMs = if (lightingPhase.isMotionEnabled) {
                (lightingPhase.transitionDurationMs * 0.8f).toInt().coerceAtLeast(120)
            } else {
                0
            }
            AnimatedContent(
                targetState = currentQuote,
                transitionSpec = {
                    if (enterDurationMs == 0) {
                        fadeIn(tween(0)).togetherWith(fadeOut(tween(0)))
                    } else {
                        (fadeIn(animationSpec = tween(enterDurationMs)) +
                            slideInVertically(animationSpec = tween(enterDurationMs)) { it / 8 })
                            .togetherWith(
                                fadeOut(animationSpec = tween(exitDurationMs)) +
                                    slideOutVertically(animationSpec = tween(exitDurationMs)) { -it / 8 }
                            )
                    }
                },
                label = "soothing_quote_transition"
            ) { quote ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(end = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = if (quote.category == ReflectionCategory.WISDOM) {
                            "“${quote.text}”"
                        } else {
                            quote.text
                        },
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontStyle = if (quote.category == ReflectionCategory.WISDOM) {
                                FontStyle.Italic
                            } else {
                                FontStyle.Normal
                            },
                            fontWeight = FontWeight.Normal,
                            lineHeight = 25.sp
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.testTag("soothing_quote_text")
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "— ${quote.attribution}",
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = FontWeight.Medium,
                                letterSpacing = 0.4.sp
                            ),
                            color = categoryAccent,
                            modifier = Modifier.testTag("soothing_quote_attribution")
                        )
                        Text(
                            text = stringResource(R.string.quotes_card_tap_hint),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f)
                        )
                    }
                }
            }

            if (onStartMeditation != null) {
                AnimatedVisibility(visible = showMeditationOption) {
                    TextButton(
                        onClick = onStartMeditation,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("quote_meditation_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.SelfImprovement,
                            contentDescription = null,
                            tint = palette.calmBlueBright,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.quotes_meditation_option),
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = 0.4.sp
                            ),
                            color = palette.calmBlueBright
                        )
                    }
                }
            }
        }
    }
}
