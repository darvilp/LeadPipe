package org.schabi.newpipe.local.playlist

import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import org.schabi.newpipe.R
import org.schabi.newpipe.database.playlist.PlaylistStreamEntry
import java.io.File
import java.util.concurrent.TimeUnit

class PlaylistShareProvider : FileProvider()

object PlaylistShare {
    // Keep ample space for chooser metadata and other transactions sharing the Binder buffer.
    private const val MAX_INLINE_CHARS = 32 * 1024

    @JvmStatic
    fun prepare(context: Context, name: String, rows: List<PlaylistStreamEntry>, titles: Boolean): Intent {
        val lines = rows.joinToString("\n") {
            val track = it.streamEntity
            if (titles) context.getString(R.string.video_details_list_item, track.title, track.url)
            else track.url
        }
        val text = if (titles) context.getString(R.string.share_playlist_content_details, name, lines) else lines
        return Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TITLE, name.take(256))
            putExtra(Intent.EXTRA_SUBJECT, name.take(256))
            if (text.length <= MAX_INLINE_CHARS) {
                putExtra(Intent.EXTRA_TEXT, text)
            } else {
                val dir = File(context.cacheDir, "playlist-shares")
                dir.mkdirs()
                val cutoff = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(1)
                dir.listFiles()?.filter { it.lastModified() < cutoff }?.forEach { it.delete() }
                val file = File.createTempFile("playlist-", ".txt", dir)
                file.writeText(text)
                val uri = FileProvider.getUriForFile(context, context.packageName + ".playlistshares", file)
                putExtra(Intent.EXTRA_STREAM, uri)
                clipData = ClipData.newRawUri("playlist", uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
    }
}
