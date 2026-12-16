@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.material.icons.automirrored.filled.ViewSidebar
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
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

@Composable fun Workspace(d:Desk) {
    var width by remember { mutableStateOf(280f) }
    val density=LocalDensity.current.density
    BoxWithConstraints(Modifier.fillMaxSize().background(canvasColor)) {
        val max=(maxWidth.value-630).coerceIn(250f,720f)
        Row(Modifier.fillMaxSize()) {
            if(d.navigator) {
                Sidebar(d,width.coerceAtMost(max).toInt())
                Box(Modifier.fillMaxHeight().width(5.dp).background(line)
                    .pointerHoverIcon(PointerIcon(Cursor.getPredefinedCursor(Cursor.E_RESIZE_CURSOR)))
                    .pointerInput(max,density) {
                        detectHorizontalDragGestures { change,dx ->
                            change.consume()
                            width=(width.coerceAtMost(max)+dx/density).coerceIn(230f,max)
                        }
                    })
            }
            Column(Modifier.weight(1f)) {
                Tabs(d)
                if(d.busy) LinearProgressIndicator(Modifier.fillMaxWidth().height(2.dp)) else Divider(color=line)
                if(d.error.isNotEmpty() && d.form==null) ErrorBox(d)
                if(!d.active) {
                    Box(Modifier.fillMaxSize(),contentAlignment=Alignment.Center) {
                        Column(horizontalAlignment=Alignment.CenterHorizontally) {
                            glyph(ic.AccountTree,accent,31);gap(15)
                            label(d.notice.ifBlank { "Aucun onglet ouvert" },ink,18,bold);gap()
                            label("Ouvrez une base ou une table depuis le navigateur.",muted)
                            gap(16)
                            action("Nouvelle connexion",ic.Add,enabled=!d.busy) { d.error="";d.form=Profile() }
                        }
                    }
                } else key(d.tab) {
                    Bar(d)
                    if(d.tab.overview) Overview(d)
                    else if(d.tab.structure) Structure(d)
                    else {
                        if(d.tab.editor) Editor(d)
                        Results(d)
                    }
                }
            }
        }
    }
}

@Composable fun Tabs(d:Desk) {
    val state=rememberLazyListState()
    val index=d.tabs.indexOf(d.tab)
    var list by remember { mutableStateOf(false) }
    LaunchedEffect(d.tab,index) {
        if(index>=0) {
            val info=state.layoutInfo
            val cell=info.visibleItemsInfo.firstOrNull { it.index==index }
            if(cell==null || cell.offset<0 || cell.offset+cell.size>info.viewportEndOffset) state.scrollToItem(index)
        }
    }
    Row(Modifier.fillMaxWidth().height(28.dp).background(panel),verticalAlignment=Alignment.CenterVertically) {
        Tool(Icons.AutoMirrored.Filled.ViewSidebar,"Navigateur  ·  ⌘ / Ctrl+B") { d.navigator=!d.navigator }
        Tool(Icons.AutoMirrored.Filled.ArrowBack,"Précédent  ·  Alt+←",d.canBack && !d.busy) { d.navigate(true) }
        Tool(Icons.AutoMirrored.Filled.ArrowForward,"Suivant  ·  Alt+→",d.canForward && !d.busy) { d.navigate(false) }
        Divider(Modifier.width(1.dp).fillMaxHeight(),color=line)
        LazyRow(Modifier.weight(1f),state=state) {
            items(d.tabs,key={it}) { t ->
                val selected=t===d.tab
                val menu=contextActions(!d.busy) {
                    option("Fermer l’onglet") { d.close(t) }
                    option("Fermer les autres onglets",d.tabs.size>1) {
                        d.focus(t)
                        d.tabs.toList().filter { it!==t }.forEach { d.close(it) }
                    }
                    copyName(d,t.title)
                }
                TooltipArea(tooltip={ Hint(listOf(t.catalog.profile.name,t.catalog.title,t.item.toString()).filter { it.isNotBlank() }.joinToString("  /  ")) }) {
                    Column(menu.width(IntrinsicSize.Max).fillMaxHeight().background(if(selected)canvasColor else panel)
                        .clickable(!d.busy) { d.focus(t) }) {
                        Box(Modifier.fillMaxWidth().height(2.dp).background(if(selected)accent else Color.Transparent))
                        Row(Modifier.height(26.dp),verticalAlignment=Alignment.CenterVertically) {
                            gap(10)
                            glyph(when { t.overview -> ic.Storage;t.number!=0 -> ic.Code;t.item.view -> ic.Visibility;else -> ic.TableChart },
                                if(t.overview)mint else accent,16)
                            gap(7)
                            label(t.title,if(selected)ink else muted,12,if(selected)bold else FontWeight.Normal,Modifier.widthIn(max=195.dp))
                            gap(6)
                            IconButton({d.close(t)},Modifier.size(24.dp),enabled=!d.busy) { glyph(ic.Close,muted,14,"Fermer "+t.title) }
                            Divider(Modifier.width(1.dp).fillMaxHeight(),color=line)
                        }
                    }
                }
            }
        }
        if(d.active && d.current.sql) Tool(ic.Add,"Nouvel éditeur SQL  ·  ⌘ / Ctrl+T",!d.busy,mint) { d.newSql() }
        Box {
            Tool(ic.ExpandMore,"Onglets ouverts",d.active && !d.busy) { list=true }
            DropdownMenu(list,{list=false},Modifier.heightIn(max=400.dp)) {
                d.tabs.forEach { t ->
                    DropdownMenuItem({list=false;d.focus(t)}) { label(t.title+"   ·   "+t.catalog.title,if(d.tab===t)accent else ink) }
                }
            }
        }
    }
}

