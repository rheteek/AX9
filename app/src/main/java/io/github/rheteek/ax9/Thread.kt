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

import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import kotlin.math.abs

@Composable private fun Modifier.swipeReply(id:String,reply:()->Unit):Modifier{
    val updated by rememberUpdatedState(reply)
    val haptic=LocalHapticFeedback.current
    var drag by remember(id){mutableFloatStateOf(0f)}
    var down by remember(id){mutableStateOf(false)}
    val shift=animateFloatAsState(drag,if(down)snap() else spring(stiffness=470f),label="reply")
    return graphicsLayer{translationX=shift.value}.pointerInput(id){
        detectHorizontalDragGestures(
            onDragStart={down=true},
            onDragCancel={down=false;drag=0f},
            onDragEnd={
                if(abs(drag)>50.dp.toPx()){updated();haptic.performHapticFeedback(HapticFeedbackType.LongPress)}
                down=false;drag=0f
            }
        ){change,delta->change.consume();drag=(drag+delta).coerceIn(-78.dp.toPx(),78.dp.toPx())}
    }
}

@OptIn(ExperimentalFoundationApi::class)

@Composable fun ThreadPage(c:Chat,back:()->Unit){
    val r=c.rid
    val peer=c.peer()
    val group=c.group()
    val tint=when(c.option(r).s("theme")){"Solar"->Color(0xffffce8e);"Iris"->Color(0xffccbbff);"Rose"->Color(0xffffb5ce);else->cyan}
    val lastSeen=c.state["presence/$peer"]
    val online=lastSeen.b("online")
    var text by remember(r){mutableStateOf(c.drafts[r].orEmpty())}
    var reply by remember(r){mutableStateOf("")}
    var edit by remember(r){mutableStateOf("")}
    var selected by remember{mutableStateOf<Snap?>(null)}
    var pen by remember(r){mutableStateOf<Pen?>(null)}
    val focus=LocalFocusManager.current
    BackHandler(pen!=null){pen=null}
    var burn by remember{mutableStateOf("")}
    val ashes=remember(r){mutableStateMapOf<String,Snap>()}
    val scope=rememberCoroutineScope()
    var limit by remember(r){mutableIntStateOf(80)}
    val clip=LocalClipboardManager.current
    val list=rememberLazyListState()
    var finding by remember(r){mutableStateOf(false)}
    var query by remember(r){mutableStateOf("")}
    var match by remember(r){mutableIntStateOf(0)}
    BackHandler(finding){finding=false;query=""}
    val members=c.room?.child("members").keys()
    val cut=c.option(r).s("hidden")
    val snapshot=c.state["messages/$r"]
    val messages=remember(snapshot,cut){snapshot?.children?.filter{it.key!!>cut}.orEmpty().reversed()}
    var previous by remember(r){mutableStateOf(emptyList<Snap>())}
    val keys=remember(messages){messages.map{it.key!!}.toSet()}
    val matches=remember(messages,query){if(query.isBlank())emptyList() else
        messages.filter{it.s("kind")=="text" && it.s("text").contains(query.trim(),true)}.map{it.key!!}}
    val hit=matches.getOrNull(match)
    LaunchedEffect(hit){if(hit!=null)list.animateScrollToItem(messages.indexOfFirst{it.key==hit}.coerceAtLeast(0))}
    val drawings=remember(messages){messages.filter{it.s("kind")=="ink"}.mapNotNull{m->
        Drawing.decode(m.s("ink"))?.let{m.key!! to it}
    }.toMap()}
    LaunchedEffect(snapshot){
        if(snapshot==null)return@LaunchedEffect
        for(old in previous){
            val id=old.key!!
            if(id in keys){ashes.remove(id);continue}
            if(messages.size>=limit && id<messages.last().key!!)continue
            if(selected?.key==id)selected=null
            if(edit==id){edit="";text=""}
            if(reply==id)reply=""
            ashes[id]=old
            scope.launch{delay(1000);ashes.remove(id)}
        }
        previous=messages
    }
    val displayed=if(ashes.isEmpty())messages else (messages+ashes.values).distinctBy{it.key}.sortedByDescending{it.key}
    DisposableEffect(r){
        onDispose{
            if(c.me.isNotEmpty() && edit.isEmpty()){
                if(text.isBlank())c.drafts.remove(r) else c.drafts[r]=text
            }
        }
    }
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
    LaunchedEffect(messages.firstOrNull()?.key){
        if(messages.isNotEmpty() && list.firstVisibleItemIndex<3 && pen==null && messages.first().s("kind")!="ink")
            list.animateScrollToItem(0)
    }
    val typing=members.firstOrNull{it!=c.me && tick-c.state["typing/$r"].n(it)<4500}
    val floating=rememberInfiniteTransition(label="profile")
    val y=floating.animateFloat(-1.6f,1.6f,infiniteRepeatable(tween(1700),RepeatMode.Reverse),label="float")
    Column(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(tint.copy(.09f),Color.Transparent,Color.Transparent)))){
        Row(Modifier.fillMaxWidth().padding(6.dp),verticalAlignment=Alignment.CenterVertically){
            IconBtn(M.ArrowBack,"Back",action=back)
            Spacer(Modifier.width(44.dp))
            Column(Modifier.weight(1f).clickable{c.screen="settings"}.graphicsLayer{translationY=y.value.dp.toPx()},horizontalAlignment=Alignment.CenterHorizontally){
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
            IconBtn(M.Search,"Find in chat"){finding=!finding;query="";pen=null}
            IconBtn(M.Tune,"Conversation settings"){c.screen="settings"}
        }
        AnimatedVisibility(finding){
            Row(Modifier.padding(horizontal=12.dp,vertical=5.dp),verticalAlignment=Alignment.CenterVertically){
                TextField(query,{query=it;match=0},Modifier.weight(1f),singleLine=true,placeholder={Text("Find in chat")},shape=smallShape,
                    colors=TextFieldDefaults.colors(focusedIndicatorColor=Color.Transparent,unfocusedIndicatorColor=Color.Transparent))
                Text(if(matches.isEmpty())"0" else "${match+1}/${matches.size}",Modifier.padding(start=8.dp),fontSize=12.sp)
                IconBtn(M.KeyboardArrowUp,"Earlier match"){if(matches.isNotEmpty())match=(match+1)%matches.size}
                IconBtn(M.KeyboardArrowDown,"Later match"){if(matches.isNotEmpty())match=Math.floorMod(match-1,matches.size)}
                IconBtn(M.Close,"Close search"){finding=false;query="";focus.clearFocus()}
            }
        }
        HorizontalDivider(color=cs.outline.copy(.35f))
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().clipToBounds()){
            val viewport=maxWidth
            if(displayed.isEmpty() && pen==null)Empty(if(group)M.Groups else M.WavingHand,"Say hello","Send a message, share a photo or draw here.")
            LazyColumn(Modifier.fillMaxSize(),state=list,reverseLayout=true,userScrollEnabled=pen==null,contentPadding=PaddingValues(14.dp),verticalArrangement=Arrangement.spacedBy(7.dp)){
            items(displayed,key={it.key!!}){msg->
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
                val dying=key in ashes
                val controls=Modifier.combinedClickable(enabled=!dying && pen==null,
                    onClick={selected=msg},onLongClick={selected=msg},onDoubleClick={
                        val old=c.state["reactions/$r"].s("$key/${c.me}")
                        c.write("reactions/$r/$key/${c.me}",if(old=="❤️")null else "❤️")
                    })
                Column(Modifier.animateItem(fadeInSpec=tween(160),fadeOutSpec=null).fillMaxWidth()
                    .swipeReply(key){if(!dying && pen==null){reply=key;edit=""}},
                    horizontalAlignment=if(mine)Alignment.End else Alignment.Start){
                    val fg=if(mine)ink else cs.onSurface
                    val round=RoundedCornerShape(20.dp,20.dp,if(mine)5.dp else 20.dp,if(mine)20.dp else 5.dp)
                    if(msg.s("kind")=="ink"){
                        val drawing=drawings[key]
                        if(drawing!=null && drawing.anchor !in keys)
                            Spacer(Modifier.height(viewport*(drawing.bottom-drawing.top+.08f).coerceIn(.12f,2.4f)))
                        Row(Modifier.burnAway(dying,key).clip(CircleShape).background(cs.surfaceVariant).then(controls)
                            .padding(horizontal=12.dp,vertical=5.dp),verticalAlignment=Alignment.CenterVertically){
                            Icon(M.Gesture,null,tint=cs.primary,modifier=Modifier.size(17.dp))
                            Text((if(mine)"You" else c.name(author).substringBefore(' '))+" drew  ·  "+clock(msg.n("at")),
                                Modifier.padding(start=6.dp),color=cs.onSurfaceVariant,fontSize=12.sp,maxLines=1)
                        }
                    }else Box(Modifier.widthIn(max=viewport*.77f).burnAway(dying,key)){
                        Column(Modifier.clip(round).then(if(key==hit)Modifier.border(2.dp,Color(0xffffb64e),round) else Modifier).background(if(mine)tint else cs.surfaceVariant).then(controls).padding(horizontal=14.dp,vertical=9.dp)){
                            CompositionLocalProvider(LocalContentColor provides fg){
                                if(group&&!mine)Text(c.name(author),color=cs.primary,fontSize=12.sp,fontWeight=FontWeight.Bold)
                                if(msg.s("reply").isNotBlank())Text("↳ "+(replyMsg?.preview()?:"Original unavailable"),Modifier.background(fg.copy(.09f),RoundedCornerShape(7.dp)).padding(6.dp),maxLines=2,fontSize=13.sp,overflow=TextOverflow.Ellipsis)
                                if(msg.s("kind")=="text")Text(msg.s("text"),fontSize=16.sp,lineHeight=22.sp)
                                else Media(c,r,msg,Modifier.width(215.dp).height(178.dp))
                                Text((if(msg.b("edited"))"Edited  ·  " else "")+clock(msg.n("at"))+(if(mine)"   $status" else ""),
                                    Modifier.align(Alignment.End).padding(top=3.dp),fontSize=11.sp,color=fg.copy(.7f))
                            }
                        }
                    }
                    if(!dying && reactions.isNotEmpty())Text(reactions.take(8).joinToString(" "),Modifier.background(cs.surfaceVariant,CircleShape).padding(horizontal=9.dp,vertical=3.dp),fontSize=14.sp)
                }
            }
            if(messages.size>=limit)item{TextButton(onClick={limit+=80}){Text("Earlier messages")}}
            }
            InkLayer(c,list,drawings,keys,pen)
        }
        if(pen==null && (reply.isNotBlank()||edit.isNotBlank())){
            Row(Modifier.padding(horizontal=18.dp),verticalAlignment=Alignment.CenterVertically){
                Text(if(edit!="")"Rewrite message" else "Reply · "+messages.firstOrNull{it.key==reply}.preview(),Modifier.weight(1f),maxLines=1,color=cs.primary)
                IconBtn(M.Close,"Cancel"){reply="";edit="";text=""}
            }
        }
        val drawing=pen
        if(drawing!=null)PenBar(drawing,{pen=null}){
            val picture=drawing.pack(list.layoutInfo,keys)
            c.draw(r,picture)
            pen=null
        }
        else if(!group&&c.isBlocked(peer))TextButton(onClick={c.toggle("blocks/${c.me}/$peer",false)}){Text("Unblock to send messages")}
        else Row(Modifier.fillMaxWidth().padding(horizontal=6.dp,vertical=9.dp),verticalAlignment=Alignment.CenterVertically){
            IconBtn(M.Image,"Send photo"){photo()}
            IconBtn(M.Gesture,"Draw in chat",cs.primary){focus.clearFocus();finding=false;query="";pen=Pen()}
            TextField(text,{text=it.take(3000)},Modifier.weight(1f),placeholder={Text("Message")},shape=RoundedCornerShape(24.dp),maxLines=4,
                colors=TextFieldDefaults.colors(focusedContainerColor=cs.surfaceVariant,unfocusedContainerColor=cs.surfaceVariant,focusedIndicatorColor=Color.Transparent,unfocusedIndicatorColor=Color.Transparent))
            if(text.isBlank())Recorder(c){c.send("","voice",it,reply);reply=""}
            else IconBtn(M.Send,"Send",cs.primary){
                if(edit!=""){
                    val id=edit;val body=text.trim()
                    c.ref("messages/$r/$id").updateChildren(mapOf("text" to body,"edited" to true)).addOnFailureListener{c.notice="Could not rewrite message."}
                }else c.send(text,reply=reply)
                edit="";text="";reply="";c.drafts.remove(r)
            }
        }
    }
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
    if(burn!="")Ask("Burn this message?","This removes it for everyone. Saved copies will remain.","Burn",{burn=""}){c.burn(r,burn)}
}
