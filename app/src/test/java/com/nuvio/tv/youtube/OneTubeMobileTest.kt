package com.nuvio.tv.youtube

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.click
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.google.zxing.BinaryBitmap
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import com.nuvio.tv.navigateToMobileTab
import com.nuvio.tv.ui.navigation.Screen
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34], qualifiers = "en-w320dp-h640dp-port")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class OneTubeMobileTest {
    @get:Rule val compose = createComposeRule()

    @Test fun phoneHeaderKeepsTitleAndSignInOutsideTheGearTouchTarget() {
        var settings = 0
        var accounts = 0
        compose.setContent {
            Box(Modifier.width(280.dp)) {
                MobileOneTubeHeader("OneTube", "Sign in", "", false, {}, {}, {}, {},
                    { accounts++ }, { settings++ }, {})
            }
        }
        compose.onNodeWithText("OneTube").performTouchInput { click() }
        compose.onNodeWithText("Sign in").performTouchInput { click() }
        compose.runOnIdle { assertEquals(0, settings); assertEquals(1, accounts) }
        compose.onNodeWithContentDescription("OneTube settings").performTouchInput { click() }
        compose.runOnIdle { assertEquals(1, settings) }
    }

    @Test fun tabOpensTheFeedAfterLeavingOneTubeSettingsForAnotherTab() {
        lateinit var nav: NavHostController
        compose.setContent {
            nav = rememberNavController()
            NavHost(nav, startDestination = Screen.Home.route) {
                listOf(Screen.Home, Screen.YouTube, Screen.Settings, Screen.Library).forEach { screen ->
                    composable(screen.route) {}
                }
            }
        }
        compose.runOnIdle { navigateToMobileTab(nav, Screen.YouTube.route) }
        compose.runOnIdle { nav.navigate(Screen.Settings.route) }
        compose.runOnIdle { navigateToMobileTab(nav, Screen.Library.route) }
        compose.runOnIdle { navigateToMobileTab(nav, Screen.YouTube.route) }
        compose.runOnIdle { assertEquals(Screen.YouTube.route, nav.currentDestination?.route) }
    }

    @Test fun visiblePhoneQrDecodesToTheProviderIssuedLinkAfterLoading() {
        val url = "https://accounts.google.com/device?user_code=ABC-DEF"
        val state = mutableStateOf(YouTubeAccountState(requestingCode = true))
        compose.setContent { Box(Modifier.width(280.dp)) { OneTubeSignInPanel(state.value, {}) } }
        compose.onNodeWithContentDescription("QR code to sign in").assertDoesNotExist()
        compose.runOnIdle { state.value = YouTubeAccountState(code = "ABC DEF", verificationUriComplete = url) }
        val qr = compose.onNodeWithContentDescription("QR code to sign in").assertIsDisplayed()
        val bitmap = qr.captureToImage().asAndroidBitmap()
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        val source = RGBLuminanceSource(bitmap.width, bitmap.height, pixels)
        assertEquals(url, QRCodeReader().decode(BinaryBitmap(HybridBinarizer(source))).text)
        compose.onNodeWithText("ABC DEF").assertIsDisplayed()
    }

    @Test fun codeOnlyResponsesKeepTheProviderUrlAndEncodeTheCode() {
        val challenge = YouTubeAccountState(code = "AB CD+EF", url = "https://example.test/device?lang=en")
        assertEquals("https://example.test/device?lang=en&user_code=AB-CD%2BEF", challenge.activateLink)
    }
}
