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

import kotlin.math.sin

@Composable fun ThreadPage(c:Chat,back:()->Unit){
    val r=c.rid
    val peer=c.peer()
    val group=c.group()
    val tint=when(c.option(r).s("theme")){"Solar"->Color(0xffffce8e);"Iris"->Color(0xffccbbff);"Rose"->Color(0xffffb5ce);else->cyan}
    val lastSeen=c.state["presence/$peer"]
    val online=lastSeen.b("online")
    var text by remember(r){mutableStateOf("")}
    var reply by remember(r){mutableStateOf("")}
    var edit by remember(r){mutableStateOf("")}
    var selected by remember{mutableStateOf<Snap?>(null)}
    var sketch by remember{mutableStateOf(false)}
    var burn by remember{mutableStateOf("")}
    var burning by remember{mutableStateOf("")}
    var limit by remember(r){mutableIntStateOf(80)}
    val clip=LocalClipboardManager.current
    val list=rememberLazyListState()
    val members=c.room?.child("members").keys()
    val cut=c.option(r).s("hidden")
    val messages=c.state["messages/$r"]?.children?.filter{it.key!!>cut}.orEmpty().reversed()
    val photo=imagePicker(c){c.send("","photo",it,reply);reply=""}
    val typePath="typing/$r/${c.me}"
    var tick by remember{mutableLongStateOf(System.currentTimeMillis())}
    DisposableEffect(r,limit){
        c.watch("messages/$r","messages/$r",limit)
        c.watch("reactions/$r","reactions/$r")
        c.watch("typing/$r","typing/$r")
        onDispose{
            listOf("messages","reactions","typing").forEach{c.unwatch("$it/$r")}
            if(r.isNotBlank()&&c.me.isNotBlank())c.ref(typePath).removeValue()
        }
    }
    LaunchedEffect(text){if(text.isNotEmpty()){delay(220);c.write(typePath,ServerValue.TIMESTAMP);delay(3100)};c.write(typePath,null)}
    LaunchedEffect(Unit){while(true){delay(1500);tick=System.currentTimeMillis()}}
    LaunchedEffect(messages.firstOrNull()?.key){if(messages.isNotEmpty()&&list.firstVisibleItemIndex<3)list.scrollToItem(0)}
    val typing=members.firstOrNull{it!=c.me && tick-c.state["typing/$r"].n(it)<4500}
    val floating=rememberInfiniteTransition(label="profile")
    val y by floating.animateFloat(-1.6f,1.6f,infiniteRepeatable(tween(1700),RepeatMode.Reverse),label="float")
    Column(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(tint.copy(.09f),Color.Transparent,Color.Transparent)))){
        Row(Modifier.fillMaxWidth().padding(6.dp),verticalAlignment=Alignment.CenterVertically){
            IconBtn(M.ArrowBack,"Back",action=back)
            Column(Modifier.weight(1f).clickable{c.screen="settings"}.offset(y=y.dp),horizontalAlignment=Alignment.CenterHorizontally){
                Avatar(c,if(group)r else peer,43,online&&!group,group)
                if(group)Text(c.title(r),fontWeight=FontWeight.Bold,maxLines=1) else Name(c,peer,16)
                Text(when{
                    typing!=null->c.name(typing)+" is typing…"
                    group->"${members.size} members"
                    online->"Online"
                    lastSeen.n("at")>0->"Last seen "+clock(lastSeen.n("at"))
                    else->"@"+c.handle(peer)
                },fontSize=12.sp,color=cs.onSurfaceVariant)
            }
            IconBtn(M.Tune,"Conversation settings"){c.screen="settings"}
        }
        HorizontalDivider(color=cs.outline.copy(.35f))
        if(messages.isEmpty())Box(Modifier.weight(1f)){Empty(if(group)M.Groups else M.WavingHand,"Say hello","Send a message, a photo, or a sketch.")}
        else LazyColumn(Modifier.weight(1f).fillMaxWidth(),state=list,reverseLayout=true,contentPadding=PaddingValues(14.dp),verticalArrangement=Arrangement.spacedBy(7.dp)){
            items(messages,key={it.key!!}){msg->
                val key=msg.key!!
                val author=msg.s("author")
                val mine=author==c.me
                val replyMsg=messages.firstOrNull{it.key==msg.s("reply")}
                val reactions=c.state["reactions/$r"]?.child(key)?.children?.map{it.value.toString()}.orEmpty()
                val receipt=c.state["receipts/$r"]
                val others=members.filter{it!=c.me}
                val status=when{
                    others.isEmpty()->"Sent"
                    others.all{receipt.s("$it/seen")>=key}->"Seen"
                    others.all{receipt.s("$it/delivered")>=key}->"Delivered"
                    else->"Sent"
                }
                Column(Modifier.fillMaxWidth(),horizontalAlignment=if(mine)Alignment.End else Alignment.Start){
                    val fg=if(mine)ink else cs.onSurface
                    val round=RoundedCornerShape(19.dp,19.dp,if(mine)4.dp else 19.dp,if(mine)19.dp else 4.dp)
                    val heat by animateFloatAsState(if(burning==key)1f else 0f,tween(600),label="burn")
                    Box(Modifier.widthIn(max=296.dp)){
                        Column(Modifier.alpha(1f-heat).clip(round).background(if(mine)tint else cs.surfaceVariant).clickable{selected=msg}.padding(horizontal=13.dp,vertical=9.dp)){
                            CompositionLocalProvider(LocalContentColor provides fg){
                                if(group&&!mine)Text(c.name(author),color=cs.primary,fontSize=12.sp,fontWeight=FontWeight.Bold)
                                if(msg.s("reply").isNotBlank())Text("↳ "+(replyMsg?.preview()?:"Original unavailable"),Modifier.background(fg.copy(.09f),RoundedCornerShape(7.dp)).padding(6.dp),maxLines=2,fontSize=13.sp,overflow=TextOverflow.Ellipsis)
                                if(msg.s("kind")=="text")Text(msg.s("text"),fontSize=16.sp,lineHeight=22.sp)
                                else Media(c,r,msg,Modifier.width(215.dp).height(178.dp))
                                Text((if(msg.b("edited"))"Edited  ·  " else "")+clock(msg.n("at"))+(if(mine)"   $status" else ""),
                                    Modifier.align(Alignment.End).padding(top=3.dp),fontSize=11.sp,color=fg.copy(.7f))
                            }
                        }
                        if(heat>0f)Canvas(Modifier.matchParentSize()){
                            repeat(45){i->
                                val px=size.width*((i*73)%101)/101f
                                val py=size.height*(1.15f-heat*1.5f)+(sin(i+heat*14f)*18f)
                                drawCircle(if(i%2==0)Color(0xffff5e21) else Color(0xffffcd4d),radius=(1f-heat)*18.dp.toPx(),center=Offset(px,py))
                            }
                        }
                    }
                    if(reactions.isNotEmpty())Text(reactions.take(8).joinToString(" "),Modifier.background(cs.surfaceVariant,CircleShape).padding(horizontal=9.dp,vertical=3.dp),fontSize=14.sp)
                }
            }
            if(messages.size>=limit)item{TextButton(onClick={limit+=80}){Text("Earlier messages")}}
        }
        if(reply.isNotBlank()||edit.isNotBlank()){
            Row(Modifier.padding(horizontal=18.dp),verticalAlignment=Alignment.CenterVertically){
                Text(if(edit!="")"Rewrite message" else "Reply · "+messages.firstOrNull{it.key==reply}.preview(),Modifier.weight(1f),maxLines=1,color=cs.primary)
                IconBtn(M.Close,"Cancel"){reply="";edit="";text=""}
            }
        }
        if(!group&&c.isBlocked(peer))TextButton(onClick={c.toggle("blocks/${c.me}/$peer",false)}){Text("Unblock to send messages")}
        else Row(Modifier.fillMaxWidth().padding(horizontal=6.dp,vertical=9.dp),verticalAlignment=Alignment.CenterVertically){
            IconBtn(M.Image,"Send photo"){photo()}
            IconBtn(M.Gesture,"Draw"){sketch=true}
            TextField(text,{text=it.take(3000)},Modifier.weight(1f),placeholder={Text("Message")},shape=RoundedCornerShape(24.dp),maxLines=4,
                colors=TextFieldDefaults.colors(focusedContainerColor=cs.surfaceVariant,unfocusedContainerColor=cs.surfaceVariant,focusedIndicatorColor=Color.Transparent,unfocusedIndicatorColor=Color.Transparent))
            if(text.isBlank())Recorder(c){c.send("","voice",it,reply);reply=""}
            else IconBtn(M.Send,"Send",cs.primary){
                if(edit!=""){
                    val id=edit;val body=text.trim()
                    c.ref("messages/$r/$id").updateChildren(mapOf("text" to body,"edited" to true)).addOnFailureListener{c.notice="Could not rewrite message."}
                }else c.send(text,reply=reply)
                edit="";text="";reply=""
            }
        }
    }
    if(sketch)Sketch(c){sketch=false}
    selected?.let{ msg->
        val key=msg.key!!
        Dialog({selected=null}){
            Column(Modifier.background(cs.surface,smallShape).padding(14.dp)){
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceEvenly){
                    listOf("❤️","😂","🔥","👍","😮","🥹").forEach{emoji->
                        Text(emoji,Modifier.clickable{
                            val old=c.state["reactions/$r"].s("$key/${c.me}")
                            c.write("reactions/$r/$key/${c.me}",if(old==emoji)null else emoji);selected=null
                        }.padding(vertical=10.dp),fontSize=25.sp)
                    }
                }
                Tile(M.Reply,"Respond"){reply=key;edit="";selected=null}
                if(msg.s("kind")=="text")Tile(M.ContentCopy,"Copy"){clip.setText(AnnotatedString(msg.s("text")));selected=null}
                if(msg.s("author")==c.me){
                    if(msg.s("kind")=="text")Tile(M.Edit,"Rewrite"){edit=key;text=msg.s("text");reply="";selected=null}
                    Tile(M.LocalFireDepartment,"Burn",warn=true){burn=key;selected=null}
                }
            }
        }
    }
    if(burn!="")Ask("Burn this message?","This removes it for everyone. Saved copies will remain.","Burn",{burn=""}){burning=burn;c.burn(r,burn)}
}
