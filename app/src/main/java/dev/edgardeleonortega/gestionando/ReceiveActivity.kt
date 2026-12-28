package dev.edgardeleonortega.gestionando

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import dev.edgardeleonortega.gestionando.i18n.AppLocale
import dev.edgardeleonortega.gestionando.ui.receive.ReceiveScreen
import dev.edgardeleonortega.gestionando.ui.theme.GestionandoTheme

/**
 * "Share" from another app: choose a folder and save the files there. It stays open until they're
 * saved, because Android only lets us read them while this screen exists.
 */
class ReceiveActivity : ComponentActivity() {

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLocale.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            GestionandoTheme { ReceiveScreen(intent, onClose = ::finish) }
        }
    }
}
