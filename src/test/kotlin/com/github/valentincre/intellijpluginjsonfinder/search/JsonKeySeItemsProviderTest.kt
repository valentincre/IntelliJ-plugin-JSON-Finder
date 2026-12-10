package com.github.valentincre.intellijpluginjsonfinder.search

import com.github.valentincre.intellijpluginjsonfinder.service.ResolvedKeyDefinition
import com.github.valentincre.intellijpluginjsonfinder.settings.JsonFinderSettings
import com.intellij.openapi.actionSystem.DataContext
import com.intellij.openapi.components.service
import com.intellij.openapi.fileEditor.FileEditorManager
import com.intellij.platform.searchEverywhere.SeFilterState
import com.intellij.platform.searchEverywhere.SeItem
import com.intellij.platform.searchEverywhere.SeItemsProvider
import com.intellij.platform.searchEverywhere.SeItemsProviderFactory
import com.intellij.platform.searchEverywhere.SeParams
import com.intellij.testFramework.LightVirtualFile
import com.intellij.testFramework.PlatformTestUtil
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.future.future
import java.util.concurrent.TimeUnit

// Integration tests for the native Search Everywhere provider (Story 4.2).
class JsonKeySeItemsProviderTest : BasePlatformTestCase() {

    private lateinit var scope: CoroutineScope

    override fun getTestDataPath() = "src/test/testData/search"

    override fun setUp() {
        super.setUp()
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    }

    override fun tearDown() {
        try {
            scope.cancel()
        } finally {
            super.tearDown()
        }
    }

    // Runs a suspend block off the EDT while pumping EDT events, so the provider can switch to Dispatchers.EDT.
    private fun <T> runSuspending(block: suspend CoroutineScope.() -> T): T =
        PlatformTestUtil.waitForFuture(scope.future(block = block), TimeUnit.SECONDS.toMillis(30))

    private fun newProvider() = JsonKeySeItemsProvider(project)

    private fun collectItems(pattern: String, limit: Int = Int.MAX_VALUE): List<JsonKeySeItem> {
        val provider = newProvider()
        val items = mutableListOf<JsonKeySeItem>()
        try {
            runSuspending {
                provider.collectItems(SeParams(pattern, SeFilterState.Empty), object : SeItemsProvider.Collector {
                    override suspend fun put(item: SeItem): Boolean {
                        items.add(item as JsonKeySeItem)
                        return items.size < limit
                    }
                })
            }
        } finally {
            provider.dispose()
        }
        return items
    }

    private fun collectResults(pattern: String): List<ResolvedKeyDefinition> = collectItems(pattern).map { it.definition }

    // ─── Matching ─────────────────────────────────────────────────────────

    fun testProviderReturnsMatchingKeys() {
        myFixture.configureByFile("basic-project/en.json")
        myFixture.configureByFile("basic-project/fr.json")

        val results = collectResults("payments.checkout")

        assertEquals("Expected 2 results (en.json + fr.json)", 2, results.size)
        val fileNames = results.map { it.virtualFile.name }.toSet()
        assertTrue("Expected en.json in results", fileNames.contains("en.json"))
        assertTrue("Expected fr.json in results", fileNames.contains("fr.json"))
        val values = results.map { it.resolvedValue }.toSet()
        assertTrue("Expected 'Pay now' value", values.contains("Pay now"))
        assertTrue("Expected 'Payer' value", values.contains("Payer"))
    }

    fun testProviderMatchingIsCaseInsensitive() {
        myFixture.configureByFile("basic-project/en.json")

        val results = collectResults("  PAYMENTS.Checkout ")

        assertEquals("Expected 1 result for an upper-case, padded query", 1, results.size)
    }

    // ─── Blank pattern ────────────────────────────────────────────────────

    fun testProviderReturnsEmptyForBlankPattern() {
        myFixture.configureByFile("basic-project/en.json")

        val results = collectResults("   ")

        assertTrue("Expected no results for blank pattern", results.isEmpty())
    }

    // ─── Unknown key ─────────────────────────────────────────────────────

    fun testProviderReturnsEmptyForUnknownKey() {
        myFixture.configureByFile("basic-project/en.json")

        val results = collectResults("no.such.key")

        assertTrue("Expected no results for unknown key", results.isEmpty())
    }

    // ─── Plugin disabled ──────────────────────────────────────────────────

