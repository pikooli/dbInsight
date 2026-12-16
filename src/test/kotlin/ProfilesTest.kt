import androidx.compose.ui.test.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.test.junit4.createComposeRule
import kotlinx.coroutines.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import kotlin.test.*

class ProfilesTest {
    @get:Rule val ui=createComposeRule()
    @get:Rule val temp=TemporaryFolder()

    @Test fun connectionActionOrder() {
        val clicks=mutableListOf<Int>()
        val enabled=androidx.compose.runtime.mutableStateOf(true)
        val titles=listOf("Annuler","Tester","Enregistrer","Enregistrer et se connecter")
        ui.setContent {
            Box(Modifier.width(570.dp).background(canvasColor).padding(24.dp)) {
                ConnectionActions(true,enabled.value,{ clicks.add(0) },{ clicks.add(1) },
                    { clicks.add(2) },{ clicks.add(3) })
            }
        }
        val buttons=titles.map { ui.onNodeWithText(it).assertIsDisplayed() }
        val bounds=buttons.map { it.fetchSemanticsNode().boundsInRoot }
        if(System.getenv("DBINSIGHT_PREVIEW")=="1") {
            val bitmap=ui.onRoot().captureToImage().asSkiaBitmap()
            java.io.File("build/connection-actions.png").writeBytes(org.jetbrains.skia.Image.makeFromBitmap(bitmap).encodeToData()!!.bytes)
        }
        bounds.zipWithNext().forEach { (left,right) ->
            assertEquals(left.top,right.top)
            assertEquals(left.bottom,right.bottom)
            assertTrue(right.left-left.right>=10f)
        }
        buttons.forEach { it.performClick() }
        ui.runOnIdle { assertEquals(listOf(0,1,2,3),clicks); enabled.value=false }
        buttons.forEach { it.assertIsNotEnabled() }
    }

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
