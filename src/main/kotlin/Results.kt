@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
import androidx.compose.ui.focus.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isCtrlPressed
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

fun chooseFile(saveAs:String?=null,title:String="Base SQLite"):File? {
    val dialog=FileDialog(null as Frame?,if(saveAs==null)title else "Exporter",if(saveAs==null) FileDialog.LOAD else FileDialog.SAVE)
    if(saveAs!=null) dialog.file=saveAs
    dialog.isVisible=true
    val file=dialog.files.firstOrNull()
    dialog.dispose()
    return file
}

@Composable fun ColumnScope.Results(d:Desk) {
    val grid=d.tab.grid
    val tree=d.tab.redis
    val folder=if(tree.grouped) tree.current else null
    if(tree.root!=null) RedisBar(d)
    val data=remember(grid,d.tab.filter,d.tab.sort,d.tab.descending,folder) {
        val filtered=grid.rows.filter { row ->
            (folder==null || folder.accepts(row[0].orEmpty())) &&
                (d.tab.filter.isEmpty() || row.any { it?.contains(d.tab.filter,true)==true })
        }
        val index=d.tab.sort
        if(index<0) { if(folder==null) filtered else filtered.sortedBy { it[0] } } else {
            val numeric=filtered.all { it[index]==null || it[index]?.toBigDecimalOrNull()!=null }
            val sorted=if(numeric) filtered.sortedBy { it[index]?.toBigDecimalOrNull() } else filtered.sortedBy { it[index]?.lowercase() }
            if(d.tab.descending) sorted.asReversed() else sorted
        }
    }
    val clipboard=LocalClipboardManager.current
    var cells by remember(d.tab.scrollKey,d.tab.filter,d.tab.sort,d.tab.descending) { mutableStateOf<Cells?>(null) }
    val all=if(data.isEmpty() || grid.columns.isEmpty()) null else Cells(Cell(0,0),Cell(data.lastIndex,grid.columns.lastIndex))
    fun copy(headers:Boolean) {
        val pick=cells ?: all ?: return
        clipboard.setText(AnnotatedString(pick.text(grid.columns,data,headers)))
        d.notice=if(pick.anchor==pick.end) "Cellule copiée" else "Sélection copiée"
    }
    var menu by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().padding(horizontal=10.dp).height(42.dp),verticalAlignment=Alignment.CenterVertically) {
        glyph(ic.GridView,accent,16);gap();label(if(tree.root!=null)"Clés" else "Lignes",ink,12,bold);gap(4)
        label(data.size.toString(),accent,12,bold,Modifier.background(highlight,round).padding(horizontal=8.dp,vertical=3.dp))
        Spacer(Modifier.weight(1f))
        field(d.tab.filter,"Filtrer les résultats…",Modifier.width(182.dp)) { d.tab.filter=it; d.tab.selected=null;d.tab.vertical=LazyListState() }
        gap()
        action(if(cells==null)"Tout copier" else "Copier",ic.ContentCopy,enabled=all!=null) { copy(false) }
        gap()
        Box {
            action("Exporter",ic.FileDownload,enabled=data.isNotEmpty()) { menu=true }
            DropdownMenu(menu,{menu=false}) {
                listOf("csv","json").forEach { ext ->
                    DropdownMenuItem({
                        menu=false
                        chooseFile("resultats.$ext")?.let { d.export(it,data,ext=="json") }
                    }) { Text("${ext.uppercase()}  ·  ${data.size} lignes") }
                }
            }
        }
    }
    Row(Modifier.fillMaxWidth().weight(1f)) {
        Box(Modifier.weight(1f).fillMaxHeight()) {
            if(grid.columns.isNotEmpty()) key(d.tab.scrollKey) { Table(d,data,cells,all,{ cells=it;d.notice="" },::copy) }
            if(data.isEmpty()) label(when {
                d.busy -> "Chargement…"
                grid.note.isNotEmpty() -> grid.note
                d.item.name.isBlank() && d.tab.query.isBlank() && d.tables.isNotEmpty() -> "Choisissez une table dans la barre latérale ou ouvrez l’éditeur SQL."
                d.tables.isEmpty() -> "Aucune table ou collection"
                else -> "Aucun résultat"
            },muted,14,mod=Modifier.align(Alignment.Center))
        }
        d.tab.selected?.let { row -> Inspector(d,row) }
    }
    Footer(d) {
        glyph(ic.Schedule,muted,15);gap(5);label("${d.tab.time} ms",muted,12)
        gap(16);label("${data.size} lignes  ·  ${grid.columns.size} colonnes",muted,12)
        gap(12);if(grid.cut) label("Résultat partiel",Color(0xffffbe60),12,bold)
        Spacer(Modifier.weight(1f))
        if(d.tab.browsing) {
            Box(Modifier.clickable(d.tab.page>0 && !d.busy) { d.move(-1) }.padding(6.dp)) {
                glyph(ic.ChevronLeft,if(d.tab.page>0)accent else dim,20,"Précédent")
            }
            label("Page ${d.tab.page+1}",ink,12,bold)
            Box(Modifier.clickable(d.tab.next && !d.busy) { d.move(1) }.padding(6.dp)) {
                glyph(ic.ChevronRight,if(d.tab.next)accent else dim,20,"Suivant")
            }
            gap(14)
        }
        label(d.notice.ifEmpty { "Double-clic pour inspecter" },muted,11)
    }
}

