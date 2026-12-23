package com.github.valentincre.intellijpluginjsonfinder.context

import com.github.valentincre.intellijpluginjsonfinder.service.JsonFinderProjectService
import com.github.valentincre.intellijpluginjsonfinder.service.ResolvedKeyDefinition
import com.github.valentincre.intellijpluginjsonfinder.util.I18nContextDetector
import com.github.valentincre.intellijpluginjsonfinder.util.TranslatorScopeDetector
import com.intellij.json.JsonFileType
import com.intellij.lang.injection.InjectedLanguageManager
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiFile
import com.intellij.psi.util.CachedValueProvider
import com.intellij.psi.util.CachedValuesManager

// Bridges PSI to the pure text detectors (I18nContextDetector, TranslatorScopeDetector).
// For literals inside injected fragments (e.g. a Vue template expression), the surrounding text is
// read from the host file so `v-t="'key'"`, `{{ $t('key') }}` or a translator declared in the
// `<script>` block keep their context.
internal object KeyUsageContext {

    private class HostLocation(val text: CharSequence, val start: Int, val end: Int)

    private fun hostLocation(element: PsiElement): HostLocation? {
        val injectedLanguageManager = InjectedLanguageManager.getInstance(element.project)
        val hostFile = injectedLanguageManager.getTopLevelFile(element) ?: element.containingFile ?: return null
        val range = injectedLanguageManager.injectedToHost(element, element.textRange)
        return HostLocation(hostFile.viewProvider.contents, range.startOffset, range.endOffset)
    }

    /** True when the literal [element] is used as an i18n key (translation call, i18n attribute, pipe…). */
    fun isI18nUsage(element: PsiElement, extraFunctions: List<String>): Boolean {
        val location = hostLocation(element) ?: return false
        return I18nContextDetector.isI18nUsage(location.text, location.start, location.end, extraFunctions)
    }

    /** The translator the literal [element] is passed to, when it was declared in the same file. */
    fun translatorFor(element: PsiElement): TranslatorScopeDetector.Binding? {
        val injectedLanguageManager = InjectedLanguageManager.getInstance(element.project)
        val hostFile = injectedLanguageManager.getTopLevelFile(element) ?: element.containingFile ?: return null
        // Fast path for the vast majority of files, which declare no translator
        val bindings = bindings(hostFile)
        if (bindings.isEmpty()) return null
        val start = injectedLanguageManager.injectedToHost(element, element.textRange).startOffset
        return TranslatorScopeDetector.translatorAt(hostFile.viewProvider.contents, start, bindings)
    }

    /**
     * Resolves [key] as written in the source, called through [translator]: the prefixed key first
     * (useTranslations('auth') + 'login.button' → auth.login.button), then the key as written, so that
     * an imprecise translator detection never reports a key that exists.
     */
    fun resolve(
        service: JsonFinderProjectService,
        key: String,
        translator: TranslatorScopeDetector.Binding?,
    ): List<ResolvedKeyDefinition> {
        TranslatorScopeDetector.candidateKeys(key, translator?.prefix).forEach { candidate ->
            val definitions = service.findDefinitions(candidate)
            if (definitions.isNotEmpty()) return definitions
        }
        return emptyList()
    }

    // Computed once per file version; JSON files never declare translators
    private fun bindings(file: PsiFile): List<TranslatorScopeDetector.Binding> {
        if (file.fileType == JsonFileType.INSTANCE) return emptyList()
        return CachedValuesManager.getCachedValue(file) {
            CachedValueProvider.Result.create(TranslatorScopeDetector.findBindings(file.viewProvider.contents), file)
        }
    }
}
