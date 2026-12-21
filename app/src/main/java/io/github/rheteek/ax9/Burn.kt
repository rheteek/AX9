package io.github.rheteek.ax9

import androidx.compose.animation.core.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.unit.dp
import kotlin.math.*
import kotlin.random.Random

private data class Ember(val x:Float,val start:Float,val drift:Float,val energy:Float)

// Mask the actual message surface along a moving, ragged burn line.
@Composable fun Modifier.burnAway(active:Boolean,id:String):Modifier {
    if(!active)return this
    val t=remember(id){Animatable(0f)}
    val sparks=remember(id){
        val rng=Random(id.hashCode())
        List(54){Ember(rng.nextFloat(),rng.nextFloat()*.7f,rng.nextFloat()-.5f,rng.nextFloat())}
    }
    LaunchedEffect(id){t.animateTo(1f,tween(940,easing=LinearEasing))}
    return drawWithContent {
        val p=t.value
        if(p<=0f){drawContent();return@drawWithContent}
        val w=size.width;val h=size.height
        val heat=sin(PI.toFloat()*p).coerceAtLeast(0f)
        val scale=min(h*.3f,16.dp.toPx())
        val y=h*(1.04f-p*1.45f)
        fun edge(x:Float):Float{
            val u=x/w
            return y+scale*heat*(.64f*sin(8f*u+p*7f)+.42f*sin(23f*u-p*16f)+
                .34f*sin(44f*u+p*18f)+.16f*sin(89f*u+p*24f)+.10f*sin(164f*u-p*39f))
        }
        val front=Path()
        val mask=Path().apply{moveTo(0f,0f);lineTo(0f,edge(0f))}
        front.moveTo(0f,edge(0f))
        for(i in 1..96){
            val x=w*i/96f;val v=edge(x)
            mask.lineTo(x,v);front.lineTo(x,v)
        }
        mask.lineTo(w,0f);mask.close()
        clipPath(mask){
            this@drawWithContent.drawContent()
            drawPath(front,Color(0xff752400).copy(.62f*heat),style=Stroke(12.dp.toPx()))
        }
        val alpha=(heat*1.7f).coerceAtMost(1f)
        for(i in 4 downTo 1)drawPath(front,Color(0xffff5206).copy(alpha*.14f),
            style=Stroke((i*i*1.8f).dp.toPx(),join=StrokeJoin.Round))
        drawPath(front,Color(0xffff7b18).copy(alpha),style=Stroke(4.dp.toPx(),join=StrokeJoin.Round))
        drawPath(front,Color(0xffffedb4).copy(alpha),style=Stroke(1.3.dp.toPx(),join=StrokeJoin.Round))
        for((i,s) in sparks.withIndex()){
            val x=s.x*w
            if(i%2==0){
                val base=edge(x)
                val flicker=(.5f+.5f*sin(51*p+i*3f))
                val length=(7f+s.energy*28f*flicker).dp.toPx()*alpha
                val wind=sin(i+21f*p)*length*.34f
                val width=length*.24f
                val flame=Path().apply{
                    moveTo(x-width,base+1f)
                    cubicTo(x-width,base-length*.4f,x+wind*1.6f,base-length*.45f,x+wind,base-length)
                    cubicTo(x+width+wind,base-length*.58f,x+width,base-length*.45f,x+width,base)
                    close()
                }
                if(length>1f)drawPath(flame,Brush.verticalGradient(
                    listOf(Color.Transparent,Color(0xffff6d00).copy(alpha*.6f),Color(0xffffdf70).copy(alpha)),base-length,base))
            }
            val a=(p-s.start)/.32f
            if(a !in 0f..1f)continue
            val px=x+(s.drift*52f*a+sin(i+a*6f)*3f).dp.toPx()
            val py=h*(1.04f-s.start*1.45f)-(a*(52+75*s.energy)).dp.toPx()
            val pos=Offset(px,py)
            val b=(1-a)*alpha
            val radius=(.55f+1.2f*s.energy).dp.toPx()
            drawCircle(Color(0xffff6500).copy(b*.2f),radius*2.7f,pos)
            drawLine(Color(0xffffca64).copy(b),pos,pos+Offset(s.drift*radius,2.4f*radius),radius,StrokeCap.Round)
        }
    }
}
