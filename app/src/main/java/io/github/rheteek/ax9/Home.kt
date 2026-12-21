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

import androidx.compose.foundation.pager.*
import androidx.compose.ui.semantics.*
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import androidx.compose.runtime.saveable.rememberSaveable

fun clock(t:Long) = if(t<=0L) "" else SimpleDateFormat(if(System.currentTimeMillis()-t>86400000L)"MMM d" else "h:mm a",Locale.getDefault()).format(Date(t))
@Composable fun MainPages(c:Chat){
    val pager=rememberPagerState(initialPage=c.tab){3}
    val scope=rememberCoroutineScope()
    val focus=LocalFocusManager.current
    val keyboard=LocalSoftwareKeyboardController.current
    fun go(page:Int){
        focus.clearFocus();keyboard?.hide()
        scope.launch{pager.animateScrollToPage(page,animationSpec=tween(265,easing=FastOutSlowInEasing))}
    }
    LaunchedEffect(pager.settledPage){c.tab=pager.settledPage}
    LaunchedEffect(pager.isScrollInProgress){if(pager.isScrollInProgress){focus.clearFocus();keyboard?.hide()}}
    BackHandler(pager.currentPage!=0 && c.screen=="home"){go(0)}
    Column(Modifier.fillMaxSize()){
        HorizontalPager(state=pager,modifier=Modifier.weight(1f).fillMaxWidth(),key={it}){page->
            when(page){
                0-> Home(c)
                1-> SearchPage(c)
                2-> Profile(c)
            }
        }
        if(WindowInsets.ime.getBottom(LocalDensity.current)==0){
            HorizontalDivider(color=cs.outline.copy(.27f))
            BoxWithConstraints(Modifier.fillMaxWidth().background(cs.background).height(65.dp)){
                val w=maxWidth/3
                Box(Modifier.offset(x=w*(pager.currentPage+pager.currentPageOffsetFraction)+(w-54.dp)/2,y=6.dp)
                    .size(54.dp,31.dp).background(cs.primary.copy(.15f),CircleShape))
                Row(Modifier.fillMaxSize()){
                    listOf("Home" to M.Forum,"Search" to M.Search,"Profile" to M.Person).forEachIndexed{ i,(name,icon)->
                        val active=i==pager.currentPage
                        val color by animateColorAsState(if(active)cs.primary else cs.onSurfaceVariant,tween(160),label="nav")
                        Column(Modifier.weight(1f).fillMaxHeight().semantics{selected=active}.clickable{go(i)}.padding(top=10.dp),horizontalAlignment=Alignment.CenterHorizontally){
                            Icon(icon,null,Modifier.size(23.dp),tint=color)
                            Text(name,Modifier.padding(top=4.dp),fontSize=12.sp,color=color,fontWeight=if(active)FontWeight.Bold else FontWeight.Medium)
                        }
                    }
                }
            }
        }
    }
}

fun Chat.inbox()=state["inbox"].keys().filter { r ->
    val deleted=option(r).s("hidden")
    state["r/$r"]!=null && (deleted.isBlank() || state["last/$r"]?.children?.firstOrNull()?.key.orEmpty()>deleted)
}.sortedWith(compareByDescending<String>{option(it).b("pinned")}.thenByDescending{
    state["last/$it"]?.children?.firstOrNull().n("at")
})