@Composable fun Bar(d:Desk) {
    val t=d.tab
    val cat=t.catalog
    val sql=d.current.sql
    Row(Modifier.fillMaxWidth().height(30.dp).padding(horizontal=10.dp),verticalAlignment=Alignment.CenterVertically) {
        glyph(ic.Dns,muted,16);gap(6)
        Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()),verticalAlignment=Alignment.CenterVertically) {
            label(d.current.name,muted,12,mod=Modifier.clickable {
                d.navigator=true
                d.servers[d.current.id]?.expanded=true
                cat.expanded=true
                cat.collapsed.clear()
                d.search=""
            })
            gap(5);glyph(ic.ChevronRight,dim,14);gap(5)
            label(cat.title,if(t.overview)ink else accent,12,bold,Modifier.clickable { d.overview(cat) })
            if(t.item.schema!=null) {
                gap(5);glyph(ic.ChevronRight,dim,14);gap(5);label(t.item.schema,muted,12)
            }
        }
        gap(8)
        if(!t.overview && t.number==0) {
            action("Données",ic.GridOn,!t.structure && !t.editor,!d.busy) {
                t.structure=false;t.editor=false
                if(t.scrollKey==0 && t.query==t.item.query(d.current)) d.reload()
            }
            gap(4)
            if(sql) {
                action("Structure",ic.ViewColumn,t.structure,!d.busy) { d.describe(cat,t.item) }
                gap(4)
            }
            action(if(sql)"SQL" else "Requête",ic.Code,t.editor && !t.structure,!d.busy) { t.editor=true;t.structure=false }
        } else if(t.overview && sql) {
            action("Nouvel éditeur SQL",ic.Code,false,!d.busy) { d.newSql() }
        }
    }
    Divider(color=line)
}

@Composable fun Footer(d:Desk,content:@Composable RowScope.()->Unit) {
    val t=d.tab
    val canRefresh=t.overview || t.structure || t.browsing ||
        (!d.current.sql && t.query.isNotBlank() && t.query==t.executedQuery)
    val title=when {
        t.overview -> "Actualiser le catalogue"
        t.structure -> "Actualiser la structure"
        !canRefresh -> "Exécutez la requête pour actualiser les résultats"
        else -> "Recharger les données"
    }
    Divider(color=line)
    Row(Modifier.fillMaxWidth().height(26.dp).background(soft).padding(horizontal=8.dp),
        verticalAlignment=Alignment.CenterVertically) {
        Tool(ic.Refresh,title,canRefresh && !d.busy) {
            when {
                t.overview -> d.refresh()
                t.structure -> d.describe(t.catalog,t.item,refresh=true)
                t.browsing -> d.move(0)
                else -> d.run()
            }
        }
        gap(8)
        content()
    }
}

