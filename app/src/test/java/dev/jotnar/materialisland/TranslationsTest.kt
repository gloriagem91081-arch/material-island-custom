package dev.jotnar.materialisland

import dev.jotnar.materialisland.i18n.Es
import dev.jotnar.materialisland.i18n.PtBr
import org.junit.Assert.assertEquals
import org.junit.Test

class TranslationsTest {
    /** Lo que se añade a un idioma hay que añadirlo al otro. */
    @Test fun sameTextsInBothLanguages() {
        assertEquals(emptySet<String>(), Es.exact.keys - PtBr.exact.keys)
        assertEquals(emptySet<String>(), PtBr.exact.keys - Es.exact.keys)
        assertEquals(Es.templates.map { it.first }.toSet(), PtBr.templates.map { it.first }.toSet())
    }
}
