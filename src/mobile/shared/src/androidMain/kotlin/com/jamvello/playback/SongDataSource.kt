package com.jamvello.playback

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSourceException
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.TransferListener
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy.LoadErrorInfo
import com.jamvello.data.Failure
import com.jamvello.data.FailureReason
import com.jamvello.data.Song
import com.jamvello.data.playback.AudioLibrary
import com.jamvello.data.playback.SongAudio
import com.jamvello.data.playback.TestMelody
import com.jamvello.data.remote.ApiException
import kotlinx.coroutines.runBlocking
import java.io.IOException
import java.io.InterruptedIOException

private const val SECONDS = "seconds"

/** Names a song for the player. [SongDataSource] looks up where its audio is only when it is needed. */
internal val Song.uri: Uri
    get() = Uri.Builder().scheme("jamvello").authority("song").appendPath(id)
        .appendQueryParameter(SECONDS, durationSeconds.toString()).build()

/**
 * Media3 recreates this class by name, from the message alone. So it needs a constructor that takes only the message,
 * and the message has to contain the whole [failure].
 */
class AudioUnavailableException(message: String) : IOException(message) {
    constructor(failure: Failure) : this("${failure.reason.name}:${failure.serverMessage.orEmpty()}")

    val failure: Failure
        get() {
            val text = message.orEmpty()
            val reason = FailureReason.entries.find { it.name == text.substringBefore(':') }
            return Failure(reason ?: FailureReason.PLAYBACK, text.substringAfter(':', "").ifEmpty { null })
        }
}

/**
 * Reads a song from the server's link, or from a test melody. The link is requested on every opening because it
 * expires. The player calls this on its loading thread, where waiting is allowed.
 */
@OptIn(UnstableApi::class)
internal class SongDataSource(private val library: AudioLibrary?) : DataSource {
    private val listeners = mutableListOf<TransferListener>()
    private var source: DataSource? = null

    override fun addTransferListener(transferListener: TransferListener) {
        listeners += transferListener
    }

    override fun open(dataSpec: DataSpec): Long {
        val songId = dataSpec.uri.lastPathSegment.orEmpty()
        val opened = when (val audio = find(songId)) {
            is SongAudio.Stream -> DefaultHttpDataSource.Factory().createDataSource() to audio.url
            SongAudio.TestSound -> {
                val seconds = dataSpec.uri.getQueryParameter(SECONDS)?.toIntOrNull() ?: 0
                MelodyDataSource(TestMelody(songId, seconds)) to dataSpec.uri.toString()
            }
        }
        val (newSource, url) = opened
        listeners.forEach(newSource::addTransferListener)
        source = newSource
        return newSource.open(dataSpec.withUri(Uri.parse(url)))
    }

    private fun find(songId: String): SongAudio = try {
        val library = library ?: throw AudioUnavailableException(Failure(FailureReason.APP_CLOSED))
        runBlocking { library.find(songId) }
    } catch (e: ApiException) {
        throw AudioUnavailableException(e.failure).initCause(e)
    } catch (_: InterruptedException) {
        // The player no longer needs this song.
        throw InterruptedIOException()
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
        checkNotNull(source).read(buffer, offset, length)

    override fun getUri(): Uri? = source?.uri
    override fun getResponseHeaders(): Map<String, List<String>> = source?.responseHeaders.orEmpty()

    override fun close() {
        source?.close()
        source = null
    }
}

@OptIn(UnstableApi::class)
private class MelodyDataSource(private val melody: TestMelody) : BaseDataSource(false) {
    private var uri: Uri? = null
    private var position = 0L
    private var end = 0L

    override fun open(dataSpec: DataSpec): Long {
        transferInitializing(dataSpec)
        if (dataSpec.position > melody.size) {
            throw DataSourceException(PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE)
        }
        uri = dataSpec.uri
        position = dataSpec.position
        val available = melody.size - position
        val length = if (dataSpec.length == C.LENGTH_UNSET.toLong()) available else minOf(dataSpec.length, available)
        end = position + length
        transferStarted(dataSpec)
        return length
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        val count = melody.read(position, buffer, offset, minOf(length.toLong(), end - position).toInt())
        if (count == 0) return C.RESULT_END_OF_INPUT
        position += count
        bytesTransferred(count)
        return count
    }

    override fun getUri(): Uri? = uri

    override fun close() {
        if (uri != null) {
            uri = null
            transferEnded()
        }
    }
}

/** The request for the link has already been repeated by the API client. */
@OptIn(UnstableApi::class)
internal class SongErrorPolicy : DefaultLoadErrorHandlingPolicy() {
    override fun getRetryDelayMsFor(loadErrorInfo: LoadErrorInfo): Long =
        if (loadErrorInfo.exception is AudioUnavailableException) C.TIME_UNSET else super.getRetryDelayMsFor(loadErrorInfo)
}
