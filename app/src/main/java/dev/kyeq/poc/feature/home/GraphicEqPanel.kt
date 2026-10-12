package dev.kyeq.poc.feature.home

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import kotlin.math.round
import java.util.Locale

@Composable
fun GraphicEqPanel(p:HomePresentation,presetName:String,loaded:Boolean,onEnabled:(Boolean)->Unit,onGain:(Int,Float)->Unit,onPresets:()->Unit,
    onGainPreview:(Int,Float)->Unit=onGain,onGainFinished:(Int,Float)->Unit=onGain) {
    val colors=MaterialTheme.colorScheme
    var help by remember { mutableStateOf(false) }
    var preciseBand by remember { mutableStateOf<Int?>(null) }
    var preview by remember(p.eqMode,p.bands.map{it.frequencyHz}) { mutableStateOf<Pair<Int,Float>?>(null) }
    val values=p.bands.map { if(preview?.first==it.index)preview!!.second else it.gainDb }
    Surface(Modifier.fillMaxWidth().testTag("eq-panel"),shape=RoundedCornerShape(26.dp),
        color=colors.surface.copy(alpha=.64f),border=BorderStroke(1.dp,colors.outlineVariant.copy(alpha=.58f))) {
        Column(Modifier.padding(top=14.dp,bottom=4.dp)) {
            Row(Modifier.fillMaxWidth().padding(horizontal=18.dp),verticalAlignment=Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Equalizer",style=MaterialTheme.typography.titleMedium)
                    Text(if(p.eqMode==HomeEqMode.COMPATIBILITY)"Compatibility EQ" else "Graphic EQ",
                        style=MaterialTheme.typography.bodySmall,color=colors.onSurfaceVariant)
                }
                Text(if(p.eqEnabled)"On" else "Bypassed",style=MaterialTheme.typography.labelMedium,
                    color=colors.onSurfaceVariant,modifier=Modifier.padding(end=6.dp))
                EqSwitch(p.eqEnabled,loaded,onEnabled)
            }
            Row(Modifier.fillMaxWidth().padding(start=18.dp,end=6.dp),verticalAlignment=Alignment.CenterVertically) {
                Text("Gain profile",style=MaterialTheme.typography.labelSmall,color=colors.onSurfaceVariant,modifier=Modifier.weight(1f))
                if(p.showAutoHeadroom) Text("Auto headroom",style=MaterialTheme.typography.labelSmall,color=colors.onSurfaceVariant)
                IconButton({help=true},modifier=Modifier.size(48.dp).semantics{contentDescription="About this equalizer"}) {
                    KyIcon(KySymbol.INFO,Modifier.size(17.dp),colors.onSurfaceVariant)
                }
            }
            if(p.bands.isNotEmpty()) {
                GainProfile(values,p.eqEnabled,preview!=null,Modifier.fillMaxWidth().height(52.dp).padding(horizontal=24.dp))
                Spacer(Modifier.height(8.dp))
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                  val cellWidth = maxOf(48.dp, (maxWidth - 12.dp) / p.bands.size)
                  Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal=6.dp).testTag("eq-bands")) {
                    p.bands.forEach { band ->
                        key(p.eqMode,band.frequencyHz) {
                            EqBandControl(band,p.gainsEditable,p.eqEnabled,cellWidth,
                                {preview=if(it==null)null else band.index to it},
                                {onGainPreview(band.index,it)}, {onGainFinished(band.index,it)}, {preciseBand=band.index})
                        }
                    }
                  }
                }
                if(p.bands.size>6) Text("Swipe for more bands",style=MaterialTheme.typography.labelSmall,
                    color=colors.onSurfaceVariant,modifier=Modifier.padding(start=18.dp,top=4.dp,bottom=8.dp))
                else Spacer(Modifier.height(12.dp))
            } else Text("Device controls appear when music connects.",style=MaterialTheme.typography.bodyMedium,
                color=colors.onSurfaceVariant,modifier=Modifier.padding(18.dp))
            HorizontalDivider(color=colors.outlineVariant.copy(alpha=.65f),modifier=Modifier.padding(horizontal=18.dp))
            Row(Modifier.fillMaxWidth().heightIn(min=60.dp).clickable(enabled=loaded,onClick=onPresets)
                .testTag("presets").padding(horizontal=18.dp),verticalAlignment=Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(vertical=12.dp)) {
                    Text("Preset",style=MaterialTheme.typography.labelSmall,color=colors.onSurfaceVariant)
                    Text(if(p.eqMode==HomeEqMode.COMPATIBILITY)"Device settings" else presetName,
                        style=MaterialTheme.typography.bodyLarge,fontWeight=FontWeight.Medium)
                }
                KyIcon(KySymbol.CHEVRON,Modifier.size(18.dp),colors.onSurfaceVariant)
            }
        }
    }
    if(help) AlertDialog(onDismissRequest={help=false},shape=RoundedCornerShape(26.dp),
        title={Text(if(p.eqMode==HomeEqMode.COMPATIBILITY)"Device equalizer" else "Shape your sound")},
        text={Text(if(p.eqMode==HomeEqMode.COMPATIBILITY)
            "Your device provides "+p.bands.size+" bands. Ten-band presets and automatic headroom are unavailable in this mode.\n\nThe gain profile illustrates your settings; it is not a measured audio response."
            else "Adjust each range independently. Automatic headroom leaves room for boosted frequencies.\n\nThe gain profile illustrates your settings; it is not a measured audio response.\n\nTap a frequency for precise adjustment.")},
        confirmButton={TextButton({help=false}){Text("Got it")}})
    p.bands.firstOrNull{it.index==preciseBand}?.let { band ->
        AlertDialog(onDismissRequest={preciseBand=null},shape=RoundedCornerShape(26.dp),
            title={Text(band.label+" Hz")},text={
                Column(horizontalAlignment=Alignment.CenterHorizontally) {
                    Text(gainLabel(band.gainDb)+" dB",style=MaterialTheme.typography.headlineMedium)
                    Row(horizontalArrangement=Arrangement.spacedBy(16.dp)) {
                        TextButton({onGain(band.index,(band.gainDb-.5f).coerceAtLeast(band.minDb))},enabled=p.gainsEditable&&band.gainDb>band.minDb){Text("- 0.5")}
                        TextButton({onGain(band.index,(band.gainDb+.5f).coerceAtMost(band.maxDb))},enabled=p.gainsEditable&&band.gainDb<band.maxDb){Text("+ 0.5")}
                    }
                    TextButton({onGain(band.index,0f.coerceIn(band.minDb,band.maxDb))},enabled=p.gainsEditable){Text("Reset to flat")}
                }
            },confirmButton={TextButton({preciseBand=null}){Text("Done")}})
    }
}

