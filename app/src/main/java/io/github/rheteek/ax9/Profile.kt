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

import android.content.Intent
import android.net.Uri
import java.net.HttpURLConnection
import java.net.URL
import org.json.JSONObject
import kotlinx.coroutines.tasks.await

@Composable fun Profile(c:Chat){
    val me=c.me
    if(me=="")return
    val details=c.state["details/$me"]
    val profile=c.state["private"]
    var name by remember(c.name(me)){mutableStateOf(c.name(me))}
    var bio by remember(details.s("bio")){mutableStateOf(details.s("bio"))}
    var edit by remember{mutableStateOf(false)}
    var username by remember{mutableStateOf(false)}
    var remove by remember{mutableStateOf(false)}
    var update by remember{mutableStateOf("")}
    val ctx=LocalContext.current
    val pick=imagePicker(c,true){c.write("details/$me/photo",it)}
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal=20.dp).padding(top=12.dp,bottom=26.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
        Text("Profile",fontSize=29.sp,fontWeight=FontWeight.Bold,letterSpacing=(-1).sp)
        Column(Modifier.fillMaxWidth().padding(vertical=6.dp),horizontalAlignment=Alignment.CenterHorizontally){
            Box(Modifier.clickable{pick()}){Avatar(c,me,94)}
            Name(c,me,23)
            TextButton(onClick={username=true}){
                Text("@"+c.handle(me));Spacer(Modifier.width(7.dp));Icon(M.Edit,"Edit username",Modifier.size(15.dp))
            }
            Row{
                TextButton(onClick=pick){Text("Change photo")}
                if(details.s("photo").isNotEmpty())TextButton(onClick={remove=true}){Text("Remove",color=danger)}
            }
        }
        Field("Name",name){name=it.take(50)}
        Field("Bio",bio){bio=it.take(200)}
        if(name!=c.name(me)||bio!=details.s("bio"))Action("Save profile",M.Check,name.isNotBlank()){
            c.launch{c.db.updateChildren(mapOf("cards/$me/name" to name.trim(),"details/$me/bio" to bio)).await();c.notice="Profile saved"}
        }
        Tile(M.ManageAccounts,"Email and phone",c.email+"  ·  "+profile.s("number").ifBlank{"Add number"}){edit=true}
        Tile(M.AlternateEmail,"Change username","@"+c.handle(me)){username=true}
        Section("Privacy")
        Muted("Your name and username appear in search. You choose who sees the rest. Contacts are people you add.")
        val levels=listOf("Only me","Contacts","Everyone")
        listOf("profile" to "Photo and bio","seen" to "Online and last seen","phone" to "Find me by number","status" to "Status").forEach { (key,title)->
            var menu by remember{mutableStateOf(false)}
            val value=c.state["privacy"].s(key)
            Box{
                Tile(M.Lock,title,value){menu=true}
                DropdownMenu(menu,{menu=false}){levels.forEach{v->
                    DropdownMenuItem(text={Text(v)},onClick={c.write("privacy/$me/$key",v);menu=false})
                }}
            }
        }
        if(c.state["blocks"].keys().isNotEmpty())Section("Blocked")
        c.state["blocks"].keys().forEach{ id->Tile(M.Block,c.name(id),"Unblock"){c.toggle("blocks/$me/$id",false)} }
        Section("Preferences")
        Tile(if(c.dark)M.LightMode else M.DarkMode,if(c.dark)"Switch to light mode" else "Switch to dark mode"){
            c.dark=!c.dark;c.prefs.edit().putBoolean("dark",c.dark).apply()
        }
        Tile(M.SystemUpdate,"Check for updates","AX9  "+BuildConfig.VERSION_NAME){
            c.launch{
                c.notice="Checking GitHub releases…"
                val version=withContext(Dispatchers.IO){
                    val url=URL("https://api.github.com/repos/${BuildConfig.UPDATE_REPO}/releases/latest")
                    val conn=url.openConnection() as HttpURLConnection
                    conn.connectTimeout=8000;conn.readTimeout=8000
                    try {
                        if(conn.responseCode==404)"" else JSONObject(conn.inputStream.bufferedReader().use{it.readText()}).getString("tag_name")
                    }finally{conn.disconnect()}
                }
                if(version=="" || !newer(version,BuildConfig.VERSION_NAME))c.notice="No newer public release available." else update=version
            }
        }
        if(c.admin)Tile(M.Shield,"Moderation","Reports, badges and access"){c.screen="admin"}
        Tile(M.Logout,"Sign out",warn=true){c.logout()}
    }
    if(username){
        var next by remember{mutableStateOf(c.handle(me))}
        var pass by remember{mutableStateOf("")}
        val valid=runCatching{cleanHandle(next)}.getOrNull()
        Dialog(onDismissRequest={if(!c.busy)username=false}){
            Column(Modifier.background(cs.surface,smallShape).verticalScroll(rememberScrollState()).padding(20.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
                Text("Change username",fontSize=21.sp,fontWeight=FontWeight.Bold)
                Field("Username",next){next=it.take(26)}
                Muted(if(valid==null)"Start with a letter. Use 3–25 letters, numbers or underscores." else "Sign in as @$valid. Your old username will become available.")
                Field("Current password",pass,true){pass=it}
                if(c.notice.isNotBlank())Muted(c.notice)
                Action(if(c.busy)"Saving…" else "Save username",M.Check,valid!=null && valid!=c.handle(me) && pass.isNotEmpty() && !c.busy){
                    c.rename(next,pass){username=false}
                }
                TextButton(onClick={username=false},enabled=!c.busy){Text("Cancel")}
            }
        }
    }
    if(remove)Ask("Remove your photo?","Your initials will be shown instead.","Remove",{remove=false}){c.write("details/$me/photo",null)}
    if(update!="")Ask("AX9 $update is available","Review this release on GitHub and choose the APK to update.","Open release",{update=""}){
        ctx.startActivity(Intent(Intent.ACTION_VIEW,Uri.parse("https://github.com/${BuildConfig.UPDATE_REPO}/releases/latest")))
    }
    if(edit){
        var email by remember{mutableStateOf(c.email)}
        var phone by remember{mutableStateOf(profile.s("number"))}
        var pass by remember{mutableStateOf("")}
        AlertDialog(onDismissRequest={edit=false},title={Text("Contact details")},text={
            Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(10.dp)){
                Field("Email",email){email=it}
                Field("Phone with +country code",phone,keyboard=KeyboardType.Phone){phone=it}
                Muted("Numbers are self-declared. Use your own number. No SMS is sent. Clear the field to unlink it.")
                Field("Current password",pass,true){pass=it}
            }
        },confirmButton={TextButton(onClick={c.updateIdentity(email,phone,pass);edit=false},enabled=pass.isNotBlank()){Text("Save")}},
            dismissButton={TextButton(onClick={edit=false}){Text("Cancel")}})
    }
}
fun newer(tag:String,current:String):Boolean{
    fun parse(s:String)=s.removePrefix("v").substringBefore('-').split('.').map{it.toIntOrNull()?:0}
    val a=parse(tag);val b=parse(current)
    for(i in 0..2){val d=a.getOrElse(i){0}.compareTo(b.getOrElse(i){0});if(d!=0)return d>0}
    return false
}

