package dev.edgardeleonortega.gestionando

import dev.edgardeleonortega.gestionando.i18n.L10n
import org.junit.rules.ExternalResource

/** Error messages need Android resources, so tests get the resource id instead. */
class FakeStrings : ExternalResource() {
    private val original = L10n.getText

    override fun before() {
        L10n.getText = { id, _ -> "string:$id" }
    }

    override fun after() {
        L10n.getText = original
    }
}
