import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import kotlinx.coroutines.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.sql.DriverManager
import kotlin.test.*

@OptIn(ExperimentalTestApi::class)
class ContextActionsTest {
    @get:Rule val ui=createComposeRule()
    @get:Rule val temp=TemporaryFolder()
    private val scope=CoroutineScope(Dispatchers.Unconfined)
    private fun start():Desk {
        val file=temp.newFile("atelier.sqlite")
        DriverManager.getConnection("jdbc:sqlite:$file").use { seed(it) }
        val p=Profile(name="Atelier local",engine=Engine.SQLite,db=file.path)
        p.save(temp.root)
        val d=Desk(scope,temp.root)
        d.connect(Database(p))
        ui.waitUntil(5000) { !d.busy }
        ui.setContent { Workspace(d) }
        return d
    }
    private fun right(text:String) {
        ui.onAllNodesWithText(text)[0].performMouseInput { rightClick() }
    }

    @Test fun connection() {
        val d=start()
        right("Atelier local")
        ui.onNodeWithText("Modifier la connexion").performClick()
        ui.runOnIdle { assertEquals("Atelier local",d.form?.name) }
        scope.cancel()
    }

    @Test fun tableAndTab() {
        val d=start()
        right("clients")
        ui.onNodeWithText("Ouvrir dans l’éditeur SQL").performClick()
        ui.runOnIdle { assertTrue(d.tab.query.contains("clients")) }
        right("SQL 1")
        ui.onNodeWithText("Fermer l’onglet").performClick()
        ui.runOnIdle { assertTrue(d.tab.overview) }
        scope.cancel()
    }

    @Test fun editorAndGrid() {
        val d=start()
        ui.runOnIdle { d.newSql("SELECT 42 AS numero") }
        right("SELECT 42 AS numero")
        ui.onNodeWithText("Tout sélectionner").performClick()
        right("SELECT 42 AS numero")
        ui.onNodeWithText("Couper").assertIsEnabled()
        ui.onAllNodesWithText("Exécuter").assertCountEquals(2).onLast().performClick()
        ui.waitUntil(5000) { !d.busy }
        ui.onNodeWithText("42").assertExists()
        right("numero")
        ui.onNodeWithText("Sélectionner la colonne").performClick()
        right("42")
        ui.onNodeWithText("Inspecter la ligne").performClick()
        ui.onNodeWithText("Détail de la ligne").assertExists()
        scope.cancel()
    }

    @Test fun directSql() {
        val d=start()
        ui.runOnIdle { d.newSql("CREATE TABLE sample (id INTEGER)");d.run() }
        ui.waitUntil(5000) { !d.busy }
        ui.runOnIdle { assertEquals("",d.error);d.newSql("SELECT count(*) FROM sample");d.run() }
        ui.waitUntil(5000) { !d.busy }
        ui.runOnIdle { assertEquals("0",d.tab.grid.rows.single().single()) }
        scope.cancel()
    }
}
