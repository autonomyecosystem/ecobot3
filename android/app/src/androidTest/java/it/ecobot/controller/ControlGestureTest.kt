package it.ecobot.controller

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class ControlGestureTest {
    @get:Rule val compose=createComposeRule()
    @Test fun twoFingersControlDriveAndTurretWithoutScrollingOrStealingTheDrivePointer() {
        val movements=mutableListOf<Pair<Int,Int>>()
        val angles=mutableListOf<Pair<Int,Int>>()
        var releases=0
        compose.setContent {
            MaterialTheme(colorScheme=palette) {
                ControlDeck(RobotState(ready=true,connected=true),{x,y->movements.add(x to y)},
                    {releases++},{pan,tilt->angles.add(pan to tilt)},{},Modifier.fillMaxSize())
            }
        }
        val deck=compose.onNodeWithTag("control-deck")
        val before=deck.fetchSemanticsNode().boundsInRoot
        val drive=compose.onNodeWithTag("drive-pad").fetchSemanticsNode().boundsInRoot.center-before.topLeft
        val turret=compose.onNodeWithTag("turret-pad").fetchSemanticsNode().boundsInRoot.center-before.topLeft
        deck.performTouchInput {
            down(0,drive)
            moveTo(0,drive-Offset(0f,40f))
            down(1,turret)
            moveTo(1,turret+Offset(35f,20f))
            moveTo(0,drive-Offset(0f,55f))
            up(1)
        }
        compose.runOnIdle {
            assertEquals("Releasing the turret must not release the drive finger",0,releases)
            assertTrue(movements.any { it.second>0 })
            assertTrue(angles.any { it.first>90 && it.second>90 })
        }
        deck.performTouchInput { up(0) }
        compose.runOnIdle { assertEquals(1,releases) }
        assertEquals(before,deck.fetchSemanticsNode().boundsInRoot)
        compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.ScrollBy)).assertCountEquals(0)
    }
}
