package dev.edgardeleonortega.gestionando.i18n

import android.app.Activity
import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.os.LocaleList
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import java.util.Locale

/** [tag] is null to follow the phone. */
enum class AppLanguage(val tag: String?, val nativeName: String) {
    SYSTEM(null, ""),
    SPANISH("es", "Español"),
    ENGLISH("en", "English"),
    GERMAN("de", "Deutsch"),
    FRENCH("fr", "Français"),
    ITALIAN("it", "Italiano"),
    CHINESE("zh-CN", "中文（简体）"),
    JAPANESE("ja", "日本語"),
}

/** In-app language. Wraps the context of each activity, plus the one used by [tr]. */
object AppLocale {
    private const val PREFS = "app_language"
    private const val KEY = "language"

    fun current(context: Context): AppLanguage {
        val name = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)
        return AppLanguage.entries.firstOrNull { it.name == name } ?: AppLanguage.SYSTEM
    }

    fun change(activity: Activity, language: AppLanguage) {
        activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, language.name).commit()
        L10n.init(activity.applicationContext)
        activity.recreate()
    }

    fun wrap(base: Context): Context {
        val language = current(base)
        val locale = language.tag?.let(Locale::forLanguageTag) ?: systemLocale()
        // also affects dates and sorting
        Locale.setDefault(locale)
        if (language == AppLanguage.SYSTEM) return base
        val config = Configuration(base.resources.configuration)
        config.setLocales(LocaleList(locale))
        return base.createConfigurationContext(config)
    }

    fun systemLocale(): Locale = Resources.getSystem().configuration.locales[0] ?: Locale.getDefault()
}

/** For strings built outside a screen (errors, notifications). */
object L10n {
    @Volatile
    private var context: Context? = null

    fun init(appContext: Context) {
        context = AppLocale.wrap(appContext.applicationContext ?: appContext)
    }

    internal val resources: Resources
        get() = checkNotNull(context) { "L10n.init() was not called" }.resources

    /** Unit tests replace this, they don't have Android resources. */
    internal var getText: (id: Int, args: Array<out Any>) -> String = { id, args -> resources.getString(id, *args) }
}

/** getString() for code without a context. */
fun tr(@StringRes id: Int, vararg args: Any): String = L10n.getText(id, args)

fun trPlural(@PluralsRes id: Int, count: Int, vararg args: Any): String =
    if (args.isEmpty()) L10n.resources.getQuantityString(id, count, count)
    else L10n.resources.getQuantityString(id, count, *args)
