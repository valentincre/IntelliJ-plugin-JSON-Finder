package com.github.valentincre.intellijpluginjsonfinder.util

// Pure Kotlin detection of translator functions bound to a key prefix. Zero IntelliJ imports.
//
// Several libraries create a translator whose keys are relative to a prefix:
// - next-intl:      const t = useTranslations('auth')            t('login.button') → auth.login.button
//                   const t = await getTranslations({ namespace: 'auth' }), createTranslator({ namespace })
// - react-i18next:  const { t } = useTranslation('ns', { keyPrefix: 'auth' })
//                   (the first argument is a namespace = a resource file, not a key prefix)
// - i18next:        const t = i18next.getFixedT(lng, ns, 'auth')
// - Transloco:      <ng-container *transloco="let t; read: 'auth'">
//
// The detection is text based and file local: a call `name('key')` uses the closest translator
// declared with that name above the call. This is an approximation of the real scoping, so
// callers should also accept the key as written when the prefixed key does not exist.
object TranslatorScopeDetector {

    /** A translator variable [name] declared at [offset], whose keys are relative to [prefix] (empty: none). */
    data class Binding(val name: String, val prefix: String, val offset: Int)

    private const val IDENTIFIER = """[A-Za-z_$][\w$]*"""
    private const val QUOTED_PREFIX = """['"`]([\w$.-]+)['"`]"""

    // next-intl: const t = useTranslations('auth') / await getTranslations('auth') / getTranslations({ namespace: 'auth' })
    private val NEXT_INTL = Regex(
        """(?:const|let|var)\s+($IDENTIFIER)\s*=\s*(?:await\s+)?(?:useTranslations|getTranslations|createTranslator)\s*\(([^()]*)\)""",
    )

    // react-i18next: const { t } = useTranslation(…), const { t: tAuth } = …, const [t] = …
    private val REACT_I18NEXT = Regex(
        """(?:const|let|var)\s*([{\[][^{}\[\]]*[}\]])\s*=\s*useTranslation\s*\(([^()]*)\)""",
    )

    // vue-i18n: const { t } = useI18n(…) — no prefix, recorded so it shadows translators declared above
    private val VUE_I18N = Regex("""(?:const|let|var)\s*\{([^{}]*)\}\s*=\s*useI18n\s*\(""")

    // i18next: const t = i18next.getFixedT(lng, ns, 'auth')
    private val FIXED_T = Regex("""(?:const|let|var)\s+($IDENTIFIER)\s*=\s*[\w$.]*getFixedT\s*\(([^()]*)\)""")

    // Transloco structural directive: *transloco="let t; read: 'auth'" (prefix: in Transloco 2)
    private val TRANSLOCO = Regex("""\*transloco\s*=\s*"([^"]*)"""")
    private val TRANSLOCO_LET = Regex("""(?<![\w$])let\s+($IDENTIFIER)""")
    private val TRANSLOCO_READ = Regex("""(?<![\w$])(?:read|prefix)\s*:\s*'([\w$.-]+)'""")

    private val NAMESPACE_OPTION = Regex("""(?<![\w$])namespace\s*:\s*$QUOTED_PREFIX""")
    private val KEY_PREFIX_OPTION = Regex("""(?<![\w$])keyPrefix\s*:\s*$QUOTED_PREFIX""")
    private val LEADING_STRING = Regex("""^\s*$QUOTED_PREFIX""")

    // `name(` or `name.rich(` (next-intl helpers) right before the literal, without a receiver
    private val CALLED_NAME = Regex("""(?<![\w$.])($IDENTIFIER)\s*(?:\??\.\s*(?:rich|markup|raw|has)\s*)?\(\s*$""")

    private val IDENTIFIER_REGEX = Regex(IDENTIFIER)

    private const val CALL_WINDOW = 200

    // Cheap pre-check: most files declare no translator, skip the regex scans for them
    private val MARKERS = listOf("useTranslation", "getTranslations", "createTranslator", "useI18n", "getFixedT", "*transloco")

    /** Returns every translator declared in [text], in source order. */
    fun findBindings(text: CharSequence): List<Binding> {
        if (MARKERS.none { text.contains(it) }) return emptyList()
        val bindings = mutableListOf<Binding>()

        NEXT_INTL.findAll(text).forEach { match ->
            val args = match.groupValues[2]
            val prefix = LEADING_STRING.find(args)?.groupValues?.get(1)
                ?: NAMESPACE_OPTION.find(args)?.groupValues?.get(1)
                ?: ""
            bindings += Binding(match.groupValues[1], prefix, match.range.first)
        }

        REACT_I18NEXT.findAll(text).forEach { match ->
            val name = destructuredTranslator(match.groupValues[1]) ?: return@forEach
            val prefix = KEY_PREFIX_OPTION.find(match.groupValues[2])?.groupValues?.get(1) ?: ""
            bindings += Binding(name, prefix, match.range.first)
        }

        VUE_I18N.findAll(text).forEach { match ->
            val name = destructuredTranslator("{${match.groupValues[1]}}") ?: return@forEach
            bindings += Binding(name, "", match.range.first)
        }

        FIXED_T.findAll(text).forEach { match ->
            val prefix = match.groupValues[2].split(',').getOrNull(2)
                ?.let { LEADING_STRING.find(it)?.groupValues?.get(1) }
                ?: ""
            bindings += Binding(match.groupValues[1], prefix, match.range.first)
        }

        TRANSLOCO.findAll(text).forEach { match ->
            val expression = match.groupValues[1]
            val name = TRANSLOCO_LET.find(expression)?.groupValues?.get(1) ?: return@forEach
            val prefix = TRANSLOCO_READ.find(expression)?.groupValues?.get(1) ?: ""
            bindings += Binding(name, prefix, match.range.first)
        }

        return bindings.sortedBy { it.offset }
    }

    /**
     * Returns the translator called with the literal starting at [literalStart] as first argument,
     * i.e. the closest binding of the called name declared before the call, or null.
     */
    fun translatorAt(text: CharSequence, literalStart: Int, bindings: List<Binding>): Binding? {
        if (bindings.isEmpty() || literalStart <= 0 || literalStart > text.length) return null
        val before = text.subSequence(maxOf(0, literalStart - CALL_WINDOW), literalStart)
        val name = CALLED_NAME.find(before)?.groupValues?.get(1) ?: return null
        return bindings.lastOrNull { it.name == name && it.offset < literalStart }
    }

    /** Keys to look up for [key] called through a translator bound to [prefix], most specific first. */
    fun candidateKeys(key: String, prefix: String?): List<String> =
        if (prefix.isNullOrEmpty()) listOf(key) else listOf("$prefix.$key", key)

    // `{ t }`, `{ t: tAuth, i18n }`, `[t]`, `[t, i18n]` → the local name of the translator
    private fun destructuredTranslator(pattern: String): String? {
        val inner = pattern.trim().drop(1).dropLast(1)
        val entries = inner.split(',').map { it.trim() }.filter { it.isNotEmpty() }
        if (pattern.trim().startsWith("[")) return entries.firstOrNull()?.takeIf { IDENTIFIER_REGEX.matches(it) }
        entries.forEach { entry ->
            val parts = entry.split(':').map { it.trim() }
            if (parts[0] == "t") return parts.getOrNull(1)?.takeIf { IDENTIFIER_REGEX.matches(it) } ?: "t"
        }
        return null
    }
}
