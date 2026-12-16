import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.foundation.layout.*
import androidx.compose.material.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.sql.DriverManager
import kotlin.test.*

class NavigationTest {
    @get:Rule val ui=createComposeRule()
    @get:Rule val temp=TemporaryFolder()
    @OptIn(ExperimentalTestApi::class)
    @Test fun hoverAndClickRows() {
        var clicks=0
        ui.setContent {
            Column {
                for(name in listOf("clients","transactions")) {
                    HoverRow(Modifier.width(240.dp).height(32.dp),click={ clicks++ }) { label(name) }
                }
            }
        }
        val row=ui.onNodeWithText("clients")
        fun background()=row.captureToImage().toPixelMap().let { it[it.width-5,it.height/2] }
        row.performMouseInput { moveTo(center) }
        assertEquals(steel,background())
        row.performMouseInput { moveTo(center+Offset(0f,height.toFloat())) }
        assertNotEquals(steel,background())
        row.performMouseInput { click() }
        ui.runOnIdle { assertEquals(1,clicks) }
    }

    @Test fun toggleSystemSchemas() {
        val scope=CoroutineScope(Dispatchers.Unconfined)
        val p=Profile(name="PostgreSQL local",engine=Engine.PostgreSQL,db="postgres")
        p.save(temp.root)
        val d=Desk(scope,temp.root)
        val objects=List(4) { Item("sql_$it","information_schema") } +
            List(65) { Item("view_$it","information_schema",true) } +
            List(140) { Item("table_$it","pg_catalog") } +
            List(18) { Item("table_$it","public") }
        val cat=Catalog(Database(p),objects)
        d.servers[p.id]=Server(cat.db,listOf(p.db)).apply { catalogs[p.db]=cat }
        d.overview(cat)
        ui.setContent { Navigator(d,350) }
        repeat(3) {
            ui.onNodeWithContentDescription("Schémas système").performClick()
            ui.onNodeWithText("information_schema").performClick()
            ui.onNodeWithText("sql_0").assertExists()
            ui.onNodeWithText("information_schema").performClick()
            ui.onNodeWithText("sql_0").assertDoesNotExist()
            ui.onNodeWithText("pg_catalog").performClick()
            ui.onNodeWithText("pg_catalog").performClick()
            ui.onNodeWithContentDescription("Schémas système").performClick()
            ui.onNodeWithText("information_schema").assertDoesNotExist()
            ui.onNodeWithText("public").assertExists()
        }
        scope.cancel()
    }

    @Test fun rapidNavigationWhileLoading() {
        val scope=CoroutineScope(Dispatchers.Unconfined)
        val p=Profile(name="Serveur",db="test")
        p.save(temp.root)
        val d=Desk(scope,temp.root)
        val objects=List(12) { Item("clients_$it","public") }
        val catalog=Catalog(Database(p),objects)
        d.servers[p.id]=Server(catalog.db,listOf(p.db)).apply { catalogs[p.db]=catalog }
        d.overview(catalog)
        val overview=d.tab
        ui.setContent { Workspace(d) }
        repeat(4) {
            ui.runOnIdle {
                d.newSql()
                d.tab.grid=Grid(listOf("nom","ville"),listOf(listOf("Alice","Paris")))
                d.tab.selected=d.tab.grid.rows.first()
                d.search="clients_1"
            }
            ui.onNodeWithText("Détail de la ligne").assertExists()
            val draft=d.tab
            val gate=CompletableDeferred<Unit>()
            ui.runOnIdle {
                d.work { gate.await() }
                d.close(draft)
                d.disconnect(p.id)
                d.focus(overview)
                d.cycle(false)
                d.navigate(true)
                assertSame(draft,d.tab)
                gate.complete(Unit)
            }
            ui.runOnIdle {
                d.search=""
                d.close(draft)
                d.focus(draft)
                assertSame(overview,d.tab)
            }
            ui.onNodeWithText("Objets").assertExists()
        }
        ui.runOnIdle { d.disconnect(p.id) }
        ui.onNodeWithText("Aucun onglet ouvert").assertExists()
        scope.cancel()
    }

