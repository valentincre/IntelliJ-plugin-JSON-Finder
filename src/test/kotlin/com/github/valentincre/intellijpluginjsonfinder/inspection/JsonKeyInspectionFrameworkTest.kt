package com.github.valentincre.intellijpluginjsonfinder.inspection

import com.github.valentincre.intellijpluginjsonfinder.documentation.JsonKeyDocumentationTargetProvider
import com.github.valentincre.intellijpluginjsonfinder.navigation.JsonKeyGotoHandler
import com.intellij.codeInsight.daemon.impl.HighlightInfo
import com.intellij.testFramework.fixtures.BasePlatformTestCase

// End-to-end checks of the i18n-only reporting with real JS/TS, JSX and Vue PSI (JavaScript and
// Vue plugins are loaded for tests only). Runs the full highlighting pass, injected fragments included.
class JsonKeyInspectionFrameworkTest : BasePlatformTestCase() {

    override fun getTestDataPath() = "src/test/testData/annotator"

    override fun setUp() {
        super.setUp()
        myFixture.enableInspections(JsonKeyInspection::class.java)
        myFixture.configureByFile("en.json")
    }

    // Returns the keys reported as unresolved in a file with the given name and content.
    private fun reportedKeys(fileName: String, content: String): Set<String> {
        myFixture.configureByText(fileName, content)
        return myFixture.doHighlighting()
            .mapNotNull { it.unresolvedKey() }
            .toSet()
    }

    private fun HighlightInfo.unresolvedKey(): String? =
        description?.let { Regex("""Unresolved JSON key: '([^']+)'""").find(it)?.groupValues?.get(1) }

    fun testVueSingleFileComponent() {
        val keys = reportedKeys(
            "App.vue",
            """
            <template>
              <h1>{{ ${'$'}t('missing.interpolation') }}</h1>
              <Button :label="${'$'}t('missing.bound.attribute')" />
              <p v-t="'missing.directive'"></p>
              <i18n-t keypath="missing.keypath" tag="p" />
              <h2>{{ ${'$'}t('auth.login.button') }}</h2>
              <div :class="'not.a.key'"></div>
              <Comp name="not.a.component.prop" />
            </template>

            <script setup lang="ts">
            const { t } = useI18n()
            const label = t('missing.script.call')
            const ok = t('auth.login.button')
            const config = useRuntimeConfig('not.a.config.key')
            const route = { name: 'not.a.route.name' }
            emit('not.an.event', label, ok, config, route)
            </script>
            """.trimIndent(),
        )

        assertEquals(
            setOf(
                "missing.interpolation",
                "missing.bound.attribute",
                "missing.directive",
                "missing.keypath",
                "missing.script.call",
            ),
            keys,
        )
    }

    fun testTypeScriptFile() {
        val keys = reportedKeys(
            "service.ts",
            """
            export function labels(i18n: any, config: any, translate: any) {
              return [
                i18n.t('missing.i18next'),
                translate.instant('missing.ngx.translate'),
                config.get('not.a.config.key'),
                import.meta.env['not.an.env.key'],
              ]
            }
            """.trimIndent(),
        )

        assertEquals(setOf("missing.i18next", "missing.ngx.translate"), keys)
    }

    fun testReactComponent() {
        val keys = reportedKeys(
            "Login.tsx",
            """
            export const Login = ({ t, intl }: any) => (
              <form data-testid="not.a.test.id" className="not.a.class">
                <Trans i18nKey="missing.trans" />
                <FormattedMessage id="missing.formatted.message" />
                <button title={intl.formatMessage({ id: 'missing.descriptor' })}>{t('auth.login.button')}</button>
              </form>
            )
            """.trimIndent(),
        )

        assertEquals(setOf("missing.trans", "missing.formatted.message", "missing.descriptor"), keys)
    }

    // ─── Translators bound to a prefix ───────────────────────────────────────

    fun testNextIntlNamespacedTranslators() {
        val keys = reportedKeys(
            "Pages.tsx",
            """
            export function Login() {
              const t = useTranslations('auth')
              return <button title={t('login.missing')}>{t('login.button')}</button>
            }

            export function Dashboard() {
              const t = useTranslations('dashboard')
              return <h1 title={t('subtitle')}>{t('title')}</h1>
            }
            """.trimIndent(),
        )

        assertEquals(setOf("auth.login.missing", "dashboard.subtitle"), keys)
    }

    fun testKeyAsWrittenIsAcceptedWhenThePrefixedKeyDoesNotExist() {
        val keys = reportedKeys(
            "Login.tsx",
            """
            export function Login() {
              const t = useTranslations('auth')
              return <h1>{t('dashboard.title')}</h1>
            }
            """.trimIndent(),
        )

        assertTrue("The key as written exists, so it must not be reported: $keys", keys.isEmpty())
    }

    fun testReactI18nextKeyPrefix() {
        val keys = reportedKeys(
            "Login.tsx",
            """
            export function Login() {
              const { t: tLogin } = useTranslation('common', { keyPrefix: 'auth.login' })
              return <button title={tLogin('missing')}>{tLogin('button')}</button>
            }
            """.trimIndent(),
        )

        assertEquals(setOf("auth.login.missing"), keys)
    }

    fun testSingleSegmentStringsWithoutPrefixedTranslatorAreIgnored() {
        val keys = reportedKeys(
            "Plain.tsx",
            """
            export function Plain() {
              const { t } = useTranslation()
              return <div className={'missing'}>{t('missing')}</div>
            }
            """.trimIndent(),
        )

        assertTrue("A single word is only a key when the translator has a prefix: $keys", keys.isEmpty())
    }

    fun testQuickFixSuggestsKeysRelativeToThePrefix() {
        myFixture.configureByText(
            "Login.tsx",
            """
            export function Login() {
              const t = useTranslations('auth')
              return <button>{t('login.<caret>btn')}</button>
            }
            """.trimIndent(),
        )
        myFixture.doHighlighting()

        val fixes = myFixture.getAllQuickFixes().map { it.text }
        assertTrue("Expected a relative suggestion, got: $fixes", fixes.contains("Replace with 'login.button'"))
        assertFalse("The prefix must not be repeated, got: $fixes", fixes.any { it.contains("auth.login.button") })
    }

    fun testNavigationAndHoverResolveThePrefixedKey() {
        myFixture.configureByText(
            "Dashboard.tsx",
            """
            export function Dashboard() {
              const t = useTranslations('dashboard')
              return <h1>{t('ti<caret>tle')}</h1>
            }
            """.trimIndent(),
        )
        val offset = myFixture.caretOffset
        val element = checkNotNull(myFixture.file.findElementAt(offset))

        val targets = JsonKeyGotoHandler().getGotoDeclarationTargets(element, offset, myFixture.editor)
        assertEquals("en.json", targets?.singleOrNull()?.containingFile?.name)

        val documentation = JsonKeyDocumentationTargetProvider().documentationTargets(myFixture.file, offset)
        assertEquals(1, documentation.size)
    }
}
