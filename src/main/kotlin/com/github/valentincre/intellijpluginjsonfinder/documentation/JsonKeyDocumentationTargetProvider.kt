package com.github.valentincre.intellijpluginjsonfinder.documentation

import com.github.valentincre.intellijpluginjsonfinder.context.KeyUsageContext
import com.github.valentincre.intellijpluginjsonfinder.service.JsonFinderProjectService
import com.github.valentincre.intellijpluginjsonfinder.service.ResolvedKeyDefinition
import com.github.valentincre.intellijpluginjsonfinder.settings.JsonFinderSettings
import com.github.valentincre.intellijpluginjsonfinder.util.KeyPathUtil
import com.intellij.openapi.components.service
import com.intellij.openapi.progress.ProcessCanceledException
import com.intellij.openapi.project.IndexNotReadyException
import com.intellij.openapi.util.text.StringUtil
import com.intellij.platform.backend.documentation.DocumentationResult
import com.intellij.platform.backend.documentation.DocumentationTarget
import com.intellij.platform.backend.documentation.DocumentationTargetProvider
import com.intellij.platform.backend.presentation.TargetPresentation
import com.intellij.openapi.diagnostic.thisLogger
import com.intellij.psi.PsiFile

// New-API documentation provider for IntelliJ 252+.
// AbstractDocumentationProvider.getCustomDocumentationElement is no longer reliably called
// in the JSON documentation flow; DocumentationTargetProvider is the correct hook.
@Suppress("UnstableApiUsage")
class JsonKeyDocumentationTargetProvider : DocumentationTargetProvider {

    override fun documentationTargets(file: PsiFile, offset: Int): List<DocumentationTarget> {
        val element = file.findElementAt(offset) ?: return emptyList()
        if (!element.project.service<JsonFinderSettings>().state.isEnabled) return emptyList()
        // The quoted literal is either the leaf at the caret or its parent
        val literal = sequenceOf(element, element.parent).filterNotNull()
            .firstOrNull { stripQuotes(it.text) != null } ?: return emptyList()
        val key = stripQuotes(literal.text) ?: return emptyList()
        val isKeyPath = KeyPathUtil.isKeyPathCandidate(key)
        if (!isKeyPath && !KeyPathUtil.isKeySegment(key)) return emptyList()
        val definitions = try {
            // Keys passed to a translator bound to a prefix (useTranslations('auth')) are relative to it
            val translator = KeyUsageContext.translatorFor(literal)
            if (!isKeyPath && translator?.prefix.isNullOrEmpty()) return emptyList()
            KeyUsageContext.resolve(element.project.service<JsonFinderProjectService>(), key, translator)
        } catch (e: ProcessCanceledException) {
            throw e
        } catch (_: IndexNotReadyException) {
            return emptyList()
        } catch (e: Exception) {
            thisLogger().warn("[JsonKeyDoc] Unexpected error resolving documentation for '$key'", e)
            return emptyList()
        }
        if (definitions.isEmpty()) return emptyList()
        return listOf(JsonKeyDocumentationTarget(key, definitions))
    }

    private fun stripQuotes(raw: String?): String? {
        if (raw == null || raw.length < 2) return null
        return when {
            raw.startsWith('"') && raw.endsWith('"') -> raw.substring(1, raw.length - 1)
            raw.startsWith('\'') && raw.endsWith('\'') -> raw.substring(1, raw.length - 1)
            else -> null
        }
    }
}

@Suppress("UnstableApiUsage")
class JsonKeyDocumentationTarget(
    private val keyPath: String,
    private val definitions: List<ResolvedKeyDefinition>,
) : DocumentationTarget {

    override fun createPointer(): com.intellij.model.Pointer<out DocumentationTarget> =
        com.intellij.model.Pointer.hardPointer(this)

    override fun computeDocumentation(): DocumentationResult =
        DocumentationResult.documentation(buildHtml())

    override fun computePresentation(): TargetPresentation =
        TargetPresentation.builder(keyPath).presentation()

    private fun buildHtml(): String = buildString {
        append("<html><body>")
        if (definitions.size == 1) {
            append(formatValue(definitions.first().resolvedValue))
        } else {
            definitions.forEach { def ->
                val name = StringUtil.escapeXmlEntities(def.virtualFile.name)
                append("<b>$name:</b> ${formatValue(def.resolvedValue)}<br>")
            }
        }
        append("</body></html>")
    }

    private fun formatValue(value: String): String {
        val truncated = if (value.length > 100) value.take(100) + "…" else value
        return "<code>${StringUtil.escapeXmlEntities(truncated)}</code>"
    }
}
