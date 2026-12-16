import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import kotlinx.coroutines.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import kotlin.test.*

class ProfilesTest {
    @get:Rule val ui=createComposeRule()
    @get:Rule val temp=TemporaryFolder()

    @Test fun engineChoiceOnlyForNewConnections() {
        val existing=androidx.compose.runtime.mutableStateOf(true)
        val current=androidx.compose.runtime.mutableStateOf(Engine.PostgreSQL)
        ui.setContent { ConnectionEngine(current.value,existing.value,false) { current.value=it } }
        ui.onNodeWithText("Moteur · PostgreSQL").assertHasNoClickAction()
        Engine.entries.forEach { ui.onNodeWithText(it.name).assertDoesNotExist() }
        ui.runOnIdle { existing.value=false }
        ui.onNodeWithText("Redis").performClick()
        ui.runOnIdle { assertEquals(Engine.Redis,current.value) }
    }

    @Test fun editAndRemove() {
        val file=temp.newFile("example.sqlite").apply { writeText("intact") }
        val original=Profile(name="Exemple",engine=Engine.SQLite,db=file.path)
        original.save(temp.root)
        val scope=CoroutineScope(Dispatchers.Unconfined)
        val d=Desk(scope,temp.root)
        ui.setContent { Sidebar(d) }
        ui.onNodeWithContentDescription("Options de Exemple").performClick()
        ui.onNodeWithText("Modifier la connexion").performClick()
        ui.runOnIdle {
            assertEquals(original,d.form)
            d.saveProfile(original.copy(name="Renommée"))
        }
        ui.waitUntil(5000) { !d.busy }
        assertEquals("Renommée",profiles(temp.root).single().name)
        ui.onNodeWithContentDescription("Options de Renommée").performClick()
        ui.onNodeWithText("Retirer la connexion").performClick()
        ui.onNodeWithText("Annuler").performClick()
        assertTrue(original.file(temp.root).exists())
        ui.runOnIdle { d.overview(Catalog(Database(d.saved.single()),emptyList())) }
        ui.onNodeWithContentDescription("Options de Renommée").performClick()
        ui.onNodeWithText("Retirer la connexion").performClick()
        ui.onNodeWithText("Retirer").performClick()
        ui.waitUntil(5000) { !d.busy }
        assertFalse(d.active)
        assertTrue(profiles(temp.root).isEmpty())
        assertEquals("intact",file.readText())
        scope.cancel()
    }

    @Test fun noDemoOrRemoteAutoconnect() {
        val scope=CoroutineScope(Dispatchers.Unconfined)
        val d=Desk(scope,temp.root)
        d.start()
        assertFalse(d.active)
        assertTrue(d.saved.isEmpty())
        val local=Profile(name="PostgreSQL",db="postgres",host="127.0.0.1",container="db",quickOpen=true,startup=true)
        local.save(temp.root)
        assertEquals(local,profiles(temp.root).single())
        assertFails { local.copy(host="example.org").validate() }
        assertFalse(local.copy(host="example.org").direct)
        assertFails { local.copy(tunnel=Tunnel(enabled=true)).validate() }
        scope.cancel()
    }
}
