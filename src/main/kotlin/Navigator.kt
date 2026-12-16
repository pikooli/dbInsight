@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.platform.LocalDensity
import java.awt.Cursor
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
import androidx.compose.ui.draw.drawBehind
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

val folderColor=Color(0xffe6b365)
val panel=Color(0xff252931)
val stripe=Color(0xff242931)
val steel=Color(0xff343b46)
val lavender=Color(0xffc7a6fa)

@Composable fun Tool(image:ImageVector,description:String,enabled:Boolean=true,tint:Color=muted,run:()->Unit) {
    TooltipArea(tooltip={ Hint(description) }) {
        IconButton(run,Modifier.size(24.dp),enabled=enabled) { glyph(image,if(enabled)tint else dim,16,description) }
    }
}

@Composable fun Hint(text:String) {
    Surface(shape=round,color=steel,elevation=5.dp) { label(text,ink,12,mod=Modifier.padding(7.dp)) }
}

@Composable fun HoverRow(modifier:Modifier=Modifier,active:Boolean=false,enabled:Boolean=true,
                         click:()->Unit,content:@Composable RowScope.()->Unit) {
    val source=remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    // clickable already emits hover interactions. Only invalidate drawing on hover.
    Row(modifier.drawBehind {
        if(active) drawRect(highlight) else if(hovered) drawRect(steel)
    }.clickable(source,null,enabled=enabled,onClick=click),
        verticalAlignment=Alignment.CenterVertically,content=content)
}

@Composable fun OverflowLabel(value:String,color:Color,size:Int,weight:FontWeight,modifier:Modifier) {
    var clipped by remember(value) { mutableStateOf(false) }
    Box(modifier) {
        Text(value,color=color,fontSize=size.sp,fontWeight=weight,maxLines=1,overflow=TextOverflow.Ellipsis,
            onTextLayout={ clipped=it.hasVisualOverflow })
        if(clipped) TooltipArea(tooltip={ Hint(value) },delayMillis=500,modifier=Modifier.matchParentSize()) {
            Spacer(Modifier.fillMaxSize())
        }
    }
}

@Composable fun Branch(d:Desk,name:String,depth:Int,image:ImageVector,tint:Color,enabled:Boolean,
                       active:Boolean=false,expanded:Boolean?=null,detail:String="",toggle:(()->Unit)?=null,
                       suffix:(@Composable ()->Unit)?=null,menu:Modifier?=null,click:()->Unit) {
    val actions=menu ?: contextActions(enabled) {
        option(if(expanded==null)"Ouvrir" else if(expanded)"Replier" else "Déplier",run=toggle ?: click)
        copyName(d,name)
    }
    HoverRow(actions.fillMaxWidth().height(if(depth==0)25.dp else 21.dp),active,enabled,click) {
        gap(4+depth*12)
        if(expanded!=null) {
            Box(Modifier.size(20.dp).then(if(toggle==null)Modifier else Modifier.clickable(enabled=enabled,onClick=toggle)),
                contentAlignment=Alignment.Center) { glyph(if(expanded)ic.ExpandMore else ic.ChevronRight,muted,16) }
        } else gap(20)
        glyph(image,tint,14);gap(5)
        Row(Modifier.weight(1f),verticalAlignment=Alignment.CenterVertically) {
            OverflowLabel(name,if(active)Color.White else ink,12,if(depth==0)bold else FontWeight.Normal,Modifier.weight(1f,false))
            if(detail.isNotEmpty()) { gap(7);label(detail,if(active)ink else muted,11,mod=Modifier.widthIn(max=76.dp)) }
        }
        suffix?.invoke()
        gap(8)
    }
}

