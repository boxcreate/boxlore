package cx.aswin.boxlore.core.playback

import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import cx.aswin.boxlore.core.model.Episode

/**
 * Adds [item] where [insertAt] is in [queue]: after the nearest entry before it that the player
 * holds (a Cast receiver goes without some, [CastSkippedEpisodes]), or last when it holds none.
 */
internal fun Player.addQueuedMediaItem(item: MediaItem, queue: List<Episode>, insertAt: Int) {
    val mediaIds = (0 until mediaItemCount).map { getMediaItemAt(it).mediaId }
    val before = queue.take(insertAt).asReversed().map { QueueMath.mediaIndexOfEpisode(mediaIds, it.id) }.firstOrNull { it >= 0 } ?: -1
    if (before in 0 until mediaIds.lastIndex) addMediaItem(before + 1, item) else addMediaItem(item)
}
