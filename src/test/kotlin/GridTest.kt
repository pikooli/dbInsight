@file:Suppress("DEPRECATION")
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.ClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.foundation.layout.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class GridTest {
    @get:Rule val ui=createComposeRule()
    @Test fun selectAndCopy() {
        val d=Desk(CoroutineScope(Dispatchers.Unconfined))
        d.tab.grid=Grid(listOf("nom","ville"),listOf(listOf("Alice","Paris"),listOf("Lina","Lille")))
        val clip=object:ClipboardManager {
            var value=AnnotatedString("")
            override fun setText(annotatedString:AnnotatedString) { value=annotatedString }
            override fun getText()=value
        }
        ui.setContent {
            CompositionLocalProvider(LocalClipboardManager provides clip) {
                Column(Modifier.size(860.dp,500.dp)) { Results(d) }
            }
        }
        ui.onNodeWithText("Alice").performMouseInput { click() }
        ui.onNodeWithText("Copier").assertExists()
        val table=ui.onNode(isFocused())
        table.performKeyInput { keyDown(Key.MetaLeft);pressKey(Key.C);keyUp(Key.MetaLeft) }
        ui.runOnIdle { assertEquals("Cellule copiée",d.notice) }
        assertEquals("Alice",clip.value.text)
        table.performMouseInput {
            moveTo(Offset(width*0.25f,15f));press()
            moveTo(Offset(width*0.8f,42f));release()
        }
        table.performKeyInput { keyDown(Key.MetaLeft);pressKey(Key.C);keyUp(Key.MetaLeft) }
        ui.runOnIdle { assertEquals("Sélection copiée",d.notice) }
        assertEquals("Alice\tParis\nLina\tLille",clip.value.text)
        table.performKeyInput {
            keyDown(Key.CtrlLeft);keyDown(Key.ShiftLeft);pressKey(Key.C)
            keyUp(Key.ShiftLeft);keyUp(Key.CtrlLeft)
        }
        ui.runOnIdle { assertEquals("nom\tville\nAlice\tParis\nLina\tLille",clip.value.text) }
    }
}
