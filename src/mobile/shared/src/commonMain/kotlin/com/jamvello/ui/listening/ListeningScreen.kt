package com.jamvello.ui.listening

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.jamvello.data.PlayerState
import com.jamvello.data.Song
import com.jamvello.ui.components.ChartCanvas
import com.jamvello.ui.components.ChartImage
import com.jamvello.ui.components.PillButton
import com.jamvello.ui.components.SheetShape
import com.jamvello.ui.components.SongIsland
import com.jamvello.ui.components.SongSheet
import com.jamvello.ui.components.ToggleRow
import com.jamvello.ui.components.asDuration
import com.jamvello.ui.components.extraTopInset
import com.jamvello.ui.components.place
import com.jamvello.ui.theme.ChartColors
import jamvello.shared.generated.resources.Res
import jamvello.shared.generated.resources.chart_listening
import jamvello.shared.generated.resources.ic_close
import jamvello.shared.generated.resources.ic_heart
import jamvello.shared.generated.resources.ic_heart_filled
import jamvello.shared.generated.resources.ic_next
import jamvello.shared.generated.resources.ic_pause
import jamvello.shared.generated.resources.ic_play
import jamvello.shared.generated.resources.ic_previous
import jamvello.shared.generated.resources.ic_queue
import jamvello.shared.generated.resources.listener_sara
import jamvello.shared.generated.resources.listener_teo
import jamvello.shared.generated.resources.listening_artist_test_sound
import jamvello.shared.generated.resources.listening_close
import jamvello.shared.generated.resources.listening_cover
import jamvello.shared.generated.resources.listening_cover_description
import jamvello.shared.generated.resources.listening_empty_explore
import jamvello.shared.generated.resources.listening_empty_message
import jamvello.shared.generated.resources.listening_empty_title
import jamvello.shared.generated.resources.listening_listeners
import jamvello.shared.generated.resources.listening_neighbours_can_add
import jamvello.shared.generated.resources.listening_next_song
import jamvello.shared.generated.resources.listening_next_up
import jamvello.shared.generated.resources.listening_next_up_added_by
import jamvello.shared.generated.resources.listening_no_listeners
import jamvello.shared.generated.resources.listening_nothing_next
import jamvello.shared.generated.resources.listening_open_queue
import jamvello.shared.generated.resources.listening_pause
import jamvello.shared.generated.resources.listening_play
import jamvello.shared.generated.resources.listening_position
import jamvello.shared.generated.resources.listening_position_state
import jamvello.shared.generated.resources.listening_previous_song
import jamvello.shared.generated.resources.listening_queue_title
import jamvello.shared.generated.resources.listening_remove_saved_song
import jamvello.shared.generated.resources.listening_save_song
import jamvello.shared.generated.resources.loudness
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import kotlin.math.roundToInt

@Composable
fun ListeningScreen(
    state: PlayerState,
    isSaved: Boolean,
    isTestSound: Boolean,
    neighboursCanAdd: Boolean,
    onClose: () -> Unit,
    onTogglePlaying: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onSeek: (Int) -> Unit,
    onToggleSaved: () -> Unit,
    onNeighboursCanAdd: (Boolean) -> Unit,
    onPlayFromQueue: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    var isQueueOpen by rememberSaveable { mutableStateOf(false) }
    var sheetHeightPx by remember { mutableIntStateOf(0) }
    val sheetHeight = with(LocalDensity.current) { sheetHeightPx.toDp() }

    Box(modifier.fillMaxSize().background(ChartColors.OpenWater)) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            ChartCanvas {
                Box(Modifier.size(412.dp, 756.dp + extraTopInset())) {
                    ChartImage(Res.drawable.chart_listening, 412.dp, 915.dp, Modifier.offset(y = extraTopInset()))
                    Box(Modifier.offset(y = extraTopInset())) {
                        TopBar(state, onClose, onOpenQueue = { isQueueOpen = true })
                        Cover(state.current)
                        Listeners(state.listeners)
                        SongTitle(state, isSaved, isTestSound, onToggleSaved)
                        Progress(state, onSeek)
                        Controls(state, onTogglePlaying, onNext, onPrevious)
                    }
                }
            }
            Spacer(Modifier.height(sheetHeight))
        }
        SharedQueueSetting(
            state = state,
            neighboursCanAdd = neighboursCanAdd,
            onNeighboursCanAdd = onNeighboursCanAdd,
            modifier = Modifier.align(Alignment.BottomCenter).onSizeChanged { sheetHeightPx = it.height },
        )
    }

    if (isQueueOpen) {
        SongSheet(
            title = stringResource(Res.string.listening_queue_title),
            songs = state.queue,
            currentIndex = state.index,
            onPick = {
                isQueueOpen = false
                onPlayFromQueue(it)
            },
            onDismiss = { isQueueOpen = false },
        )
    }
}

