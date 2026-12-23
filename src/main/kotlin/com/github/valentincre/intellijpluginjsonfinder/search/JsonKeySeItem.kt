package com.github.valentincre.intellijpluginjsonfinder.search

import com.github.valentincre.intellijpluginjsonfinder.service.ResolvedKeyDefinition
import com.intellij.platform.searchEverywhere.SeItem
import com.intellij.platform.searchEverywhere.presentations.SeBasicItemPresentationBuilder
import com.intellij.platform.searchEverywhere.presentations.SeItemPresentation

private const val MAX_DISPLAYED_VALUE_LENGTH = 80

/** A JSON key definition displayed as a Search Everywhere result. */
class JsonKeySeItem(val definition: ResolvedKeyDefinition) : SeItem {

    override val rawObject: Any get() = definition

    // Same priority as the one the platform gave to items of the former legacy contributor
    override fun weight(): Int = 0

    override suspend fun presentation(): SeItemPresentation =
        SeBasicItemPresentationBuilder()
            .withIcon(definition.virtualFile.fileType.icon)
            .withText(presentableText())
            .build()

    internal fun presentableText(): String {
        val value = definition.resolvedValue
        val displayValue =
            if (value.length > MAX_DISPLAYED_VALUE_LENGTH) value.take(MAX_DISPLAYED_VALUE_LENGTH - 3) + "…" else value
        return "${definition.virtualFile.name}  —  \"$displayValue\""
    }
}
