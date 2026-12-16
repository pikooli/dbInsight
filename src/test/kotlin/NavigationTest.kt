import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.foundation.layout.*
import androidx.compose.material.*
import androidx.compose.ui.Modifier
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
