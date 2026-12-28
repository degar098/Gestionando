package dev.edgardeleonortega.gestionando

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import dev.edgardeleonortega.gestionando.i18n.AppLocale
import dev.edgardeleonortega.gestionando.ui.main.AppRoot
import dev.edgardeleonortega.gestionando.ui.main.StartupAnimation
import dev.edgardeleonortega.gestionando.ui.theme.GestionandoTheme

class MainActivity : ComponentActivity() {

    /** Launch animation still playing. */
    private var showIntro by mutableStateOf(false)

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLocale.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        // The system launch screen is only the app's background color (no white flash), and the
        // animated icon takes over from the first frame.
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Only on a fresh start from the launcher icon: not when rotating or from the progress
        // notification.
        showIntro = savedInstanceState == null && intent?.action == Intent.ACTION_MAIN
        setContent {
            GestionandoTheme {
                // The app loads underneath while the animation plays.
                Box {
                    AppRoot()
                    if (showIntro) StartupAnimation(onFinished = { showIntro = false })
                }
            }
        }
    }
}
