package com.workoutrec

import android.app.Application
import android.graphics.Insets
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager.LayoutParams
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.navigation.compose.rememberNavController
import com.workoutrec.nav.TabScaffold
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class EdgeToEdgeTest {
    @Suppress("DEPRECATION") // Check the manifest's adjustResize flag.
    @Test
    fun activityDrawsIntoCutoutsAndReceivesKeyboardInsets() {
        // Inspect the window before starting Compose or opening the user's account.
        Robolectric.buildActivity(MainActivity::class.java).create().use { controller ->
            val window = controller.get().window.attributes
            assertEquals(LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS, window.layoutInDisplayCutoutMode)
            assertEquals(LayoutParams.SOFT_INPUT_ADJUST_RESIZE, window.softInputMode and LayoutParams.SOFT_INPUT_MASK_ADJUST)
        }
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class KeyboardInsetsTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun fullHeightEditorClearsTheKeyboardWithoutAddingNavigationBarHeightTwice() {
        lateinit var view: View
        compose.setContent {
            view = LocalView.current
            // Logging and the past workout editor have a screen Scaffold but no tab bar.
            TabScaffold(rememberNavController()) { modifier ->
                Scaffold(modifier) { padding ->
                    Box(Modifier.padding(padding).fillMaxSize().testTag("editor"))
                }
            }
        }
        fun bottom(ime: Int): Float {
            compose.runOnIdle {
                view.dispatchApplyWindowInsets(
                    WindowInsets.Builder()
                        .setInsets(WindowInsets.Type.navigationBars(), Insets.of(0, 0, 0, 60))
                        .setInsets(WindowInsets.Type.ime(), Insets.of(0, 0, 0, ime))
                        .build(),
                )
            }
            return compose.onNodeWithTag("editor").fetchSemanticsNode().boundsInRoot.bottom
        }
        val closed = bottom(0)
        assertEquals(closed - (300 - 60), bottom(300), 1f)
        assertEquals(closed, bottom(0), 1f)
    }
}
