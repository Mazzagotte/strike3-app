package dev.mazzagotte.strike3.ui

import android.content.Context
import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.net.Uri
import android.view.Surface
import android.view.TextureView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.material3.LocalContentColor
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

/** Watch a Spin Reel or Pack Rip before anyone else does. Nothing is shared until a button here is tapped. */
@Composable
fun ReelPreview(video: Uri, title: String, onInstagram: () -> Unit, onSend: () -> Unit, onDelete: () -> Unit, onClose: () -> Unit) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        CompositionLocalProvider(LocalContentColor provides Color(0xFFF1F3F5)) {
            Column(Modifier.fillMaxSize().spotlight().systemBarsPadding().padding(bottom = 12.dp)) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onClose) { Icon(Icons.Filled.Close, "Close") }
                    Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f).padding(start = 8.dp))
                    IconButton(onClick = onDelete) { Icon(Icons.Filled.Delete, "Delete this video") }
                }
                Box(Modifier.weight(1f).fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                    var problem by remember(video) { mutableStateOf(false) }
                    if (problem) {
                        Text("Couldn't play it here, but it's saved in Movies/Strike III.", modifier = Modifier.padding(24.dp))
                    } else {
                        AndroidView(
                            factory = { LoopingVideo(it, video) { problem = true } },
                            modifier = Modifier.fillMaxHeight().aspectRatio(9f / 16f, matchHeightConstraintsFirst = true)
                                .clip(RoundedCornerShape(12.dp))
                                .border(BorderStroke(1.dp, Color(0xFF343941)), RoundedCornerShape(12.dp)),
                        )
                    }
                }
                Text(
                    "Saved to your phone. Not shared yet.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.align(Alignment.CenterHorizontally).padding(bottom = 10.dp),
                )
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    SteelButton(onClick = onSend, modifier = Modifier.weight(1f)) { Text("Send") }
                    MetalButton(onClick = onInstagram, modifier = Modifier.weight(1f)) { Text("Instagram") }
                }
            }
        }
    }
}

/** Plays a video over and over, and lets go of the player when it leaves the screen. */
private class LoopingVideo(context: Context, private val video: Uri, private val onProblem: () -> Unit) :
    TextureView(context), TextureView.SurfaceTextureListener {
    private var player: MediaPlayer? = null

    init {
        surfaceTextureListener = this
    }

    override fun onSurfaceTextureAvailable(texture: SurfaceTexture, width: Int, height: Int) {
        val p = MediaPlayer()
        player = p
        try {
            p.setDataSource(context, video)
            p.setSurface(Surface(texture))
            p.isLooping = true
            p.setOnPreparedListener { it.start() }
            p.setOnErrorListener { _, _, _ -> onProblem(); true }
            p.prepareAsync()
        } catch (e: Exception) {
            stop()
            onProblem()
        }
    }

    override fun onSurfaceTextureDestroyed(texture: SurfaceTexture): Boolean {
        stop()
        return true
    }

    override fun onSurfaceTextureSizeChanged(texture: SurfaceTexture, width: Int, height: Int) = Unit
    override fun onSurfaceTextureUpdated(texture: SurfaceTexture) = Unit

    private fun stop() {
        player?.release()
        player = null
    }
}
