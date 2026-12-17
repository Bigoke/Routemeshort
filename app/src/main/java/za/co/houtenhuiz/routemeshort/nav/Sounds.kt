package za.co.houtenhuiz.routemeshort.nav

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import za.co.houtenhuiz.routemeshort.core.Alert
import za.co.houtenhuiz.routemeshort.core.NavProgress
import za.co.houtenhuiz.routemeshort.core.Turn
import za.co.houtenhuiz.routemeshort.data.Prompt
import za.co.houtenhuiz.routemeshort.data.Settings
import za.co.houtenhuiz.routemeshort.data.Voice
import java.util.Locale
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sin

/** Soft chimes made in code, short spoken phrases and vibration. Music is lowered while they play. */
class Sounds(context: Context, private val walking: Boolean, private val settings: () -> Settings) {
    private val prompt get() = settings().prompt(walking)
    private val speaks get() = prompt == Prompt.VOICE || prompt == Prompt.BOTH
    private val rings get() = prompt == Prompt.SOUND || prompt == Prompt.BOTH
    private val audio = context.getSystemService(AudioManager::class.java)
    private val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= 31) context.getSystemService(VibratorManager::class.java)?.defaultVibrator
    else @Suppress("DEPRECATION") context.getSystemService(Vibrator::class.java)
    private val main = Handler(Looper.getMainLooper())
    private val attrs = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK).setAudioAttributes(attrs).build()
    private var ready = false
    // Always loaded, so the voice can be switched on halfway through a drive
    private val tts: TextToSpeech? = TextToSpeech(context) { s -> ready = s == TextToSpeech.SUCCESS; if (ready) prepare(); waiting?.let { w -> waiting = null; say(w) } }
    private var waiting: String? = null
    private var language: Voice? = null
    private val release = Runnable { audio.abandonAudioFocusRequest(focus) }

    private fun prepare() {
        language = settings().voice
        tts?.setAudioAttributes(attrs)
        val want = if (settings().voice == Voice.AFRIKAANS) Locale("af", "ZA") else Locale("en", "ZA")
        val r = tts?.setLanguage(want) ?: return
        if (r < 0) tts.setLanguage(if (settings().voice == Voice.AFRIKAANS) Locale("nl") else Locale.UK)
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) {}
            override fun onDone(id: String?) { main.postDelayed(release, 200) }
            @Deprecated("Deprecated in Java") override fun onError(id: String?) { main.post(release) }
        })
    }

    fun alert(a: Alert, p: NavProgress) {
        when (a) {
            Alert.FAR -> chime(659.0 to 0.0)
            Alert.NEAR -> chime(784.0 to 0.0)
            Alert.TURN -> chime(784.0 to 0.0, 1047.0 to 0.16)
            Alert.ARRIVED -> chime(659.0 to 0.0, 784.0 to 0.16, 1047.0 to 0.32)
        }
        buzz(when (a) { Alert.FAR -> longArrayOf(0, 60); Alert.NEAR -> longArrayOf(0, 120); Alert.TURN -> longArrayOf(0, 160, 110, 160); Alert.ARRIVED -> longArrayOf(0, 400) })
        say(Phrases.forAlert(a, p, settings().voice, settings().showStreet))
    }

    /** A falling tone that sounds clearly different from the turn chimes. */
    fun offRoute() { chime(523.0 to 0.0, 392.0 to 0.18); buzz(longArrayOf(0, 80, 80, 80, 80, 80)); say(if (settings().voice == Voice.AFRIKAANS) "Nuwe roete" else "New route") }
    /** Late for an appointment, or bad weather ahead. */
    fun warn(text: String) { chime(440.0 to 0.0, 440.0 to 0.25); say(text) }

    /** Lets the user hear what the current choice sounds like. */
    fun example() = alert(Alert.NEAR, NavProgress(Turn.RIGHT, 0, "Zastron Street", 300.0, 1000.0, 60.0, false, false, emptyList()))

    private fun buzz(p: LongArray) { if (settings().vibrate) vibrator?.vibrate(VibrationEffect.createWaveform(p, -1)) }

    private fun say(text: String?) {
        if (text == null || !speaks) return
        if (!ready) { waiting = text; return }
        if (language != settings().voice) prepare()
        main.removeCallbacks(release)
        main.postDelayed({ audio.requestAudioFocus(focus); tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "nav") }, if (rings) 600 else 0)
    }

    private fun chime(vararg notes: Pair<Double, Double>) {
        if (!rings) return
        val rate = 44100
        val len = ((notes.maxOf { it.second } + 0.55) * rate).toInt()
        val mix = DoubleArray(len)
        for ((f, at) in notes) {
            val s = (at * rate).toInt()
            for (i in s until len) {
                val t = (i - s).toDouble() / rate
                val env = min(1.0, t / 0.008) * exp(-t * 7.5)
                mix[i] += env * (sin(2 * PI * f * t) + 0.25 * sin(4 * PI * f * t) + 0.08 * sin(6 * PI * f * t))
            }
        }
        val pcm = ShortArray(len) { (mix[it] * 0.42 * 32767 * min(1.0, (len - it) / 900.0)).toInt().coerceIn(-32767, 32767).toShort() }
        runCatching {
            main.removeCallbacks(release)
            audio.requestAudioFocus(focus)
            val track = AudioTrack.Builder().setAudioAttributes(attrs)
                .setAudioFormat(AudioFormat.Builder().setSampleRate(rate).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                .setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(len * 2).build()
            track.write(pcm, 0, len); track.play()
            val ms = len * 1000L / rate
            main.postDelayed({ track.release() }, ms + 300)
            main.postDelayed(release, ms + if (speaks) 4000 else 100)
        }
    }

    fun close() { main.postDelayed({ tts?.shutdown(); audio.abandonAudioFocusRequest(focus) }, 2500) }
}

