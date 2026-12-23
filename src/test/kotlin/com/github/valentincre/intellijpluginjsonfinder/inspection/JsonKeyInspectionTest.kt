package com.github.valentincre.intellijpluginjsonfinder.inspection

import com.github.valentincre.intellijpluginjsonfinder.settings.JsonFinderSettings
import com.github.valentincre.intellijpluginjsonfinder.util.KeyPathUtil
import com.intellij.codeInspection.InspectionManager
import com.intellij.codeInspection.ProblemDescriptor
import com.intellij.codeInspection.ProblemsHolder
import com.intellij.openapi.command.WriteCommandAction
import com.intellij.openapi.components.service
import com.intellij.psi.PsiElement
import com.intellij.testFramework.fixtures.BasePlatformTestCase

// Integration tests for JsonKeyInspection (Story 5.1 / 7.2).
// Tests call buildVisitor() directly via ProblemsHolder — avoids relying on doHighlighting()
// dispatch which is unreliable for language="" inspections in IntelliJ 2025.2 tests.
//
// i18n usages are written in HTML (available without extra plugins in tests), e.g. the Angular
// `translate` attribute or a `{{ $t('…') }}` interpolation; the context detection itself is
// covered for every supported library by I18nContextDetectorTest.
class JsonKeyInspectionTest : BasePlatformTestCase() {

    override fun getTestDataPath() = "src/test/testData/annotator"

    private val settings get() = project.service<JsonFinderSettings>()

    private lateinit var originalSettings: JsonFinderSettings.State

    override fun setUp() {
        super.setUp()
        originalSettings = settings.state.copy()
    }

    override fun tearDown() {
        try {
            settings.loadState(originalSettings)
        } finally {
            super.tearDown()
        }
    }

    // Runs the inspection visitor on the element at the caret and its ancestors, the way the
    // inspection pass visits every PSI element, and returns the collected problem descriptors.
    private fun inspectAtCaret(): List<ProblemDescriptor> {
        val manager = InspectionManager.getInstance(project)
        val holder = ProblemsHolder(manager, myFixture.file, false)
        val visitor = JsonKeyInspection().buildVisitor(holder, false)
        val leaf = checkNotNull(myFixture.file.findElementAt(myFixture.caretOffset)) {
            "No element at caret offset"
        }
        generateSequence(leaf) { it.parent }.take(3).forEach { it.accept(visitor) }
        return holder.results
    }

    private fun configureI18nUsage(key: String) =
        myFixture.configureByText("consumer.html", """<span translate="<caret>$key"></span>""")

    // ─── Broken key ───────────────────────────────────────────────────────

    fun testBrokenKeyProducesProblem() {
        myFixture.configureByFile("en.json")
        configureI18nUsage("auth.login.missing")
        val problems = inspectAtCaret()
        assertEquals("Expected one problem for broken key 'auth.login.missing'", 1, problems.size)
        assertTrue(
            "Problem description must contain the key name",
            problems.single().descriptionTemplate.contains("auth.login.missing"),
        )
    }

    // ─── Valid key ────────────────────────────────────────────────────────

    fun testValidKeyProducesNoProblem() {
        myFixture.configureByFile("en.json")
        configureI18nUsage("auth.login.button")
        val problems = inspectAtCaret()
        assertTrue("Expected no problem for valid key 'auth.login.button'", problems.isEmpty())
    }

    // ─── Outside an i18n context (2.0.0) ──────────────────────────────────

    fun testDottedStringOutsideI18nContextProducesNoProblem() {
        myFixture.configureByFile("en.json")
        myFixture.configureByText("consumer.json", """{"ref": "<caret>auth.login.missing"}""")
        val problems = inspectAtCaret()
        assertTrue("Dotted values outside an i18n usage must not be reported", problems.isEmpty())
    }

    fun testUnrelatedHtmlAttributeProducesNoProblem() {
        myFixture.configureByFile("en.json")
        myFixture.configureByText("consumer.html", """<div class="<caret>auth.login.missing"></div>""")
        val problems = inspectAtCaret()
        assertTrue("A dotted class name must not be reported", problems.isEmpty())
    }

