package io.github.rheteek.ax9

import androidx.activity.compose.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.*
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.input.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.google.firebase.database.ServerValue
import kotlinx.coroutines.*

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import java.io.*
import java.util.Base64
import kotlin.math.*

private val pigments=listOf(Color(0xff4295ff),Color(0xffff457d),Color(0xffffa130),
    Color(0xff41d8a4),Color(0xff9a67ff),Color.White,Color(0xff191b22))
private val widths=floatArrayOf(.006f,.012f,.023f)
data class Mark(val hue:Int,val weight:Int,val points:List<Offset>)

// Coordinates use conversation width as the unit for BOTH dimensions. Y is
// relative to a message's center, independent of content above or below it.
data class Drawing(val anchor:String,val lines:List<Mark>){
    val top=lines.minOf{stroke->stroke.points.minOf{it.y}}
    val bottom=lines.maxOf{stroke->stroke.points.maxOf{it.y}}
    fun encode():String{
        val out=ByteArrayOutputStream()
        DataOutputStream(out).use { bin->
            bin.writeByte(1)
            bin.writeUTF(anchor)
            for(line in lines){
                bin.writeByte(line.hue);bin.writeByte(line.weight)
                bin.writeShort(line.points.size)
                line.points.forEach {p->
                    bin.writeShort((p.x*4096f).roundToInt())
                    bin.writeShort((p.y.coerceIn(-7.99f,7.99f)*4096f).roundToInt())
                }
            }
        }
        return Base64.getEncoder().encodeToString(out.toByteArray()).also{require(it.length<=48000)}
    }
    companion object{
        fun decode(value:String):Drawing?=runCatching {
            require(value.length in 1..48000)
            val stream=DataInputStream(ByteArrayInputStream(Base64.getDecoder().decode(value)))
            require(stream.readUnsignedByte()==1)
            val key=stream.readUTF()
            require(key.length<=128)
            val lines=mutableListOf<Mark>()
            while(stream.available()>0){
                val hue=stream.readUnsignedByte()
                val weight=stream.readUnsignedByte()
                val count=stream.readUnsignedShort()
                require(hue in pigments.indices && weight in widths.indices && lines.size<160)
                require(count in 1..7600 && count*4<=stream.available())
                lines+=Mark(hue,weight,List(count) {
                    Offset(stream.readShort()/4096f,stream.readShort()/4096f)
                })
            }
            Drawing(key,lines)
        }.getOrNull()
    }
}

private fun LazyListLayoutInfo.centers()=visibleItemsInfo.associate{
    it.key.toString() to (viewportSize.height-beforeContentPadding-it.offset-it.size*.5f)
}

class Pen {
    var hue by mutableIntStateOf(1)
    var weight by mutableIntStateOf(1)
    var erase by mutableStateOf(false)
    var dimensions by mutableStateOf(IntSize.Zero)
    val lines=mutableStateListOf<Mark>()
    val current=mutableStateListOf<Offset>()
    val history=mutableStateListOf<List<Mark>>()
    val redo=mutableStateListOf<List<Mark>>()
    private fun keep(){
        if(history.size>=40)history.removeAt(0)
        history.add(lines.toList())
        redo.clear()
    }
    fun restore(undo:Boolean){
        val src=if(undo)history else redo
        if(src.isEmpty())return
        val dst=if(undo)redo else history
        dst.add(lines.toList())
        lines.clear();lines.addAll(src.removeAt(src.lastIndex))
    }
    fun point(pixel:Offset){
        val q=Offset(pixel.x.coerceIn(0f,dimensions.width.toFloat()),pixel.y.coerceIn(0f,dimensions.height.toFloat()))/dimensions.width.coerceAtLeast(1).toFloat()
        if(erase){
            val index=lines.indexOfLast{mark->mark.points.any{(it-q).getDistance()<.035f}}
            if(index>=0){keep();lines.removeAt(index)}
        }else if((current.isEmpty() || (current.last()-q).getDistance()>.0025f) && current.size<7600)current.add(q)
    }
    fun finish(c:Chat){
        if(current.isEmpty())return
        if(lines.size>=160 || lines.sumOf{it.points.size}+current.size>7600)c.notice="Drawing is full. Send or undo a stroke."
        else {keep();lines.add(Mark(hue,weight,current.toList()))}
        current.clear()
    }
    fun pack(layout:LazyListLayoutInfo,keys:Set<String>):Drawing{
        val w=dimensions.width.coerceAtLeast(1)
        val draft=Drawing("",lines.toList())
        val middle=(draft.top+draft.bottom)*.5f*w
        val near=layout.centers().filterKeys{it in keys}.minByOrNull{abs(it.value-middle)}
        val center=(near?.value ?: middle)/w
        return Drawing(near?.key.orEmpty(),lines.map{it.copy(points=it.points.map{p->p-Offset(0f,center)})})
    }
}