@Composable fun Person(c:Chat,id:String,back:()->Unit){
    Frame("Profile",back){
        Column(Modifier.fillMaxWidth(),horizontalAlignment=Alignment.CenterHorizontally){
            Avatar(c,id,108)
            Spacer(Modifier.height(14.dp));Name(c,id,26)
            Muted("@"+c.handle(id))
            Text(c.state["details/$id"].s("bio"),Modifier.padding(16.dp))
        }
        if(id!=c.me){
            Action("Message",M.ChatBubble,!c.isBlocked(id)){c.direct(id)}
            Safety(c,id)
        }
    }
}
@Composable fun Safety(c:Chat,id:String){
    val friend=c.state["contacts"].b(id)
    val blocked=c.isBlocked(id)
    var report by remember{mutableStateOf(false)}
    var reason by remember{mutableStateOf("")}
    val sentPath="requests/$id/${c.me}"
    DisposableEffect(sentPath){
        if(id.isNotBlank() && c.me.isNotBlank())c.watch(sentPath,sentPath)
        onDispose{c.unwatch(sentPath)}
    }
    val pending=c.state[sentPath]?.exists()==true
    when {
        friend -> Tile(M.PersonRemove,"Remove friend"){c.unfriend(id)}
        blocked -> Unit
        c.state["requests"]?.hasChild(id)==true -> Decide(c,id)
        pending -> Tile(M.Schedule,"Request sent","Tap to cancel"){c.request(id,false)}
        else -> Tile(M.PersonAdd,"Send friend request"){c.request(id,true)}
    }
    Tile(M.Flag,"Report account"){report=true}
    Tile(M.Block,if(blocked)"Unblock" else "Block",warn=!blocked){
        c.toggle("blocks/${c.me}/$id",!blocked)
    }
    if(report)AlertDialog(onDismissRequest={report=false},title={Text("Report "+c.name(id))},
        text={Field("What happened?",reason){reason=it.take(500)}},
        confirmButton={TextButton(onClick={
            val row=c.ref("reports").push()
            c.launch{row.setValue(mapOf("target" to id,"from" to c.me,"at" to ServerValue.TIMESTAMP,"reason" to reason)).await();c.notice="Report sent to moderators"}
            report=false
        },enabled=reason.isNotBlank()){Text("Submit report")}},dismissButton={TextButton(onClick={report=false}){Text("Cancel")}})
}

