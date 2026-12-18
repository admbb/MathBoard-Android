package com.mathboard.nativeapp.ui.gemini

import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.*
import com.mathboard.nativeapp.feature.presentation.*

internal data class PreviewBounds(val x:Float,val y:Float,val w:Float,val h:Float) {
    fun fit(width:Float,height:Float,large:Boolean=false):PreviewBounds {
        val edge = minOf(10f,width/12,height/12)
        val top = if(height>350) 58f else edge
        val mw = (width-2*edge).coerceAtLeast(1f)
        val mh = (height-top-edge).coerceAtLeast(1f)
        val ww = if(large) mw else w.coerceIn(minOf(316f,mw),mw)
        val xx = if(large) edge else x.coerceIn(edge,(width-ww-edge).coerceAtLeast(edge))
        val reserve = when {
            large -> 0f
            xx < 206 && mh >= 530 -> 196f
            mh >= 370 -> 64f
            else -> 0f
        }
        val hh = if(large) mh else h.coerceIn(minOf(292f,mh-reserve),mh-reserve)
        return PreviewBounds(xx,if(large) top else y.coerceIn(top,(height-edge-hh-reserve).coerceAtLeast(top)),ww,hh)
    }
}

@Composable
internal fun ReferenceWindow(d:Studio,signal:Color,tab:Int,progress:String,onTab:(Int)->Unit,
    body:@Composable ColumnScope.(Dp)->Unit) {
    val ctx=LocalContext.current
    val density=LocalDensity.current
    val colors=MaterialTheme.colorScheme
    BoxWithConstraints(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding()) {
        val sw=maxWidth.value
        val sh=maxHeight.value
        val key="reference_preview"
        val saved=remember { WindowLayoutStore.load(ctx,key,AiWindowMode.FLOATING,400f,
            (sw*d.externalFraction).coerceIn(340f,530f),(sh-274f).coerceIn(320f,680f)) }
        var bounds by remember { mutableStateOf(PreviewBounds(saved.floatingOffsetX.coerceAtLeast(10f),
            saved.floatingOffsetY.takeIf { it>=0 } ?: 60f,saved.floatingWidthDp,saved.floatingHeightDp)) }
        var large by remember { mutableStateOf(false) }
        val b=bounds.fit(sw,sh,large)
        fun persist() {
            WindowLayoutStore.save(ctx,key,AiWindowMode.FLOATING,bounds.w,bounds.w,bounds.h,bounds.x,bounds.y,0f,0f)
        }
        fun Modifier.drag(resize:Boolean):Modifier = pointerInput(sw,sh,large,resize) {
            if(large) return@pointerInput
            detectDragGestures(onDragEnd={persist()},onDragCancel={persist()}) { change, delta ->
                change.consume()
                val v=bounds.fit(sw,sh,large)
                val dx=delta.x/this.density
                val dy=delta.y/this.density
                bounds=if(resize) v.copy(w=(v.w+dx).coerceAtMost(sw-v.x-10),
                    h=(v.h+dy).coerceAtMost(sh-v.y-10)).fit(sw,sh)
                    else v.copy(x=v.x+dx,y=v.y+dy).fit(sw,sh)
            }
        }
        SideEffect {
            d.previewLeft=with(density){b.x.dp.toPx()}
            d.previewRight=with(density){(b.x+b.w).dp.toPx()}
        }
        AnimatedVisibility(d.expanded,enter=fadeIn()+slideInHorizontally { -it/4 },
            exit=fadeOut()+slideOutHorizontally { -it/4 },
            modifier=Modifier.offset { IntOffset(b.x.dp.roundToPx(),b.y.dp.roundToPx()) }) {
            Surface(Modifier.size(b.w.dp,b.h.dp).geminiAuroraBorder(active=true,cornerRadius=24.dp,strokeWidth=1.6.dp),
                shape=RoundedCornerShape(24.dp),color=colors.surface,tonalElevation=8.dp,shadowElevation=22.dp,
                border=if(d.live && d.feed!=Feed.BOARD && tab!=0) BorderStroke(2.dp,signal) else null) {
                Box(Modifier.fillMaxSize()) {
                    Column(Modifier.fillMaxSize().padding(start=12.dp,end=24.dp,bottom=12.dp)) {
                        Row(Modifier.fillMaxWidth().height(52.dp).drag(false),verticalAlignment=Alignment.CenterVertically) {
                            Icon(Icons.Rounded.DragIndicator,"移动预览窗口",Modifier.size(24.dp),colors.onSurfaceVariant)
                            Row(Modifier.background(colors.surfaceContainerHigh,CircleShape).padding(3.dp),
                                verticalAlignment=Alignment.CenterVertically) {
                                listOf("笔记","PDF","图库").forEachIndexed { i,name ->
                                    Box(Modifier.width(if(b.w<350) 44.dp else 54.dp).height(30.dp)
                                        .background(if(tab==i) colors.primaryContainer else Color.Transparent,CircleShape)
                                        .clickable { onTab(i) },contentAlignment=Alignment.Center) {
                                        Text(name,fontSize=13.sp,maxLines=1,color=if(tab==i) colors.onPrimaryContainer else colors.onSurfaceVariant)
                                    }
                                }
                            }
                            Spacer(Modifier.weight(1f))
                            IconButton({large=!large},Modifier.size(36.dp)) {
                                Icon(if(large) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
                                    if(large)"还原预览" else "放大预览",Modifier.size(21.dp))
                            }
                            IconButton({d.open=false;d.retract()},Modifier.size(36.dp)) {
                                Icon(Icons.Rounded.Close,"关闭资料",Modifier.size(19.dp))
                            }
                        }
                        HorizontalDivider(color=colors.outlineVariant.copy(alpha=.55f))
                        body(b.w.dp)
                    }
                    Icon(Icons.Rounded.ChevronLeft,"收起预览",
                        Modifier.align(Alignment.CenterEnd).width(26.dp).height(64.dp)
                            .clickable { d.retract() },tint=colors.primary)
                    if(!large) Icon(Icons.Rounded.OpenInFull,"调整预览大小",
                        Modifier.align(Alignment.BottomEnd).size(36.dp).drag(true).padding(9.dp),colors.onSurfaceVariant)
                }
            }
        }
        if(!d.expanded) {
            Column(Modifier.offset(y=(maxHeight*.35f-36.dp).coerceAtLeast(0.dp))
                .size(36.dp,76.dp).systemGestureExclusion().clickable { d.expanded=true },
                horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center) {
                Icon(when(tab){0->Icons.Rounded.MenuBook;1->Icons.Rounded.PictureAsPdf;else->Icons.Rounded.PhotoLibrary},
                    null,Modifier.size(17.dp),colors.primary)
                Text(progress,fontSize=10.sp,maxLines=1,color=colors.onSurfaceVariant)
                Icon(Icons.Rounded.ChevronRight,"展开资料",tint=colors.primary)
            }
        }
    }
}
