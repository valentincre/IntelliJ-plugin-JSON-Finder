package com.github.valentincre.intellijpluginjsonfinder.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

// Plain JUnit unit tests for I18nContextDetector — no IntelliJ platform dependencies.
class I18nContextDetectorTest {

    private val key = "app.title"

    // Runs the detector on the quoted literal containing `app.title` in [source].
    private fun isI18n(source: String, extraFunctions: List<String> = emptyList()): Boolean {
        val keyStart = source.indexOf(key)
        require(keyStart > 0) { "Source must contain a quoted '$key' literal: $source" }
        return I18nContextDetector.isI18nUsage(source, keyStart - 1, keyStart + key.length + 1, extraFunctions)
    }

    private fun assertI18n(source: String) = assertTrue("Expected an i18n usage in: $source", isI18n(source))

    private fun assertNotI18n(source: String) = assertFalse("Expected no i18n usage in: $source", isI18n(source))

    // ─── vue-i18n / nuxt-i18n ────────────────────────────────────────────────

    @Test
    fun `vue template interpolation with $t`() = assertI18n("""<h1>{{ ${'$'}t('app.title') }}</h1>""")

    @Test
    fun `vue bound attribute with $t`() = assertI18n("""<Button :label="${'$'}t('app.title')" />""")

    @Test
    fun `vue script with this $t`() = assertI18n("""const label = this.${'$'}t("app.title")""")

    @Test
    fun `vue composition api t`() = assertI18n("""const { t } = useI18n()
        |const label = t('app.title')""".trimMargin())

    @Test
    fun `vue-i18n global instance`() = assertI18n("""i18n.global.t('app.title')""")

    @Test
    fun `vue-i18n pluralization and existence helpers`() {
        assertI18n("""${'$'}tc('app.title', 2)""")
        assertI18n("""te('app.title')""")
        assertI18n("""${'$'}tm('app.title')""")
    }

    @Test
    fun `vue-i18n v-t directive with a string`() = assertI18n("""<p v-t="'app.title'"></p>""")

    @Test
    fun `vue-i18n v-t directive with an object`() = assertI18n("""<p v-t="{ path: 'app.title', args: { n: 1 } }"></p>""")

    @Test
    fun `vue-i18n translation component keypath`() {
        assertI18n("""<i18n-t keypath="app.title" tag="p"></i18n-t>""")
        assertI18n("""<i18n-t :keypath="'app.title'"></i18n-t>""")
    }

    @Test
    fun `call with whitespace and line break before the literal`() = assertI18n("""t(
        |  'app.title',
        |)""".trimMargin())

    @Test
    fun `optional chaining receiver`() = assertI18n("""i18n?.t('app.title')""")

    // ─── i18next / react-i18next / next-intl ────────────────────────────────

    @Test
    fun `i18next t`() = assertI18n("""i18next.t('app.title')""")

    @Test
    fun `react-i18next Trans component`() {
        assertI18n("""<Trans i18nKey="app.title" />""")
        assertI18n("""<Trans i18nKey={'app.title'} values={{ n }} />""")
        assertI18n("""<Trans t={t} components={[<b />]} i18nKey="app.title" />""")
    }

    @Test
    fun `react-i18next i18nKey option`() = assertI18n("""const options = { i18nKey: 'app.title' }""")

    @Test
    fun `next-intl rich and raw helpers`() {
        assertI18n("""t.rich('app.title', { b: (c) => c })""")
        assertI18n("""t.raw('app.title')""")
        assertI18n("""t.has('app.title')""")
    }

    // ─── react-intl / FormatJS / Lingui ──────────────────────────────────────

    @Test
    fun `FormattedMessage id`() = assertI18n("""<FormattedMessage id="app.title" defaultMessage="Title" />""")

    @Test
    fun `formatMessage descriptor`() = assertI18n("""intl.formatMessage({ id: 'app.title' })""")

    @Test
    fun `formatMessage descriptor with id not first`() =
        assertI18n("""intl.formatMessage({ defaultMessage: 'Title', id: 'app.title' })""")

    @Test
    fun `defineMessages nested descriptors`() = assertI18n("""defineMessages({
        |  title: { id: 'app.title', defaultMessage: 'Title' },
        |})""".trimMargin())

    @Test
    fun `Lingui Trans id`() = assertI18n("""<Trans id="app.title" />""")

    // ─── Angular ─────────────────────────────────────────────────────────────

    @Test
    fun `angular translate pipe`() = assertI18n("""<h1>{{ 'app.title' | translate }}</h1>""")

    @Test
    fun `angular translate pipe with params`() = assertI18n("""{{ 'app.title' | translate: { n: 1 } }}""")

    @Test
    fun `transloco pipe`() = assertI18n("""{{ 'app.title' | transloco }}""")

    @Test
    fun `angular translate attribute directive`() {
        assertI18n("""<span translate="app.title"></span>""")
        assertI18n("""<span [translate]="'app.title'"></span>""")
        assertI18n("""<span transloco="app.title"></span>""")
    }

    @Test
    fun `angular translate service`() {
        assertI18n("""this.translate.instant('app.title')""")
        assertI18n("""this.translateService.get('app.title')""")
        assertI18n("""this.translocoService.selectTranslate('app.title')""")
    }

