package com.github.valentincre.intellijpluginjsonfinder.settings

import com.intellij.openapi.components.PersistentStateComponent
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.State
import com.intellij.openapi.components.Storage

@State(name = "JsonFinderSettings", storages = [Storage("jsonFinderSettings.xml")])
@Service(Service.Level.PROJECT)
class JsonFinderSettings : PersistentStateComponent<JsonFinderSettings.State> {

    companion object {
        val DEFAULT_INCLUDE_PATTERNS = listOf("**/*.{js,ts,jsx,tsx,cjs,cts,mjs,mts,html,vue,json}")
        val DEFAULT_EXCLUDE_PATTERNS = listOf(
            "**/package.json",
            "**/project.json",
            "**/tsconfig*.json",
            "**/jest.config.*",
            "**/eslint*",
            "**/prettier*",
            "**/node_modules/**",
            // Generated or vendored folders, in case the IDE does not already exclude them
            "**/bower_components/**",
            "**/vendor/**",
            "**/dist/**",
            "**/coverage/**",
            "**/.nuxt/**",
            "**/.output/**",
            "**/.next/**",
            "**/.svelte-kit/**",
            "**/.angular/**",
            "**/.turbo/**",
            "**/.cache/**",
            "**/storybook-static/**",
        )
    }

    data class State(
        var isEnabled: Boolean = true,
        var includePatterns: List<String> = DEFAULT_INCLUDE_PATTERNS,
        var excludePatterns: List<String> = DEFAULT_EXCLUDE_PATTERNS,
        // Report unresolved keys only for literals used as i18n keys; false restores the 1.x behavior
        var reportOnlyI18nUsages: Boolean = true,
        // Project-specific translation functions, in addition to I18nContextDetector.DEFAULT_TRANSLATION_FUNCTIONS
        var translationFunctions: List<String> = emptyList(),
    )

    private var state = State()

    override fun getState(): State = state

    override fun loadState(state: State) {
        this.state = state
    }
}
