package com.jamvello.playback

import android.app.PendingIntent
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.jamvello.data.playback.AudioLibrary

/** Owns the player, so that music continues in the background, with controls in the notification area. */
class PlaybackService : MediaSessionService() {
    private var session: MediaSession? = null

    @OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()
        val music = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()
        val player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(
                DefaultMediaSourceFactory(this)
                    .setDataSourceFactory { SongDataSource(library) }
                    .setLoadErrorHandlingPolicy(SongErrorPolicy()),
            )
            .setAudioAttributes(music, true) // Gives way to calls and other players.
            .setHandleAudioBecomingNoisy(true) // Pauses when headphones are unplugged.
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
        val builder = MediaSession.Builder(this, player).setCallback(SongResolver)
        packageManager.getLaunchIntentForPackage(packageName)?.let {
            builder.setSessionActivity(PendingIntent.getActivity(this, 0, it, PendingIntent.FLAG_IMMUTABLE))
        }
        session = builder.build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onDestroy() {
        session?.run {
            player.release()
            release()
        }
        session = null
        super.onDestroy()
    }

    /** Media3 doesn't pass on an item's address, except as a request that the service has to accept. */
    private object SongResolver : MediaSession.Callback {
        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: List<MediaItem>,
        ): ListenableFuture<List<MediaItem>> = Futures.immediateFuture(
            mediaItems.map { it.buildUpon().setUri(it.requestMetadata.mediaUri).build() },
        )
    }

    companion object {
        /** Set by [Media3PlayerRepository], which runs in the same process. Android creates the service itself. */
        @Volatile
        internal var library: AudioLibrary? = null
    }
}
