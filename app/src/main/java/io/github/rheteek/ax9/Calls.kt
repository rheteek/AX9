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

import android.Manifest
import android.app.Application
import android.media.AudioManager
import android.media.RingtoneManager
import android.os.Handler
import android.os.Looper
import android.view.WindowManager
import androidx.compose.ui.viewinterop.AndroidView
import org.json.JSONObject
import org.webrtc.*
import java.util.UUID

class Calls(val app:Application,val c:Chat){
    var phase by mutableStateOf("")
    var room by mutableStateOf("")
    var video by mutableStateOf(false)
    var muted by mutableStateOf(false)
    var cameraOn by mutableStateOf(true)
    var speaker by mutableStateOf(false)
    var local by mutableStateOf<VideoTrack?>(null)
    var remote by mutableStateOf<VideoTrack?>(null)
    private var releasing by mutableStateOf(false)
    private var id=""
    private var caller=false
    private var answerApplied=false
    private var remoteReady=false
    private val added=mutableSetOf<String>()
    private var pc:PeerConnection?=null
    private var camera:CameraVideoCapturer?=null
    private var helper:SurfaceTextureHelper?=null
    private var videoSource:VideoSource?=null
    private var audioSource:AudioSource?=null
    private var mic:AudioTrack?=null
    private val audio=app.getSystemService(AudioManager::class.java)
    private val main=Handler(Looper.getMainLooper())
    private val ring by lazy {RingtoneManager.getRingtone(app,RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE))}
    private val ref get()=c.ref("calls/$room")
    val egl by lazy{ EglBase.create() }
    private val factory by lazy{
        PeerConnectionFactory.initialize(PeerConnectionFactory.InitializationOptions.builder(app).createInitializationOptions())
        PeerConnectionFactory.builder()
            .setVideoEncoderFactory(DefaultVideoEncoderFactory(egl.eglBaseContext,true,true))
            .setVideoDecoderFactory(DefaultVideoDecoderFactory(egl.eglBaseContext)).createPeerConnectionFactory()
    }
    private fun later(token:String,job:()->Unit){
        main.post{ if(id==token && id.isNotEmpty())runCatching(job).onFailure{fail(it.message?:"Connection error")} }
    }
    fun start(r:String,wantVideo:Boolean){
        if(room.isNotBlank())return
        if(releasing){c.notice="Finishing the last call. Try again in a moment.";return}
        val token=UUID.randomUUID().toString()
        room=r;id=token;video=wantVideo;caller=true;phase="Calling"
        val node=ref
        node.get().addOnSuccessListener{ old->
            if(id!=token)return@addOnSuccessListener
            if(old.exists() && System.currentTimeMillis()-old.n("at")<65000){end(false);c.notice="This line is busy.";return@addOnSuccessListener}
            if(old.exists())node.removeValue()
            node.setValue(mapOf("id" to token,"from" to c.me,"at" to ServerValue.TIMESTAMP,"video" to video))
                .addOnSuccessListener{later(token){connect(null)}}.addOnFailureListener{if(id==token){end(false);c.notice="Call unavailable."}}
        }.addOnFailureListener { if(id==token){end(false);c.notice="Call unavailable."} }
        timeout(token)
    }
    private fun timeout(token:String){
        main.postDelayed({if(id==token && phase!="Connected")fail("Call timed out.")},55000)
    }
    fun signal(r:String,s:Snap){
        if(!s.exists()){
            if(room==r && phase!="Calling")end(false)
            return
        }
        if(room=="" && s.s("from")!=c.me && s.s("offer")!="" && s.s("answer")=="" &&
            System.currentTimeMillis()-s.n("at")<55000 && !c.isBlocked(s.s("from"))){
            room=r;video=s.b("video");id=s.s("id");caller=false;phase="Incoming"
            if(!c.option(r).b("muted"))runCatching{ring?.play()}
            timeout(id)
        }
        if(room!=r || id!=s.s("id"))return
        if(caller && !answerApplied && s.s("answer").isNotBlank() && pc!=null){
            answerApplied=true
            remoteSdp(SessionDescription.Type.ANSWER,s.s("answer"))
        }
        if(remoteReady)ice(s)
    }
    private fun ice(s:Snap){
        s.child("ice/${c.peer(room)}").children.forEach{ item->
            if(added.add(item.key!!))runCatching{
                val j=JSONObject(item.value as String)
                pc?.addIceCandidate(IceCandidate(j.getString("mid"),j.getInt("line"),j.getString("value")))
            }
        }
    }
    fun accept(){
        if(phase!="Incoming" || releasing)return
        ring?.stop()
        val offer=c.state["call/$room"].s("offer")
        if(offer.isBlank())return end(false)
        phase="Connecting"
        later(id){connect(offer)}
    }
    @Suppress("DEPRECATION")
    fun route(loud:Boolean){speaker=loud;audio.isSpeakerphoneOn=loud}
    private fun connect(offer:String?){
        val token=id
        ref.onDisconnect().removeValue()
        audio.mode=AudioManager.MODE_IN_COMMUNICATION;route(video)
        val cfg=PeerConnection.RTCConfiguration(listOf(PeerConnection.IceServer.builder("stun:stun.l.google.com:19302").createIceServer()))
        cfg.sdpSemantics=PeerConnection.SdpSemantics.UNIFIED_PLAN
        val link=factory.createPeerConnection(cfg,object:PeerConnection.Observer{
            override fun onIceCandidate(x:IceCandidate)=later(token){
                ref.child("ice/${c.me}").push().setValue(JSONObject().put("mid",x.sdpMid).put("line",x.sdpMLineIndex).put("value",x.sdp).toString())
            }
            override fun onTrack(t:RtpTransceiver){
                val track=t.receiver.track()
                if(track is VideoTrack)later(token){remote=track}
            }
            override fun onConnectionChange(s:PeerConnection.PeerConnectionState)=later(token){
                when(s){
                    PeerConnection.PeerConnectionState.CONNECTED->phase="Connected"
                    PeerConnection.PeerConnectionState.FAILED->fail("No direct connection. Try a different network.")
                    PeerConnection.PeerConnectionState.DISCONNECTED->phase="Reconnecting"
                    else->Unit
                }
            }
            override fun onIceConnectionChange(s:PeerConnection.IceConnectionState){}
            override fun onIceConnectionReceivingChange(v:Boolean){}
            override fun onIceGatheringChange(s:PeerConnection.IceGatheringState){}
            override fun onIceCandidatesRemoved(v:Array<out IceCandidate>){}
            override fun onSignalingChange(s:PeerConnection.SignalingState){}
            override fun onAddStream(s:MediaStream){}
            override fun onRemoveStream(s:MediaStream){}
            override fun onDataChannel(d:DataChannel){}
            override fun onRenegotiationNeeded(){}
        })?:error("Could not open a media connection.")
        pc=link
        audioSource=factory.createAudioSource(MediaConstraints())
        mic=factory.createAudioTrack("mic",audioSource)
        link.addTrack(mic,listOf("ax9"))
        if(video){
            val cameras=Camera2Enumerator(app)
            val device=cameras.deviceNames.firstOrNull{cameras.isFrontFacing(it)}?:cameras.deviceNames.firstOrNull()?:error("No camera available.")
            camera=cameras.createCapturer(device,null)?:error("Camera unavailable.")
            helper=SurfaceTextureHelper.create("AX9-Camera",egl.eglBaseContext)
            videoSource=factory.createVideoSource(false)
            camera!!.initialize(helper,app,videoSource!!.capturerObserver)
            camera!!.startCapture(640,480,24)
            local=factory.createVideoTrack("camera",videoSource)
            link.addTrack(local,listOf("ax9"))
        }
        if(offer==null)link.createOffer(Sdp(token),MediaConstraints()) else remoteSdp(SessionDescription.Type.OFFER,offer)
    }
    private fun remoteSdp(type:SessionDescription.Type,body:String){
        pc?.setRemoteDescription(Sdp(id){
            remoteReady=true
            c.state["call/$room"]?.let(::ice)
            if(type==SessionDescription.Type.OFFER)pc?.createAnswer(Sdp(id),MediaConstraints())
        },SessionDescription(type,body))
    }
    private inner class Sdp(val token:String,val done:()->Unit={}):SdpObserver{
        override fun onCreateSuccess(s:SessionDescription)=later(token){
            pc?.setLocalDescription(Sdp(token){
                if(caller)phase="Ringing"
                ref.child(if(caller)"offer" else "answer").setValue(s.description).addOnFailureListener{later(token){fail("Could not signal call.")}}
            },s)
        }
        override fun onSetSuccess()=later(token,done)
        override fun onSetFailure(msg:String)=later(token){fail("Could not negotiate media.")}
        override fun onCreateFailure(msg:String)=onSetFailure(msg)
    }
    fun mute(){muted=!muted;mic?.setEnabled(!muted)}
    fun flip(){camera?.switchCamera(null)}
    fun toggleCamera(){cameraOn=!cameraOn;local?.setEnabled(cameraOn)}
    private fun fail(reason:String){end();c.notice=reason}
    fun end(remove:Boolean=true){
        if(room=="")return
        val node=ref
        id="";room="";phase=""
        node.onDisconnect().cancel()
        if(remove)node.removeValue()
        runCatching{ring?.stop()}
        val p=pc;val localVideo=local;val device=camera;val h=helper;val v=videoSource;val a=audioSource;val m=mic
        pc=null;remote=null;local=null;camera=null;helper=null;videoSource=null;audioSource=null;mic=null
        muted=false;cameraOn=true;answerApplied=false;remoteReady=false;added.clear()
        if(p!=null){route(false);audio.mode=AudioManager.MODE_NORMAL}
        // Wait for video views to detach, then release native resources off the UI thread.
        if(p!=null){
            releasing=true
            main.postDelayed({
                CoroutineScope(Dispatchers.IO).launch {
                    try {
                        runCatching{device?.stopCapture()}
                        runCatching{device?.dispose()}
                        runCatching{h?.dispose()}
                        runCatching{p.dispose()}
                        runCatching{localVideo?.dispose()}
                        runCatching{m?.dispose()}
                        runCatching{a?.dispose()}
                        runCatching{v?.dispose()}
                    } finally { main.post{releasing=false} }
                }
            },350)
        }
    }
}

