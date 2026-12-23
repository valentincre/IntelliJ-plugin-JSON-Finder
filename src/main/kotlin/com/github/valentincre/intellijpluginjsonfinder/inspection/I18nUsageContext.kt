package com.github.valentincre.intellijpluginjsonfinder.inspection

import com.github.valentincre.intellijpluginjsonfinder.util.I18nContextDetector
import com.intellij.lang.injection.InjectedLanguageManager
import com.intellij.psi.PsiElement

// Bridges PSI to I18nContextDetector. For literals inside injected fragments (e.g. a Vue template
// expression), the surrounding text is read from the host file so `v-t="'key'"` or `{{ $t('key') }}`
// keep their context.
internal object I18nUsageContext {

    fun isI18nUsage(element: PsiElement, extraFunctions: List<String>): Boolean {
        val injectedLanguageManager = InjectedLanguageManager.getInstance(element.project)
        val hostFile = injectedLanguageManager.getTopLevelFile(element) ?: element.containingFile ?: return false
        val range = injectedLanguageManager.injectedToHost(element, element.textRange)
        return I18nContextDetector.isI18nUsage(hostFile.viewProvider.contents, range.startOffset, range.endOffset, extraFunctions)
    }
}
