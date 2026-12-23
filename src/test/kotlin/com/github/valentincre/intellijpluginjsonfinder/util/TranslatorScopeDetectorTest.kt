package com.github.valentincre.intellijpluginjsonfinder.util

import com.github.valentincre.intellijpluginjsonfinder.util.TranslatorScopeDetector.Binding
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

// Plain JUnit unit tests for TranslatorScopeDetector — no IntelliJ platform dependencies.
class TranslatorScopeDetectorTest {

    private fun bindings(source: String) = TranslatorScopeDetector.findBindings(source).map { it.name to it.prefix }

    // Returns the translator used by the call whose first argument is the [nth] occurrence of `'key'`.
    private fun translatorAt(source: String, literal: String = "'login.button'", nth: Int = 0): Binding? {
        var start = -1
        repeat(nth + 1) { start = source.indexOf(literal, start + 1) }
        require(start > 0) { "Literal $literal not found in: $source" }
        return TranslatorScopeDetector.translatorAt(source, start, TranslatorScopeDetector.findBindings(source))
    }

    // ─── next-intl ───────────────────────────────────────────────────────────

    @Test
    fun `next-intl useTranslations with a namespace`() =
        assertEquals(listOf("t" to "auth"), bindings("""const t = useTranslations('auth')"""))

    @Test
    fun `next-intl nested namespace and alias`() =
        assertEquals(listOf("tLogin" to "auth.login"), bindings("""const tLogin = useTranslations("auth.login");"""))

    @Test
    fun `next-intl without namespace`() =
        assertEquals(listOf("t" to ""), bindings("""const t = useTranslations()"""))

    @Test
    fun `next-intl getTranslations on the server`() {
        assertEquals(listOf("t" to "auth"), bindings("""const t = await getTranslations('auth')"""))
        assertEquals(
            listOf("t" to "auth"),
            bindings("""const t = await getTranslations({ locale, namespace: 'auth' })"""),
        )
    }

    @Test
    fun `next-intl createTranslator`() =
        assertEquals(
            listOf("t" to "auth"),
            bindings("""const t = createTranslator({ locale, messages, namespace: 'auth' })"""),
        )

    // ─── react-i18next / i18next ─────────────────────────────────────────────

    @Test
    fun `react-i18next keyPrefix`() =
        assertEquals(
            listOf("t" to "auth"),
            bindings("""const { t } = useTranslation('common', { keyPrefix: 'auth' })"""),
        )

    @Test
    fun `react-i18next namespace is not a key prefix`() =
        assertEquals(listOf("t" to ""), bindings("""const { t, i18n } = useTranslation('auth')"""))

    @Test
    fun `react-i18next renamed and array destructuring`() {
        assertEquals(
            listOf("tAuth" to "auth"),
            bindings("""const { t: tAuth } = useTranslation(undefined, { keyPrefix: 'auth' })"""),
        )
        assertEquals(listOf("t" to "auth"), bindings("""const [t] = useTranslation('ns', { keyPrefix: 'auth' })"""))
    }

    @Test
    fun `react-i18next destructuring without t is ignored`() =
        assertTrue(bindings("""const { i18n } = useTranslation()""").isEmpty())

    @Test
    fun `i18next getFixedT key prefix`() {
        assertEquals(listOf("t" to "auth"), bindings("""const t = i18next.getFixedT(null, null, 'auth')"""))
        assertEquals(listOf("t" to ""), bindings("""const t = i18n.getFixedT('fr')"""))
    }

    // ─── vue-i18n / Transloco ────────────────────────────────────────────────

    @Test
    fun `vue-i18n useI18n has no prefix`() =
        assertEquals(listOf("t" to ""), bindings("""const { t, locale } = useI18n({ useScope: 'global' })"""))

    @Test
    fun `transloco read`() {
        assertEquals(listOf("t" to "auth"), bindings("""<ng-container *transloco="let t; read: 'auth'">"""))
        assertEquals(listOf("tr" to "auth.login"), bindings("""<div *transloco="let tr; prefix: 'auth.login'">"""))
        assertEquals(listOf("t" to ""), bindings("""<div *transloco="let t">"""))
    }

    @Test
    fun `file without translator`() =
        assertTrue(bindings("""const t = translate('auth'); const x = useState('auth')""").isEmpty())

    // ─── Call resolution ─────────────────────────────────────────────────────

    @Test
    fun `call resolves to its translator`() {
        val translator = translatorAt(
            """
            const t = useTranslations('auth')
            return t('login.button')
            """.trimIndent(),
        )
        assertEquals("auth", translator?.prefix)
    }

    @Test
    fun `next-intl rich helper resolves to its translator`() =
        assertEquals("auth", translatorAt("const t = useTranslations('auth')\nt.rich('login.button', {})")?.prefix)

    @Test
    fun `aliases resolve independently`() {
        val source = """
            const tAuth = useTranslations('auth')
            const tCommon = useTranslations('common')
            tCommon('login.button'); tAuth('login.button')
        """.trimIndent()
        assertEquals("common", translatorAt(source, nth = 0)?.prefix)
        assertEquals("auth", translatorAt(source, nth = 1)?.prefix)
    }

    @Test
    fun `closest declaration above the call wins`() {
        val source = """
            function Login() {
              const t = useTranslations('auth')
              return t('login.button')
            }
            function Footer() {
              const t = useTranslations()
              return t('login.button')
            }
        """.trimIndent()
        assertEquals("auth", translatorAt(source, nth = 0)?.prefix)
        assertEquals("", translatorAt(source, nth = 1)?.prefix)
    }

    @Test
    fun `call before any declaration has no translator`() =
        assertNull(translatorAt("t('login.button')\nconst t = useTranslations('auth')"))

    @Test
    fun `member call is not a local translator`() =
        assertNull(translatorAt("const t = useTranslations('auth')\ni18n.t('login.button')"))

    @Test
    fun `literal that is not the first argument has no translator`() =
        assertNull(translatorAt("const t = useTranslations('auth')\nt(key, 'login.button')"))

    @Test
    fun `unknown function has no translator`() =
        assertNull(translatorAt("const t = useTranslations('auth')\nformat('login.button')"))

    // ─── Candidate keys ──────────────────────────────────────────────────────

    @Test
    fun `candidate keys try the prefixed key first`() {
        assertEquals(listOf("auth.login.button", "login.button"), TranslatorScopeDetector.candidateKeys("login.button", "auth"))
        assertEquals(listOf("login.button"), TranslatorScopeDetector.candidateKeys("login.button", ""))
        assertEquals(listOf("login.button"), TranslatorScopeDetector.candidateKeys("login.button", null))
    }
}
