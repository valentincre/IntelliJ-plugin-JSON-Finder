package com.github.valentincre.intellijpluginjsonfinder.util

// Pure Kotlin detection of i18n usages around a string literal. Zero IntelliJ imports.
//
// The detector only looks at the source text surrounding the literal, so it works the same way
// in any file type (Vue, JS/TS, JSX, HTML, PHP/Blade, Twig, Liquid, Handlebars, ERB, Dart…),
// whether or not the IDE has a dedicated plugin for that language.
//
// Covered libraries / frameworks:
// - vue-i18n, nuxt-i18n, i18next-vue: $t/t/$tc/tc/$te/te/$tm/tm, v-t directive, <i18n-t keypath>
// - i18next, react-i18next, next-i18next: t(), i18n.t(), i18next.t(), <Trans i18nKey>, { i18nKey: }
// - next-intl: t(), t.rich(), t.markup(), t.raw(), t.has()
// - react-intl / FormatJS: <FormattedMessage id>, intl.formatMessage({ id }), defineMessage(s)
// - Angular ngx-translate / Transloco / angular-translate: | translate, | transloco,
//   translate / transloco attributes, translateService.instant/get/stream, marker(), $translate()
// - svelte-i18n: $_(), $t(), $format()
// - Polyglot, i18n-js, rosetta: polyglot.t(), I18n.t(), i18n.t()
// - Laravel: __(), trans(), trans_choice(), @lang(), @choice(), Lang::get()/choice()
// - Symfony / Twig: ->trans(), | trans
// - Shopify Liquid: | t
// - Ember (ember-intl) / Handlebars: {{t "key"}}, (t "key")
// - Rails / ERB: t('key'), I18n.t('key'), <%= t 'key' %>
// - Flutter easy_localization / GetX: 'key'.tr(), 'key'.tr, tr('key'), plural('key', n)
object I18nContextDetector {

    // Translation functions that can be called with or without a receiver (t(…), this.$t(…), i18n.global.t(…)).
    val DEFAULT_TRANSLATION_FUNCTIONS: List<String> = listOf(
        "t", $$"$t", "tc", $$"$tc", "te", $$"$te", "tm", $$"$tm",
        "translate", $$"$translate", "marker",
        "__", "trans", "trans_choice", "transChoice",
        $$"$_", $$"$format",
        "tr", "plural",
    )

    // How far back the detector looks before the literal; enough for a component tag with a few attributes.
    private const val PREFIX_WINDOW = 400
    private const val SUFFIX_WINDOW = 80

    private val IDENTIFIER = Regex("""[A-Za-z_$][\w$]*""")

    // Member access separators: `.`, `?.`, `::` (PHP static), `->` (PHP instance).
    private const val MEMBER_CHAIN = """(?:[\w$]+(?:\(\))?\s*(?:\?\.|\.|::|->)\s*)*"""

    private val QUALIFIED_CALL_PATTERNS = listOf(
        // ngx-translate / Transloco services: this.translate.instant('…'), translocoService.selectTranslate('…')
        Regex("""(?i:[\w$]*(?:translat|transloco)[\w$]*)\s*\??\.\s*(?:instant|get|stream|selectTranslate|selectTranslation)\s*\(\s*$"""),
        // next-intl helpers on the translator: t.rich('…'), t.markup('…'), t.raw('…'), t.has('…')
        Regex("""(?<![\w$])\$?t\s*\??\.\s*(?:rich|markup|raw|has)\s*\(\s*$"""),
        // Laravel facade and Blade directives
        Regex("""(?<![\w$])Lang\s*::\s*(?:get|choice|has)\s*\(\s*$"""),
        Regex("""@(?:lang|choice)\s*\(\s*$"""),
        // Handlebars / Ember helper and ERB call without parentheses: {{t "key"}}, (t "key"), <%= t 'key' %>
        Regex("""(?:\{\{~?|\(|<%=?)\s*t\s+$"""),
    )

