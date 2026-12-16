import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.material.*
import androidx.compose.ui.graphics.asSkiaBitmap
import kotlinx.coroutines.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlin.test.*

class RedisFoldersTest {
    @get:Rule val ui=createComposeRule()
    @get:Rule val temp=TemporaryFolder()

    private val keys=listOf("notion:relation:a","notion:relation:b","notion:slug:c","tasks-data-watch:7:job","solo")
    private fun scan(values:List<String>)=Grid(listOf("clé","type","TTL (s)"),values.map { listOf(it,"string","-1") })

    @Test fun grouping() {
        val root=KeyFolder.build(keys+listOf("notional:x","notion::y","notion:slug:",":missing"),':')
        val notion=root.folders.single { it.name=="notion" }
        assertEquals(5,notion.count)
        assertFalse(notion.accepts("notional:x"))
        assertFalse(notion.accepts("notion"))
        assertEquals(2,notion.folders.single { it.name=="relation" }.count)
        assertTrue(KeyFolder.build((1..80).map { "task:id-$it:status" },':').folders.single().folders.isEmpty())
        val folders=RedisFolders()
        folders.update("SCAN *",scan(keys))
        folders.choose(listOf(folders.root!!.folders.first()))
        folders.update("SCAN *",scan(keys.drop(1)))
        assertEquals(2,folders.current!!.count)
        folders.update("SCAN *",scan(listOf("x:y")))
        assertTrue(folders.trail.isEmpty())
        folders.delimiter('/')
        assertTrue(folders.root!!.folders.isEmpty())
        folders.update("GET k",Grid(listOf("valeur"),listOf(listOf("a:b"))))
        assertNull(folders.root)
    }

    @OptIn(ExperimentalTestApi::class)
    @Test fun browseAndSwitch() {
        val scope=CoroutineScope(Dispatchers.Unconfined)
        val p=Profile(name="Redis local",engine=Engine.Redis,db="0")
        p.save(temp.root)
        val d=Desk(scope,temp.root)
        val cat=Catalog(Database(p),listOf(Item("Clés")))
        d.servers[p.id]=Server(cat.db,listOf("0")).apply { catalogs["0"]=cat }
        val sheet=Sheet(cat,cat.items.first())
        sheet.grid=scan(keys)
        sheet.query="SCAN *"
        sheet.executedQuery=sheet.query
        sheet.redis.update(sheet.query,sheet.grid)
        d.tabs.add(sheet)
        d.focus(sheet)
        ui.setContent { MaterialTheme(colors=darkColors(primary=accent,surface=soft,onSurface=ink)) { Workspace(d) } }
        fun bounds(title:String)=ui.onNodeWithText(title).fetchSemanticsNode().boundsInRoot
        fun refresh()=ui.onNodeWithContentDescription("Recharger les données").fetchSemanticsNode().boundsInRoot
        val footer=refresh()
        val gridTop=bounds("Tout copier").top
        assertTrue(footer.top>gridTop)
        ui.onNodeWithText("notion").performMouseInput { rightClick() }
        ui.onNodeWithText("Copier le préfixe").assertExists()
        ui.onNodeWithText("Afficher les clés").performClick()
        ui.onAllNodesWithText("relation")[0].performClick()
        ui.onNodeWithText("notion:relation:a").assertExists()
        ui.onNodeWithText("notion:slug:c").assertDoesNotExist()
        ui.onNodeWithText("Liste").performClick()
        assertEquals(gridTop,bounds("Tout copier").top)
        ui.onNodeWithText("solo").assertExists()
        assertFalse(RedisView.read(File(temp.root,p.id+".redis-view")).grouped)
        ui.onNodeWithText("Dossiers").performClick()
        ui.onNodeWithText("solo").assertDoesNotExist()
        assertEquals("notion:relation:",sheet.redis.current?.path)
        ui.onNodeWithText("Toutes les clés").performClick()
        ui.onNodeWithText("solo").assertExists()
        val before=bounds("Requête")
        val dataButton=bounds("Données")
        ui.onNodeWithText("Requête").performClick()
        assertEquals(before,bounds("Requête"))
        assertEquals(dataButton,bounds("Données"))
        assertEquals(footer,refresh())
        assertTrue(bounds("Exécuter").top>=before.bottom)
        ui.onNodeWithText("Exécuter").assertIsEnabled()
        if(System.getenv("DBINSIGHT_PREVIEW")=="1") {
            val bitmap=ui.onRoot().captureToImage().asSkiaBitmap()
            File("build/redis-editor.png").writeBytes(org.jetbrains.skia.Image.makeFromBitmap(bitmap).encodeToData()!!.bytes)
        }
        ui.runOnIdle { sheet.query="" }
        ui.onNodeWithText("Exécuter").assertIsNotEnabled()
        ui.onNodeWithText("Données").performClick()
        ui.onNodeWithText("Exécuter").assertDoesNotExist()
        assertEquals(before,bounds("Requête"))
        scope.cancel()
    }
}
