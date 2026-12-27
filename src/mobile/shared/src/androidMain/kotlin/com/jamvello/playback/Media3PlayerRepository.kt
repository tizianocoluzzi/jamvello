package com.jamvello.playback

import android.content.ComponentName
import android.content.Context
import androidx.annotation.OptIn
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.jamvello.data.Failure
import com.jamvello.data.FailureReason
import com.jamvello.data.PlayerRepository
import com.jamvello.data.PlayerState
import com.jamvello.data.Song
import com.jamvello.data.jumpedTo
import com.jamvello.data.playback.AudioLibrary
import com.jamvello.data.playing
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.ExecutionException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

private const val POSITION_UPDATE_MS = 500L

/**
 * Controls the player in [PlaybackService], which starts with the first song. The queue is kept here, and is loaded
 * again if Android has stopped the service. Use it on the main thread.
 */
@OptIn(UnstableApi::class)
class Media3PlayerRepository(
    private val context: Context,
    private val library: AudioLibrary,
    initialState: PlayerState,
    private val onError: (failure: Failure) -> Unit,
) : PlayerRepository {
    private val _state = MutableStateFlow(initialState.copy(isPlaying = false))
    override val state = _state.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val connecting = Mutex()
    private var controller: MediaController? = null

    /** Whether sound is coming out, unlike [PlayerState.isPlaying], which includes loading. */
    private val isAdvancing = MutableStateFlow(false)

    init {
        scope.launch {
            isAdvancing.collectLatest {
                while (it) {
                    delay(POSITION_UPDATE_MS)
                    controller?.let(::showStateOf)
                }
            }
        }
    }

    override fun play(songs: List<Song>, startIndex: Int) {
        val old = state.value
        val new = old.playing(songs, startIndex)
        _state.value = new
        control(reload = new.queue !== old.queue, Util::handlePlayButtonAction)
    }

    override fun playFromQueue(index: Int) {
        val new = state.value.jumpedTo(index)
        if (new === state.value) return
        _state.value = new
        control {
            it.seekTo(index, 0)
            Util.handlePlayButtonAction(it)
        }
    }

    override fun togglePlaying() {
        if (state.value.queue.isNotEmpty()) control { Util.handlePlayPauseButtonAction(it) }
    }

    override fun next() = playFromQueue(state.value.index + 1)

    override fun previous() {
        if (state.value.shouldRestartOnPrevious) seekTo(0) else playFromQueue(state.value.index - 1)
    }

    override fun seekTo(positionSeconds: Int) {
        _state.update { it.copy(positionSeconds = positionSeconds.coerceIn(0, it.current.durationSeconds)) }
        controller?.seekTo(state.value.positionSeconds * 1000L)
    }

    override fun close() {
        controller?.run {
            stop()
            clearMediaItems()
            release()
        }
        controller = null
        scope.cancel()
    }

    private fun control(reload: Boolean = false, action: (MediaController) -> Unit) {
        scope.launch {
            connecting.withLock {
                val connected = controller?.takeIf { it.isConnected }
                val controller = connected ?: connect().also { controller = it }
                if (connected == null || reload) controller.load(state.value)
                action(controller)
            }
        }
    }

    private suspend fun connect(): MediaController {
        PlaybackService.library = library
        val service = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val future = MediaController.Builder(context, service).buildAsync()
        val controller = suspendCancellableCoroutine { continuation ->
            future.addListener(
                {
                    try {
                        continuation.resume(future.get())
                    } catch (e: ExecutionException) {
                        continuation.resumeWithException(e)
                    }
                },
                ContextCompat.getMainExecutor(context),
            )
            continuation.invokeOnCancellation { MediaController.releaseFuture(future) }
        }
        controller.addListener(PlayerListener(controller))
        return controller
    }

    private fun MediaController.load(state: PlayerState) {
        setMediaItems(state.queue.map { it.song.toMediaItem() }, state.index, state.positionSeconds * 1000L)
    }

    private fun showStateOf(player: Player) = _state.update {
        if (player.mediaItemCount != it.queue.size || it.queue.isEmpty()) return@update it
        it.copy(
            index = player.currentMediaItemIndex,
            positionSeconds = (player.currentPosition / 1000).toInt(),
            isPlaying = !Util.shouldShowPlayButton(player),
        )
    }

    private inner class PlayerListener(private val source: Player) : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            if (source !== controller) return
            isAdvancing.value = player.isPlaying
            showStateOf(player)
        }

        override fun onPlayerError(error: PlaybackException) {
            val cause = error.cause
            onError(if (cause is AudioUnavailableException) cause.failure else Failure(FailureReason.PLAYBACK))
        }
    }
}

private fun Song.toMediaItem() = MediaItem.Builder()
    .setMediaId(id)
    .setRequestMetadata(MediaItem.RequestMetadata.Builder().setMediaUri(uri).build())
    .setMediaMetadata(MediaMetadata.Builder().setTitle(title).setArtist(artist).build())
    .build()
