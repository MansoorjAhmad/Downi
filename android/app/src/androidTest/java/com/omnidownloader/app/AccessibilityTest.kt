package com.omnidownloader.app

import androidx.activity.ComponentActivity
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.omnidownloader.app.ui.components.accessibleTapTarget
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Q7: icon-only controls must expose a 48dp touch target and a label. */
@RunWith(AndroidJUnit4::class)
class AccessibilityTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun iconButtonHas48dpTargetAndLabel() {
        composeTestRule.setContent {
            IconButton(onClick = {}, modifier = Modifier.accessibleTapTarget()) {
                Icon(Icons.Rounded.Close, contentDescription = "Close")
            }
        }

        val node = composeTestRule.onNodeWithContentDescription("Close")
        val bounds = node.fetchSemanticsNode().boundsInRoot
        val minPx = 48f * composeTestRule.activity.resources.displayMetrics.density
        assertTrue(bounds.width >= minPx)
        assertTrue(bounds.height >= minPx)
    }
}