object Phrases {
    fun forAlert(a: Alert, p: NavProgress, v: Voice, street: Boolean = false): String? {
        val af = v == Voice.AFRIKAANS
        if (a == Alert.ARRIVED) return if (af) "Jy het aangekom" else "You have arrived"
        val what = turn(p.turn, p.exit, af) ?: return null
        val onto = if (street && p.street.isNotBlank() && a != Alert.FAR) (if (af) ", in " else ", into ") + p.street else ""
        if (a == Alert.TURN) return what + onto
        val m = p.toTurn
        val d = when {
            m >= 950 && af -> "%.1f kilometer".format(Locale.US, m / 1000).replace(".0", "").replace(".", " komma ")
            m >= 950 -> "%.1f kilometres".format(Locale.US, m / 1000).replace(".0", "").replace("1 kilometres", "1 kilometre")
            else -> "${(Math.round(m / 50) * 50).coerceAtLeast(if (m < 40) 30 else 50)} " + if (af) "meter" else "metres"
        }
        return (if (af) "$what oor $d" else "$what in $d") + onto
    }

    private fun turn(t: Turn, exit: Int, af: Boolean): String? = when (t) {
        Turn.LEFT -> if (af) "Links" else "Left"
        Turn.RIGHT -> if (af) "Regs" else "Right"
        Turn.SHARP_LEFT -> if (af) "Skerp links" else "Sharp left"
        Turn.SHARP_RIGHT -> if (af) "Skerp regs" else "Sharp right"
        Turn.SLIGHT_LEFT -> if (af) "Hou links" else "Keep left"
        Turn.SLIGHT_RIGHT -> if (af) "Hou regs" else "Keep right"
        Turn.UTURN -> if (af) "Maak 'n U-draai" else "Make a U-turn"
        Turn.ROUNDABOUT -> if (af) (if (exit > 0) "Sirkel, uitgang $exit" else "Sirkel") else if (exit > 0) "Circle, exit $exit" else "Circle"
        else -> null
    }
}