    private val ATTRIBUTE_PATTERNS = listOf(
        // translate="key", [translate]="'key'", transloco="key", v-t="'key'", i18nKey="key", keypath="key", :keypath="'key'"
        Regex("""(?<![\w$-])(?:\[|:|v-bind:)?(?:translate|transloco|v-t|i18nKey|i18n-key|keypath)]?\s*=\s*(?:["'{]\s*)?$"""),
        // <FormattedMessage id="key">, <Trans id="key"> (Lingui), <Trans i18nKey="key">
        Regex("""<(?:FormattedMessage|FormattedHTMLMessage|Trans|Translate)\b[^<>]*?\s(?:id|i18nKey)\s*=\s*(?:["'{]\s*)?$"""),
        // { i18nKey: 'key' } options (react-i18next)
        Regex("""(?<![\w$])i18nKey\s*:\s*$"""),
        // intl.formatMessage({ id: 'key' }), defineMessage({ id: 'key' }), defineMessages({ a: { id: 'key' } })
        Regex("""(?:formatMessage|defineMessages?)\s*\(\s*\{[^()]*?(?<![\w$])id\s*:\s*$"""),
        // v-t="{ path: 'key', args: … }"
        Regex("""v-t\s*=\s*"\s*\{[^"]*?(?<![\w$])path\s*:\s*$"""),
    )

    private val SUFFIX_PATTERNS = listOf(
        // Pipes and filters: {{ 'key' | translate }}, | transloco, | trans (Twig), | t (Liquid), | i18n
        Regex("""^\s*\|\s*(?:translate|transloco|trans|t|i18n|i18next)\b"""),
        // Flutter easy_localization / GetX extensions: 'key'.tr(), 'key'.tr, 'key'.plural(n)
        Regex("""^\.(?:tr|trParams|trPlural|trArgs|plural)\b"""),
    )

    private val defaultCallPattern = buildCallPattern(DEFAULT_TRANSLATION_FUNCTIONS)

    @Volatile
    private var customCallPatternCache: Pair<List<String>, Regex?> = emptyList<String>() to null

    /**
     * Returns true when the string literal spanning [literalStart, literalEnd) in [text]
     * (quotes included) is used as an i18n key.
     *
     * [extraFunctions] are additional translation function names configured by the user.
     */
    fun isI18nUsage(
        text: CharSequence,
        literalStart: Int,
        literalEnd: Int,
        extraFunctions: List<String> = emptyList(),
    ): Boolean {
        if (literalStart < 0 || literalEnd > text.length || literalStart >= literalEnd) return false
        val prefix = text.subSequence(maxOf(0, literalStart - PREFIX_WINDOW), literalStart)
        val suffix = text.subSequence(literalEnd, minOf(text.length, literalEnd + SUFFIX_WINDOW))

        if (defaultCallPattern.containsMatchIn(prefix)) return true
        customCallPattern(extraFunctions)?.let { if (it.containsMatchIn(prefix)) return true }
        if (QUALIFIED_CALL_PATTERNS.any { it.containsMatchIn(prefix) }) return true
        if (ATTRIBUTE_PATTERNS.any { it.containsMatchIn(prefix) }) return true
        return SUFFIX_PATTERNS.any { it.containsMatchIn(suffix) }
    }

    /** Keeps only entries that are valid function identifiers, e.g. `translateKey` or `$tr`. */
    fun sanitizeFunctionNames(names: List<String>): List<String> =
        names.map { it.trim() }.filter { IDENTIFIER.matches(it) }.distinct()

    // Matches `<receiver chain>name(` right before the literal, so the literal is the call's first argument.
    private fun buildCallPattern(names: List<String>): Regex {
        // Non-capturing group around the alternatives, so `\s*\(` applies to every name
        val alternatives = names.sortedByDescending { it.length }
            .joinToString("|", prefix = "(?:", postfix = ")") { Regex.escape(it) }
        return Regex("""(?<![\w$])$MEMBER_CHAIN$alternatives\s*\(\s*$""")
    }

    private fun customCallPattern(extraFunctions: List<String>): Regex? {
        if (extraFunctions.isEmpty()) return null
        val cached = customCallPatternCache
        if (cached.first == extraFunctions) return cached.second
        val names = sanitizeFunctionNames(extraFunctions)
        val pattern = if (names.isEmpty()) null else buildCallPattern(names)
        customCallPatternCache = extraFunctions to pattern
        return pattern
    }
}
