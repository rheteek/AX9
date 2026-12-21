package io.github.rheteek.ax9

import android.app.Application
import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.compose.runtime.*
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.*
import com.google.firebase.database.*
import kotlinx.coroutines.*
import kotlinx.coroutines.tasks.await

typealias Snap = DataSnapshot
fun Snap?.s(k: String) = this?.child(k)?.value as? String ?: ""
fun Snap?.n(k: String) = (this?.child(k)?.value as? Number)?.toLong() ?: 0L
fun Snap?.b(k: String) = this?.child(k)?.value == true
fun Snap?.keys() = this?.children?.mapNotNull { it.key }.orEmpty()
fun Snap?.preview(): String = when (s("kind")) {
    "photo" -> "Photo"
    "voice" -> "Voice note"
    "sketch","ink" -> "Drawing"
    else -> s("text").ifBlank { "Start the conversation" }
}
fun label(name:String) = name.trim().split(Regex("\\s+")).take(2).joinToString("") { it.take(1).uppercase() }

class Chat(app: Application): AndroidViewModel(app) {
    val prefs = app.getSharedPreferences("appearance", Context.MODE_PRIVATE)
    var dark by mutableStateOf(prefs.getBoolean("dark",true))
    private val fb = if (BuildConfig.DEBUG && BuildConfig.LOCAL_LAB) {
        FirebaseApp.getApps(app).find { it.name == "Lab" } ?: FirebaseApp.initializeApp(app,
            FirebaseOptions.Builder().setApplicationId("1:1234567890:android:1234567890")
                .setProjectId("demo-ax9").setApiKey("local-test-only")
                .setDatabaseUrl("https://demo-ax9-default-rtdb.firebaseio.com").build(),"Lab")
    } else FirebaseApp.initializeApp(app)
    val ready = fb != null
    private val auth by lazy { FirebaseAuth.getInstance(fb!!).also { if(fb.name=="Lab") it.useEmulator("10.0.2.2",9099) } }
    val db by lazy { FirebaseDatabase.getInstance(fb!!).also { if(fb.name=="Lab") it.useEmulator("10.0.2.2",9000) }.reference }
    var me by mutableStateOf("")
    val email get() = if(ready) auth.currentUser?.email.orEmpty() else ""
    var busy by mutableStateOf(false)
    var notice by mutableStateOf("")
    var screen by mutableStateOf("home")
    var tab by mutableIntStateOf(0)
    var restoring by mutableStateOf(ready && auth.currentUser != null)
    var restoreFailed by mutableStateOf(false)
    val drafts=mutableStateMapOf<String,String>()
    var rid by mutableStateOf("")
    var person by mutableStateOf("")
    var foreground = true
    val state = mutableStateMapOf<String,Snap>()
    private val watches = mutableMapOf<String,Pair<Query,ValueEventListener>>()
    private var userScope = CoroutineScope(SupervisorJob()+Dispatchers.Main.immediate)
    val calls = Calls(app,this)
    val cards get() = state["cards"]
    val admin get() = state["admin"]?.value == true
    val room get() = state["r/$rid"]
    fun peer(r:String=rid) = state["r/$r"]?.child("members").keys().firstOrNull { it!=me }.orEmpty()
    fun group(r:String=rid) = state["r/$r"].s("type")=="group"
    fun name(id:String) = cards.s("$id/name").ifBlank { "Explorer" }
    fun title(r:String) = if(group(r)) state["r/$r"].s("title") else name(peer(r))
    fun handle(id:String) = cards.s("$id/handle")
    fun isBlocked(id:String) = state["blocks"].b(id)
    fun option(r:String) = state["options"]?.child(r)
    fun ref(path:String) = db.child(path)
    fun errorText(t:Throwable) = when(t){
        is FirebaseAuthInvalidCredentialsException, is FirebaseAuthInvalidUserException -> "Check your email, username or number and password."
        is FirebaseAuthUserCollisionException -> "That email is registered. Try signing in."
        else -> t.localizedMessage?.take(170) ?: "Something went wrong. Try again."
    }
    fun launch(block:suspend ()->Unit) = userScope.launch {
        try { block() } catch(e:CancellationException){ throw e } catch(e:Exception){notice=errorText(e)}
    }
    init { if(restoring) restore() }

