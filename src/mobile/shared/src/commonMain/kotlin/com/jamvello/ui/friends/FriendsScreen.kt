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
import com.jamvello.ui.components.count
import com.jamvello.ui.theme.ChartColors
import com.jamvello.ui.theme.distance
import jamvello.shared.generated.resources.Res
import jamvello.shared.generated.resources.listener_sara
import org.jetbrains.compose.resources.painterResource

@Composable
fun FriendsScreen(
    load: Load<FriendList>,
    hasLocationFeatures: Boolean,
    onRetry: () -> Unit,
    onOpen: (Friend) -> Unit,
    onAnswer: (FriendRequest, accept: Boolean) -> Unit,
    onBack: () -> Unit,
) {
    ChartPage("Friends", load.valueOrNull?.summary(hasLocationFeatures).orEmpty(), onBack) {
        LoadContent(load, onRetry) { list ->
            val (near, far) = list.friends.partition { it.distanceMeters != null }
            LazyColumn(contentPadding = PaddingValues(vertical = 12.dp)) {
                if (list.requests.isNotEmpty()) item { SectionTitle("Requests") }
                items(list.requests, key = { it.friendshipId }) { request ->
                    RequestRow(request, onAnswer = { onAnswer(request, it) })
                }
                if (list.friends.isEmpty()) item { EmptyMessage("You have no friends on Jamvello yet.") }
                section("In earshot", near.sortedBy { it.distanceMeters }, onOpen)
                section(if (hasLocationFeatures) "Further away" else "Your friends", far, onOpen)
            }
        }
    }
}

fun FriendList.summary(hasLocationFeatures: Boolean): String {
    val total = count(friends.size, "friend", "friends")
    return if (hasLocationFeatures) "$total, ${friends.count { it.distanceMeters != null }} in earshot now" else total
}

@Composable
private fun RequestRow(request: FriendRequest, onAnswer: (accept: Boolean) -> Unit) {
    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 11.dp),
    ) {
        TitleAndSubtitle(request.name, "@${request.username} wants to be your friend")
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            PillButton("Accept", { onAnswer(true) }, Modifier.weight(1f))
            PillButton("Decline", { onAnswer(false) }, Modifier.weight(1f), PillKind.SECONDARY)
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

private fun LazyListScope.section(title: String, friends: List<Friend>, onOpen: (Friend) -> Unit) {
    if (friends.isEmpty()) return
    item { SectionTitle(title) }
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
                friend.hidesMusic -> "Keeps their music private"
                song == null -> "Not sharing any music right now"
                else -> "${song.title}, ${song.artist}"
            },
            modifier = Modifier.weight(1f),
        )
        friend.distanceMeters?.let {
            Text("$it m", style = MaterialTheme.typography.distance, color = ChartColors.Ink)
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
