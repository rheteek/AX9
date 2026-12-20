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

import java.text.SimpleDateFormat
import java.util.*
import androidx.compose.runtime.saveable.rememberSaveable

fun clock(t:Long) = if(t<=0L) "" else SimpleDateFormat(if(System.currentTimeMillis()-t>86400000L)"MMM d" else "h:mm a",Locale.getDefault()).format(Date(t))
@Composable fun Home(c:Chat){
    var groups by rememberSaveable { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var search by remember{mutableStateOf(false)}
    var q by remember{mutableStateOf("")}
    var viewing by remember{mutableStateOf("")}
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit){ while(true){ delay(30000);now=System.currentTimeMillis() } }
    val upload=imagePicker(c){c.write("stories/${c.me}",mapOf("at" to ServerValue.TIMESTAMP,"image" to it))}
    val stories=c.cards.keys().filter{ it!=c.me && !c.isBlocked(it) && now-c.state["stories/$it"].n("at")<86400000 }
    val mine=now-c.state["stories/${c.me}"].n("at")<86400000
    val rows=c.state["inbox"].keys().filter{ r->
        val deleted=c.option(r).s("hidden")
        c.state["r/$r"]!=null && c.group(r)==groups && c.title(r).contains(q,true) &&
            (deleted.isBlank() || (c.state["last/$r"]?.children?.firstOrNull()?.key.orEmpty()>deleted))
    }.sortedWith(compareByDescending<String>{c.option(it).b("pinned")}.thenByDescending{ c.state["last/$it"]?.children?.firstOrNull().n("at") })
    Column(Modifier.fillMaxSize()){
        Row(Modifier.fillMaxWidth().padding(start=20.dp,end=8.dp,top=14.dp,bottom=14.dp),verticalAlignment=Alignment.CenterVertically){
            Logo();Spacer(Modifier.weight(1f))
            IconBtn(if(search)M.Close else M.Search,"Search"){search=!search;q=""}
            Box{
                IconBtn(M.Menu,"Menu"){menu=true}
                DropdownMenu(menu,{menu=false}){
                    listOf(Triple("New message",M.Edit,"new"),Triple("Create group",M.GroupAdd,"create"),Triple("Orbit nearby",M.Radar,"orbit"),Triple("Profile",M.Person,"profile")).forEach { (text,icon,page)->
                        DropdownMenuItem(text={Text(text)},leadingIcon={Icon(icon,null)},onClick={menu=false;c.screen=page})
                    }
                }
            }
        }
        AnimatedVisibility(search){ Box(Modifier.padding(horizontal=20.dp)){Field("Search conversations",q){q=it}} }
        Row(Modifier.fillMaxWidth().padding(horizontal=20.dp),verticalAlignment=Alignment.CenterVertically){
            Section("Pulse   /   Status")
            Spacer(Modifier.weight(1f))
            IconBtn(M.Refresh,"Refresh people",cs.onSurfaceVariant){c.refreshPeople()}
        }
        LazyRow(contentPadding=PaddingValues(horizontal=18.dp),horizontalArrangement=Arrangement.spacedBy(14.dp)){
            items(listOf(c.me)+stories,key={it}){id->
                val self=id==c.me
                Column(Modifier.width(69.dp).clickable{if(self&&!mine)upload() else viewing=id},horizontalAlignment=Alignment.CenterHorizontally){
                    Box(Modifier.size(64.dp).border(2.dp,if(self&&!mine)Brush.linearGradient(listOf(cs.outline,cs.outline)) else gradient,CircleShape),contentAlignment=Alignment.Center){
                        Avatar(c,id,54)
                        if(self)Box(Modifier.align(Alignment.BottomEnd).size(24.dp).background(cyan,CircleShape).border(2.dp,cs.background,CircleShape).clickable{upload()},contentAlignment=Alignment.Center){Icon(M.Add,"Upload status",Modifier.size(17.dp),tint=ink)}
                    }
                    Text(if(self)"My status" else c.name(id).substringBefore(' '),Modifier.padding(top=6.dp),maxLines=1,fontSize=12.sp,overflow=TextOverflow.Ellipsis,color=cs.onSurfaceVariant)
                }
            }
            if(stories.isEmpty())item{
                Row(Modifier.height(64.dp).clip(smallShape).background(cs.surface).clickable{c.screen="orbit"}.padding(horizontal=18.dp),verticalAlignment=Alignment.CenterVertically){
                    Icon(M.Radar,null,tint=cs.primary,modifier=Modifier.size(30.dp));Spacer(Modifier.width(12.dp))
                    Column{Text("Explore Orbit",fontWeight=FontWeight.SemiBold);Muted("Find people nearby")}
                }
            }
        }
        Row(Modifier.padding(horizontal=18.dp,vertical=20.dp).height(48.dp).fillMaxWidth().background(cs.surfaceVariant,smallShape).padding(4.dp)){
            listOf("Chats","Groups").forEachIndexed{i,text->
                val selected=groups==(i==1)
                val tint by animateColorAsState(if(selected)cs.background else Color.Transparent,label="filter")
                Box(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(15.dp)).background(tint).clickable{groups=i==1},contentAlignment=Alignment.Center){
                    Text(text,fontWeight=FontWeight.SemiBold,color=if(selected)cs.primary else cs.onSurfaceVariant)
                }
            }
        }
        Box(Modifier.weight(1f)){
            if(rows.isEmpty()) Empty(if(groups)M.Groups else M.Forum,if(q.isNotEmpty())"No results" else if(groups)"Your first circle" else "Start a conversation",
                if(q.isNotEmpty())"Try another name." else if(groups)"Bring people together in a group." else "Find someone by name, @username or phone."){
                    TextButton(onClick={c.screen=if(groups)"create" else "new"}){Text(if(groups)"Create group" else "New message")}
                }
            else LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(bottom=94.dp)){
                items(rows,key={it}){r->Conversation(c,r)}
            }
            FloatingActionButton({c.screen=if(groups)"create" else "new"},Modifier.align(Alignment.BottomEnd).padding(20.dp),shape=RoundedCornerShape(21.dp),containerColor=cyan,contentColor=ink){
                Icon(if(groups)M.GroupAdd else M.Edit,if(groups)"Create group" else "New message")
            }
        }
        HorizontalDivider(color=cs.outline.copy(.35f))
        Row(Modifier.fillMaxWidth().padding(vertical=12.dp),horizontalArrangement=Arrangement.SpaceEvenly){
            listOf(Triple("Inbox",M.Forum,"home"),Triple("Orbit",M.Radar,"orbit"),Triple("Profile",M.Person,"profile")).forEach{ (title,icon,page)->
                val color=if(page=="home")cs.primary else cs.onSurfaceVariant
                Column(Modifier.width(90.dp).clickable{c.rid="";c.screen=page},horizontalAlignment=Alignment.CenterHorizontally){
                    Icon(icon,null,tint=color);Text(title,color=color,fontSize=12.sp,fontWeight=FontWeight.Medium)
                }
            }
        }
    }
    if(viewing.isNotBlank()){
        val story=c.state["stories/$viewing"]
        LaunchedEffect(viewing){delay(8000);viewing=""}
        Dialog({viewing=""},properties=DialogProperties(usePlatformDefaultWidth=false)){
            Column(Modifier.fillMaxSize().background(Color.Black).safeDrawingPadding().padding(14.dp)){
                val progress=remember{Animatable(0f)}
                LaunchedEffect(viewing){progress.animateTo(1f,tween(8000,easing=LinearEasing))}
                LinearProgressIndicator({progress.value},Modifier.fillMaxWidth(),color=cyan)
                Row(verticalAlignment=Alignment.CenterVertically){Avatar(c,viewing,36);Text(c.name(viewing)+"  ·  "+clock(story.n("at")),Modifier.weight(1f).padding(10.dp),color=Color.White)
                    if(viewing==c.me)IconBtn(M.Delete,"Remove status",Color.White){c.write("stories/$viewing",null);viewing=""}
                    IconBtn(M.Close,"Close",Color.White){viewing=""}}
                Encoded(story.s("image"),Modifier.fillMaxSize().clickable{viewing=""},ContentScale.Fit)
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable fun Conversation(c:Chat,r:String){
    val last=c.state["last/$r"]?.children?.firstOrNull()
    val unread=last!=null && last.s("author")!=c.me && last.key!!>c.state["receipts/$r"].s("${c.me}/seen")
    val opt=c.option(r)
    var menu by remember{mutableStateOf(false)}
    var confirm by remember{mutableStateOf(false)}
    Row(Modifier.fillMaxWidth().combinedClickable(onClick={c.open(r)},onLongClick={menu=true}).padding(horizontal=20.dp,vertical=12.dp),verticalAlignment=Alignment.CenterVertically){
        Avatar(c,if(c.group(r))r else c.peer(r),56,group=c.group(r))
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(4.dp)){
            Row(verticalAlignment=Alignment.CenterVertically){
                Box(Modifier.weight(1f)){ if(c.group(r))Text(c.title(r),fontWeight=FontWeight.Bold,maxLines=1) else Name(c,c.peer(r)) }
                if(opt.b("pinned"))Icon(M.PushPin,"Pinned",Modifier.size(16.dp),tint=cs.primary)
                if(opt.b("muted"))Icon(M.NotificationsOff,"Muted",Modifier.size(16.dp),tint=cs.onSurfaceVariant)
                Text(clock(last.n("at")),Modifier.padding(start=8.dp),fontSize=12.sp,color=if(unread)cs.primary else cs.onSurfaceVariant)
            }
            Row(verticalAlignment=Alignment.CenterVertically){
                Text((if(last.s("author")==c.me)"You · " else "")+last.preview(),Modifier.weight(1f),maxLines=1,overflow=TextOverflow.Ellipsis,fontSize=15.sp,color=if(unread)cs.onSurface else cs.onSurfaceVariant)
                if(unread)Box(Modifier.size(9.dp).background(cs.primary,CircleShape))
            }
        }
        Box{DropdownMenu(menu,{menu=false}){
            listOf("pinned" to "Pin","muted" to "Mute").forEach{(key,title)->
                DropdownMenuItem(text={Text(if(opt.b(key)) "Un"+title.lowercase() else title)},onClick={menu=false;c.toggle("options/${c.me}/$r/$key",!opt.b(key))})
            }
            DropdownMenuItem(text={Text("Delete chat",color=danger)},onClick={menu=false;confirm=true})
        }}
    }
    if(confirm)Ask("Delete chat?","Hide the conversation and its history for your account. Others keep their copies.","Delete",{confirm=false}){
        c.write("options/${c.me}/$r/hidden",last?.key ?: "-")
    }
}

@Composable fun Directory(c:Chat,group:Boolean,back:()->Unit){
    var q by remember{mutableStateOf("")}
    var title by remember{mutableStateOf("")}
    var picked by remember{mutableStateOf(setOf<String>())}
    val ids=c.cards.keys().filter{it!=c.me && !c.isBlocked(it) && (c.name(it).contains(q,true)||c.handle(it).contains(q.removePrefix("@"),true))}
    Column(Modifier.fillMaxSize()){
        Header(if(group)"Create group" else "New message",back)
        Column(Modifier.padding(horizontal=18.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
            if(group)Field("Group name",title){title=it}
            Field(if(group)"Search by name" else "Name, @username or +phone",q){q=it}
            if(!group && q.startsWith("+"))Tile(M.Search,"Look up number",q){c.rid="";c.findNumber(q)}
            Section(if(group)"Choose members  ·  ${picked.size}" else "People on AX9")
            if(ids.isEmpty())Muted(if(q.isBlank())"No other members yet. Share AX9 with a friend to start chatting." else "No matching names")
            LazyColumn(Modifier.weight(1f)){
                items(ids,key={it}){ id->
                    Row(Modifier.fillMaxWidth().clickable{
                        if(group)picked=if(id in picked)picked-id else picked+id else c.direct(id)
                    }.padding(vertical=10.dp),verticalAlignment=Alignment.CenterVertically){
                        Avatar(c,id)
                        Column(Modifier.weight(1f).padding(horizontal=12.dp)){Name(c,id);Muted("@"+c.handle(id))}
                        if(group)Checkbox(id in picked,null) else IconBtn(M.Info,"View profile"){c.rid="";c.person=id;c.screen="person"}
                    }
                }
            }
            if(group)Action("Create group",M.GroupAdd,picked.isNotEmpty()&&title.isNotBlank()){c.makeGroup(title,picked)}
            Spacer(Modifier.height(8.dp))
        }
    }
}