@Composable fun Home(c:Chat){
    var menu by remember { mutableStateOf(false) }
    var viewing by remember{mutableStateOf("")}
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit){while(true){delay(30000);now=System.currentTimeMillis()}}
    val upload=imagePicker(c){c.write("stories/${c.me}",mapOf("at" to ServerValue.TIMESTAMP,"image" to it))}
    fun active(id:String)=now-c.state["stories/$id"].n("at")<86400000L
    val stories=c.state["contacts"].keys().filter{it!=c.me && !c.isBlocked(it) && active(it)}
        .sortedByDescending{c.state["stories/$it"].n("at")}
    val mine=active(c.me)
    val rows=c.inbox()
    val incoming=c.state["requests"].keys().filterNot(c::isBlocked)
    Column(Modifier.fillMaxSize()){
        Row(Modifier.fillMaxWidth().padding(start=20.dp,end=8.dp,top=7.dp,bottom=10.dp),verticalAlignment=Alignment.CenterVertically){
            Logo()
            Spacer(Modifier.weight(1f))
            IconBtn(M.EditNote,"New message",cs.primary){c.screen="new"}
            Box{
                IconBtn(M.Menu,"Menu"){menu=true}
                DropdownMenu(menu,{menu=false}){
                    listOf(Triple("New message",M.Edit,"new"),Triple("Create group",M.GroupAdd,"create"),
                        Triple("Friend requests",M.PersonAdd,"requests"),Triple("Orbit nearby",M.Radar,"orbit")).forEach { (text,icon,page)->
                        DropdownMenuItem(text={Text(text)},leadingIcon={Icon(icon,null)},onClick={menu=false;c.screen=page})
                    }
                    DropdownMenuItem(text={Text("Refresh statuses")},leadingIcon={Icon(M.Refresh,null)},onClick={menu=false;c.refreshPeople()})
                }
            }
        }
        LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(bottom=12.dp)){
            item("status"){
                LazyRow(contentPadding=PaddingValues(horizontal=18.dp),horizontalArrangement=Arrangement.spacedBy(14.dp)){
                    items(listOf(c.me)+stories,key={it}){id->
                        val self=id==c.me
                        Column(Modifier.width(69.dp).clickable{if(self&&!mine)upload() else viewing=id},horizontalAlignment=Alignment.CenterHorizontally){
                            Box(Modifier.size(66.dp).then(if(self&&!mine)Modifier else Modifier.border(2.dp,gradient,CircleShape)),contentAlignment=Alignment.Center){
                                Avatar(c,id,58)
                                if(self)Box(Modifier.align(Alignment.BottomEnd).size(24.dp).background(cyan,CircleShape).border(2.dp,cs.background,CircleShape).clickable{upload()},contentAlignment=Alignment.Center){Icon(M.Add,"Upload status",Modifier.size(17.dp),tint=ink)}
                            }
                            Text(if(self)"My status" else c.name(id).substringBefore(' '),Modifier.padding(top=6.dp),maxLines=1,fontSize=12.sp,overflow=TextOverflow.Ellipsis,color=cs.onSurface)
                        }
                    }
                }
                Spacer(Modifier.height(15.dp))
                HorizontalDivider(color=cs.outline.copy(.28f))
            }
            if(incoming.isNotEmpty())item("requests"){
                Box(Modifier.padding(horizontal=16.dp,vertical=10.dp)){
                    Tile(M.PersonAdd,"Friend requests  ·  ${incoming.size}",incoming.take(2).joinToString { c.name(it) }){c.screen="requests"}
                }
            }
            item("label"){
                Row(Modifier.fillMaxWidth().padding(start=20.dp,end=16.dp,top=16.dp,bottom=4.dp),verticalAlignment=Alignment.CenterVertically){
                    Text("Messages",fontWeight=FontWeight.Bold,fontSize=21.sp,letterSpacing=(-.5).sp)
                }
            }
            items(rows,key={it}){r->Conversation(c,r)}
            if(rows.isEmpty())item{
                Spacer(Modifier.height(36.dp))
                Empty(M.Forum,"Your inbox is ready","Search for a friend or start a group."){
                    TextButton(onClick={c.screen="new"}){Text("New message")}
                }
            }
        }
    }
    if(viewing.isNotBlank()){
        val story=c.state["stories/$viewing"]
        val all=(if(mine)listOf(c.me) else emptyList())+stories
        fun move(step:Int){viewing=all.getOrNull(all.indexOf(viewing)+step).orEmpty()}
        LaunchedEffect(viewing){delay(8000);move(1)}
        Dialog({viewing=""},properties=DialogProperties(usePlatformDefaultWidth=false)){
            Column(Modifier.fillMaxSize().background(Color.Black).safeDrawingPadding().padding(14.dp)){
                val progress=remember(viewing){Animatable(0f)}
                LaunchedEffect(viewing){progress.animateTo(1f,tween(8000,easing=LinearEasing))}
                LinearProgressIndicator({progress.value},Modifier.fillMaxWidth(),color=cyan)
                Row(verticalAlignment=Alignment.CenterVertically){Avatar(c,viewing,36);Text(c.name(viewing)+"  ·  "+clock(story.n("at")),Modifier.weight(1f).padding(10.dp),color=Color.White)
                    if(viewing==c.me)IconBtn(M.Delete,"Remove status",Color.White){c.write("stories/$viewing",null);viewing=""}
                    IconBtn(M.Close,"Close",Color.White){viewing=""}}
                Box(Modifier.fillMaxSize()){
                    key(viewing){Encoded(story.s("image"),Modifier.fillMaxSize(),ContentScale.Fit)}
                    Row(Modifier.matchParentSize()){
                        Box(Modifier.weight(1f).fillMaxHeight().clickable{move(-1)})
                        Box(Modifier.weight(2f).fillMaxHeight().clickable{move(1)})
                    }
                }
            }
        }
    }
}


