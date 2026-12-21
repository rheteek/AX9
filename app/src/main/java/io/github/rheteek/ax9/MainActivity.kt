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

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.core.view.WindowCompat
import android.graphics.BitmapFactory
import android.util.Base64

class MainActivity:ComponentActivity(){
    val vm:Chat by viewModels()
    override fun onCreate(savedInstanceState:Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent{
            val dark=vm.dark
            val theme=if(dark) darkColorScheme(
                primary=Color(0xff91caff),onPrimary=Color(0xff002f33),background=Color(0xff0b0e14),
                onBackground=Color(0xfff2f7ff),surface=Color(0xff151a23),onSurface=Color(0xfff2f7ff),
                surfaceVariant=Color(0xff1e2531),onSurfaceVariant=Color(0xff96a2b4),outline=Color(0xff394c64)
            ) else lightColorScheme(
                primary=Color(0xff1665ab),onPrimary=Color.White,background=Color(0xfff8f9fc),
                surface=Color.White,surfaceVariant=Color(0xffe5edf6),onSurfaceVariant=Color(0xff516378),
                onSurface=Color(0xff0b1929),onBackground=Color(0xff0b1929),outline=Color(0xffb1bfcd)
            )
            SideEffect{
                WindowCompat.getInsetsController(window,window.decorView).apply{
                    isAppearanceLightStatusBars=!dark
                    isAppearanceLightNavigationBars=!dark
                }
            }
            MaterialTheme(colorScheme=theme){ CompositionLocalProvider(LocalContentColor provides theme.onBackground){ App(vm) } }
        }
    }
    override fun onStart(){super.onStart();vm.presence(true)}
    override fun onStop(){vm.presence(false);super.onStop()}
}
val cs @Composable get() = MaterialTheme.colorScheme
val cyan=Color(0xff8fd2ff)
val blue=Color(0xff7aa8ff)
val danger=Color(0xffff797c)
val smallShape=RoundedCornerShape(18.dp)
val gradient=Brush.linearGradient(listOf(Color(0xff84e3ff),Color(0xff8aafff)))
val ink=Color(0xff081b2b)
val M=Icons.Rounded
@Composable fun App(c:Chat){
    val host=remember { SnackbarHostState() }
    LaunchedEffect(c.notice){
        if(c.notice.isNotBlank()){
            val msg=c.notice
            host.currentSnackbarData?.dismiss()
            host.showSnackbar(msg,duration=SnackbarDuration.Short)
            if(c.notice==msg)c.notice=""
        }
    }
    val route=when{
        !c.ready -> "setup"
        c.restoring -> "restore"
        c.me.isBlank() -> "auth"
        else -> c.screen
    }
    val back = { c.screen=when(c.screen){"settings"->"chat";"person"->if(c.rid.isNotBlank())"settings" else "home";else->"home"} }
    BackHandler(route !in listOf("auth","home","setup","restore")){back()}
    Box(Modifier.fillMaxSize().background(cs.background).safeDrawingPadding().imePadding()){
        AnimatedContent(route,transitionSpec={ (fadeIn(tween(210))+slideInHorizontally { it/12 }) togetherWith fadeOut(tween(110)) },label="page"){ page ->
            if(c.me.isNotBlank() || page=="auth" || page=="setup" || page=="restore") when(page){
                "setup"-> Empty(M.CloudOff,"Firebase config needed","Add google-services.json to the app module, or build the local emulator variant.")
                "auth"-> Access(c)
                "restore"-> Column(Modifier.fillMaxSize(),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center){
                    Logo(true)
                    Spacer(Modifier.height(24.dp))
                    if(c.restoreFailed){
                        Muted("Couldn’t reconnect. Your session is saved.")
                        TextButton(onClick={c.restore()}){ Text("Try again") }
                        TextButton(onClick={c.logout()}){ Text("Switch account") }
                    }else CircularProgressIndicator(Modifier.size(23.dp),strokeWidth=2.dp)
                }
                "home"-> key(c.me){MainPages(c)}
                "new","create"-> Directory(c,page=="create",back)
                "admin"-> Admin(c,back)
                "requests"-> Requests(c,back)
                "orbit"-> Orbit(c,back)
                "person"-> Person(c,c.person,back)
                "chat"-> ThreadPage(c,back)
                "settings"-> RoomSettings(c,back)
            }
        }
        if(c.calls.phase.isNotBlank())CallPage(c)
        SnackbarHost(host,Modifier.align(Alignment.BottomCenter).padding(14.dp))
    }
}

