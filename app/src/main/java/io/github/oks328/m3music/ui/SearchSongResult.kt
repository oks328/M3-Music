package io.github.oks328.m3music.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import io.github.oks328.m3music.R
import io.github.oks328.m3music.downloads.DownloadEntry
import io.github.oks328.m3music.downloads.DownloadStatus
import io.github.oks328.m3music.downloads.active
import io.github.oks328.m3music.music.Track
import io.github.oks328.m3music.playback.PlaybackState

@Composable
internal fun SearchSongResult(
    track: Track,
    playback: PlaybackState,
    download: DownloadEntry?,
    loadingCollection: Boolean,
    onPlay: () -> Unit,
    onEnqueue: () -> Unit,
    onPlayNext: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onArtist: () -> Unit,
    onAlbum: () -> Unit,
    onDownload: () -> Unit,
) {
    val saved = download?.status == DownloadStatus.COMPLETED
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) {
            SongRow(track, playback.track?.id == track.id, playback.connected, offline = saved,
                containerColor = Color.Transparent, compact = true, onClick = onPlay)
}
        SongOptionsMenu("More options for ${track.title}", playback.connected, download, loadingCollection,
            onPlay, onEnqueue, onPlayNext, onAddToPlaylist, onArtist, onAlbum, onDownload)
    }
}

@Composable
internal fun SongOptionsMenu(
    description: String,
    connected: Boolean,
    download: DownloadEntry?,
    loadingCollection: Boolean,
    onPlay: () -> Unit,
    onEnqueue: () -> Unit,
    onPlayNext: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onArtist: () -> Unit,
    onAlbum: () -> Unit,
    onDownload: () -> Unit,
    onRemoveDownload: (() -> Unit)? = null,
    extraActions: @Composable (dismiss: () -> Unit) -> Unit = {},
) {
    var menu by remember(description) { mutableStateOf(false) }
    val saved = download?.status == DownloadStatus.COMPLETED
    val downloading = download?.active == true
    Box {
        IconButton(onClick = { menu = true }) {
            Icon(painterResource(R.drawable.ic_more), description)
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(text = { Text("Play") }, enabled = connected,
                onClick = { menu = false; onPlay() })
            DropdownMenuItem(text = { Text("Play next") }, enabled = connected,
                onClick = { menu = false; onPlayNext() })
            DropdownMenuItem(text = { Text("Add to queue") }, enabled = connected,
                onClick = { menu = false; onEnqueue() })
            DropdownMenuItem(text = { Text("Add to playlist") }, onClick = { menu = false; onAddToPlaylist() })
            DropdownMenuItem(text = { Text("Go to artist") }, enabled = !loadingCollection,
                onClick = { menu = false; onArtist() })
            DropdownMenuItem(text = { Text("Go to album") }, enabled = !loadingCollection,
                onClick = { menu = false; onAlbum() })
            if (saved && onRemoveDownload != null) {
                DropdownMenuItem(text = { Text("Remove download") }, onClick = { menu = false; onRemoveDownload() })
            } else DropdownMenuItem(text = { Text(when {
                saved -> "Downloaded"
                downloading -> "Downloading"
                else -> "Download"
            }) }, enabled = download == null || download.status == DownloadStatus.FAILED,
                onClick = { menu = false; onDownload() })
            extraActions { menu = false }
        }
    }
}