@Composable
private fun EqSwitch(checked:Boolean,enabled:Boolean,onChecked:(Boolean)->Unit) {
    val colors=MaterialTheme.colorScheme
    val fraction by animateFloatAsState(if(checked)1f else 0f,tween(180),label="EQ bypass")
    Box(Modifier.size(48.dp).testTag("eq-master").toggleable(checked,enabled=enabled,role=Role.Switch,onValueChange=onChecked)
        .semantics{contentDescription="Equalizer";stateDescription=if(checked)"On" else "Bypassed"},contentAlignment=Alignment.Center) {
        Canvas(Modifier.size(42.dp,24.dp)) {
            drawRoundRect(lerp(colors.onSurface.copy(alpha=.2f),colors.primary,fraction),cornerRadius=CornerRadius(size.height/2))
            drawCircle(if(checked)colors.onPrimary else colors.surface,9.dp.toPx(),Offset(12.dp.toPx()+18.dp.toPx()*fraction,size.height/2))
        }
    }
}

/** Slider-value illustration only. No filter, acoustic or FFT response is inferred. */
@Composable
fun GainProfile(gains:List<Float>,enabled:Boolean,dragging:Boolean,modifier:Modifier=Modifier) {
    val colors=MaterialTheme.colorScheme
    val animated=gains.map { animateFloatAsState(it,tween(if(dragging)0 else 170),label="Preset gain").value }
    Canvas(modifier.clearAndSetSemantics{}) {
        val mid=size.height/2
        drawLine(colors.outlineVariant,Offset(0f,mid),Offset(size.width,mid),1.dp.toPx())
        if(animated.isEmpty())return@Canvas
        val points=animated.mapIndexed { i,g -> Offset(size.width*i/(animated.size-1).coerceAtLeast(1),mid-g.coerceIn(-12f,12f)/12*(mid-3.dp.toPx())) }
        val path=Path().apply {
            moveTo(points.first().x,points.first().y)
            points.zipWithNext().forEach{(a,b)->val x=(a.x+b.x)/2;cubicTo(x,a.y,x,b.y,b.x,b.y)}
        }
        drawPath(path,if(enabled)colors.primary else colors.onSurfaceVariant.copy(alpha=.5f),style=Stroke(2.dp.toPx(),cap=StrokeCap.Round))
    }
}