    fun testAnyDottedStringIsReportedWhenI18nOnlyModeIsDisabled() {
        settings.loadState(settings.state.copy(reportOnlyI18nUsages = false))
        myFixture.configureByFile("en.json")
        myFixture.configureByText("consumer.json", """{"ref": "<caret>auth.login.missing"}""")
        val problems = inspectAtCaret()
        assertEquals("Legacy mode must report every unresolved dotted string", 1, problems.size)
    }

    fun testCustomTranslationAttributeIsNotRecognizedByDefault() {
        myFixture.configureByFile("en.json")
        myFixture.configureByText("consumer.html", """<span my-i18n="<caret>auth.login.missing"></span>""")
        assertTrue(inspectAtCaret().isEmpty())
    }

    // ─── Non-key-path string ──────────────────────────────────────────────

    fun testNonKeyPathStringProducesNoProblem() {
        configureI18nUsage("plainstring")
        val problems = inspectAtCaret()
        assertTrue("Expected no problem for non-key-path string 'plainstring'", problems.isEmpty())
    }

    // ─── Non-string element ───────────────────────────────────────────────

    fun testInspectionDoesNotCrashOnNonStringElement() {
        myFixture.configureByText("consumer.json", """{"count": <caret>42}""")
        inspectAtCaret()
    }

    // ─── Dynamic string suppression (Story 5.2) ───────────────────────────

    private class BinaryExpressionWrapper(delegate: PsiElement) : PsiElement by delegate

    fun testNonQuotedStringProducesNoProblem() {
        myFixture.configureByText("consumer.json", """{"count": <caret>42}""")
        val problems = inspectAtCaret()
        assertTrue("Expected no problem for non-quoted element", problems.isEmpty())
    }

    fun testKeyPathCandidateBoundaryValues() {
        assertTrue(
            """isKeyPathCandidate("auth.login") must be true""",
            KeyPathUtil.isKeyPathCandidate("auth.login")
        )
        assertFalse(
            """isKeyPathCandidate("prefix.") must be false (trailing dot)""",
            KeyPathUtil.isKeyPathCandidate("prefix.")
        )
        assertFalse(
            """isKeyPathCandidate(".suffix") must be false (leading dot)""",
            KeyPathUtil.isKeyPathCandidate(".suffix")
        )
        assertFalse(
            """isKeyPathCandidate("") must be false""",
            KeyPathUtil.isKeyPathCandidate("")
        )
        assertFalse(
            $$"""isKeyPathCandidate("feature.${x}.label") must be false""",
            KeyPathUtil.isKeyPathCandidate($$"feature.${x}.label")
        )
    }

    fun testPartialPathFragmentWithNoIndexMatchProducesProblem() {
        myFixture.configureByFile("en.json")
        configureI18nUsage("auth.login")
        val problems = inspectAtCaret()
        assertTrue(
            "Expected problem for partial path 'auth.login' absent from the index",
            problems.isNotEmpty(),
        )
        assertTrue(
            "Problem description must contain the key name 'auth.login'",
            problems.any { it.descriptionTemplate.contains("auth.login") },
        )
    }

    fun testBacktickTemplateLiteralProducesNoProblem() {
        myFixture.configureByText("consumer.json", """{"count": <caret>42}""")
        val realElement = checkNotNull(myFixture.file.findElementAt(myFixture.caretOffset)) {
            "No element at caret offset"
        }
        val backtickElement = object : PsiElement by realElement {
            override fun getText(): String = $$"`feature.${featureFlag}.label`"
        }
        val manager = InspectionManager.getInstance(project)
        val holder = ProblemsHolder(manager, myFixture.file, false)
        val visitor = JsonKeyInspection().buildVisitor(holder, false)
        backtickElement.accept(visitor)
        assertTrue(
            "Expected no problem for backtick template literal",
            holder.results.isEmpty(),
        )
    }

