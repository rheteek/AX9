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

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.net.Uri
import android.util.Base64
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import java.io.ByteArrayOutputStream
import java.io.File

fun encode(b:Bitmap,avatar:Boolean=false):String {
    val cap=if(avatar)75000 else 265000
    val out=ByteArrayOutputStream()
    for(q in 88 downTo 18 step 10){
        out.reset();b.compress(Bitmap.CompressFormat.JPEG,q,out)
        if(out.size()<=cap)return Base64.encodeToString(out.toByteArray(),Base64.NO_WRAP)
    }
    return encode(Bitmap.createScaledBitmap(b,b.width/2,b.height/2,true),avatar)
}
private fun photo(ctx:Context,uri:Uri,avatar:Boolean):String{
    fun stream()=ctx.contentResolver.openInputStream(uri) ?: error("Cannot open photo")
    val opts=BitmapFactory.Options().apply{inJustDecodeBounds=true;inSampleSize=1}
    stream().use { BitmapFactory.decodeStream(it,null,opts) }
    val limit=if(avatar)400 else 1280
    require(opts.outWidth>0 && opts.outHeight>0){"Choose a supported image."}
    while(maxOf(opts.outHeight,opts.outWidth)/opts.inSampleSize>limit*2)opts.inSampleSize*=2
    opts.inJustDecodeBounds=false
    val bmp=stream().use{BitmapFactory.decodeStream(it,null,opts)} ?: error("Could not load photo")
    val rot=runCatching{stream().use{
        when(ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION,1)){
            3->180;6->90;8->270;else->0
        }
    }}.getOrDefault(0)
    val scale=minOf(1f,limit.toFloat()/maxOf(bmp.width,bmp.height))
    val mat=Matrix().apply{postRotate(rot.toFloat());postScale(scale,scale)}
    return encode(Bitmap.createBitmap(bmp,0,0,bmp.width,bmp.height,mat,true),avatar)
}
@Composable fun imagePicker(c:Chat,avatar:Boolean=false,send:(String)->Unit):()->Unit{
    val context=LocalContext.current.applicationContext
    val result=rememberLauncherForActivityResult(ActivityResultContracts.GetContent()){uri->
        if(uri!=null)c.launch{send(withContext(Dispatchers.IO){photo(context,uri,avatar)})}
    }
    return {result.launch("image/*")}
}
@Composable fun permission(c:Chat,action:()->Unit):(Array<String>)->Unit{
    val current by rememberUpdatedState(action)
    val req=rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()){r->
        if(r.isNotEmpty() && r.values.all{it})current() else c.notice="Permission is required for this feature."
    }
    return {req.launch(it)}
}
@Composable fun Recorder(c:Chat,send:(String)->Unit){
    val context=LocalContext.current
    var rec by remember{mutableStateOf<MediaRecorder?>(null)}
    var elapsed by remember{mutableIntStateOf(0)}
    val file=remember{ File(context.cacheDir,"note-${System.nanoTime()}.m4a") }
    fun stop(save:Boolean){
        val recorder=rec?:return
        rec=null
        runCatching{
            recorder.stop()
            if(save){
                require(file.length() in 1..265000)
                send(Base64.encodeToString(file.readBytes(),Base64.NO_WRAP))
            }
        }.onFailure{if(save)c.notice="Couldn’t save that note. Try recording again."}
        recorder.release();file.delete()
    }
    DisposableEffect(Unit){onDispose{stop(false)}}
    val start=permission(c){
        runCatching{
            @Suppress("DEPRECATION")
            val r=MediaRecorder()
            rec=r;elapsed=0
            r.setAudioSource(MediaRecorder.AudioSource.MIC)
            r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            r.setAudioEncodingBitRate(32000);r.setAudioSamplingRate(22050)
            r.setOutputFile(file.path);r.prepare();r.start()
        }.onFailure{stop(false);c.notice="Microphone unavailable."}
    }
    LaunchedEffect(rec){if(rec!=null){while(elapsed<50){delay(1000);elapsed++};stop(true)}}
    if(rec==null) IconBtn(M.Mic,"Record voice note",cs.primary){start(arrayOf(android.Manifest.permission.RECORD_AUDIO))}
    else AlertDialog(onDismissRequest={stop(false)},title={Text("Recording  ·  $elapsed / 50 s")},text={LinearProgressIndicator({elapsed/50f},Modifier.fillMaxWidth())},
        confirmButton={TextButton(onClick={stop(true)},enabled=elapsed>0){Text("Send voice note")}},dismissButton={TextButton(onClick={stop(false)}){Text("Discard")}})
}
@Composable fun Sound(encoded:String){
    val context=LocalContext.current
    var player by remember{mutableStateOf<MediaPlayer?>(null)}
    val f=remember{ File(context.cacheDir,"sound-${System.nanoTime()}.m4a") }
    fun stop(){player?.release();player=null;f.delete()}
    DisposableEffect(encoded){onDispose{stop()}}
    Row(verticalAlignment=Alignment.CenterVertically){
        IconBtn(if(player==null)M.PlayArrow else M.Stop,"Play or stop",LocalContentColor.current){
            if(player!=null)stop() else runCatching{
                f.writeBytes(Base64.decode(encoded,Base64.DEFAULT))
                val p=MediaPlayer();player=p;p.setDataSource(f.path)
                p.setOnPreparedListener { it.start() };p.setOnCompletionListener{stop()}
                p.setOnErrorListener{_,_,_->stop();true};p.prepareAsync()
            }.onFailure{stop()}
        }
        Text("Voice note")
    }
}
data class Line(val a:Offset,val b:Offset,val color:Color)
@Composable fun Sketch(c:Chat,close:()->Unit){
    val lines=remember{mutableStateListOf<Line>()}
    var hue by remember{mutableStateOf(cyan)}
    val base=Color(0xff0c1d30)
    Dialog(close){
        Column(Modifier.background(cs.surface,smallShape).padding(16.dp),verticalArrangement=Arrangement.spacedBy(14.dp)){
            Text("Sketch",fontWeight=FontWeight.Bold,fontSize=20.sp)
            Canvas(Modifier.fillMaxWidth().aspectRatio(1f).clip(smallShape).background(base).pointerInput(hue){
                detectDragGestures{p,delta->p.consume();lines+=Line((p.position-delta)/size.width.toFloat(),p.position/size.width.toFloat(),hue)}
            }){lines.forEach{drawLine(it.color,it.a*size.width,it.b*size.width,size.width*.014f,StrokeCap.Round)}}
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically){
                listOf(cyan,blue,Color.White,danger,Color.Yellow).forEach{col->
                    Box(Modifier.size(30.dp).background(col,CircleShape).border(if(hue==col)3.dp else 0.dp,cs.outline,CircleShape).clickable{hue=col})
                }
                IconBtn(M.Refresh,"Clear"){lines.clear()}
            }
            Action("Send sketch",M.Send,lines.isNotEmpty()){
                val image=Bitmap.createBitmap(800,800,Bitmap.Config.ARGB_8888)
                val canvas=android.graphics.Canvas(image);canvas.drawColor(base.toArgb())
                val pen=android.graphics.Paint(1).apply{strokeWidth=11f;strokeCap=android.graphics.Paint.Cap.ROUND}
                lines.forEach{pen.color=it.color.toArgb();canvas.drawLine(it.a.x*800,it.a.y*800,it.b.x*800,it.b.y*800,pen)}
                c.launch{c.send("","sketch",withContext(Dispatchers.Default){encode(image)})}
                close()
            }
        }
    }
}
@Composable fun Media(c:Chat,r:String,m:Snap,mod:Modifier=Modifier){
    val path="media/$r/${m.key}"
    val bytes by produceState("",path){
        val ref=c.ref(path)
        val listener=object:com.google.firebase.database.ValueEventListener{
            override fun onDataChange(s:Snap){value=s.value as? String ?: ""}
            override fun onCancelled(e:com.google.firebase.database.DatabaseError){value=""}
        }
        ref.addValueEventListener(listener)
        awaitDispose{ref.removeEventListener(listener)}
    }
    if(bytes.isBlank())Text("Loading…",modifier=mod) else if(m.s("kind")=="voice")Sound(bytes) else {
        var show by remember{mutableStateOf(false)}
        Encoded(bytes,mod.clip(RoundedCornerShape(12.dp)).clickable{show=true})
        if(show)Dialog({show=false},properties=DialogProperties(usePlatformDefaultWidth=false)){
            Encoded(bytes,Modifier.fillMaxSize().background(Color.Black).clickable{show=false},ContentScale.Fit)
        }
    }
}