@Composable fun ColumnScope.Overview(d:Desk) {
    val t=d.tab
    val all=d.tables.filter { d.system || !it.system }
    val matches=all.filter { it.toString().contains(t.filter,true) }
    val objects=when(t.sort) {
        1 -> matches.sortedBy { it.schema }
        2 -> matches.sortedBy { it.kind(d.current.engine) }
        else -> matches.sortedBy { it.name.lowercase() }
    }.let { if(t.descending) it.asReversed() else it }
    Row(Modifier.fillMaxWidth().height(32.dp).background(soft).padding(horizontal=12.dp),verticalAlignment=Alignment.CenterVertically) {
        glyph(ic.AccountTree,mint,16);gap()
        label("Objets",ink,12,bold);gap(6);label(objects.size.toString(),muted,12)
        Spacer(Modifier.weight(1f))
        field(t.filter,"Filtrer cette base…",Modifier.width(220.dp)) { t.filter=it }
    }
    Row(Modifier.fillMaxWidth().height(25.dp).background(steel)) {
        listOf("Nom","Schéma","Type").forEachIndexed { i,name ->
            Row(Modifier.weight(if(i==0)2f else 1f).fillMaxHeight().clickable {
                t.descending=t.sort==i && !t.descending
                t.sort=i
            },verticalAlignment=Alignment.CenterVertically) {
                gap(12);label(name,ink,12,bold)
                if(t.sort==i) glyph(if(t.descending)ic.ArrowDownward else ic.ArrowUpward,accent,14)
            }
        }
    }
    Box(Modifier.fillMaxWidth().weight(1f)) {
        LazyColumn(state=t.vertical) {
            itemsIndexed(objects,key={ _,obj -> obj }) { i,obj ->
                HoverRow(relationActions(d,t.catalog,obj).fillMaxWidth().height(22.dp).background(if(i%2==0)canvasColor else stripe),
                    enabled=!d.busy,click={d.open(obj)}) {
                    Row(Modifier.weight(2f),verticalAlignment=Alignment.CenterVertically) {
                        gap(12)
                        glyph(if(obj.view)ic.Visibility else if(d.current.sql)ic.TableChart else ic.DataObject,if(obj.view)mint else accent,16)
                        gap(6);label(obj.name,ink,12)
                    }
                    label(obj.schema?:"—",muted,12,mod=Modifier.weight(1f).padding(start=12.dp))
                    label(obj.kind(d.current.engine).removeSuffix("s"),muted,12,mod=Modifier.weight(1f).padding(start=12.dp))
                }
            }
        }
        if(objects.isEmpty()) label("Aucun objet",muted,mod=Modifier.align(Alignment.Center))
        VerticalScrollbar(rememberScrollbarAdapter(t.vertical),Modifier.align(Alignment.CenterEnd).fillMaxHeight())
    }
    Footer(d) {
        glyph(ic.CheckCircle,mint,14);gap(6)
        label(d.current.engine.name+"   ·   "+if(d.current.engine==Engine.SQLite)t.catalog.title else d.current.host+":"+d.current.port,muted,12)
        Spacer(Modifier.weight(1f))
        label(d.notice.ifBlank { "Un clic ouvre un onglet" },muted,11);gap(13)
    }
}

@Composable fun ColumnScope.Structure(d:Desk) {
    val grid=d.tab.catalog.metadata[d.item] ?: return
    val state=rememberLazyListState()
    Box(Modifier.fillMaxWidth().weight(1f)) {
        LazyColumn(state=state) {
            itemsIndexed(listOf(grid.columns)+grid.rows) { i,row ->
                Row(Modifier.fillMaxWidth().height(22.dp).background(if(i==0)steel else if(i%2==0)stripe else canvasColor),
                    verticalAlignment=Alignment.CenterVertically) {
                    row.forEachIndexed { j,v ->
                        val mod=Modifier.then(contextActions {
                            copyName(d,v.orEmpty(),"Copier la valeur")
                            copyName(d,row.first().orEmpty(),"Copier le nom")
                        }).weight(listOf(3f,1.8f,0.8f,1.1f,2f)[j]).padding(start=10.dp)
                        OverflowLabel(v?:"—",if(i==0)ink else if(j==1)accent else if(v=="PK")folderColor else ink,
                            12,if(i==0)bold else FontWeight.Normal,mod)
                    }
                }
            }
        }
        VerticalScrollbar(rememberScrollbarAdapter(state),Modifier.align(Alignment.CenterEnd).fillMaxHeight())
    }
    Footer(d) { label("Structure  ·  "+d.item.name,muted,12) }
}
