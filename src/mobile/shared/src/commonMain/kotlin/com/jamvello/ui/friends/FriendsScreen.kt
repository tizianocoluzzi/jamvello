package com.jamvello.ui.friends

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.jamvello.data.Friend
import com.jamvello.data.FriendList
import com.jamvello.data.FriendRequest
import com.jamvello.data.Load
import com.jamvello.data.valueOrNull
import com.jamvello.ui.components.ChartPage
import com.jamvello.ui.components.EmptyMessage
import com.jamvello.ui.components.LoadContent
import com.jamvello.ui.components.PillButton
import com.jamvello.ui.components.PillKind
import com.jamvello.ui.components.SongIsland
import com.jamvello.ui.components.TitleAndSubtitle
import com.jamvello.ui.theme.ChartColors
import com.jamvello.ui.theme.distance
import jamvello.shared.generated.resources.Res
import jamvello.shared.generated.resources.common_distance_meters
import jamvello.shared.generated.resources.friends_accept
import jamvello.shared.generated.resources.friends_all
import jamvello.shared.generated.resources.friends_decline
import jamvello.shared.generated.resources.friends_empty
import jamvello.shared.generated.resources.friends_further_away
import jamvello.shared.generated.resources.friends_in_earshot
import jamvello.shared.generated.resources.friends_music_not_shared
import jamvello.shared.generated.resources.friends_music_private
import jamvello.shared.generated.resources.friends_request_message
import jamvello.shared.generated.resources.friends_requests
import jamvello.shared.generated.resources.friends_song
import jamvello.shared.generated.resources.friends_summary
import jamvello.shared.generated.resources.friends_summary_in_earshot
import jamvello.shared.generated.resources.friends_title
import jamvello.shared.generated.resources.listener_sara
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

@Composable
fun FriendsScreen(
    load: Load<FriendList>,
    hasLocationFeatures: Boolean,
    onRetry: () -> Unit,
    onOpen: (Friend) -> Unit,
    onAnswer: (FriendRequest, accept: Boolean) -> Unit,
    onBack: () -> Unit,
) {
    ChartPage(
        title = stringResource(Res.string.friends_title),
        subtitle = load.valueOrNull?.summary(hasLocationFeatures).orEmpty(),
        onBack = onBack,
    ) {
        LoadContent(load, onRetry) { list ->
            val (near, far) = list.friends.partition { it.distanceMeters != null }
            LazyColumn(contentPadding = PaddingValues(vertical = 12.dp)) {
                if (list.requests.isNotEmpty()) item { SectionTitle(stringResource(Res.string.friends_requests)) }
                items(list.requests, key = { it.friendshipId }) { request ->
                    RequestRow(request, onAnswer = { onAnswer(request, it) })
                }
                if (list.friends.isEmpty()) item { EmptyMessage(stringResource(Res.string.friends_empty)) }
                section(Res.string.friends_in_earshot, near.sortedBy { it.distanceMeters }, onOpen)
                section(
                    title = if (hasLocationFeatures) Res.string.friends_further_away else Res.string.friends_all,
                    friends = far,
                    onOpen = onOpen,
                )
            }
        }
    }
}

@Composable
fun FriendList.summary(hasLocationFeatures: Boolean): String {
    val total = friends.size
    if (!hasLocationFeatures) return pluralStringResource(Res.plurals.friends_summary, total, total)
    val near = friends.count { it.distanceMeters != null }
    return pluralStringResource(Res.plurals.friends_summary_in_earshot, total, total, near)
}

@Composable
private fun RequestRow(request: FriendRequest, onAnswer: (accept: Boolean) -> Unit) {
    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 11.dp),
    ) {
        TitleAndSubtitle(request.name, stringResource(Res.string.friends_request_message, request.username))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            PillButton(stringResource(Res.string.friends_accept), { onAnswer(true) }, Modifier.weight(1f))
            PillButton(
                text = stringResource(Res.string.friends_decline),
                onClick = { onAnswer(false) },
                modifier = Modifier.weight(1f),
                kind = PillKind.SECONDARY,
            )
        }
    }
}

@Composable
private fun SectionTitle(title: String) = Text(
    text = title,
    style = MaterialTheme.typography.headlineSmall,
    color = ChartColors.Ink,
    modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp).semantics { heading() },
)

private fun LazyListScope.section(title: StringResource, friends: List<Friend>, onOpen: (Friend) -> Unit) {
    if (friends.isEmpty()) return
    item { SectionTitle(stringResource(title)) }
    items(friends, key = { it.id }) { FriendRow(it, onClick = { onOpen(it) }) }
}

@Composable
private fun FriendRow(friend: Friend, onClick: () -> Unit) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 24.dp, vertical = 11.dp),
    ) {
        val song = friend.song
        if (song != null) SongIsland(song, Modifier.size(56.dp)) else InitialIsland(friend.name)
        TitleAndSubtitle(
            title = friend.name,
            subtitle = when {
                friend.hidesMusic -> stringResource(Res.string.friends_music_private)
                song == null -> stringResource(Res.string.friends_music_not_shared)
                else -> stringResource(Res.string.friends_song, song.title, song.artist)
            },
            modifier = Modifier.weight(1f),
        )
        friend.distanceMeters?.let {
            Text(
                text = stringResource(Res.string.common_distance_meters, it),
                style = MaterialTheme.typography.distance,
                color = ChartColors.Ink,
            )
        }
    }
}

@Composable
private fun InitialIsland(name: String) {
    Box(Modifier.size(56.dp), contentAlignment = Alignment.Center) {
        Image(
            painter = painterResource(Res.drawable.listener_sara),
            contentDescription = null,
            colorFilter = ColorFilter.tint(ChartColors.Swell),
        )
        Text(name.take(1), style = MaterialTheme.typography.titleLarge, color = ChartColors.Slate)
    }
}
