package com.github.valentincre.intellijpluginjsonfinder.search

import com.intellij.openapi.actionSystem.DataContext
import com.intellij.openapi.project.Project
import com.intellij.platform.searchEverywhere.SeItemsProvider
import com.intellij.platform.searchEverywhere.SeItemsProviderFactory

// Kept identical to the former legacy contributor id so existing Search Everywhere preferences still apply
internal const val JSON_KEY_SEARCH_PROVIDER_ID = "JsonKeySearchEverywhereContributor"

class JsonKeySeItemsProviderFactory : SeItemsProviderFactory {

    override val id: String get() = JSON_KEY_SEARCH_PROVIDER_ID

    override suspend fun getItemsProvider(project: Project?, dataContext: DataContext): SeItemsProvider? =
        project?.let { JsonKeySeItemsProvider(it) }
}