@Composable fun Logo(big:Boolean=false){
    Text("AX9",fontSize=if(big)44.sp else 31.sp,fontWeight=FontWeight.ExtraBold,
        letterSpacing=(-1.6).sp,color=cs.onBackground)
}
@Composable fun IconBtn(icon:ImageVector,desc:String,tint:Color=cs.onBackground,action:()->Unit){
    IconButton(onClick=action){Icon(icon,desc,tint=tint)}
}
@Composable fun Action(text:String,icon:ImageVector?=null,enabled:Boolean=true,action:()->Unit){
    Row(Modifier.fillMaxWidth().height(55.dp).alpha(if(enabled)1f else .46f).clip(smallShape).background(gradient).clickable(enabled=enabled,onClick=action),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.Center){
        if(icon!=null){Icon(icon,null,tint=ink,modifier=Modifier.size(20.dp));Spacer(Modifier.width(9.dp))}
        Text(text,fontWeight=FontWeight.Bold,fontSize=16.sp,color=ink)
    }
}
@Composable fun Field(label:String,value:String,secret:Boolean=false,keyboard:KeyboardType=KeyboardType.Text,change:(String)->Unit){
    var reveal by remember{mutableStateOf(false)}
    OutlinedTextField(value,change,Modifier.fillMaxWidth(),label={Text(label)},singleLine=true,
        shape=smallShape,keyboardOptions=KeyboardOptions(keyboardType=if(secret) KeyboardType.Password else keyboard),
        visualTransformation=if(secret&&!reveal)PasswordVisualTransformation() else VisualTransformation.None,
        trailingIcon=if(secret){{IconBtn(if(reveal)M.VisibilityOff else M.Visibility,"Show or hide password",cs.onSurfaceVariant){reveal=!reveal}}}else null,
        colors=OutlinedTextFieldDefaults.colors(unfocusedContainerColor=cs.surface,focusedContainerColor=cs.surface,unfocusedBorderColor=cs.outline.copy(.58f)))
}
@Composable fun Header(title:String,back:()->Unit,end:@Composable RowScope.()->Unit={}){
    Row(Modifier.fillMaxWidth().padding(vertical=8.dp,horizontal=6.dp),verticalAlignment=Alignment.CenterVertically){
        IconBtn(M.ArrowBack,"Back",action=back)
        Text(title,Modifier.weight(1f),fontSize=21.sp,fontWeight=FontWeight.Bold,maxLines=1,overflow=TextOverflow.Ellipsis)
        end()
    }
}
@Composable fun Frame(title:String,back:()->Unit,content:@Composable ColumnScope.()->Unit){
    Column(Modifier.fillMaxSize()){
        Header(title,back)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal=20.dp).padding(bottom=26.dp),verticalArrangement=Arrangement.spacedBy(12.dp),content=content)
    }
}
@Composable fun Section(title:String){Text(title.uppercase(),Modifier.padding(top=14.dp,bottom=2.dp),fontWeight=FontWeight.Bold,fontSize=11.sp,letterSpacing=1.8.sp,color=cs.primary)}
@Composable fun Muted(s:String,mod:Modifier=Modifier){Text(s,mod,color=cs.onSurfaceVariant,fontSize=14.sp,lineHeight=20.sp)}
@Composable fun Tile(icon:ImageVector,title:String,info:String="",warn:Boolean=false,click:()->Unit){
    Row(Modifier.fillMaxWidth().clip(smallShape).background(cs.surface).clickable(onClick=click).padding(16.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(14.dp)){
        Icon(icon,null,tint=if(warn)danger else cs.primary)
        Column(Modifier.weight(1f)){Text(title,fontWeight=FontWeight.Medium,color=if(warn)danger else cs.onSurface);if(info.isNotBlank())Muted(info)}
        Icon(M.ChevronRight,null,tint=cs.onSurfaceVariant,modifier=Modifier.size(19.dp))
    }
}
@Composable fun Empty(icon:ImageVector,title:String,desc:String,more:@Composable ()->Unit={}){
    Column(Modifier.fillMaxSize().padding(24.dp),verticalArrangement=Arrangement.Center,horizontalAlignment=Alignment.CenterHorizontally){
        Box(Modifier.size(84.dp).clip(CircleShape).background(cs.primary.copy(.09f)),contentAlignment=Alignment.Center){Icon(icon,null,tint=cs.primary,modifier=Modifier.size(37.dp))}
        Text(title,Modifier.padding(top=18.dp,bottom=6.dp),fontWeight=FontWeight.Bold,fontSize=21.sp,color=cs.onBackground)
        Text(desc,color=cs.onSurfaceVariant,textAlign=TextAlign.Center,fontSize=15.sp)
        Spacer(Modifier.height(20.dp));more()
    }
}
@Composable fun Encoded(data:String,mod:Modifier=Modifier,fit:ContentScale=ContentScale.Crop){
    val bmp by produceState<ImageBitmap?>(null,data){
        value=null
        if(data.isNotEmpty())value=withContext(Dispatchers.Default){runCatching{
            val bytes=Base64.decode(data,Base64.DEFAULT)
            val opts=BitmapFactory.Options().apply{inJustDecodeBounds=true}
            BitmapFactory.decodeByteArray(bytes,0,bytes.size,opts)
            require(opts.outWidth in 1..2048 && opts.outHeight in 1..2048)
            BitmapFactory.decodeByteArray(bytes,0,bytes.size)?.asImageBitmap()
        }.getOrNull()}
    }
    bmp?.let{Image(it,"Shared image",mod,contentScale=fit)}
}
@Composable fun Avatar(c:Chat,id:String,size:Int=52,ice:Boolean=false,group:Boolean=false){
    val palette=listOf(0xff8db9ff,0xffb8a0ff,0xff7edbc7,0xffffb5a3,0xffffcd90,0xffa9c8ee,0xffefacca)
    val shade=Color(palette[Math.floorMod(id.hashCode(),palette.size)])
    val colors=listOf(lerp(shade,Color.White,.28f),shade)
    Box(Modifier.size(size.dp).then(if(ice) Modifier.drawBehind{
        drawCircle(Brush.radialGradient(listOf(Color.Transparent,cyan.copy(.42f),Color.Transparent),radius=this.size.width*.70f),radius=this.size.width*.70f)
    }.border(2.dp,Brush.sweepGradient(listOf(cyan,Color.White,blue,cyan)),CircleShape).padding(4.dp) else Modifier)
        .clip(CircleShape).background(Brush.linearGradient(colors)), contentAlignment=Alignment.Center){
        if(group)Icon(M.Groups,null,tint=ink) else{
            Text(label(c.name(id)),fontWeight=FontWeight.SemiBold,fontSize=(size*.33f).sp,color=ink)
            val photo=c.state["details/$id"].s("photo")
            if(photo.isNotBlank())Encoded(photo,Modifier.matchParentSize())
        }
    }
}
@Composable fun Name(c:Chat,id:String,sz:Int=17){
    Row(verticalAlignment=Alignment.CenterVertically){
        Text(c.name(id),fontWeight=FontWeight.SemiBold,fontSize=sz.sp,maxLines=1,overflow=TextOverflow.Ellipsis,modifier=Modifier.weight(1f,false))
        if(c.state["verified"].b(id)){
            Spacer(Modifier.width(5.dp))
            Box(Modifier.size(19.dp).background(Color.White,CircleShape),contentAlignment=Alignment.Center){
                Icon(M.Verified,"Verified",tint=Color.Black,modifier=Modifier.size(18.dp))
                Icon(M.Check,null,Modifier.size(11.dp),tint=Color.White)
            }
        }
    }
}
@Composable fun Ask(title:String,body:String,ok:String,close:()->Unit,go:()->Unit){
    AlertDialog(onDismissRequest=close,title={Text(title)},text={Text(body)},confirmButton={TextButton(onClick={go();close()}){Text(ok)}},dismissButton={TextButton(onClick=close){Text("Cancel")}})
}
@Composable fun Access(c:Chat){
    var reg by remember{mutableStateOf(false)}
    var reset by remember{mutableStateOf(false)}
    var name by remember{mutableStateOf("")}
    var email by remember{mutableStateOf("")}
    var pass by remember{mutableStateOf("")}
    var confirm by remember{mutableStateOf("")}
    val glow=cs.primary
    Column(Modifier.fillMaxSize().drawBehind{
        drawRect(Brush.radialGradient(listOf(glow.copy(.14f),Color.Transparent),center=Offset(size.width*.78f,0f),radius=size.width*.85f))
        repeat(4){drawCircle(glow.copy(.08f),radius=size.width*(.3f+it*.09f),center=Offset(size.width*1.03f,0f),style=androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))}
    }.verticalScroll(rememberScrollState()).padding(horizontal=26.dp,vertical=32.dp),verticalArrangement=Arrangement.spacedBy(13.dp)){
        Logo(true)
        Spacer(Modifier.height(if(reg)6.dp else 50.dp))
        Text(if(reg)"Create account" else "Welcome back",fontWeight=FontWeight.Bold,fontSize=34.sp,letterSpacing=(-1.1).sp,color=cs.onBackground)
        Muted(if(reg)"Choose a name for your AX9 profile." else "Sign in to pick up your conversations.")
        Spacer(Modifier.height(6.dp))
        if(reg)Field("Name",name){name=it}
        Field(if(reg)"Email" else "Email, username or +phone",email,keyboard=KeyboardType.Email){email=it}
        Field("Password",pass,true){pass=it}
        if(reg)Field("Confirm password",confirm,true){confirm=it}
        TextButton(onClick={reset=true},Modifier.align(Alignment.End)){Text("Forgot password?")}
        Action(if(c.busy)"Connecting…" else if(reg)"Register" else "Sign in",M.ArrowForward,!c.busy){c.sign(reg,email,pass,name,confirm)}
        TextButton(onClick={reg=!reg;pass="";confirm=""},Modifier.align(Alignment.CenterHorizontally),enabled=!c.busy){
            Text(if(reg)"Already registered?  Sign in" else "New to AX9?  Create account")
        }
        if(c.busy)LinearProgressIndicator(Modifier.fillMaxWidth())
    }
    if(reset)AlertDialog(onDismissRequest={reset=false},title={Text("Reset password")},text={Field("Registered email",email){email=it}},
        confirmButton={TextButton(onClick={c.reset(email);reset=false}){Text("Email reset link")}},dismissButton={TextButton(onClick={reset=false}){Text("Cancel")}})
}