    @Test fun tabsAndCatalog() {
        val scope=CoroutineScope(Dispatchers.Unconfined)
        val file=temp.newFile("atelier.sqlite")
        DriverManager.getConnection("jdbc:sqlite:$file").use { seed(it) }
        val p=Profile(name="Atelier local",engine=Engine.SQLite,db=file.path)
        p.save(temp.root)
        val d=Desk(scope,temp.root)
        d.connect(Database(p))
        ui.waitUntil(5000) { !d.busy }
        assertTrue(d.tab.overview,d.error)
        ui.setContent { MaterialTheme(colors=darkColors(primary=accent,surface=soft,onSurface=ink)) {
            Box(Modifier.size(1280.dp,800.dp)) { Workspace(d) }
        } }
        ui.onNodeWithText("Tables").performClick()
        ui.onAllNodesWithText("clients").assertCountEquals(1)
        ui.onNodeWithText("Tables").performClick()
        ui.onAllNodesWithText("clients")[0].performClick()
        ui.waitUntil(5000) { !d.busy }
        val first=d.tab
        assertEquals(100,first.grid.rows.size,d.error)
        ui.onNodeWithText("Structure").performClick()
        ui.waitUntil(5000) { !d.busy }
        ui.onNodeWithText("PK").assertExists()
        ui.onNodeWithText("Données").performClick()
        ui.onNodeWithContentDescription("Suivant").performClick()
        ui.waitUntil(5000) { !d.busy }
        ui.runOnIdle { first.filter="Lyon" }
        ui.onNodeWithText("produits").performClick()
        ui.waitUntil(5000) { !d.busy }
        assertEquals("produits",d.item.name)
        assertEquals(3,d.tabs.size)
        ui.runOnIdle { d.newSql("select 42") }
        val draft=d.tab
        ui.onAllNodesWithText("clients")[0].performClick()
        ui.waitUntil(5000) { !d.busy }
        assertSame(first,d.tab)
        assertEquals(1,d.tab.page)
        assertEquals("Lyon",d.tab.filter)
        assertEquals(4,d.tabs.size)
        ui.runOnIdle { d.navigate(true) }
        assertSame(draft,d.tab)
        ui.runOnIdle { d.navigate(false) }
        assertSame(first,d.tab)
        ui.runOnIdle { d.focus(draft) }
        assertEquals("select 42",d.tab.query)
        ui.onNodeWithContentDescription("Fermer SQL 1").performClick()
        ui.runOnIdle { assertEquals(3,d.tabs.size); d.disconnect(p.id) }
        assertFalse(d.active)
        scope.cancel()
    }

    @Test fun sameTableNameAcrossDatabases() {
        val scope=CoroutineScope(Dispatchers.Unconfined)
        val d=Desk(scope,temp.root)
        val p=Profile(name="test",engine=Engine.SQLite)
        val catalogs=listOf("alpha","beta").map { name ->
            val file=temp.newFile("$name.sqlite")
            DriverManager.getConnection("jdbc:sqlite:$file").use { c ->
                c.createStatement().use { stmt -> stmt.execute("CREATE VIEW names AS SELECT '$name' AS name") }
            }
            val driver=Database(p.copy(db=file.path))
            Catalog(driver,driver.catalog())
        }
        for(cat in catalogs) {
            d.open(cat.items.single(),cat)
            ui.waitUntil(5000) { !d.busy }
            assertEquals(cat.title.substringBefore("."),d.tab.grid.rows.single().single())
        }
        d.navigate(true)
        assertSame(catalogs.first(),d.tab.catalog)
        assertEquals("alpha",d.tab.grid.rows.single().single())
        scope.cancel()
    }
}
