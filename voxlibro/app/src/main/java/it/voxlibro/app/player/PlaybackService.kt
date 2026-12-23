package it.voxlibro.app.player

import android.app.PendingIntent
import android.content.Intent
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.*
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import it.voxlibro.app.App
import it.voxlibro.app.MainActivity
import it.voxlibro.app.data.Book
import kotlinx.coroutines.guava.future
import java.io.File

/** Servizio in primo piano: tiene viva la lettura a schermo spento e pubblica i controlli di sistema e Android Auto. */
@OptIn(UnstableApi::class)
class PlaybackService : MediaLibraryService() {
    private lateinit var session: MediaLibrarySession
    private val app get() = application as App

    override fun onCreate() {
        super.onCreate()
        val ui = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java).putExtra("player", true), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val buttons = listOf(
            CommandButton.Builder(CommandButton.ICON_SKIP_BACK_15).setPlayerCommand(androidx.media3.common.Player.COMMAND_SEEK_BACK).setDisplayName("Indietro di 15 secondi").setSlots(CommandButton.SLOT_BACK).build(),
            CommandButton.Builder(CommandButton.ICON_SKIP_FORWARD_30).setPlayerCommand(androidx.media3.common.Player.COMMAND_SEEK_FORWARD).setDisplayName("Avanti di 30 secondi").setSlots(CommandButton.SLOT_FORWARD).build(),
        )
        session = MediaLibrarySession.Builder(this, app.narrator.session, Callback()).setSessionActivity(ui).setMediaButtonPreferences(buttons).build()
        setMediaNotificationProvider(DefaultMediaNotificationProvider.Builder(this).build().apply { setSmallIcon(it.voxlibro.app.R.drawable.ic_stat) })
    }

    override fun onGetSession(c: MediaSession.ControllerInfo) = session

    override fun onTaskRemoved(rootIntent: Intent?) { if (!app.narrator.now.value.playing) stopSelf() }

    override fun onDestroy() { app.narrator.stop(); session.release(); super.onDestroy() }

    private inner class Callback : MediaLibrarySession.Callback {
        private fun item(b: Book) = MediaItem.Builder().setMediaId("book:${b.id}").setMediaMetadata(
            MediaMetadata.Builder().setTitle(b.title).setArtist(b.author).setIsPlayable(true).setIsBrowsable(false).setMediaType(MediaMetadata.MEDIA_TYPE_AUDIO_BOOK)
                .apply { b.cover?.let { c -> setArtworkData(runCatching { File(c).takeIf { it.length() < 300_000 }?.readBytes() }.getOrNull(), MediaMetadata.PICTURE_TYPE_FRONT_COVER) } }.build(),
        ).build()

        private val root = MediaItem.Builder().setMediaId("root").setMediaMetadata(MediaMetadata.Builder().setTitle("Libreria").setIsPlayable(false).setIsBrowsable(true).setMediaType(MediaMetadata.MEDIA_TYPE_FOLDER_AUDIO_BOOKS).build()).build()

        override fun onGetLibraryRoot(s: MediaLibrarySession, c: MediaSession.ControllerInfo, p: LibraryParams?) = Futures.immediateFuture(LibraryResult.ofItem(root, p))

        override fun onGetChildren(s: MediaLibrarySession, c: MediaSession.ControllerInfo, parentId: String, page: Int, pageSize: Int, p: LibraryParams?): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> =
            app.scope.future { LibraryResult.ofItemList(app.library.dao.allNow().drop(page * pageSize).take(pageSize).map(::item), p) }

        override fun onGetItem(s: MediaLibrarySession, c: MediaSession.ControllerInfo, id: String): ListenableFuture<LibraryResult<MediaItem>> =
            app.scope.future { id.removePrefix("book:").toLongOrNull()?.let { app.library.dao.get(it) }?.let { LibraryResult.ofItem(item(it), null) } ?: LibraryResult.ofError(SessionError.ERROR_BAD_VALUE) }

        override fun onAddMediaItems(s: MediaSession, c: MediaSession.ControllerInfo, items: MutableList<MediaItem>) = Futures.immediateFuture(items)

        /** Tasto play delle cuffie ad app chiusa: riprende l'ultimo libro. */
        override fun onPlaybackResumption(s: MediaSession, c: MediaSession.ControllerInfo, isForPlayback: Boolean): ListenableFuture<MediaSession.MediaItemsWithStartPosition> = app.scope.future {
            val b = app.library.dao.allNow().filter { it.lastPlayedAt > 0 }.maxByOrNull { it.lastPlayedAt } ?: throw UnsupportedOperationException()
            MediaSession.MediaItemsWithStartPosition(listOf(item(b)), 0, 0)
        }
    }
}
