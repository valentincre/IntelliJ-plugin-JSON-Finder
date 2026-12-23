package com.github.valentincre.intellijpluginjsonfinder.inspection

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
}
