package dev.edgardeleonortega.gestionando

import android.app.Application
import android.content.res.Configuration
import dev.edgardeleonortega.gestionando.i18n.L10n
import dev.edgardeleonortega.gestionando.ui.theme.UiFontPrefs
import dev.edgardeleonortega.gestionando.work.OperationService

class GestionandoApp : Application() {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        L10n.init(this)
        UiFontPrefs.init(this)
        container = AppContainer(this)
        OperationService.watch(this, container)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        // Follow the phone language if the user changes it while the app is in "system" mode.
        L10n.init(this)
    }
}