@Composable
private fun TopBar(state: PlayerState, onClose: () -> Unit, onOpenQueue: () -> Unit) {
    IconButtonAt(
        icon = Res.drawable.ic_close,
        description = stringResource(Res.string.listening_close),
        centerX = 33.0,
        centerY = 79.6,
        width = 17.77.dp,
        height = 10.18.dp,
        onClick = onClose,
    )
    CenteredText(
        text = when (val count = state.listeners.size) {
            0 -> stringResource(Res.string.listening_no_listeners)
            else -> pluralStringResource(Res.plurals.listening_listeners, count, count)
        },
        style = MaterialTheme.typography.bodyLarge,
        centerX = 206.0,
        y = 70.0,
        width = 270.0,
    )
    IconButtonAt(
        icon = Res.drawable.ic_queue,
        description = stringResource(Res.string.listening_open_queue),
        centerX = 379.0,
        centerY = 79.0,
        width = 19.93.dp,
        height = 15.6.dp,
        onClick = onOpenQueue,
    )
}

/** The mockup only draws the large cover of "Marea bassa". Other songs use their smaller island. */
@Composable
private fun Cover(song: Song) {
    val description = stringResource(Res.string.listening_cover_description, song.title)
    if (song.id == "marea-bassa") {
        Image(
            painter = painterResource(Res.drawable.listening_cover),
            contentDescription = description,
            contentScale = ContentScale.FillBounds,
            modifier = Modifier.place(51.30, 170.09, 320.74, 271.44),
        )
    } else {
        SongIsland(
            song = song,
            modifier = Modifier.place(91.0, 190.0, 240.0, 220.0).semantics { contentDescription = description },
        )
    }
}

/** The mockup's coastline has room for two listeners. */
@Composable
private fun Listeners(names: List<String>) {
    names.getOrNull(0)?.let {
        Listener(it, Res.drawable.listener_sara, 33.49, 408.0, 54.56, 46.78, centerX = 62.0, initialY = 420.0, nameY = 462.0)
    }
    names.getOrNull(1)?.let {
        Listener(it, Res.drawable.listener_teo, 331.58, 424.61, 40.63, 48.50, centerX = 352.0, initialY = 436.0, nameY = 475.0)
    }
}

@Composable
private fun Listener(
    name: String,
    shape: DrawableResource,
    x: Double,
    y: Double,
    width: Double,
    height: Double,
    centerX: Double,
    initialY: Double,
    nameY: Double,
) {
    Image(painterResource(shape), null, Modifier.place(x, y, width, height))
    CenteredText(name.take(1), MaterialTheme.typography.titleLarge, centerX, initialY, 40.0, ChartColors.OnSignal)
    CenteredText(name, MaterialTheme.typography.bodyLarge, centerX, nameY, 100.0)
}