    fun testConcatenationParentSuppressesProblem() {
        settings.loadState(settings.state.copy(reportOnlyI18nUsages = false))
        myFixture.configureByFile("en.json")
        myFixture.configureByText("consumer.json", """{"ref": "<caret>auth.login"}""")
        val realElement = checkNotNull(myFixture.file.findElementAt(myFixture.caretOffset)) {
            "No element at caret offset"
        }
        val binaryParent = BinaryExpressionWrapper(realElement)
        val elementInBinaryExpr = object : PsiElement by realElement {
            override fun getParent(): PsiElement = binaryParent
        }
        val manager = InspectionManager.getInstance(project)
        val holder = ProblemsHolder(manager, myFixture.file, false)
        val visitor = JsonKeyInspection().buildVisitor(holder, false)
        elementInBinaryExpr.accept(visitor)
        assertTrue(
            "Expected no problem for 'auth.login' inside a concatenation (Binary) expression",
            holder.results.isEmpty(),
        )
    }

    // ─── Quick-fix suggestions (Story 5.3) ───────────────────────────────────

    fun testBrokenKeyWithSuggestionProducesQuickFix() {
        myFixture.configureByFile("en.json")
        configureI18nUsage("auth.login.btn")
        val problems = inspectAtCaret()
        assertTrue("Expected problem for broken key 'auth.login.btn'", problems.isNotEmpty())
        val fixes = problems.first().fixes?.map { it.name } ?: emptyList()
        assertTrue(
            "Expected quick-fix suggestion containing 'auth.login.button', got: $fixes",
            fixes.any { it.contains("auth.login.button") },
        )
    }

    fun testBrokenKeyWithNoSuggestionHasNoFixes() {
        myFixture.configureByFile("en.json")
        configureI18nUsage("zzz.yyy.xxx.www")
        val problems = inspectAtCaret()
        assertTrue("Expected problem for broken key 'zzz.yyy.xxx.www'", problems.isNotEmpty())
        val fixes = problems.first().fixes ?: emptyArray()
        assertTrue(
            "Expected no quick-fixes for key with no close match",
            fixes.isEmpty(),
        )
    }

    fun testQuickFixReplacesTextInFile() {
        myFixture.configureByFile("en.json")
        myFixture.configureByText("consumer.json", """{"ref": "<caret>auth.login.btn"}""")
        val element = checkNotNull(myFixture.file.findElementAt(myFixture.caretOffset)) {
            "No element at caret offset"
        }
        val fix = JsonKeyNotFoundFix(element, "auth.login.button")
        WriteCommandAction.runWriteCommandAction(myFixture.project) {
            fix.invoke(myFixture.project, myFixture.editor, myFixture.file)
        }
        assertEquals("""{"ref": "auth.login.button"}""", myFixture.file.text)
    }

    fun testQuickFixKeepsSingleQuotes() {
        myFixture.configureByFile("en.json")
        myFixture.configureByText("consumer.json", """{'ref': '<caret>auth.login.btn'}""")
        val element = checkNotNull(myFixture.file.findElementAt(myFixture.caretOffset)) {
            "No element at caret offset"
        }
        val fix = JsonKeyNotFoundFix(element, "auth.login.button")
        WriteCommandAction.runWriteCommandAction(myFixture.project) {
            fix.invoke(myFixture.project, myFixture.editor, myFixture.file)
        }
        assertEquals("""{'ref': 'auth.login.button'}""", myFixture.file.text)
    }

    // ─── Plugin disabled (Story 7.1 — AC3) ───────────────────────────────────

    fun testInspectionProducesNoProblemWhenPluginDisabled() {
        settings.loadState(settings.state.copy(isEnabled = false))
        myFixture.configureByFile("en.json")
        configureI18nUsage("auth.login.missing")
        val problems = inspectAtCaret()
        assertTrue("Expected no problem when plugin is disabled", problems.isEmpty())
    }
}