    fun restore(){
        if(busy)return
        val id=auth.uid ?: return logout()
        busy=true
        restoreFailed=false
        launch {
            try {
                withTimeout(15000){connect(id)}
                restoring=false
            } catch(e:Exception){
                if(e is CancellationException && e !is TimeoutCancellationException)throw e
                if(e is FirebaseAuthInvalidUserException || e is SuspendedAccount){
                    logout()
                    notice=errorText(e)
                }else restoreFailed=true
            }finally{busy=false}
        }
    }
    private class SuspendedAccount:IllegalStateException("This account has been disabled.")

    fun rename(value:String, password:String, done:()->Unit) = launch {
        if(busy)return@launch
        val next=cleanHandle(value)
        val uid=me
        val old=handle(uid)
        require(old.isNotEmpty() && old!=next){"Enter a different username."}
        busy=true
        try{
            val user=auth.currentUser ?: error("Sign in again to continue.")
            val mail=user.email ?: error("Verify your email before continuing.")
            user.reauthenticate(EmailAuthProvider.getCredential(mail,password)).await()
            val owner=ref("handles/$next").get().await().value
            require(owner==null || owner==uid){"That username is taken."}
            db.refreshAliases(uid,next,"",mail,password,previousHandle=old)
            done()
            notice="Your username is now @$next"
        }finally{busy=false}
    }
    fun sign(register:Boolean,id:String,password:String,display:String,confirm:String) {
        if(busy)return
        busy=true
        launch {
            try {
                require(id.isNotBlank() && password.isNotEmpty()) { "Enter your sign-in details." }
                val address = if(register) {
                    require(display.isNotBlank() && display.trim().length<=50) { "Enter a name of up to 50 characters." }
                    require(password.length>=8) { "Use at least 8 characters." }
                    require(confirm==password) { "The passwords don’t match." }
                    id.trim()
                } else db.lookupLogin(id,password)
                val user = (if(register) auth.createUserWithEmailAndPassword(address,password)
                            else auth.signInWithEmailAndPassword(address,password)).await().user!!
                connect(user.uid,display)
                val number = ref("private/$me/number").get().await().value as? String ?: ""
                val h = ref("cards/$me/handle").get().await().value as String
                db.refreshAliases(user.uid,h,number,user.email!!,password)
                if(register) notice="Your username is @$h"
            } catch(e:Exception) { if(me.isBlank()) auth.signOut(); throw e } finally { busy=false }
        }
    }
    fun reset(address:String) = launch {
        require('@' in address.trim()) { "Enter the email you registered with." }
        auth.sendPasswordResetEmail(address.trim()).await()
        notice="If that account exists, check your email for a reset link."
    }
    fun updateIdentity(newEmail:String,raw:String,pass:String) = launch {
        val u=auth.currentUser!!
        val num=if(raw.isBlank()) "" else phone(raw)
        val prev=state["private"].s("number")
        u.reauthenticate(EmailAuthProvider.getCredential(u.email!!,pass)).await()
        if(num!=prev) db.refreshAliases(me,handle(me),num,u.email!!,pass,prev)
        if(newEmail.trim()!=u.email){
            u.verifyBeforeUpdateEmail(newEmail.trim()).await()
            notice="Check the new address. After verification, sign in with it once."
        } else notice="Contact details updated"
    }
    private suspend fun connect(id:String,display:String=""){
        if(ref("disabled/$id").get().await().value==true)throw SuspendedAccount()
        if(!ref("cards/$id").get().await().exists()){
            val name = display.trim().ifBlank { "Nova "+id.take(4) }.take(50)
            val h = name.lowercase().filter { it in 'a'..'z' }.take(14).ifEmpty { "nova" }+"_"+id.take(7).lowercase()
            ref("handles/$h").setValue(id).await()
            db.updateChildren(mapOf("cards/$id" to mapOf("name" to name,"handle" to h),
                "privacy/$id" to mapOf("profile" to "Everyone","phone" to "Only me","seen" to "Contacts","status" to "Contacts"))).await()
        }
        me=id
        watch("disabled","disabled/$id"){if(it.value==true){logout();notice="This account has been disabled."}}
        watch("admin","admins/$id")
        listOf("private","privacy","options","requests").forEach{watch(it,"$it/$id")}
        watch("verified","verified")
        watch("blocks","blocks/$id"){syncStories()}
        watch("contacts","contacts/$id"){syncStories()}
        watch("cards","cards"){ snap -> snap.keys().forEach { who ->
            watch("details/$who","details/$who")
        }}
        watch("connected",".info/connected"){if(it.value==true) presence(foreground)}
        watch("inbox","inbox/$id"){snap -> snap.keys().forEach { observeRoom(it) } }
    }
    fun presence(online:Boolean){
        foreground=online
        if(me.isEmpty())return
        val p=ref("presence/$me")
        val away=mapOf("online" to false,"at" to ServerValue.TIMESTAMP)
        if(online) p.onDisconnect().setValue(away).addOnSuccessListener {
            if(foreground && me.isNotBlank()) p.setValue(mapOf("online" to true,"at" to ServerValue.TIMESTAMP))
        } else p.setValue(away)
    }
    fun watch(key:String,path:String,limit:Int=0,change:(Snap)->Unit={}) {
        if(key in watches)return
        val query = if(limit>0) ref(path).limitToLast(limit) else ref(path)
        val listener=object:ValueEventListener{
            override fun onDataChange(snapshot:Snap){
                if(watches[key]?.second!==this)return
                state[key]=snapshot
                change(snapshot)
            }
            override fun onCancelled(error:DatabaseError){ if(watches[key]?.second===this) unwatch(key) }
        }
        watches[key]=query to listener
        query.addValueEventListener(listener)
    }
    fun unwatch(key:String) {
        watches.remove(key)?.let{ it.first.removeEventListener(it.second) }
        state.remove(key)
    }
    private fun syncStories(){
        val audience=state["contacts"].keys().filterNot(::isBlocked).toSet()+me
        watches.keys.filter{it.startsWith("stories/") && it.substringAfter('/') !in audience}.forEach(::unwatch)
        audience.forEach { watch("stories/$it","stories/$it") }
    }
    fun refreshPeople() {
        cards.keys().forEach { id ->
            val path="details/$id"
            unwatch(path);watch(path,path)
            unwatch("stories/$id")
        }
        syncStories()
    }
    private fun observeRoom(r:String) {
        watch("r/$r","rooms/$r"){ room ->
            if(room.s("type")=="dm"){
                watch("call/$r","calls/$r"){ calls.signal(r,it) }
                watch("presence/${peer(r)}","presence/${peer(r)}")
            }
        }
        watch("receipts/$r","receipts/$r")
        watch("last/$r","messages/$r",1){ snap ->
            val old = state["lastKey/$r"]?.key
            val last=snap.children.firstOrNull() ?: return@watch
            state["lastKey/$r"]=last
            if(last.s("author")!=me) {
                receipt(r,last.key!!)
                if(old!=null && old < last.key!! && foreground && !(screen=="chat" && rid==r) && !option(r).b("muted")){
                    notice="${title(r)}  ·  ${last.preview().take(80)}"
                    @Suppress("DEPRECATION")
                    getApplication<Application>().getSystemService(Vibrator::class.java)?.vibrate(VibrationEffect.createOneShot(35,80))
                }
            }
        }
    }
    fun receipt(r:String,key:String) {
        val p=ref("receipts/$r/$me")
        p.child("delivered").setValue(key)
        if(screen=="chat" && rid==r && foreground) p.child("seen").setValue(key)
    }
    fun open(r:String){
        rid=r; screen="chat"
        state["last/$r"]?.children?.firstOrNull()?.key?.let { receipt(r,it) }
    }
    fun direct(who:String) = launch {
        require(who!=me && who.isNotBlank()){"Pick another person."}
        require(!isBlocked(who)){"Unblock this person first."}
        val (a,b)=listOf(me,who).sorted()
        val r="d_${a}_$b"
        if(!ref("rooms/$r").get().await().exists())
            ref("rooms/$r").setValue(mapOf("type" to "dm","a" to a,"b" to b,"members" to mapOf(a to true,b to true),"owner" to me)).await()
        db.updateChildren(mapOf("inbox/$me/$r" to true,"inbox/$who/$r" to true,"options/$me/$r/hidden" to null)).await()
        observeRoom(r); open(r)
    }
    fun makeGroup(title:String,ids:Set<String>)=launch {
        require(title.trim().length in 1..60 && ids.isNotEmpty()) { "Name the group and choose members." }
        val r=ref("rooms").push().key!!
        val members=(ids+me).associateWith { true }
        ref("rooms/$r").setValue(mapOf("owner" to me,"type" to "group","title" to title.trim(),"members" to members)).await()
        db.updateChildren(members.keys.associate { "inbox/$it/$r" to true }).await()
        observeRoom(r); open(r)
    }
    fun findNumber(input:String)=launch {
        val id=runCatching { ref("numbers/${numberKey(input)}").get().await().value as? String }.getOrNull()
        if(id==null || id==me)notice="No discoverable account for that number." else {person=id;screen="person"}
    }
    fun write(path:String,v:Any?)=launch { ref(path).setValue(v).await() }
    fun toggle(path:String,enabled:Boolean) = write(path,if(enabled) true else null)
    fun send(text:String,kind:String="text",body:String?=null,reply:String="") = launch {
        val r=rid; val uid=me
        require(text.length<=3000){"Messages can be up to 3,000 characters."}
        if(text.isBlank() && body==null)return@launch
        val m=ref("messages/$r").push()
        val fields=mutableMapOf<String,Any>("text" to text.trim(),"author" to uid,"at" to ServerValue.TIMESTAMP,"kind" to kind)
        if(reply.isNotBlank())fields["reply"]=reply
        m.setValue(fields).await()
        if(body!=null)try{ref("media/$r/${m.key}").setValue(body).await()}catch(e:Exception){m.removeValue();throw e}
    }
    fun draw(r:String, drawing:Drawing) = launch {
        val uid=me
        val data=withContext(Dispatchers.Default){ drawing.encode() }
        ref("messages/$r").push().setValue(mapOf(
            "kind" to "ink", "author" to uid, "at" to ServerValue.TIMESTAMP,
            "text" to "", "ink" to data
        )).await()
    }
    fun burn(r:String,key:String) = launch {
        db.updateChildren(mapOf("media/$r/$key" to null,"messages/$r/$key" to null,"reactions/$r/$key" to null)).await()
    }
    fun request(id:String,send:Boolean) = launch {
        require(id!=me && id.isNotBlank() && me.isNotBlank())
        val node=ref("requests/$id/$me")
        if(send)node.setValue(ServerValue.TIMESTAMP).await() else node.removeValue().await()
        notice=if(send)"Friend request sent" else "Request canceled"
    }
    fun respond(id:String,accept:Boolean)=launch {
        val changes=mutableMapOf<String,Any?>("requests/$me/$id" to null)
        if(accept){
            changes["contacts/$me/$id"]=true
            changes["contacts/$id/$me"]=true
        }
        db.updateChildren(changes).await()
        if(accept)refreshPeople()
        notice=if(accept)"You and ${name(id)} are now friends." else "Request declined"
    }
    fun unfriend(id:String)=launch{
        db.updateChildren(mapOf("contacts/$me/$id" to null,"contacts/$id/$me" to null)).await()
        notice="Removed from contacts"
    }
    fun logout(){
        presence(false);calls.end()
        userScope.cancel()
        userScope=CoroutineScope(SupervisorJob()+Dispatchers.Main.immediate)
        watches.keys.toList().forEach(::unwatch)
        state.clear();drafts.clear();me="";rid="";person="";screen="home";tab=0
        busy=false;restoring=false;restoreFailed=false;auth.signOut()
    }
    override fun onCleared(){ if(me.isNotBlank())logoutSession() }
    private fun logoutSession(){presence(false);calls.end();userScope.cancel();watches.keys.toList().forEach(::unwatch)}
}
