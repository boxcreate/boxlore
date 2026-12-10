package cx.aswin.boxlore.sync

import android.content.Context
import com.posthog.PostHog
import cx.aswin.boxlore.core.analytics.PostHogStartup
import java.io.File
import java.nio.file.Files

/**
 * A PostHog rollout flag that fails closed and keeps one value for the whole process:
 * - **Default off.** With no PostHog answer (not ready, flag missing, a non-boolean value, an
 *   error) the last known answer is used, and without one the switch is off.
 * - **Last known answer.** Every boolean answer PostHog gives is saved in [lastKnown], which lives
 *   in `noBackupFilesDir` so a restore or device transfer never carries another phone's answer.
 * - **Fixed for the process.** The first [isOn] decides the value. Answers loaded later (see
 *   [remember]) only update [lastKnown] for the next process, so what the switch guards never
 *   changes while the app runs.
 * - **Exposure only when known.** PostHog's `$feature_flag_called` is recorded once, when the
 *   process value comes from a live PostHog answer, and the process uses the value that exposure
 *   read returned. A value from [lastKnown] or the default records nothing, so devices that never
 *   get an answer don't count toward the rollout.
 *
 * **Rolling back.** Keep the flag active and set its release condition to 0%, so PostHog answers
 * `false` and each phone saves it. Disabling or deleting the flag leaves it out of PostHog's
 * answer, which counts as no answer here, so a phone that saved `true` would stay on.
 *
 * @param flag the PostHog flag key.
 * @param readFlag PostHog's raw flag value, recording an exposure when `sendExposure` is true;
 *   null while PostHog is still starting. Replaced in tests.
 */
internal open class ProcessRolloutSwitch(
    val flag: String,
    private val readFlag: (sendExposure: Boolean) -> Any?,
    private val lastKnown: LastKnownFlag,
) {
    private val lock = Any()

    @Volatile
    private var processValue: Boolean? = null

    /** This process's value; decided on the first call and never changed afterwards. */
    fun isOn(): Boolean {
        processValue?.let { return it }
        return synchronized(lock) {
            processValue ?: decide().also { processValue = it }
        }
    }

    /**
     * Saves a freshly loaded [answer] (PostHog's raw value of [flag]) for the next process, without
     * changing this process's value or recording an exposure. A non-boolean answer keeps the saved
     * one. Called by [RolloutFlagMemory] when PostHog finishes loading flags.
     */
    fun remember(answer: Any?) {
        knownValue(answer)?.let(lastKnown::write)
    }

    private fun decide(): Boolean {
        val first = readLive(sendExposure = false) ?: return lastKnown.read() ?: false
        // The exposure read is the value this process uses, so the recorded response matches it
        // even when a flag load lands between the two reads. If that read has no boolean answer
        // (the flag vanished in between, or recording threw), the first answer is used.
        val live = readLive(sendExposure = true) ?: first
        lastKnown.write(live)
        return live
    }

    private fun readLive(sendExposure: Boolean): Boolean? =
        runCatching { knownValue(readFlag(sendExposure)) }.getOrNull()

    companion object {
        /** Only a boolean answer is known; a missing flag, a variant string or anything else is not. */
        internal fun knownValue(raw: Any?): Boolean? = raw as? Boolean

        /** PostHog's live reader for [flag]: no answer until PostHog is set up. */
        internal fun postHogReader(flag: String): (Boolean) -> Any? = { sendExposure ->
            if (PostHogStartup.isReady) PostHog.getFeatureFlag(flag, null, sendExposure) else null
        }

        /** The saved answer for [fileName] under `noBackupFilesDir`; see [FileLastKnownFlag]. */
        internal fun savedAnswer(context: Context, fileName: String): LastKnownFlag =
            FileLastKnownFlag(File(context.applicationContext.noBackupFilesDir, fileName))
    }
}

/**
 * The `home_server_rows` rollout flag: whether Home's time-of-day section comes from boxlore's
 * server (on) or the section built into the app (off). Off without an answer and fixed for the
 * process, so setting it off stops server sections at the next app start; see [ProcessRolloutSwitch].
 */
internal object HomeServerRowsSwitch {
    /** PostHog flag key. */
    const val FLAG = "home_server_rows"

    /** Saved last known answer under `noBackupFilesDir`. */
    internal const val LAST_KNOWN_FILE = "home_server_rows_flag"

    /** Production switch: reads PostHog once it is set up, saves answers in `noBackupFilesDir`. */
    fun create(context: Context): ProcessRolloutSwitch =
        ProcessRolloutSwitch(
            flag = FLAG,
            readFlag = ProcessRolloutSwitch.postHogReader(FLAG),
            lastKnown = ProcessRolloutSwitch.savedAnswer(context, LAST_KNOWN_FILE),
        )
}

/** A saved boolean flag answer; null when none was saved or it can't be read. */
internal interface LastKnownFlag {
    fun read(): Boolean?

    fun write(value: Boolean)
}

/**
 * [LastKnownFlag] in one small file holding `1` or `0`. Writes go to a temporary file that
 * replaces the old one, so a crash mid-write leaves the previous answer. Failures are silent:
 * an unreadable file counts as no answer, and a failed write keeps the old one.
 */
internal class FileLastKnownFlag(private val file: File) : LastKnownFlag {
    @Synchronized
    override fun read(): Boolean? =
        runCatching {
            when (file.takeIf { it.isFile }?.readText()?.trim()) {
                "1" -> true
                "0" -> false
                else -> null
            }
        }.getOrNull()

    @Synchronized
    override fun write(value: Boolean) {
        runCatching {
            val text = if (value) "1" else "0"
            if (file.isFile && file.readText().trim() == text) return
            file.parentFile?.mkdirs()
            val temp = File(file.parentFile, "${file.name}.tmp")
            try {
                temp.writeText(text)
                if (!temp.renameTo(file)) file.writeText(text)
            } finally {
                Files.deleteIfExists(temp.toPath())
            }
        }
    }
}