@Composable fun Navigator(d:Desk,width:Int) {
    val state=rememberLazyListState()
    val search=d.search.trim()
    val finding=search.isNotBlank()
    LaunchedEffect(search) { state.scrollToItem(0) }
    Column(Modifier.width(width.dp).fillMaxHeight().background(panel)) {
        Row(Modifier.fillMaxWidth().height(28.dp).background(soft).padding(horizontal=9.dp),verticalAlignment=Alignment.CenterVertically) {
            glyph(ic.AccountTree,accent,16);gap(7);label("Navigateur",ink,12,bold,Modifier.weight(1f))
            Tool(ic.Add,"Nouvelle connexion",!d.busy,mint) { d.error="";d.form=Profile() }
            Tool(ic.Refresh,"Actualiser le catalogue",d.active && !d.busy) { d.refresh() }
            Tool(ic.UnfoldLess,"Tout replier",!d.busy) { d.search="";d.servers.values.forEach { it.expanded=false } }
            Tool(if(d.system)ic.Visibility else ic.VisibilityOff,"Schémas système",tint=if(d.system)accent else muted) { d.system=!d.system }
        }
        Divider(color=line)
        Box(Modifier.padding(7.dp)) { field(d.search,"Filtrer les objets chargés…",Modifier.fillMaxWidth()) { d.search=it } }
        if(d.saved.isEmpty()) Box(Modifier.padding(12.dp)) { action("Nouvelle connexion",ic.Add) { d.form=Profile() } }
        Box(Modifier.weight(1f)) {
            LazyColumn(state=state) {
                for(p in d.saved) {
                    val server=d.servers[p.id]
                    val connected=server!=null
                    val open=server!=null && (server.expanded || finding)
                    item(key=p.id,contentType="connection") {
                        Branch(d,p.name,0,if(p.engine==Engine.Redis)ic.Layers else ic.Dns,
                            if(p.engine==Engine.Redis) Color(0xfffa827c) else accent,!d.busy,
                            expanded=open,detail=when {p.engine==Engine.SQLite -> "SQLite";p.tunnel.enabled -> "SSH";else -> p.port},
                            menu=contextActions(!d.busy) {
                                ProfileOptions(d,p,close)
                                copyName(d,p.name)
                            },
                            suffix={
                                if(connected) Box(Modifier.size(6.dp).background(mint,round))
                                gap(3);ProfileMenu(d,p)
                            }) {
                            if(server!=null) {
                                server.expanded=!server.expanded
                                if(server.expanded && d.tabs.none { it.catalog.profile.id==p.id })
                                    server.catalogs[p.db]?.let { d.overview(it) }
                            }
                            else if(p.direct) d.connect(Database(p)) else { d.error="";d.form=p }
                        }
                    }
                    if(!open) continue
                    for(dbName in server.names) {
                        val catalog=server.catalogs[dbName]
                        val title=catalog?.title ?: dbName
                        val match=title.contains(search,true) || p.name.contains(search,true)
                        val expanded=catalog!=null && (catalog.expanded || finding)
                        val objects=catalog?.items.orEmpty().filter {
                            (d.system || !it.system) && (match || it.toString().contains(search,true))
                        }
                        val keys=if(p.engine==Engine.Redis) d.tabs.firstOrNull {
                            it.catalog===catalog && it.redis.root!=null
                        } else null
                        if(finding && !match && objects.isEmpty() && keys==null) continue
                        // Keep Compose state attached to each node when branches move or collapse.
                        val dbKey=p.id to dbName
                        item(key=dbKey,contentType="database") {
                            val toggle:()->Unit={
                                if(catalog==null) d.expand(server,dbName)
                                else catalog.expanded=!catalog.expanded
                            }
                            Branch(d,title,1,ic.Storage,if(catalog==null)muted else mint,!d.busy,
                                active=catalog===d.tab.catalog && d.tab.overview,expanded=expanded,toggle=toggle,
                                menu=contextActions(!d.busy) {
                                    option("Ouvrir la base") { d.expand(server,dbName) }
                                    option(if(expanded)"Replier" else "Déplier",run=toggle)
                                    if(catalog!=null) option("Actualiser le catalogue") { d.refresh(catalog) }
                                    copyName(d,title)
                                }) {
                                if(catalog==null) d.expand(server,dbName)
                                else { catalog.expanded=true;d.overview(catalog) }
                            }
                        }
                        if(!expanded) continue
                        if(keys!=null) {
                            redisBranches(d,keys,if(match) "" else search)
                            continue
                        }
                        if(objects.isEmpty()) item(key=dbKey to null,contentType="empty") { label("Aucun objet",dim,12,mod=Modifier.padding(start=56.dp,top=4.dp,bottom=4.dp)) }
                        for((schema,relations) in objects.groupBy { it.schema }) {
                            val depth=if(schema==null) 2 else 3
                            if(schema!=null) {
                                val key=schema to ""
                                val show=when {
                                    finding -> true
                                    key in catalog.collapsed -> catalog.collapsed[key]!=true
                                    else -> !relations.first().system
                                }
                                item(key=dbKey to key,contentType="schema") {
                                    Branch(d,schema,2,ic.AccountTree,lavender,!d.busy,expanded=show) { catalog.collapsed[key]=show }
                                }
                                if(!show) continue
                            }
                            val groups=relations.groupBy { it.kind(p.engine) }.toSortedMap()
                            for((group,objectsInGroup) in groups) {
                                val groupKey=schema to group
                                val show=finding || catalog.collapsed[groupKey]!=true
                                val redis=p.engine==Engine.Redis
                                if(!redis) item(key=dbKey to groupKey,contentType="group") {
                                    Branch(d,group,depth,if(show)ic.FolderOpen else ic.Folder,folderColor,!d.busy,
                                        expanded=show,detail=objectsInGroup.size.toString()) { catalog.collapsed[groupKey]=show }
                                }
                                if(!show) continue
                                items(objectsInGroup,key={ dbKey to it },contentType={ "relation" }) { obj ->
                                    val columns=catalog.columnsOpen[obj]==true
                                    Branch(d,obj.name,if(redis)depth else depth+1,when {
                                        redis -> ic.Key
                                        obj.view -> ic.Visibility
                                        p.sql -> ic.TableChart
                                        else -> ic.DataObject
                                    },if(obj.view)lavender else accent,!d.busy,
                                        active=d.tab.catalog===catalog && d.item==obj,
                                        menu=relationActions(d,catalog,obj),
                                        expanded=if(p.sql)columns else null,
                                        toggle={
                                            if(columns) catalog.columnsOpen[obj]=false
                                            else d.describe(catalog,obj,true)
                                        }) { d.open(obj,catalog) }
                                    if(columns) catalog.metadata[obj]?.rows?.forEach { col ->
                                        val pk=col[2]=="PK"
                                        Branch(d,col[0].orEmpty(),depth+2,if(pk)ic.Key else ic.ViewColumn,
                                            if(pk)folderColor else muted,!d.busy,detail=col[1].orEmpty()) { d.showStructure(obj,catalog) }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            VerticalScrollbar(rememberScrollbarAdapter(state),Modifier.align(Alignment.CenterEnd).fillMaxHeight())
        }
        Divider(color=line)
        HoverRow(Modifier.fillMaxWidth().height(26.dp),enabled=d.active && !d.busy,click={d.past=true}) {
            gap(12);glyph(ic.History,muted,16);gap();label("Historique",muted,12)
            gap();label(d.history.size.toString(),dim,11)
        }
    }
}

