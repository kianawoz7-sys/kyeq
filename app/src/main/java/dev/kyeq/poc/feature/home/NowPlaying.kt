package dev.kyeq.poc.feature.home

import android.graphics.Bitmap
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.util.Locale

@Composable
fun NowPlayingArtwork(artwork: Bitmap?) {
    val colors = MaterialTheme.colorScheme
    BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val side = minOf(280.dp,maxWidth-40.dp)
        Box(Modifier.size(side).graphicsLayer {
            shape = RoundedCornerShape(26.dp); clip = true; shadowElevation = 10.dp.toPx()
            ambientShadowColor = Color.Black.copy(alpha=.08f); spotShadowColor = Color.Black.copy(alpha=.08f)
        }.background(colors.surfaceVariant)) {
            Crossfade(artwork, animationSpec=tween(320),label="Artwork") { image ->
                if (image != null && !image.isRecycled)
                    Image(image.asImageBitmap(),"Album artwork",Modifier.fillMaxSize(),contentScale=ContentScale.Crop)
                else Canvas(Modifier.fillMaxSize()) {
                    val center = Offset(size.width/2,size.height/2); val radius = size.width*.34f
                    drawCircle(colors.onSurface.copy(alpha=.035f),radius,center)
                    for (fraction in listOf(.74f,.87f,1f))
                        drawCircle(colors.onSurface.copy(alpha=.065f),radius*fraction,center,style=Stroke(1.dp.toPx()))
                    drawCircle(colors.background,radius*.34f,center)
                    drawCircle(colors.primary.copy(alpha=.42f),3.dp.toPx(),center)
                }
            }
        }
    }
}

@Composable
fun TrackInfo(p: HomePresentation, playing: Boolean) {
    val colors = MaterialTheme.colorScheme
    Column(verticalArrangement=Arrangement.spacedBy(3.dp)) {
        Text(p.title,style=MaterialTheme.typography.titleLarge,maxLines=2,overflow=TextOverflow.Ellipsis)
        Text(p.artist,style=MaterialTheme.typography.bodyLarge,color=colors.onSurfaceVariant,maxLines=2,overflow=TextOverflow.Ellipsis)
        p.sourceLabel?.let { source ->
            Row(Modifier.padding(top=5.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(7.dp)) {
                Canvas(Modifier.size(5.dp)) { drawCircle(if (playing) colors.primary else colors.onSurfaceVariant) }
                Text(source,style=MaterialTheme.typography.labelMedium,color=colors.onSurfaceVariant)
                Text(if (playing) "Playing" else "Paused",style=MaterialTheme.typography.bodySmall,color=colors.onSurfaceVariant)
            }
        }
    }
}

@Composable
fun PlaybackProgress(transport: HomeTransport, trackKey: String, onSeek: (Long)->Unit) {
    val colors = MaterialTheme.colorScheme
    val duration = transport.durationMs ?: 0L
    val position = transport.positionMs ?: 0L
    var draft by remember(trackKey,duration) { mutableFloatStateOf(position.toFloat()) }
    var dragging by remember(trackKey) { mutableStateOf(false) }
    var width by remember { mutableIntStateOf(1) }
    LaunchedEffect(position,dragging) { if (!dragging) draft=position.toFloat() }
    val value = if (duration>0) (draft/duration).coerceIn(0f,1f) else 0f
    val currentSeek by rememberUpdatedState(onSeek)
    fun scrub(x: Float) { if (duration>0) draft=(x/width).coerceIn(0f,1f)*duration }
    Column {
        Canvas(Modifier.fillMaxWidth().height(48.dp).onSizeChanged { width=it.width }
            .semantics {
                contentDescription="Playback position"
                stateDescription=formatTime(position)+" of "+formatTime(transport.durationMs)
                if (duration>0) progressBarRangeInfo=ProgressBarRangeInfo(value,0f..1f)
                if (transport.seek) setProgress { requested ->
                    currentSeek((requested.coerceIn(0f,1f)*duration).toLong()); true
                } else disabled()
            }
            .pointerInput(trackKey,transport.seek,duration) {
                if (transport.seek) detectTapGestures { scrub(it.x); currentSeek(draft.toLong()) }
            }
            .pointerInput(trackKey,transport.seek,duration) {
                if (transport.seek) detectHorizontalDragGestures(
                    onDragStart={dragging=true; scrub(it.x)},
                    onDragCancel={dragging=false; draft=position.toFloat()},
                    onDragEnd={currentSeek(draft.toLong()); dragging=false},
                ) { change,_ -> change.consume(); scrub(change.position.x) }
            }
        ) {
            val y=size.height/2
            drawLine(colors.onSurface.copy(alpha=.12f),Offset(0f,y),Offset(size.width,y),3.dp.toPx(),StrokeCap.Round)
            if (duration>0) {
                drawLine(colors.primary,Offset(0f,y),Offset(size.width*value,y),3.dp.toPx(),StrokeCap.Round)
                if (transport.seek) drawCircle(colors.primary,if (dragging) 5.dp.toPx() else 3.5.dp.toPx(),Offset(size.width*value,y))
            }
        }
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
            Text(formatTime(if (dragging) draft.toLong() else transport.positionMs),style=MaterialTheme.typography.labelSmall,color=colors.onSurfaceVariant)
            Text(formatTime(transport.durationMs),style=MaterialTheme.typography.labelSmall,color=colors.onSurfaceVariant)
        }
    }
}

@Composable
fun TransportControls(transport: HomeTransport, playing: Boolean, onCommand: (String)->Unit) {
    val colors=MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(28.dp,Alignment.CenterHorizontally),verticalAlignment=Alignment.CenterVertically) {
        IconButton({onCommand("previous")},enabled=transport.previous,modifier=Modifier.size(48.dp).semantics {contentDescription="Previous track"}) {
            KyIcon(KySymbol.PREVIOUS,color=colors.onSurface.copy(alpha=if(transport.previous)1f else .28f))
        }
        Surface(shape=CircleShape,color=colors.surface.copy(alpha=.72f),modifier=Modifier.size(62.dp),tonalElevation=0.dp) {
            IconButton({onCommand("toggle")},enabled=transport.playPause,modifier=Modifier.fillMaxSize().semantics {contentDescription=if(playing)"Pause" else "Play"}) {
                Crossfade(playing,animationSpec=tween(140),label="Play pause") {
                    KyIcon(if(it)KySymbol.PAUSE else KySymbol.PLAY,Modifier.size(26.dp),colors.onSurface.copy(alpha=if(transport.playPause)1f else .28f))
                }
            }
        }
        IconButton({onCommand("next")},enabled=transport.next,modifier=Modifier.size(48.dp).semantics {contentDescription="Next track"}) {
            KyIcon(KySymbol.NEXT,color=colors.onSurface.copy(alpha=if(transport.next)1f else .28f))
        }
    }
}
private fun formatTime(ms:Long?):String {
    if(ms==null || ms<0) return "--:--"
    val seconds=ms/1000
    return String.format(Locale.US,"%d:%02d",seconds/60,seconds%60)
}