private fun DrawScope.paintMark(mark:Mark){
    val pts=mark.points
    if(pts.isEmpty())return
    val w=size.width
    val weight=widths[mark.weight]*w
    val color=pigments[mark.hue]
    val outline=if(color==Color.White)Color.Black.copy(.32f) else Color.White.copy(.24f)
    if(pts.size==1){
        drawCircle(outline,weight/2+1.dp.toPx(),pts.first()*w)
        drawCircle(color,weight/2,pts.first()*w)
        return
    }
    val path=Path().apply{
        moveTo(pts.first().x*w,pts.first().y*w)
        for(i in 1 until pts.lastIndex){
            val a=pts[i]*w;val b=(pts[i]+pts[i+1])*(w*.5f)
            quadraticTo(a.x,a.y,b.x,b.y)
        }
        lineTo(pts.last().x*w,pts.last().y*w)
    }
    fun stroke(tint:Color,px:Float)=drawPath(path,tint,style=Stroke(px,cap=StrokeCap.Round,join=StrokeJoin.Round))
    stroke(outline,weight+1.4.dp.toPx())
    stroke(color,weight)
}

@Composable fun InkLayer(c:Chat,list:LazyListState,drawings:Map<String,Drawing>,keys:Set<String>,pen:Pen?){
    if(pen==null && drawings.isEmpty())return
    val input=if(pen==null) Modifier else Modifier.onSizeChanged{pen.dimensions=it}.pointerInput(pen){
        awaitEachGesture{
            val down=awaitFirstDown();down.consume();pen.point(down.position)
            do{
                val change=awaitPointerEvent().changes.firstOrNull{it.id==down.id} ?: break
                change.consume()
                if(!change.pressed)break
                pen.point(change.position)
            }while(true)
            pen.finish(c)
        }
    }
    Canvas(Modifier.fillMaxSize().clipToBounds().then(input)){
        val centers=list.layoutInfo.centers()
        for((id,d) in drawings){
            val y=if(d.anchor in keys)centers[d.anchor] else centers[id]?.minus((d.top+d.bottom)*size.width*.5f+15.dp.toPx())
            if(y!=null)translate(top=y){ d.lines.forEach{paintMark(it)} }
        }
        if(pen!=null){
            pen.lines.forEach{paintMark(it)}
            if(pen.current.isNotEmpty())paintMark(Mark(pen.hue,pen.weight,pen.current))
        }
    }
}

@Composable fun PenBar(pen:Pen,cancel:()->Unit,send:()->Unit){
    Column(Modifier.fillMaxWidth().background(cs.surface).padding(horizontal=10.dp,vertical=5.dp)){
        Row(Modifier.fillMaxWidth().height(46.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.SpaceEvenly){
            pigments.forEachIndexed { index,color->
                Box(Modifier.size(37.dp).clip(CircleShape).clickable{pen.hue=index;pen.erase=false}
                    .then(if(index==pen.hue && !pen.erase)Modifier.border(2.dp,cs.primary,CircleShape) else Modifier)
                    .padding(5.dp).background(color,CircleShape).border(1.dp,cs.outline.copy(.45f),CircleShape))
            }
        }
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.SpaceBetween){
            IconBtn(M.Close,"Cancel drawing",action=cancel)
            IconBtn(M.Undo,"Undo",if(pen.history.isEmpty())cs.outline else cs.onSurface){pen.restore(true)}
            IconBtn(M.Redo,"Redo",if(pen.redo.isEmpty())cs.outline else cs.onSurface){pen.restore(false)}
            IconBtn(M.AutoFixOff,"Stroke eraser",if(pen.erase)cs.primary else cs.onSurfaceVariant){pen.erase=!pen.erase}
            IconButton(onClick={pen.weight=(pen.weight+1)%3;pen.erase=false}){
                Icon(M.Circle,"Change pen thickness",Modifier.size((8+pen.weight*6).dp),tint=cs.onSurface)
            }
            FilledIconButton(onClick=send,enabled=pen.lines.isNotEmpty()){Icon(M.Send,"Send drawing")}
        }
    }
}
