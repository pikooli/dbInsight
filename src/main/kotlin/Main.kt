import androidx.compose.runtime.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.*
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.input.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.*
import androidx.compose.ui.platform.LocalClipboardManager
import java.awt.FileDialog
import java.awt.Frame
import java.io.File

val ink=Color(0xffe0e5ec)
val muted=Color(0xffa3afbf)
val line=Color(0xff3a404a)
val soft=Color(0xff292e36)
val accent=Color(0xff75b9ff)
val highlight=Color(0xff294766)
val mint=Color(0xff53d5a5)
val dim=Color(0xff788599)
val canvasColor=Color(0xff20242b)
val round=RoundedCornerShape(4.dp)
val bold=FontWeight.SemiBold
val mono=FontFamily.Monospace
val ic=Icons.Default

@Composable fun label(s:String,color:Color=ink,size:Int=13,weight:FontWeight=FontWeight.Normal,mod:Modifier=Modifier,family:FontFamily?=null) {
    Text(s,mod,color,size.sp,fontWeight=weight,fontFamily=family,maxLines=1,overflow=TextOverflow.Ellipsis)
}
@Composable fun gap(n:Int=8)=Spacer(Modifier.size(n.dp))
@Composable fun glyph(icon:ImageVector,c:Color=muted,n:Int=17,hint:String?=null)=Icon(icon,hint,Modifier.size(n.dp),tint=c)
@Composable fun action(s:String,icon:ImageVector,primary:Boolean=false,enabled:Boolean=true,click:()->Unit) {
    val c=if(!enabled) dim else if(primary) canvasColor else ink
    Row(Modifier.height(29.dp).clip(round).background(if(primary && enabled)accent else canvasColor)
        .border(1.dp,if(primary && enabled)accent else line,round).clickable(enabled=enabled,onClick=click)
        .padding(horizontal=11.dp),verticalAlignment=Alignment.CenterVertically) {
        glyph(icon,c,17,s)
        if(s.isNotEmpty()) { gap(6); label(s,c,12,bold) }
    }
}

@Composable fun field(value:String,hint:String,mod:Modifier=Modifier,secret:Boolean=false,change:(String)->Unit) {
    val c=ink
    BasicTextField(value,change,mod.height(30.dp).clip(round).background(canvasColor)
        .border(1.dp,line,round).padding(horizontal=10.dp),
        textStyle=TextStyle(color=c,fontSize=13.sp),singleLine=true,cursorBrush=SolidColor(accent),
        visualTransformation=if(secret) PasswordVisualTransformation() else VisualTransformation.None,
        decorationBox={ inner ->
            Row(verticalAlignment=Alignment.CenterVertically) {
                if(hint.startsWith("Rechercher") || hint.startsWith("Filtrer")) { glyph(ic.Search,muted);gap() }
                Box(Modifier.weight(1f)) {
                    if(value.isEmpty()) label(hint,muted,12)
                    inner()
                }
                if(value.isNotEmpty()) Box(Modifier.clickable { change("") }) { glyph(ic.Close,muted,14) }
            }
        })
}

fun main()=application {
    val scope=rememberCoroutineScope()
    val d=remember { Desk(scope) }
    val state=rememberWindowState(width=1360.dp,height=850.dp)
    Window(onCloseRequest=::exitApplication,title="dbInsight 1.3.7",state=state,
        onPreviewKeyEvent={ e ->
            if(e.type==KeyEventType.KeyDown && d.form==null && d.removing==null && !d.confirm && !d.past) {
                when {
                    !d.tab.editor && e.isAltPressed && e.key==Key.DirectionLeft && d.canBack -> { d.navigate(true);true }
                    !d.tab.editor && e.isAltPressed && e.key==Key.DirectionRight && d.canForward -> { d.navigate(false);true }
                    !(e.isMetaPressed || e.isCtrlPressed) -> false
                    e.key==Key.Tab && d.active -> { d.cycle(e.isShiftPressed);true }
                    e.key==Key.Enter && d.active && !d.tab.overview && !d.tab.structure -> { d.run();true }
                    e.key==Key.W && d.active -> { d.close(d.tab);true }
                    e.key==Key.T && d.active && d.current.sql -> { d.newSql();true }
                    e.key==Key.B -> { d.navigator=!d.navigator;true }
                    else -> false
                }
            } else false
        }) {
        window.minimumSize=java.awt.Dimension(980,650)
        MaterialTheme(colors=darkColors(primary=accent,surface=soft,onSurface=ink,background=canvasColor,onBackground=ink)) {
            LaunchedEffect(Unit) { d.start() }
            Workspace(d)
            d.form?.let { ConnectionForm(d,it) }
            if(d.confirm) AlertDialog(onDismissRequest={d.confirm=false},
                title={Text("Exécuter sur ${d.current.name} / ${d.tab.catalog.title} ?")},
                text={Column {
                    Text("Les modifications SQL seront validées immédiatement.")
                    gap()
                    SelectionContainer { Text(d.tab.query,Modifier.heightIn(max=230.dp).verticalScroll(rememberScrollState()),fontFamily=mono) }
                }},
                confirmButton={ TextButton({d.confirm=false;d.submit()}) { Text("Exécuter") } },
                dismissButton={TextButton({d.confirm=false}) { Text("Annuler") }})
        }
    }
}

