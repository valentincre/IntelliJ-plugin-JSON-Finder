package com.github.valentincre.intellijpluginjsonfinder.settings

import com.github.valentincre.intellijpluginjsonfinder.index.KEY
import com.github.valentincre.intellijpluginjsonfinder.util.I18nContextDetector
import com.intellij.codeInsight.daemon.DaemonCodeAnalyzer
import com.intellij.openapi.components.service
import com.intellij.openapi.options.Configurable
import com.intellij.openapi.project.Project
import com.intellij.util.indexing.FileBasedIndex
import com.intellij.ui.components.JBCheckBox
import com.intellij.ui.components.JBLabel
import com.intellij.ui.components.JBScrollPane
import com.intellij.ui.components.JBTextArea
import com.intellij.util.ui.FormBuilder
import com.intellij.util.ui.UIUtil
import javax.swing.JComponent
import javax.swing.JPanel

class JsonFinderConfigurable(private val project: Project) : Configurable {

    private var panel: JPanel? = null
    private var enabledCheckBox: JBCheckBox? = null
    private var includeArea: JBTextArea? = null
    private var excludeArea: JBTextArea? = null
    private var onlyI18nCheckBox: JBCheckBox? = null
    private var functionsArea: JBTextArea? = null

    override fun getDisplayName(): String = "JSON Finder"

    override fun createComponent(): JComponent {
        val checkBox = JBCheckBox("Enable JSON Finder for this project")
        val include = JBTextArea(8, 40)
        val exclude = JBTextArea(8, 40)
        val onlyI18n = JBCheckBox("Report unresolved keys only when used as i18n keys")
        val functions = JBTextArea(4, 40)
        enabledCheckBox = checkBox
        includeArea = include
        excludeArea = exclude
        onlyI18nCheckBox = onlyI18n
        functionsArea = functions
        onlyI18n.addActionListener { functions.isEnabled = onlyI18n.isSelected }
        val builtIns = I18nContextDetector.DEFAULT_TRANSLATION_FUNCTIONS.joinToString(", ")
        panel = FormBuilder.createFormBuilder()
            .addComponent(checkBox)
            .addLabeledComponent(JBLabel("Include patterns (one per line):"), JBScrollPane(include), true)
            .addLabeledComponent(JBLabel("Exclude patterns (one per line):"), JBScrollPane(exclude), true)
            .addSeparator()
            .addComponent(onlyI18n)
            .addComponent(
                JBLabel(
                    "<html>Dotted strings such as <code>'auth.login'</code> are checked inside translation calls " +
                        $$"(<code>$t('…')</code>, <code>i18n.t('…')</code>…), i18n attributes " +
                        "(<code>i18nKey</code>, <code>keypath</code>, <code>v-t</code>…) and pipes " +
                        "(<code>| translate</code>). Navigation and hover work everywhere.</html>",
                    UIUtil.ComponentStyle.SMALL,
                    UIUtil.FontColor.BRIGHTER,
                ).apply { setCopyable(true) }
            )
            .addLabeledComponent(
                JBLabel("Additional translation functions (one per line):"),
                JBScrollPane(functions),
                true,
            )
            .addComponent(
                JBLabel(
                    "<html>Built-in: $builtIns</html>",
                    UIUtil.ComponentStyle.SMALL,
                    UIUtil.FontColor.BRIGHTER,
                ).apply { setCopyable(true) }
            )
            .addComponentFillVertically(JPanel(), 0)
            .panel
        reset()
        return panel!!
    }

    override fun isModified(): Boolean {
        val settings = project.service<JsonFinderSettings>().state
        return enabledCheckBox?.isSelected != settings.isEnabled ||
            parseLines(includeArea?.text) != settings.includePatterns ||
            parseLines(excludeArea?.text) != settings.excludePatterns ||
            onlyI18nCheckBox?.isSelected != settings.reportOnlyI18nUsages ||
            parseFunctions(functionsArea?.text) != settings.translationFunctions
    }

    override fun apply() {
        val settings = project.service<JsonFinderSettings>()
        val previous = settings.state
        val updated = JsonFinderSettings.State(
            isEnabled = enabledCheckBox?.isSelected ?: true,
            includePatterns = parseLines(includeArea?.text),
            excludePatterns = parseLines(excludeArea?.text),
            reportOnlyI18nUsages = onlyI18nCheckBox?.isSelected ?: true,
            translationFunctions = parseFunctions(functionsArea?.text),
        )
        settings.loadState(updated)
        // Only the file patterns change what gets indexed; the other settings just need a re-highlight
        if (updated.includePatterns != previous.includePatterns || updated.excludePatterns != previous.excludePatterns) {
            FileBasedIndex.getInstance().requestRebuild(KEY)
        }
        DaemonCodeAnalyzer.getInstance(project).restart("JSON Finder settings changed")
    }

    override fun reset() {
        val state = project.service<JsonFinderSettings>().state
        enabledCheckBox?.isSelected = state.isEnabled
        includeArea?.text = state.includePatterns.joinToString("\n")
        excludeArea?.text = state.excludePatterns.joinToString("\n")
        onlyI18nCheckBox?.isSelected = state.reportOnlyI18nUsages
        functionsArea?.text = state.translationFunctions.joinToString("\n")
        functionsArea?.isEnabled = state.reportOnlyI18nUsages
    }

    override fun disposeUIResources() {
        panel = null
        enabledCheckBox = null
        includeArea = null
        excludeArea = null
        onlyI18nCheckBox = null
        functionsArea = null
    }

    private fun parseLines(text: String?): List<String> =
        text?.lines()?.map { it.trim() }?.filter { it.isNotEmpty() } ?: emptyList()

    private fun parseFunctions(text: String?): List<String> =
        I18nContextDetector.sanitizeFunctionNames(parseLines(text))
}
