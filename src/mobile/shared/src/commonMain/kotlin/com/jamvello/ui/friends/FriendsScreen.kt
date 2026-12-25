package com.jamvello.ui.friends

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import com.jamvello.ui.components.ChartPage
import com.jamvello.ui.components.EmptyMessage
import com.jamvello.ui.components.SongIsland
import com.jamvello.ui.components.TitleAndSubtitle
import com.jamvello.ui.components.count
import com.jamvello.ui.theme.ChartColors
import com.jamvello.ui.theme.distance
import jamvello.shared.generated.resources.Res
import jamvello.shared.generated.resources.listener_sara
import org.jetbrains.compose.resources.painterResource

@Composable
fun FriendsScreen(state: FriendsUiState?, onOpen: (Friend) -> Unit, onBack: () -> Unit) {
    val subtitle = state?.let { "${count(it.total, "friend", "friends")}, ${it.inEarshot.size} in earshot now" }
    ChartPage("Friends", subtitle.orEmpty(), onBack) {
        if (state == null) return@ChartPage
        if (state.total == 0) EmptyMessage("You have no friends on Jamvello yet.")
        LazyColumn(contentPadding = PaddingValues(vertical = 12.dp)) {
            section("In earshot", state.inEarshot, onOpen)
            section("Further away", state.others, onOpen)
        }
    }
}

private fun LazyListScope.section(title: String, friends: List<Friend>, onOpen: (Friend) -> Unit) {
    if (friends.isEmpty()) return
    item {
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall,
            color = ChartColors.Ink,
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp).semantics { heading() },
        )
    }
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
                song == null -> "Not playing anything"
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
