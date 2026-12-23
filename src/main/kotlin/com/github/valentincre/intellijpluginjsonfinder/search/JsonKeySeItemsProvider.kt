package com.github.valentincre.intellijpluginjsonfinder.search

import com.github.valentincre.intellijpluginjsonfinder.index.KEY
import com.github.valentincre.intellijpluginjsonfinder.service.JsonFinderProjectService
import com.github.valentincre.intellijpluginjsonfinder.service.ResolvedKeyDefinition
import com.github.valentincre.intellijpluginjsonfinder.settings.JsonFinderSettings
import com.intellij.openapi.application.EDT
import com.intellij.openapi.application.readAction
import com.intellij.openapi.components.service
import com.intellij.openapi.diagnostic.thisLogger
import com.intellij.openapi.fileEditor.OpenFileDescriptor
import com.intellij.openapi.project.IndexNotReadyException
import com.intellij.openapi.project.Project
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.platform.searchEverywhere.SeItem
import com.intellij.platform.searchEverywhere.SeItemsProvider
import com.intellij.platform.searchEverywhere.SeParams
import com.intellij.pom.Navigatable
import com.intellij.util.indexing.FileBasedIndex
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.coroutines.cancellation.CancellationException

/**
 * Search Everywhere provider listing the JSON key definitions whose dotted path contains the query.
 * Results show up in the "All" tab of the Search Everywhere popup.
 */
class JsonKeySeItemsProvider(private val project: Project) : SeItemsProvider {

    override val id: String get() = JSON_KEY_SEARCH_PROVIDER_ID
    override val displayName: String get() = "JSON keys"

    override suspend fun collectItems(params: SeParams, collector: SeItemsProvider.Collector) {
        if (!project.service<JsonFinderSettings>().state.isEnabled) return
        val query = params.inputQuery.lowercase().trim()
        if (query.isBlank()) return

        val definitions = try {
            readAction { findMatchingDefinitions(project, query) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: IndexNotReadyException) {
            thisLogger().warn("[JsonKeySearch] IndexNotReadyException for '$query'")
            return
        } catch (e: Exception) {
            thisLogger().warn("[JsonKeySearch] Exception for '$query'", e)
            return
        }

        for (definition in definitions) {
            if (!collector.put(JsonKeySeItem(definition))) return
        }
    }

    override suspend fun itemSelected(item: SeItem, modifiers: Int, searchText: String): Boolean {
        val definition = (item as? JsonKeySeItem)?.definition ?: return false
        withContext(Dispatchers.EDT) {
            OpenFileDescriptor(project, definition.virtualFile, definition.offset).navigate(true)
        }
        return true
    }

    override suspend fun canBeShownInFindResults(): Boolean = false

    override fun getVirtualFileForItem(item: SeItem): VirtualFile? =
        (item as? JsonKeySeItem)?.definition?.virtualFile

    override fun getNavigatableForItem(item: SeItem): Navigatable? =
        (item as? JsonKeySeItem)?.definition?.let { OpenFileDescriptor(project, it.virtualFile, it.offset) }

    override fun dispose() = Unit

    companion object {
        /** Returns the definitions of every indexed key containing [query] (already lowercased), sorted by file path. */
        internal fun findMatchingDefinitions(project: Project, query: String): List<ResolvedKeyDefinition> {
            val matchingKeys = mutableListOf<String>()
            FileBasedIndex.getInstance().processAllKeys(KEY, { key ->
                if (key.lowercase().contains(query)) matchingKeys.add(key)
                true
            }, project)
            val service = project.service<JsonFinderProjectService>()
            return matchingKeys
                .flatMap { key -> service.findDefinitions(key) }
                .sortedBy { it.virtualFile.path }
        }
    }
}
