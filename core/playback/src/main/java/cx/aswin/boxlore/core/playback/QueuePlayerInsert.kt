package cx.aswin.boxlore.core.playback

import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import cx.aswin.boxlore.core.model.Episode

/** Adds [item] where [insertAt] is in [queue]: after the entry before it, or last when the player doesn't hold that entry. */
internal fun Player.addQueuedMediaItem(item: MediaItem, queue: List<Episode>, insertAt: Int) {
    val mediaIds = (0 until mediaItemCount).map { getMediaItemAt(it).mediaId }
    val before = queue.getOrNull(insertAt - 1)?.let { QueueMath.mediaIndexOfEpisode(mediaIds, it.id) } ?: -1
    if (before in 0 until mediaIds.lastIndex) addMediaItem(before + 1, item) else addMediaItem(item)
}