@Composable fun RoomSettings(c:Chat,back:()->Unit){
    val r=c.rid
    val id=c.peer()
    val group=c.group()
    var video by remember{mutableStateOf(false)}
    var theme by remember{mutableStateOf(false)}
    val start=callPermission(c){c.calls.start(r,video)}
    DisposableEffect(r){
        c.watch("recent","messages/$r",100)
        onDispose{c.unwatch("recent")}
    }
    Frame("Conversation",back){
        Column(Modifier.fillMaxWidth(),horizontalAlignment=Alignment.CenterHorizontally){
            Avatar(c,if(group)r else id,86,group=group)
            Text(c.title(r),fontWeight=FontWeight.Bold,fontSize=24.sp)
        }
        if(!group&&id.isNotBlank()){
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(10.dp)){
                Box(Modifier.weight(1f)){Action("Voice",M.Call,!c.isBlocked(id)){video=false;start(false)}}
                Box(Modifier.weight(1f)){Action("Video",M.Videocam,!c.isBlocked(id)){video=true;start(true)}}
            }
            Tile(M.Person,"View profile"){c.person=id;c.screen="person"}
        }
        Box{
            Tile(M.Palette,"Chat theme",c.option(r).s("theme").ifBlank{"Glacier"}){theme=true}
            DropdownMenu(theme,{theme=false}){listOf("Glacier","Iris","Rose","Solar").forEach{ name->
                DropdownMenuItem(text={Text(name)},onClick={c.write("options/${c.me}/$r/theme",name);theme=false})
            }}
        }
        Section("Recent photos")
        val pics=c.state["recent"]?.children?.filter{it.s("kind") in listOf("photo","sketch")&&it.key!!>c.option(r).s("hidden")}.orEmpty().takeLast(12).reversed()
        if(pics.isEmpty())Muted("Recent photos will appear here.")
        else LazyRow(horizontalArrangement=Arrangement.spacedBy(8.dp)){items(pics,key={it.key!!}){Media(c,r,it,Modifier.size(105.dp))}}
        if(group){
            Section("Members")
            c.room?.child("members").keys().forEach{ uid->Tile(M.Person,c.name(uid),"@"+c.handle(uid)){c.person=uid;c.screen="person"}}
        }else if(id!=""){Section("People and safety");Safety(c,id)}
    }
}
@Composable fun Decide(c:Chat,id:String){
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
        Box(Modifier.weight(1f)){Action("Accept",M.Check){c.respond(id,true)}}
        OutlinedButton(onClick={c.respond(id,false)}){Text("Decline")}
    }
}
@Composable fun Requests(c:Chat,back:()->Unit){
    Frame("Friend requests",back){
        val ids=c.state["requests"].keys().filterNot(c::isBlocked)
        if(ids.isEmpty())Muted("No pending requests")
        ids.forEach {id->
            Row(Modifier.fillMaxWidth().clickable{c.rid="";c.person=id;c.screen="person"}.padding(vertical=8.dp),verticalAlignment=Alignment.CenterVertically){
                Avatar(c,id)
                Column(Modifier.padding(start=14.dp)){Name(c,id);Muted("@"+c.handle(id))}
            }
            Decide(c,id)
            HorizontalDivider(color=cs.outline.copy(.4f))
        }
    }
}
@Composable fun Admin(c:Chat,back:()->Unit){
    if(!c.admin)return
    DisposableEffect(Unit){c.watch("reports","reports");c.watch("bans","disabled");onDispose{c.unwatch("reports");c.unwatch("bans")}}
    var confirm by remember{mutableStateOf("")}
    Frame("Moderation",back){
        Section("Reports")
        if(c.state["reports"].keys().isEmpty())Muted("No open reports")
        c.state["reports"]?.children?.forEach { item->
            Tile(M.Flag,c.name(item.s("target"))+"   ·   "+clock(item.n("at")),item.s("reason")+"\nFrom "+c.name(item.s("from"))+"  ·  Tap to resolve"){confirm="reports/${item.key}"}
        }
        Section("Users")
        c.cards.keys().forEach{ id->
            val banned=c.state["bans"].b(id)
            val verified=c.state["verified"].b(id)
            Row(verticalAlignment=Alignment.CenterVertically){
                Column(Modifier.weight(1f)){Name(c,id);Muted("@"+c.handle(id))}
                IconBtn(M.Verified,if(verified)"Remove badge" else "Verify",if(verified)cs.primary else cs.outline){c.toggle("verified/$id",!verified)}
                if(id!=c.me)IconBtn(if(banned)M.LockOpen else M.Block,if(banned)"Enable" else "Disable",if(banned)cs.primary else danger){confirm="disabled/$id"}
            }
        }
    }
    if(confirm!=""){
        val report=confirm.startsWith("reports")
        val id=confirm.substringAfter('/')
        val banned=c.state["bans"].b(id)
        Ask(if(report)"Resolve report?" else (if(banned)"Enable " else "Disable ")+c.name(id)+"?",
            if(report)"Remove the report from the queue." else "This changes access to AX9 data.","Confirm",{confirm=""}){
            if(report)c.write(confirm,null)else c.toggle(confirm,!banned)
        }
    }
}
