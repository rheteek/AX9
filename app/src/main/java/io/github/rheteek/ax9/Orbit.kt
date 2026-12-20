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
import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.bluetooth.le.*
import android.os.Build
import android.os.ParcelUuid
import androidx.compose.ui.graphics.drawscope.Stroke
import java.security.SecureRandom
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver

@SuppressLint("MissingPermission")
@Composable fun Orbit(c:Chat,back:()->Unit){
    var running by remember{mutableStateOf(false)}
    var info by remember{mutableStateOf("Open Orbit on both phones. A temporary Bluetooth ID makes you visible for one minute.")}
    val found=remember{mutableStateListOf<String>()}
    val ctx=LocalContext.current
    val owner=androidx.lifecycle.compose.LocalLifecycleOwner.current
    val request=permission(c){running=true}
    val transition=rememberInfiniteTransition(label="orbit")
    val cycle by transition.animateFloat(0f,1f,infiniteRepeatable(tween(3400,easing=LinearEasing)),label="wave")
    if(running){
        LaunchedEffect(Unit){delay(60000);running=false;info="Scan complete. You’re no longer visible."}
        DisposableEffect(Unit){
            val observer=LifecycleEventObserver{_,ev-> if(ev==Lifecycle.Event.ON_STOP){running=false;info="Scan paused."} }
            owner.lifecycle.addObserver(observer)
            found.clear()
            val uuid=ParcelUuid.fromString("f66da2e1-4527-4e91-b59b-7c6bffe10001")
            val token=ByteArray(8).also{SecureRandom().nextBytes(it)}
            val ref=c.ref("beacons/${hash(token)}")
            var scanner:BluetoothLeScanner?=null
            var advertiser:BluetoothLeAdvertiser?=null
            val handled=mutableSetOf<String>()
            fun stop(msg:String){running=false;info=msg}
            val advertise=object:AdvertiseCallback(){
                override fun onStartFailure(code:Int){stop("Couldn’t advertise. Check Bluetooth and try again ($code).")}
            }
            val scan=object:ScanCallback(){
                override fun onScanFailed(code:Int){stop("Scan unavailable ($code). Check Bluetooth.")}
                override fun onScanResult(type:Int,result:ScanResult){
                    val bytes=result.scanRecord?.getServiceData(uuid)?:return
                    if(bytes.size!=8)return
                    val key=hash(bytes)
                    if(!handled.add(key)||handled.size>128)return
                    c.ref("beacons/$key").get().addOnSuccessListener{
                        val id=it.s("uid")
                        if(running && id!="" && id!=c.me && id !in found && !c.isBlocked(id))found.add(id)
                    }
                }
            }
            runCatching{
                val adapter=ctx.getSystemService(BluetoothManager::class.java)?.adapter
                check(adapter?.isEnabled==true){"Turn on Bluetooth to scan."}
                scanner=adapter!!.bluetoothLeScanner
                advertiser=adapter.bluetoothLeAdvertiser
                check(scanner!=null&&advertiser!=null){"This device needs Bluetooth LE scanning and advertising."}
                ref.onDisconnect().removeValue()
                ref.setValue(mapOf("at" to ServerValue.TIMESTAMP,"uid" to c.me)).addOnFailureListener{stop("Can’t reach Firebase. Check your connection.")}
                val data=AdvertiseData.Builder().addServiceData(uuid,token).build()
                val settings=AdvertiseSettings.Builder().setConnectable(false).setTimeout(60000).setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_LOW_LATENCY).build()
                advertiser!!.startAdvertising(settings,data,advertise)
                scanner!!.startScan(listOf(ScanFilter.Builder().setServiceData(uuid,byteArrayOf()).build()),ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(),scan)
                info="Looking for other AX9 users nearby…"
            }.onFailure{stop(it.message?:"Couldn’t start Bluetooth.")}
            onDispose{
                owner.lifecycle.removeObserver(observer)
                runCatching{scanner?.stopScan(scan);advertiser?.stopAdvertising(advertise)}
                ref.removeValue();ref.onDisconnect().cancel()
            }
        }
    }
    Frame("Orbit",back){
        Box(Modifier.fillMaxWidth().aspectRatio(1.04f),contentAlignment=Alignment.Center){
            val color=cs.primary
            Canvas(Modifier.fillMaxSize()){
                val radius=size.minDimension*.46f
                drawCircle(Brush.radialGradient(listOf(color.copy(.32f),Color.Transparent),radius=radius),radius)
                repeat(4){i->
                    val f=if(running)(cycle+i*.25f)%1f else .25f+i*.24f
                    drawCircle(color.copy((1f-f)*.50f),f*radius,style=Stroke(1.4.dp.toPx()))
                }
                val angle=(if(running)cycle else .86f)*Math.PI*2
                drawCircle(color,6.dp.toPx(),center+Offset(kotlin.math.cos(angle).toFloat(),kotlin.math.sin(angle).toFloat())*radius*.72f)
            }
            Avatar(c,c.me,84)
        }
        Text(if(running)"Scanning nearby" else "Find your people",Modifier.fillMaxWidth(),fontSize=25.sp,fontWeight=FontWeight.Bold,textAlign=TextAlign.Center)
        Text(info,Modifier.fillMaxWidth(),color=cs.onSurfaceVariant,textAlign=TextAlign.Center)
        Action(if(running)"Stop scan" else "Start Orbit",M.Radar){
            if(running){running=false;info="You’re no longer visible."}else request(
                if(Build.VERSION.SDK_INT>=31)arrayOf(Manifest.permission.BLUETOOTH_SCAN,Manifest.permission.BLUETOOTH_ADVERTISE,Manifest.permission.BLUETOOTH_CONNECT)
                else arrayOf(Manifest.permission.ACCESS_FINE_LOCATION))
        }
        found.forEach{ id->Tile(M.Person,c.name(id),"@"+c.handle(id)){c.person=id;c.rid="";c.screen="person"} }
    }
}