    fun testProviderReturnsEmptyWhenPluginDisabled() {
        myFixture.configureByFile("basic-project/en.json")
        val settings = project.service<JsonFinderSettings>()
        val original = settings.state
        settings.loadState(original.copy(isEnabled = false))
        try {
            assertTrue("Expected no results when JSON Finder is disabled", collectResults("payments.checkout").isEmpty())
        } finally {
            settings.loadState(original)
        }
    }

    // ─── Collector back-pressure ──────────────────────────────────────────

    fun testProviderStopsWhenCollectorRefusesItems() {
        myFixture.configureByFile("basic-project/en.json")
        myFixture.configureByFile("basic-project/fr.json")

        val items = collectItems("payments.checkout", limit = 1)

        assertEquals("Provider must stop once the collector returns false", 1, items.size)
    }

    // ─── Sorting ──────────────────────────────────────────────────────────

    fun testProviderResultsSortedByFile() {
        myFixture.configureByFile("basic-project/en.json")
        myFixture.configureByFile("basic-project/fr.json")

        val results = collectResults("auth.login.button")

        assertEquals("Expected 2 results for auth.login.button", 2, results.size)
        val paths = results.map { it.virtualFile.path }
        assertEquals("Results must be sorted by virtualFile.path", paths.sorted(), paths)
    }

    // ─── Navigation ───────────────────────────────────────────────────────

    fun testProviderNavigatesToCorrectOffset() {
        myFixture.configureByFile("basic-project/fr.json")
        myFixture.configureByFile("basic-project/en.json")
        val item = collectItems("payments.checkout").single { it.definition.virtualFile.name == "fr.json" }
        val provider = newProvider()

        val navigated = try {
            runSuspending { provider.itemSelected(item, 0, "payments.checkout") }
        } finally {
            provider.dispose()
        }
        PlatformTestUtil.dispatchAllInvocationEventsInIdeEventQueue()

        assertTrue("itemSelected must return true", navigated)
        val editor = FileEditorManager.getInstance(project).selectedTextEditor
        assertNotNull("Expected an editor to be selected after navigation", editor)
        assertEquals("Expected fr.json to be opened", "fr.json", editor!!.virtualFile?.name)
        assertEquals("Expected caret at the key definition", item.definition.offset, editor.caretModel.offset)
    }

    fun testProviderExposesFileAndNavigatableForItem() {
        myFixture.configureByFile("basic-project/en.json")
        val item = collectItems("payments.checkout").single()
        val provider = newProvider()

        try {
            assertEquals(item.definition.virtualFile, provider.getVirtualFileForItem(item))
            assertNotNull(provider.getNavigatableForItem(item))
        } finally {
            provider.dispose()
        }
    }

    // ─── Presentation ─────────────────────────────────────────────────────

    fun testItemPresentationShowsFileNameAndValue() {
        myFixture.configureByFile("basic-project/en.json")
        val item = collectItems("payments.checkout").single()

        val presentation = runSuspending { item.presentation() }

        assertEquals("en.json  —  \"Pay now\"", presentation.text)
    }

    fun testItemPresentationTruncatesLongValues() {
        val longValue = "x".repeat(200)
        val item = JsonKeySeItem(ResolvedKeyDefinition(LightVirtualFile("long.json"), 0, longValue))

        val text = item.presentableText()

        assertEquals("long.json  —  \"${"x".repeat(77)}…\"", text)
    }

    // ─── Factory ──────────────────────────────────────────────────────────

    fun testFactoryIsRegisteredInPluginDescriptor() {
        val registered = SeItemsProviderFactory.EP_NAME.extensionList.filterIsInstance<JsonKeySeItemsProviderFactory>()

        assertEquals("Expected the factory to be registered exactly once", 1, registered.size)
    }

    fun testFactoryCreatesProviderOnlyWithProject() {
        val factory = JsonKeySeItemsProviderFactory()

        val withProject = runSuspending { factory.getItemsProvider(project, DataContext.EMPTY_CONTEXT) }
        val withoutProject = runSuspending { factory.getItemsProvider(null, DataContext.EMPTY_CONTEXT) }

        try {
            assertEquals(JSON_KEY_SEARCH_PROVIDER_ID, factory.id)
            assertEquals(JSON_KEY_SEARCH_PROVIDER_ID, withProject?.id)
            assertNull("No provider expected without a project", withoutProject)
        } finally {
            withProject?.dispose()
        }
    }
}