@Composable
private fun SongTitle(state: PlayerState, isSaved: Boolean, isTestSound: Boolean, onToggleSaved: () -> Unit) {
    Column(Modifier.offset(24.dp, 512.dp).width(320.dp)) {
        Text(
            text = state.current.title,
            style = MaterialTheme.typography.displaySmall,
            color = ChartColors.Ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = if (isTestSound) {
                stringResource(Res.string.listening_artist_test_sound, state.current.artist)
            } else {
                state.current.artist
            },
            style = MaterialTheme.typography.bodyLarge,
            color = ChartColors.Ink,
            modifier = Modifier.offset(y = 1.dp),
        )
    }
    IconButtonAt(
        icon = if (isSaved) Res.drawable.ic_heart_filled else Res.drawable.ic_heart,
        description = stringResource(
            if (isSaved) Res.string.listening_remove_saved_song else Res.string.listening_save_song,
        ),
        centerX = 372.0,
        centerY = 538.0,
        width = 26.67.dp,
        height = 24.dp,
        // The filled heart has its own colours: in the dark theme it needs a light outline on the map.
        tint = if (isSaved) null else ChartColors.Ink,
        onClick = onToggleSaved,
    )
}

/**
 * Loudness over time: the played part is darker, up to the needle. Tap or drag to jump within the song. The jump
 * happens at the end of a drag, because each one may need a new connection to the server.
 */
@Composable
private fun Progress(state: PlayerState, onSeek: (Int) -> Unit) {
    val duration = state.current.durationSeconds
    var draggedTo by remember(state.current.id) { mutableStateOf<Int?>(null) }
    val position = draggedTo ?: state.positionSeconds
    val fraction = (position / duration.toFloat()).coerceIn(0f, 1f)
    val seek by rememberUpdatedState(onSeek)
    val positionText = position.asDuration()
    val durationText = duration.asDuration()
    val description = stringResource(Res.string.listening_position)
    val positionDescription = stringResource(Res.string.listening_position_state, positionText, durationText)
    Box(
        Modifier
            .place(24.0, 586.0, 364.0, 64.0)
            .pointerInput(duration) {
                detectTapGestures { seek((it.x / size.width * duration).roundToInt()) }
            }
            .pointerInput(duration) {
                detectHorizontalDragGestures(
                    onDragEnd = {
                        draggedTo?.let { seek(it) }
                        draggedTo = null
                    },
                    onDragCancel = { draggedTo = null },
                ) { change, _ ->
                    change.consume()
                    draggedTo = (change.position.x / size.width * duration).roundToInt().coerceIn(0, duration)
                }
            }
            .semantics {
                contentDescription = description
                stateDescription = positionDescription
                progressBarRangeInfo = ProgressBarRangeInfo(position.toFloat(), 0f..duration.toFloat())
                setProgress {
                    seek(it.roundToInt())
                    true
                }
            },
    ) {
        val profile = painterResource(Res.drawable.loudness)
        Image(profile, null, Modifier.fillMaxSize(), colorFilter = ColorFilter.tint(ChartColors.Slate))
        Image(
            painter = profile,
            contentDescription = null,
            modifier = Modifier.fillMaxSize().drawWithContent {
                clipRect(right = size.width * fraction) { this@drawWithContent.drawContent() }
            },
            colorFilter = ColorFilter.tint(ChartColors.Ink),
        )
        val needle = ChartColors.Signal
        Canvas(Modifier.fillMaxSize()) {
            val x = size.width * fraction
            drawRoundRect(
                color = needle,
                topLeft = Offset(x - 1.5.dp.toPx(), 0f),
                size = Size(3.dp.toPx(), 58.dp.toPx()),
                cornerRadius = CornerRadius(1.5.dp.toPx()),
            )
            drawCircle(needle, radius = 6.dp.toPx(), center = Offset(x, 58.dp.toPx()))
        }
    }
    val style = MaterialTheme.typography.bodyLarge
    Text(positionText, Modifier.offset(24.dp, 652.dp), style = style, color = ChartColors.Ink)
    Text(
        text = durationText,
        style = style,
        color = ChartColors.Ink,
        textAlign = TextAlign.End,
        modifier = Modifier.offset(328.dp, 652.dp).width(60.dp),
    )
}