@Composable fun Table(d:Desk,data:List<List<String?>>,cells:Cells?,all:Cells?,select:(Cells?)->Unit,copy:(Boolean)->Unit) {
    val focus=remember { FocusRequester() }
    val current by rememberUpdatedState(cells)
    var context by remember { mutableStateOf(false) }
    var lastClick by remember { mutableStateOf<Pair<Cell,Long>?>(null) }
    val x=d.tab.horizontal
    val y=d.tab.vertical
    val g=d.tab.grid
    val widths=remember(g,d.tab.redis.root) {
        g.columns.mapIndexed { i,k ->
            val length=maxOf(k.length+4,g.rows.take(50).maxOfOrNull { it[i]?.length ?: 0 } ?: 0)
            (length*8+32).coerceIn(94,if(i==0 && d.tab.redis.root!=null) 670 else 320)
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val extra=((maxWidth.value-widths.sum()-50)/widths.size).coerceAtLeast(0f)
        val width=(widths.sum()+50+extra*widths.size).dp
        Column(Modifier.horizontalScroll(x).width(width).fillMaxHeight()) {
            Divider(color=line)
            Row(Modifier.fillMaxWidth().background(soft).height(32.dp),verticalAlignment=Alignment.CenterVertically) {
                label("#",muted,12,bold,Modifier.width(50.dp).clickable { focus.requestFocus();select(all) }.padding(start=15.dp))
                g.columns.forEachIndexed { i,k ->
                    Row(Modifier.width((widths[i]+extra).dp).fillMaxHeight().clickable {
                        d.tab.descending=d.tab.sort==i && !d.tab.descending
                        d.tab.sort=i
                        d.tab.vertical=LazyListState()
                    },verticalAlignment=Alignment.CenterVertically) {
                        Divider(Modifier.width(1.dp).fillMaxHeight(),color=line)
                        gap(12)
                        label(k,if(d.tab.sort==i)accent else ink,13,bold,Modifier.widthIn(max=(widths[i]-5).dp))
                        gap(5)
                        if(d.tab.sort==i) glyph(if(d.tab.descending)ic.ArrowDownward else ic.ArrowUpward,accent,14)
                        else label(g.types.getOrNull(i)?.lowercase().orEmpty(),muted,10,mod=Modifier.weight(1f,false))
                    }
                }
            }
            Divider(color=line)
            val controls=Modifier.focusRequester(focus).onPreviewKeyEvent { e ->
                if(e.type!=KeyEventType.KeyDown) return@onPreviewKeyEvent false
                val command=e.isCtrlPressed || e.isMetaPressed
                when {
                    command && e.key==Key.C && cells!=null -> copy(e.isShiftPressed)
                    command && e.key==Key.A -> select(all)
                    e.key==Key.Escape -> {select(null);d.tab.selected=null}
                    e.key==Key.Enter && cells!=null -> d.tab.selected=data[cells.end.row]
                    else -> return@onPreviewKeyEvent false
                }
                true
            }.focusable().pointerInput(data,widths,extra,y) {
                val gutter=50.dp.toPx()
                var edge=gutter
                val edges=widths.map { edge+=(it+extra).dp.toPx();edge }
                var start:Cell?=null
                var inspect:Int?=null
                var dragging=false
                var fullRow=false
                awaitPointerEventScope {
                    while(true) {
                        val event=awaitPointerEvent(PointerEventPass.Initial)
                        val change=event.changes.first()
                        if(event.type==PointerEventType.Release) {
                            inspect?.let { d.tab.selected=data[it] }
                            inspect=null
                            dragging=false
                            continue
                        }
                        val press=event.type==PointerEventType.Press
                        if(!press && !(dragging && change.pressed && event.type==PointerEventType.Move)) continue
                        val pos=change.position
                        val row=y.layoutInfo.visibleItemsInfo.firstOrNull { pos.y>=it.offset && pos.y<it.offset+it.size }?.index ?: continue
                        if(row !in data.indices) continue
                        val col=edges.indexOfFirst { pos.x<it }.let { if(it<0) edges.lastIndex else it }
                        val cell=Cell(row,col)
                        if(press) {
                            focus.requestFocus()
                            val right=event.buttons.isSecondaryPressed
                            fullRow=pos.x<gutter
                            dragging=!right
                            val extend=event.keyboardModifiers.isShiftPressed
                            val anchor=if(extend) current?.anchor ?: cell else cell
                            start=if(fullRow) Cell(anchor.row,0) else anchor
                            if(fullRow) select(Cells(Cell(anchor.row,0),Cell(row,edges.lastIndex)))
                            else if(!right || current?.contains(cell)!=true) select(Cells(anchor,cell))
                            if(right) context=true
                            else {
                                val last=lastClick
                                if(last!=null && last.first==cell && change.uptimeMillis-last.second in 0..400) {
                                    inspect=row;lastClick=null
                                } else {
                                    lastClick=cell to change.uptimeMillis
                                    if(d.tab.selected!=null) d.tab.selected=data[row]
                                }
                            }
                        } else start?.let {
                            if(it!=cell) { inspect=null;lastClick=null }
                            select(Cells(it,if(fullRow)Cell(row,edges.lastIndex) else cell))
                        }
                        change.consume()
                    }
                }
            }
            LazyColumn(modifier=controls,state=y,contentPadding=PaddingValues(bottom=12.dp)) {
                itemsIndexed(data) { i,row ->
                    val on=row===d.tab.selected
                    Row(Modifier.height(28.dp).fillMaxWidth().background(if(on)highlight else canvasColor)
                        ,verticalAlignment=Alignment.CenterVertically) {
                        label((i+1+if(d.tab.browsing)d.tab.page*100 else 0).toString(),muted,11,mod=Modifier.width(50.dp).padding(start=14.dp))
                        row.forEachIndexed { j,v ->
                            val cell=Cell(i,j)
                            val bg=if(cells?.contains(cell)==true) Color(0xff304e70) else Color.Transparent
                            val outline=if(cells?.end==cell) Modifier.border(1.5.dp,accent) else Modifier
                            Box(Modifier.width((widths[j]+extra).dp).fillMaxHeight().background(bg).then(outline).padding(horizontal=10.dp),
                                contentAlignment=Alignment.CenterStart) {
                                val c=when(v) {
                                    "Actif" -> Color(0xff63dbad)
                                    "Inactif" -> muted
                                    "En attente" -> Color(0xffffbe60)
                                    else -> null
                                }
                                if(c!=null) Row(Modifier.background(c.copy(alpha=.1f),RoundedCornerShape(15.dp)).padding(horizontal=8.dp,vertical=4.dp),verticalAlignment=Alignment.CenterVertically) {
                                    Box(Modifier.size(6.dp).background(c,round));gap(5);label(v!!,c,11,bold)
                                } else label(v?:"NULL",if(v==null)dim else ink,13,FontWeight.Normal)
                            }
                        }
                    }
                    Divider(color=line)
                }
            }
        }
        CursorDropdownMenu(expanded=context,onDismissRequest={context=false}) {
            DropdownMenuItem({context=false;copy(false)}) { Text("Copier") }
            DropdownMenuItem({context=false;copy(true)}) { Text("Copier avec les en-têtes") }
            DropdownMenuItem({context=false;select(all)}) { Text("Tout sélectionner") }
            DropdownMenuItem({context=false;cells?.let { d.tab.selected=data[it.end.row] }}) { Text("Inspecter la ligne") }
        }
        VerticalScrollbar(rememberScrollbarAdapter(y),Modifier.align(Alignment.CenterEnd).fillMaxHeight())
        HorizontalScrollbar(rememberScrollbarAdapter(x),Modifier.align(Alignment.BottomCenter).fillMaxWidth())
    }
}

@Composable fun Inspector(d:Desk,row:List<String?>) {
    val clipboard=LocalClipboardManager.current
    Divider(Modifier.fillMaxHeight().width(1.dp),color=line)
    Column(Modifier.width(294.dp).fillMaxHeight().background(soft).padding(16.dp)) {
        Row(verticalAlignment=Alignment.CenterVertically) {
            label("Détail de la ligne",ink,15,bold,Modifier.weight(1f))
            Box(Modifier.clickable { d.tab.selected=null }) { glyph(ic.Close) }
        }
        gap(12)
        SelectionContainer(Modifier.weight(1f)) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                row.forEachIndexed { i,v ->
                    gap(12);label(d.tab.grid.columns[i],muted,12,bold);gap(5)
                    Text(v?:"NULL",fontSize=13.sp,color=ink,fontFamily=mono)
                    gap(10);Divider(color=line)
                }
            }
        }
        gap()
        action("Copier en JSON",ic.ContentCopy) { clipboard.setText(AnnotatedString(d.tab.grid.json(row))); d.notice="Ligne copiée" }
    }
}