@Composable fun SearchPage(c:Chat){
    var q by rememberSaveable{mutableStateOf("")}
    val term=q.trim().removePrefix("@")
    val people=c.cards.keys().filter{it!=c.me && !c.isBlocked(it) && (c.name(it).contains(term,true)||c.handle(it).contains(term,true))}
        .sortedWith(compareByDescending<String>{c.state["contacts"].b(it)}.thenBy{c.name(it).lowercase()})
    val rows=if(term.isBlank())emptyList() else c.inbox().filter{
        c.title(it).contains(term,true)||c.state["last/$it"]?.children?.firstOrNull().s("text").contains(term,true)
    }
    Column(Modifier.fillMaxSize()){
        Text("Search",Modifier.padding(start=20.dp,top=12.dp,bottom=16.dp),fontSize=29.sp,letterSpacing=(-1).sp,fontWeight=FontWeight.Bold)
        TextField(q,{q=it},Modifier.fillMaxWidth().padding(horizontal=16.dp),singleLine=true,shape=smallShape,
            leadingIcon={Icon(M.Search,null)},placeholder={Text("Name, username or +phone",fontSize=15.sp)},
            trailingIcon={if(q.isNotEmpty())IconBtn(M.Close,"Clear search"){q=""}},
            colors=TextFieldDefaults.colors(focusedContainerColor=cs.surfaceVariant,unfocusedContainerColor=cs.surfaceVariant,
                focusedIndicatorColor=Color.Transparent,unfocusedIndicatorColor=Color.Transparent))
        LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(vertical=12.dp)){
            if(term.isEmpty()||term.startsWith("+"))item{
                Box(Modifier.padding(horizontal=16.dp)){
                    if(term.isEmpty())Tile(M.Radar,"Orbit","Find people nearby"){c.screen="orbit"}
                    else Tile(M.Search,"Look up number",term){c.rid="";c.findNumber(term)}
                }
            }
            if(rows.isNotEmpty()){
                item{Box(Modifier.padding(horizontal=20.dp)){Section("Conversations")}}
                items(rows,key={"room$it"}){Conversation(c,it)}
            }
            if(people.isNotEmpty())item{Box(Modifier.padding(horizontal=20.dp)){Section("People")}}
            items(people,key={"person$it"}){id->
                Row(Modifier.fillMaxWidth().clickable{c.rid="";c.person=id;c.screen="person"}.padding(horizontal=20.dp,vertical=10.dp),verticalAlignment=Alignment.CenterVertically){
                    Avatar(c,id,48)
                    Column(Modifier.weight(1f).padding(horizontal=13.dp)){
                        Name(c,id);Muted("@"+c.handle(id))
                    }
                    IconBtn(M.ChatBubbleOutline,"Message "+c.name(id),cs.primary){c.direct(id)}
                }
            }
            if(rows.isEmpty() && people.isEmpty() && term.isNotEmpty())item{
                Muted("No matching people or conversations.",Modifier.padding(22.dp))
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable fun Conversation(c:Chat,r:String){
    val last=c.state["last/$r"]?.children?.firstOrNull()
    val unread=last!=null && last.s("author")!=c.me && last.key!!>c.state["receipts/$r"].s("${c.me}/seen")
    val opt=c.option(r)
    val draft=c.drafts[r].orEmpty()
    val preview=when{
        draft.isNotBlank() -> "Draft · $draft"
        last==null -> "Start the conversation"
        last.s("author")==c.me -> "You · "+last.preview()
        c.group(r) -> c.name(last.s("author")).substringBefore(' ')+" · "+last.preview()
        else -> last.preview()
    }
    var menu by remember{mutableStateOf(false)}
    var confirm by remember{mutableStateOf(false)}
    Row(Modifier.fillMaxWidth().combinedClickable(onClick={c.open(r)},onLongClick={menu=true}).padding(horizontal=20.dp,vertical=11.dp),verticalAlignment=Alignment.CenterVertically){
        Avatar(c,if(c.group(r))r else c.peer(r),54,group=c.group(r))
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(4.dp)){
            Row(verticalAlignment=Alignment.CenterVertically){
                Box(Modifier.weight(1f)){ if(c.group(r))Text(c.title(r),fontWeight=FontWeight.Bold,maxLines=1) else Name(c,c.peer(r)) }
                if(opt.b("pinned"))Icon(M.PushPin,"Pinned",Modifier.size(16.dp),tint=cs.primary)
                if(opt.b("muted"))Icon(M.NotificationsOff,"Muted",Modifier.size(16.dp),tint=cs.onSurfaceVariant)
                Text(clock(last.n("at")),Modifier.padding(start=8.dp),fontSize=12.sp,color=if(unread)cs.primary else cs.onSurfaceVariant)
            }
            Row(verticalAlignment=Alignment.CenterVertically){
                Text(preview,Modifier.weight(1f),maxLines=1,overflow=TextOverflow.Ellipsis,fontSize=15.sp,color=if(draft.isNotBlank())cs.primary else if(unread)cs.onSurface else cs.onSurfaceVariant)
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
        c.drafts.remove(r)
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
