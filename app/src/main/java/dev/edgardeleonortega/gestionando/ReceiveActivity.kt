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
 * Target of the "Share" menu. Has to stay open until everything is saved: the read permission
 * for the shared files dies with this activity.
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