@Composable fun ErrorBox(d:Desk) {
    Row(Modifier.fillMaxWidth().background(Color(0xff472d32)).padding(12.dp)) {
        SelectionContainer(Modifier.weight(1f).heightIn(max=100.dp).verticalScroll(rememberScrollState())) {
            Text(d.error,color=Color(0xffffacaf),fontSize=13.sp)
        }
        Box(Modifier.clickable { d.error="" }) { glyph(ic.Close) }
    }
}

@Composable fun Sidebar(d:Desk,width:Int=330) {
    Navigator(d,width)
    d.removing?.let { profile ->
        AlertDialog(onDismissRequest={d.removing=null},
            title={Text("Retirer la connexion ?")},
            text={Text("Le profil « ${profile.name} » sera retiré de cet appareil. La base et ses données resteront intactes."+
                    if(profile.id in d.servers)" Les onglets de cette connexion seront fermés." else "")},
            dismissButton={TextButton({d.removing=null}) { Text("Annuler") }},
            confirmButton={TextButton({d.removeProfile(profile)},enabled=!d.busy) {
                Text("Retirer",color=Color(0xffff9397))
            }})
    }
    if(d.past) AlertDialog(onDismissRequest={d.past=false},title={Text("Historique de la session")},text={
        LazyColumn(Modifier.width(480.dp).heightIn(max=380.dp)) {
            if(d.history.isEmpty()) item { Text("Les requêtes exécutées apparaîtront ici.") }
            items(d.history) { (t,q) ->
                Column(Modifier.fillMaxWidth().clickable { d.past=false;d.openHistory(t,q) }.padding(10.dp)) {
                    label(t.toString(),accent,12,bold);label(q,family=mono)
                }
            }
        }
    },confirmButton={TextButton({d.past=false}) { Text("Fermer") }})
}

val syntax=VisualTransformation { value ->
    val range=Regex("""(?i)\b(select|from|as|join|order|by|group|desc|asc|and|or|where|limit|offset|on|count|sum|insert|delete|update|scan|get)\b|'[^']*'|\b\d+\b""")
    TransformedText(buildAnnotatedString {
        append(value)
        range.findAll(value.text).forEach {
            addStyle(SpanStyle(if(it.value.first().isLetter())accent else Color(0xff70deba),fontWeight=bold),it.range.first,it.range.last+1)
        }
    },OffsetMapping.Identity)
}

@Composable fun Editor(d:Desk) {
    Column(Modifier.fillMaxWidth().background(soft).padding(horizontal=12.dp,vertical=8.dp)) {
        Row(verticalAlignment=Alignment.CenterVertically) {
            Text(when(d.current.engine) {
                Engine.MongoDB -> "Filtre MongoDB · JSON"
                Engine.Redis -> "SCAN motif  ·  GET / TTL / TYPE / HSCAN / SSCAN / LRANGE / ZRANGE clé"
                else -> "SQL  ·  ${d.current.engine}"
            },Modifier.weight(1f),color=muted,fontSize=12.sp,lineHeight=15.sp,fontWeight=bold)
            gap(8)
            label("Ctrl / ⌘ + Entrée",muted,11)
            gap(10)
            action("Exécuter",ic.PlayArrow,true,!d.busy && d.tab.query.isNotBlank()) { d.run() }
        }
        gap(10)
        BasicTextField(d.tab.query,{ d.tab.query=it; d.tab.browsing=false },Modifier.fillMaxWidth().height(92.dp).clip(round).background(canvasColor)
            .border(1.dp,line,round).padding(12.dp),readOnly=d.busy,visualTransformation=syntax,
            textStyle=TextStyle(color=ink,fontFamily=mono,fontSize=14.sp,lineHeight=21.sp),cursorBrush=SolidColor(accent))
    }
    Divider(color=line)
}

@Composable fun ProfileMenu(d:Desk,p:Profile) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        IconButton({expanded=true},Modifier.size(25.dp),enabled=!d.busy) {
            glyph(ic.MoreHoriz,muted,17,"Options de ${p.name}")
        }
        DropdownMenu(expanded,{expanded=false}) {
            DropdownMenuItem({
                expanded=false
                d.error=""
                d.form=p
            }) {
                glyph(ic.Edit);gap()
                label("Modifier la connexion")
            }
            if(p.id in d.servers) DropdownMenuItem({
                expanded=false
                d.disconnect(p.id)
            }) { glyph(ic.LinkOff);gap();label("Déconnecter") }
            DropdownMenuItem({
                expanded=false
                d.removing=p
            }) {
                val red=Color(0xffff9397)
                glyph(ic.DeleteOutline,red);gap()
                label("Retirer la connexion",red)
            }
        }
    }
}
