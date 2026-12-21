// Render the security policy. Run node tools/rules.mjs after edits.
import {writeFileSync} from 'node:fs'
const active = "auth != null && !root.child('disabled').child(auth.uid).exists()"
const self = active + " && auth.uid == $u"
const mod = active + " && root.child('admins').child(auth.uid).val() == true"
const blocked = (a,b) => "!root.child('blocks').child("+a+").child("+b+").exists() && !root.child('blocks').child("+b+").child("+a+").exists()"
const visible = (key,u='$u') => {
  const privacy = "root.child('privacy').child("+u+").child('"+key+"').val()"
  return active+" && (auth.uid == "+u+" || ("+blocked('auth.uid',u)+" && ("+privacy+" == 'Everyone' || ("+privacy+" == 'Contacts' && root.child('contacts').child("+u+").child(auth.uid).val() == true))))"
}
const user = (read,children={}) => ({$u:{'.read':read,'.write':self,...children}})
const val = check => ({'.validate':check})
const str = n => val("newData.isString() && newData.val().length <= "+n)
const flag = val('newData.val() == true')
const stamp = val("newData.isNumber() && newData.val() <= now + 10000 && newData.val() >= now - 60000")
const extra = {$other:val(false)}
const room = "root.child('rooms').child($r)"
const member = u => room+".child('members').child("+u+").val() == true"
const inside = active+" && "+member('auth.uid')
const direct = room+".child('type').val() == 'dm'"
const unblocked = blocked(room+".child('a').val()",room+".child('b').val()")
const canSend = inside+" && (!("+direct+") || ("+unblocked+"))"
const caller = inside+" && "+direct+" && "+unblocked
const publicFlag = {'.read':active,$u:{'.write':mod,...flag}}
const ownerId = "auth.uid == newData.val() && (!data.exists() || data.val() == auth.uid)"
const msg = "root.child('messages').child($r).child($m)"
const rules = {
  '.read':false,'.write':false,
  admins:{$u:{'.read':'auth != null && auth.uid == $u'}},
  disabled:{'.read':mod,$u:{'.read':'auth != null && auth.uid == $u','.write':mod+" && auth.uid != $u && !root.child('admins').child($u).exists()",...flag}},
  verified:publicFlag,
  cards:{'.read':active,$u:{'.write':self,'.validate':"newData.hasChildren(['name','handle']) && newData.parent().parent().child('handles').child(newData.child('handle').val()).val() == auth.uid",name:str(50),handle:val("newData.isString() && newData.val().matches(/^[a-z][a-z0-9_]{2,24}$/)"),...extra}},
  handles:{$h:{'.read':active,'.write':active+" && $h.matches(/^[a-z][a-z0-9_]{2,24}$/) && (("+ownerId+") || (!newData.exists() && data.val() == auth.uid && newData.parent().parent().child('cards').child(auth.uid).child('handle').val() != $h))"}},
  // Only an exact password-derived address is readable. No listing or clear email.
  aliases:{$key:{'.read':"$key.matches(/^[0-9a-f]{64}$/)",'.write':active+" && (!data.exists() || data.child('uid').val() == auth.uid) && (!newData.exists() || newData.child('uid').val() == auth.uid)",'.validate':"newData.hasChildren(['uid','box'])",uid:str(128),box:str(600),...extra}},
  private:user(self,{number:str(18),handleKey:str(64),phoneKey:str(64),...extra}),
  numbers:{$hash:{'.read':active+" && (!data.exists() || ("+visible('phone','data.val()')+"))",'.write':active+" && (("+ownerId+") || (!newData.exists() && data.val() == auth.uid))"}},
  privacy:user(self,{$field:val("newData.val() == 'Everyone' || newData.val() == 'Contacts' || newData.val() == 'Only me'")}),
  requests:{$u:{'.read':self,$v:{
    '.read':active+" && auth.uid == $v",
    '.write':active+" && (($u == auth.uid && !newData.exists()) || ($v == auth.uid && $u != $v && (!newData.exists() || (!data.exists() && root.child('cards').child($u).exists() && root.child('cards').child($v).exists() && !root.child('disabled').child($u).exists() && !root.child('requests').child($v).child($u).exists() && !root.child('contacts').child($v).child($u).exists() && "+blocked('$u','$v')+"))))",
    ...stamp
  }}},
  contacts:{$u:{'.read':self,$v:{'.write':active+" && (auth.uid == $u || (auth.uid == $v && (!newData.exists() || (root.child('requests').child($v).child($u).exists() && "+blocked('$u','$v')+"))))",...flag}}},
  blocks:user(self,{$v:flag}),
  details:user(visible('profile'),{bio:str(200),photo:str(105000),...extra}),
  presence:user(visible('seen'),{online:val('newData.isBoolean()'),at:stamp,...extra}),
  stories:user(visible('status')+" && (auth.uid == $u || !data.exists() || data.child('at').val() > now - 86400000)",{'.validate':"newData.hasChildren(['at','image'])",image:str(360000),at:stamp,...extra}),
  beacons:{$key:{'.read':active+" && data.exists() && data.child('at').val() > now - 90000 && "+blocked('auth.uid',"data.child('uid').val()"),'.write':active+" && ((!data.exists() && newData.child('uid').val() == auth.uid) || (data.child('uid').val() == auth.uid && !newData.exists()))",'.validate':"newData.hasChildren(['at','uid'])",at:stamp,uid:str(128),...extra}},
  options:user(self,{$r:{pinned:flag,muted:flag,hidden:str(64),theme:str(20),...extra}}),
  rooms:{$r:{
    '.read':active+" && (!data.exists() || "+member('auth.uid')+")",
    '.write':active+" && !data.exists() && newData.child('owner').val() == auth.uid && newData.child('members').child(auth.uid).val() == true",
    '.validate':"newData.hasChildren(['type','owner','members']) && ((newData.child('type').val() == 'group' && $r.beginsWith('-') && newData.child('title').exists()) || (newData.child('type').val() == 'dm' && newData.hasChildren(['a','b']) && newData.child('a').val() != newData.child('b').val() && $r == 'd_' + newData.child('a').val() + '_' + newData.child('b').val() && newData.child('members').child(newData.child('a').val()).val() == true && newData.child('members').child(newData.child('b').val()).val() == true))",
    members:{$v:val("newData.val() == true && root.child('cards').child($v).exists() && "+blocked('auth.uid','$v')+" && (newData.parent().parent().child('type').val() == 'group' || newData.parent().parent().child('a').val() == $v || newData.parent().parent().child('b').val() == $v)")},
    type:str(8),title:str(60),a:str(128),b:str(128),owner:str(128),...extra
  }},
  inbox:{$u:{'.read':self,$r:{'.write':canSend+" && "+member('$u')+" && newData.val() == true"}}},
  messages:{$r:{'.read':inside,'$m':{
    '.write':canSend+" && (!data.exists() || data.child('author').val() == auth.uid) && (!newData.exists() || newData.child('author').val() == auth.uid)",
    '.validate':"newData.hasChildren(['author','kind','at','text']) && (newData.child('kind').val() != 'ink' || newData.child('ink').exists()) && ((!data.exists() && newData.child('at').val() >= now - 60000 && newData.child('at').val() <= now + 10000) || (data.exists() && newData.child('at').val() == data.child('at').val() && newData.child('kind').val() == data.child('kind').val()))",
    author:str(128),kind:val("newData.val() == 'text' || newData.val() == 'photo' || newData.val() == 'voice' || newData.val() == 'sketch' || newData.val() == 'ink'"),
    ink:val("newData.parent().child('kind').val() == 'ink' && newData.isString() && newData.val().length <= 48000"),
    text:str(3000),at:val("newData.isNumber()"),reply:str(64),edited:flag,...extra
  }}},
  media:{$r:{$m:{'.read':inside+" && "+msg+".exists()",'.write':canSend+" && "+msg+".child('author').val() == auth.uid",...str(360000)}}},
  reactions:{$r:{'.read':inside,$m:{'.write':canSend+" && !newData.exists() && "+msg+".child('author').val() == auth.uid && !newData.parent().parent().parent().child('messages').child($r).child($m).exists()",$u:{'.write':canSend+" && $u == auth.uid && "+msg+".exists()",...str(12)}}}},
  receipts:{$r:{'.read':inside,$u:{'.write':inside+" && $u == auth.uid",delivered:str(64),seen:str(64),...extra}}},
  typing:{$r:{'.read':inside,$u:{'.write':canSend+" && $u == auth.uid",...stamp}}},
  calls:{$r:{
    '.read':caller,
    '.write':caller+" && (!newData.exists() || (!data.exists() && newData.child('from').val() == auth.uid))",
    '.validate':"newData.hasChildren(['from','id','video','at'])",
    from:str(128),id:str(64),video:val("newData.isBoolean()"),at:stamp,
    offer:{'.write':caller+" && data.parent().child('from').val() == auth.uid",...str(65000)},
    answer:{'.write':caller+" && data.parent().child('from').val() != auth.uid",...str(65000)},
    ice:{$u:{$i:{'.write':caller+" && auth.uid == $u",...str(3000)}}},...extra
  }},
  reports:{'.read':mod,$id:{'.write':mod+" || ("+active+" && !data.exists() && newData.child('from').val() == auth.uid)",'.validate':"newData.hasChildren(['from','target','reason','at'])",from:str(128),target:str(128),reason:str(500),at:stamp,...extra}}
}
writeFileSync(new URL('../database.rules.json', import.meta.url),JSON.stringify({rules},null,2)+'\n')