@Composable
private fun Controls(state: PlayerState, onTogglePlaying: () -> Unit, onNext: () -> Unit, onPrevious: () -> Unit) {
    val description = stringResource(if (state.isPlaying) Res.string.listening_pause else Res.string.listening_play)
    IconButtonAt(
        icon = Res.drawable.ic_previous,
        description = stringResource(Res.string.listening_previous_song),
        centerX = 122.33,
        centerY = 704.0,
        width = 20.67.dp,
        height = 18.67.dp,
        onClick = onPrevious,
    )
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .place(170.0, 668.0, 72.0, 72.0)
            .clip(CircleShape)
            .background(ChartColors.Signal)
            .clickable(role = Role.Button, onClick = onTogglePlaying)
            .semantics { contentDescription = description },
    ) {
        Image(
            painter = painterResource(if (state.isPlaying) Res.drawable.ic_pause else Res.drawable.ic_play),
            contentDescription = null,
            modifier = Modifier.size(16.dp, 20.dp),
            colorFilter = ColorFilter.tint(ChartColors.OnSignal),
        )
    }
    IconButtonAt(
        icon = Res.drawable.ic_next,
        description = stringResource(Res.string.listening_next_song),
        centerX = 289.67,
        centerY = 704.0,
        width = 20.67.dp,
        height = 18.67.dp,
        onClick = onNext,
    )
}

/** An icon at its mockup position with a 48 dp touch target. A null [tint] keeps the colours of the drawable. */
@Composable
private fun IconButtonAt(
    icon: DrawableResource,
    description: String,
    centerX: Double,
    centerY: Double,
    width: Dp,
    height: Dp,
    onClick: () -> Unit,
    tint: Color? = ChartColors.Ink,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .place(centerX - 24, centerY - 24, 48.0, 48.0)
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
    ) {
        Image(
            painter = painterResource(icon),
            contentDescription = null,
            modifier = Modifier.size(width, height),
            colorFilter = tint?.let { ColorFilter.tint(it) },
        )
    }
}

@Composable
private fun CenteredText(
    text: String,
    style: TextStyle,
    centerX: Double,
    y: Double,
    width: Double,
    color: Color = ChartColors.Ink,
) {
    Text(
        text = text,
        style = style,
        color = color,
        textAlign = TextAlign.Center,
        maxLines = 1,
        modifier = Modifier.offset((centerX - width / 2).dp, y.dp).width(width.dp),
    )
}

@Composable
private fun SharedQueueSetting(
    state: PlayerState,
    neighboursCanAdd: Boolean,
    onNeighboursCanAdd: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val next = state.next
    ToggleRow(
        title = stringResource(Res.string.listening_neighbours_can_add),
        subtitle = when {
            next == null -> stringResource(Res.string.listening_nothing_next)
            next.addedBy != null -> stringResource(Res.string.listening_next_up_added_by, next.song.title, next.addedBy)
            else -> stringResource(Res.string.listening_next_up, next.song.title)
        },
        isOn = neighboursCanAdd,
        onToggle = onNeighboursCanAdd,
        titleStyle = MaterialTheme.typography.titleMedium,
        modifier = modifier
            .fillMaxWidth()
            .clip(SheetShape)
            .background(ChartColors.Paper)
            .heightIn(min = 75.dp)
            .padding(horizontal = 24.dp, vertical = 8.dp),
    )
}

/** Shown before anything has been played. */
@Composable
fun NothingPlayingScreen(onExplore: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        modifier = modifier.fillMaxSize().background(ChartColors.OpenWater).padding(24.dp),
    ) {
        Text(
            text = stringResource(Res.string.listening_empty_title),
            style = MaterialTheme.typography.displaySmall,
            color = ChartColors.Ink,
        )
        Text(
            text = stringResource(Res.string.listening_empty_message),
            style = MaterialTheme.typography.bodyLarge,
            color = ChartColors.Ink,
        )
        PillButton(stringResource(Res.string.listening_empty_explore), onExplore)
    }
}