@Composable
private fun EqBandControl(band:HomeEqBand,editable:Boolean,enabled:Boolean,cellWidth:Dp,onPreview:(Float?)->Unit,onGain:(Float)->Unit,onFinished:(Float)->Unit,onPrecise:()->Unit) {
    val colors=MaterialTheme.colorScheme
    var dragging by remember{mutableStateOf(false)}
    var localGain by remember(band.frequencyHz){mutableFloatStateOf(band.gainDb)}
    var dragGain by remember{mutableFloatStateOf(band.gainDb)}
    var height by remember{mutableIntStateOf(1)}
    val currentGain by rememberUpdatedState(onGain)
    val currentFinished by rememberUpdatedState(onFinished)
    val currentPreview by rememberUpdatedState(onPreview)
    val range=band.minDb..band.maxDb
    LaunchedEffect(band.gainDb){if(!dragging)localGain=band.gainDb}
    fun apply(value:Float) {
        val stepped=(round(value*2f)/2f).coerceIn(range)
        if(localGain!=stepped){localGain=stepped;currentPreview(stepped);currentGain(stepped)}
    }
    val displayed by animateFloatAsState(localGain,tween(if(dragging)0 else 150),label="Band gain")
    val accent=if(enabled)colors.primary else colors.onSurfaceVariant
    Column(Modifier.width(cellWidth).testTag("eq-band-"+band.index),horizontalAlignment=Alignment.CenterHorizontally) {
        Text(if(dragging)gainLabel(localGain)else" ",style=MaterialTheme.typography.labelSmall,color=accent,modifier=Modifier.heightIn(min=21.dp))
        Canvas(Modifier.width(48.dp).height(130.dp).onSizeChanged{height=it.height}
            .semantics {
                contentDescription=band.label+" Hz equalizer";stateDescription=gainLabel(band.gainDb)+" decibels"
                progressBarRangeInfo=ProgressBarRangeInfo(band.gainDb.coerceIn(range),range,((band.maxDb-band.minDb)*2).toInt().coerceAtLeast(1)-1)
                if(editable)setProgress{apply(it);currentFinished(localGain);currentPreview(null);true}else disabled()
            }.onKeyEvent{event->
                if(editable&&event.type==KeyEventType.KeyDown&&event.key in listOf(Key.DirectionUp,Key.DirectionDown)) {
                    apply(localGain+if(event.key==Key.DirectionUp).5f else -.5f);currentFinished(localGain);currentPreview(null);true
                }else false
            }.focusable(editable)
            .pointerInput(band.frequencyHz,editable) {
                if(editable)detectTapGestures{point->
                    val pad=10.dp.toPx()
                    apply(band.maxDb-((point.y-pad)/(height-2*pad).coerceAtLeast(1f)).coerceIn(0f,1f)*(band.maxDb-band.minDb))
                    currentFinished(localGain)
                    currentPreview(null)
                }
            }.pointerInput(band.frequencyHz,editable) {
                if(editable)detectVerticalDragGestures(
                    onDragStart={dragging=true;dragGain=localGain;currentPreview(localGain)},
                    onDragEnd={currentFinished(localGain);dragging=false;currentPreview(null)},
                    onDragCancel={currentFinished(localGain);dragging=false;currentPreview(null)},
                ){change,dy->
                    change.consume()
                    dragGain=(dragGain-dy/(height-20.dp.toPx()).coerceAtLeast(1f)*(band.maxDb-band.minDb)).coerceIn(range)
                    apply(dragGain)
                }
            }
        ) {
            val top=10.dp.toPx();val bottom=size.height-top;val x=size.width/2
            val span=(band.maxDb-band.minDb).coerceAtLeast(.01f)
            val y=bottom-(displayed-band.minDb)/span*(bottom-top)
            val zero=bottom-(0f-band.minDb).coerceIn(0f,span)/span*(bottom-top)
            drawLine(colors.onSurface.copy(alpha=.1f),Offset(x,top),Offset(x,bottom),3.dp.toPx(),StrokeCap.Round)
            drawLine(accent.copy(alpha=if(editable).8f else .35f),Offset(x,zero),Offset(x,y),3.dp.toPx(),StrokeCap.Round)
            drawLine(colors.outlineVariant,Offset(x-5.dp.toPx(),zero),Offset(x+5.dp.toPx(),zero),1.dp.toPx())
            drawCircle(colors.surface,7.dp.toPx(),Offset(x,y))
            drawCircle(accent.copy(alpha=if(editable)1f else .35f),6.dp.toPx(),Offset(x,y),style=Stroke(2.dp.toPx()))
            if(dragging)drawCircle(accent,3.dp.toPx(),Offset(x,y))
        }
        TextButton(onPrecise,enabled=editable,contentPadding=PaddingValues(0.dp),modifier=Modifier.sizeIn(minWidth=48.dp,minHeight=48.dp)) {
            Text(band.label,style=MaterialTheme.typography.labelSmall,color=colors.onSurfaceVariant)
        }
    }
}
private fun gainLabel(value:Float)=String.format(Locale.US,"%+.1f",value)