@Composable fun callPermission(c:Chat,go:()->Unit):(Boolean)->Unit{
    val ask=permission(c,go)
    return { video-> ask(if(video) arrayOf(Manifest.permission.RECORD_AUDIO,Manifest.permission.CAMERA) else arrayOf(Manifest.permission.RECORD_AUDIO)) }
}
@Composable fun Feed(call:Calls,track:VideoTrack,small:Boolean,mod:Modifier){
    key(track){
        AndroidView(factory={ctx->
            SurfaceViewRenderer(ctx).apply{
                init(call.egl.eglBaseContext,null);setScalingType(RendererCommon.ScalingType.SCALE_ASPECT_FILL)
                setMirror(small);setZOrderMediaOverlay(small);track.addSink(this)
            }
        },modifier=mod,onRelease={view->runCatching{track.removeSink(view)};view.release()})
    }
}
@Composable fun CallPage(c:Chat){
    val call=c.calls
    val answer=callPermission(c){call.accept()}
    BackHandler{call.end()}
    Box(Modifier.fillMaxSize().background(Color(0xff081724))){
        call.remote?.let{ Feed(call,it,false,Modifier.fillMaxSize()) }
        if(call.cameraOn)call.local?.let{ Feed(call,it,true,Modifier.align(Alignment.TopEnd).padding(12.dp).size(105.dp,148.dp)) }
        Column(Modifier.align(Alignment.TopCenter).padding(top=64.dp),horizontalAlignment=Alignment.CenterHorizontally){
            if(call.remote==null)Avatar(c,c.peer(call.room),96)
            Text(c.title(call.room),color=Color.White,fontSize=24.sp,fontWeight=FontWeight.Bold)
            Text(call.phase+if(call.video)"  ·  Video" else "  ·  Voice",color=cyan)
        }
        Row(Modifier.align(Alignment.BottomCenter).padding(bottom=30.dp).background(ink.copy(.84f),CircleShape).padding(10.dp),verticalAlignment=Alignment.CenterVertically){
            if(call.phase=="Incoming")IconBtn(M.Call,"Accept",cyan){answer(call.video)} else {
                IconBtn(if(call.muted)M.MicOff else M.Mic,"Mute microphone",Color.White){call.mute()}
                IconBtn(if(call.speaker)M.VolumeUp else M.Hearing,"Speaker",Color.White){call.route(!call.speaker)}
                if(call.video){
                    IconBtn(if(call.cameraOn)M.Videocam else M.VideocamOff,"Camera",Color.White){call.toggleCamera()}
                    IconBtn(M.Cameraswitch,"Switch camera",Color.White){call.flip()}
                }
            }
            Box(Modifier.background(danger,CircleShape)){IconBtn(M.CallEnd,"Hang up",Color.White){call.end()}}
        }
    }
}
