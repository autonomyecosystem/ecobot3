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
    @Test fun disconnectedControlsStayDisabledAndTabsWork() {
        compose.onNodeWithText("Il robot ha già il firmware ECOBOT?").assertIsDisplayed()
        compose.onNodeWithText("Sì, vai alla guida").performClick()
        compose.onNodeWithText("ECOBOT / CONTROL").assertIsDisplayed()
        compose.onNodeWithText("STOP").assertIsNotEnabled()
        compose.onNodeWithTag("drive-pad").assertIsDisplayed().assertIsNotEnabled()
        compose.onNodeWithTag("turret-pad").assertIsDisplayed().assertIsNotEnabled()
        compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.ScrollBy)).assertCountEquals(0)
        compose.onNodeWithText("Centra torretta").assertIsDisplayed().assertIsNotEnabled()
        listOf("Cannone","Sirena","Luci","Infrarossi").forEach { compose.onNodeWithText(it).assertIsDisplayed().assertIsNotEnabled() }
        compose.onNodeWithContentDescription("Connessione Wi-Fi").performClick()
        compose.onNodeWithText("Rete Wi-Fi del robot").assertExists()
        compose.onNodeWithText("Torna ai comandi").performClick()
        compose.onNodeWithText("Sistema").performClick()
        compose.onNodeWithText("Aggiorna firmware").performScrollTo().assertIsNotEnabled()
    }
    @Test fun installationRequiresExplicitBoardAndUsbDevice() {
        compose.onNodeWithText("No, installa via USB").performScrollTo().performClick()
        compose.onNodeWithText("Installa sul robot").assertIsDisplayed()
        compose.onNodeWithText("Installa firmware").performScrollTo().assertIsNotEnabled()
        compose.onNodeWithText("D1 mini · MX1919H").performScrollTo().performClick()
        compose.onNodeWithText("Installa firmware").performScrollTo().assertIsNotEnabled()
        compose.onNodeWithText("Torna alla scelta iniziale").performScrollTo().performClick()
        compose.onNodeWithText("Sì, vai alla guida").assertIsDisplayed()
    }
    @Test fun combinedControlsAlsoFitLandscapeWithoutScrolling() {
        compose.onNodeWithText("Sì, vai alla guida").performClick()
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