    @Test
    fun `ngx-translate marker`() = assertI18n("""marker('app.title')""")

    @Test
    fun `angularjs translate service`() = assertI18n("""${'$'}translate('app.title')""")

    // ─── Svelte ──────────────────────────────────────────────────────────────

    @Test
    fun `svelte-i18n store`() {
        assertI18n("""<h1>{${'$'}_('app.title')}</h1>""")
        assertI18n("""{${'$'}format('app.title')}""")
    }

    // ─── PHP / Laravel / Symfony / Twig ──────────────────────────────────────

    @Test
    fun `laravel helpers`() {
        assertI18n("""{{ __('app.title') }}""")
        assertI18n("""trans('app.title')""")
        assertI18n("""trans_choice('app.title', 3)""")
        assertI18n("""@lang('app.title')""")
        assertI18n("""Lang::get('app.title')""")
    }

    @Test
    fun `symfony translator and twig filter`() {
        assertI18n("""${'$'}this->translator->trans('app.title')""")
        assertI18n("""{{ 'app.title'|trans }}""")
    }

    // ─── Other template languages ────────────────────────────────────────────

    @Test
    fun `shopify liquid t filter`() = assertI18n("""{{ 'app.title' | t }}""")

    @Test
    fun `ember-intl handlebars helper`() {
        assertI18n("""{{t "app.title"}}""")
        assertI18n("""{{my-component label=(t "app.title")}}""")
    }

    @Test
    fun `rails erb helper`() {
        assertI18n("""<%= t('app.title') %>""")
        assertI18n("""<%= t 'app.title' %>""")
        assertI18n("""I18n.t('app.title')""")
    }

    @Test
    fun `flutter easy_localization`() {
        assertI18n("""Text('app.title'.tr())""")
        assertI18n("""Text(tr('app.title'))""")
        assertI18n("""Text('app.title'.tr)""")
    }

    // ─── Not i18n ────────────────────────────────────────────────────────────

    @Test
    fun `config access is not i18n`() {
        assertNotI18n("""config.get('app.title')""")
        assertNotI18n("""const value = useRuntimeConfig('app.title')""")
        assertNotI18n("""lodash.get(obj, 'app.title')""")
    }

    @Test
    fun `plain assignment is not i18n`() = assertNotI18n("""const name = 'app.title'""")

    @Test
    fun `object property is not i18n`() = assertNotI18n("""const routes = { name: 'app.title' }""")

    @Test
    fun `id outside a message descriptor is not i18n`() = assertNotI18n("""const user = { id: 'app.title' }""")

    @Test
    fun `event emitter is not i18n`() = assertNotI18n("""emit('app.title', payload)""")

    @Test
    fun `import path is not i18n`() = assertNotI18n("""import data from 'app.title'""")

    @Test
    fun `json value is not i18n`() = assertNotI18n("""{ "ref": "app.title" }""")

    @Test
    fun `function name ending with t is not i18n`() {
        assertNotI18n("""set('app.title')""")
        assertNotI18n("""format('app.title')""")
        assertNotI18n("""split('app.title')""")
    }

    @Test
    fun `translation call where the literal is not the first argument is not i18n`() =
        assertNotI18n("""t(other, 'app.title')""")

    @Test
    fun `unrelated html attribute is not i18n`() {
        assertNotI18n("""<div class="app.title"></div>""")
        assertNotI18n("""<div data-translate="app.title"></div>""")
    }

    @Test
    fun `unrelated pipe is not i18n`() {
        assertNotI18n("""{{ 'app.title' | uppercase }}""")
        assertNotI18n("""{{ 'app.title' | translation_status }}""")
    }

    @Test
    fun `dart getter not related to translation is not i18n`() = assertNotI18n("""'app.title'.trim()""")

    // ─── Custom translation functions ────────────────────────────────────────

    @Test
    fun `custom translation function is recognized`() {
        assertFalse(isI18n("""translateKey('app.title')"""))
        assertTrue(isI18n("""translateKey('app.title')""", listOf("translateKey")))
        assertTrue(isI18n("""this.helpers.translateKey('app.title')""", listOf("translateKey")))
    }

    @Test
    fun `custom translation function starting with dollar is recognized`() =
        assertTrue(isI18n("""${'$'}tr('app.title')""", listOf("${'$'}tr")))

    @Test
    fun `sanitizeFunctionNames drops invalid entries`() {
        assertEquals(
            listOf("translateKey", "\$tr"),
            I18nContextDetector.sanitizeFunctionNames(listOf(" translateKey ", "\$tr", "", "not valid", "a(b", "translateKey")),
        )
    }

    @Test
    fun `invalid custom function names are ignored`() = assertFalse(isI18n("""foo('app.title')""", listOf("(", ".*")))

    // ─── Boundaries ──────────────────────────────────────────────────────────

    @Test
    fun `literal at the very start of the text`() =
        assertFalse(I18nContextDetector.isI18nUsage("'app.title'", 0, 11))

    @Test
    fun `invalid ranges return false`() {
        assertFalse(I18nContextDetector.isI18nUsage("t('a.b')", -1, 4))
        assertFalse(I18nContextDetector.isI18nUsage("t('a.b')", 2, 100))
        assertFalse(I18nContextDetector.isI18nUsage("t('a.b')", 5, 2))
    }
}
