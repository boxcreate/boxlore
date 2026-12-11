package cx.aswin.boxlore.sync

import android.content.Context

/**
 * The `feed_first` rollout flag: whether show pages read the show's own feed (on) or the server's
 * episode list (off). Unlike [FeedFixSwitches], this is a rollout, so it fails closed and keeps one
 * value per process ([ProcessRolloutSwitch]): a page's episode source never switches while the app
 * runs.
 *
 * **Rolling back.** Keep `feed_first` active and set its release condition to 0%, so PostHog
 * answers `false` and each phone saves it. Never disable or delete the flag before sunset step S7:
 * PostHog leaves a disabled or deleted flag out of its answer, which counts as no answer here, so
 * a phone that saved `true` would stay on the feed-first source in every later process.
 *
 * Added in P4 (own episode IDs, plan section 11 "P4: App v2 build", Rollback).
 *
 * LEGACY(own-ids): staged feed-first rollout. Remove at sunset step S7 (MIGRATION.md §6) once
 * `feed_first` has been at 100% for 30 days.
 *
 * @param readFlag PostHog's raw flag value, recording an exposure when `sendExposure` is true;
 *   null while PostHog is still starting. Replaced in tests.
 */
internal class FeedFirstSwitch(
    readFlag: (sendExposure: Boolean) -> Any?,
    lastKnown: LastKnownFlag,
) : ProcessRolloutSwitch(FLAG, readFlag, lastKnown) {
    companion object {
        /** PostHog flag key. Rolled out 10% → 50% → 100%. */
        const val FLAG = "feed_first"

        /** Saved last known answer under `noBackupFilesDir`; see [FileLastKnownFlag]. */
        internal const val LAST_KNOWN_FILE = "feed_first_flag"

        /** Production switch: reads PostHog once it is set up, saves answers in `noBackupFilesDir`. */
        fun create(context: Context): FeedFirstSwitch =
            FeedFirstSwitch(
                readFlag = ProcessRolloutSwitch.postHogReader(FLAG),
                lastKnown = ProcessRolloutSwitch.savedAnswer(context, LAST_KNOWN_FILE),
            )
    }
}
