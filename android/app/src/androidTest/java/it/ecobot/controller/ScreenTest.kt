package it.ecobot.controller

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.semantics.SemanticsActions
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import org.junit.Rule
import org.junit.Test

class ScreenTest {
    @get:Rule val compose=createAndroidComposeRule<MainActivity>()
    private fun openControls() {
        compose.onNodeWithText("Sì, è pronto").performClick()
        compose.onNodeWithText("Nome della rete del robot").assertExists()
        compose.onNodeWithContentDescription("Torna ai comandi").performClick()
    }
    @Test fun disconnectedControlsStayDisabledAndTabsWork() {
        compose.onNodeWithContentDescription("Il robot ha già il firmware ECOBOT?").assertIsDisplayed()
        openControls()
        compose.onNodeWithContentDescription("Connessione Wi-Fi").assertIsDisplayed()
        compose.onNodeWithText("STOP").assertIsNotEnabled()
        compose.onNodeWithTag("drive-pad").assertIsDisplayed().assertIsNotEnabled()
        compose.onNodeWithTag("turret-pad").assertIsDisplayed().assertIsNotEnabled()
        compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.ScrollBy)).assertCountEquals(0)
        compose.onNodeWithText("Centra torretta").assertIsDisplayed().assertIsNotEnabled()
        listOf("Cannone","Sirena","Luci","Infrarossi").forEach { compose.onNodeWithText(it).assertIsDisplayed().assertIsNotEnabled() }
        compose.onNodeWithContentDescription("Connessione Wi-Fi").performClick()
        compose.onNodeWithText("Nome della rete del robot").assertExists()
        compose.onNodeWithContentDescription("Torna ai comandi").performClick()
        compose.onNodeWithText("Parametri").performClick()
        compose.onNodeWithText("Salva nel robot").performScrollTo().assertIsNotEnabled()
        compose.onNodeWithText("Robot").performClick()
        compose.onNodeWithText("Aggiorna firmware").performScrollTo().assertIsNotEnabled()
    }
    @Test fun installationRequiresExplicitBoardAndUsbDevice() {
        compose.onNodeWithText("No, prima installazione").performScrollTo().performClick()
        compose.onNodeWithContentDescription("Installa sul robot").assertIsDisplayed()
        compose.onNodeWithText("Installa firmware").performScrollTo().assertIsNotEnabled()
        compose.onNodeWithText("D1 mini · MX1919H").performScrollTo().performClick()
        compose.onNodeWithText("Installa firmware").performScrollTo().assertIsNotEnabled()
        compose.onNodeWithText("Torna alla scelta iniziale").performScrollTo().performClick()
        compose.onNodeWithText("Sì, è pronto").assertIsDisplayed()
    }
    @Test fun combinedControlsAlsoFitLandscapeWithoutScrolling() {
        openControls()
        compose.activity.requestedOrientation=ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        compose.waitUntil(10_000) { compose.activity.resources.configuration.orientation==Configuration.ORIENTATION_LANDSCAPE }
        compose.onNodeWithTag("drive-pad").assertIsDisplayed()
        compose.onNodeWithTag("turret-pad").assertIsDisplayed()
        compose.onNodeWithText("Centra torretta").assertIsDisplayed()
        listOf("Cannone","Sirena","Luci","Infrarossi","STOP").forEach { compose.onNodeWithText(it).assertIsDisplayed() }
        compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.ScrollBy)).assertCountEquals(0)
        compose.activity.requestedOrientation=ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
    }
}
