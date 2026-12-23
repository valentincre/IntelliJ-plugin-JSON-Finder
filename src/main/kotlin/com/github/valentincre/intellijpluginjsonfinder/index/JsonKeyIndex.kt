package com.github.valentincre.intellijpluginjsonfinder.index

import com.github.valentincre.intellijpluginjsonfinder.settings.JsonFinderSettings
import com.intellij.openapi.components.service
import com.intellij.openapi.project.Project
import com.intellij.openapi.project.ProjectManager
import com.intellij.openapi.roots.ProjectFileIndex
import com.intellij.openapi.roots.ProjectRootManager
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.util.indexing.DataIndexer
import com.intellij.util.indexing.FileBasedIndex
import com.intellij.util.indexing.FileBasedIndexExtension
import com.intellij.util.indexing.FileContent
import com.intellij.util.indexing.ID
import com.intellij.util.indexing.IndexedFile
import com.intellij.util.io.DataExternalizer
import com.intellij.util.io.EnumeratorStringDescriptor
import com.intellij.util.io.IOUtil
import com.intellij.util.io.KeyDescriptor
import java.io.DataInput
import java.io.DataOutput

/**
 * FileBasedIndexExtension that indexes all JSON keys as dotted paths across the project.
 *
 * Index key:   String — full dotted path, lowercase, no leading/trailing dots.
 * Index value: List<JsonKeyEntry> — one entry per file occurrence of that key path.
 *
 * Persistence is handled automatically by the IntelliJ platform; the index survives IDE restarts
 * without a full re-index (AC 2). VFS events trigger incremental updates automatically (AC 3).
 *
 * Include/exclude patterns are read from JsonFinderSettings at filter time so that changes
 * in Settings take effect after the next requestRebuild() call without an IDE restart (AC 1, 4, 5).
 * The settings come from the project the platform is indexing the file for, and only files in that
 * project's content are accepted (libraries such as node_modules and excluded folders are skipped).
 */
class JsonKeyIndex : FileBasedIndexExtension<String, List<JsonKeyEntry>>() {

    companion object {
        private const val INDEX_VERSION = 3  // 2: reads settings glob patterns; 3: filters with the project being indexed
    }

    override fun getName(): ID<String, List<JsonKeyEntry>> = KEY

    override fun getVersion(): Int = INDEX_VERSION

    override fun dependsOnFileContent(): Boolean = true

    override fun getIndexer(): DataIndexer<String, List<JsonKeyEntry>, FileContent> = JsonKeyIndexer()

    override fun getKeyDescriptor(): KeyDescriptor<String> = EnumeratorStringDescriptor.INSTANCE

    override fun getValueExternalizer(): DataExternalizer<List<JsonKeyEntry>> = JsonKeyEntryListExternalizer

    override fun getInputFilter(): FileBasedIndex.InputFilter = object : FileBasedIndex.ProjectSpecificInputFilter {
        // The platform passes the project being indexed: its settings decide, no guessing needed
        override fun acceptInput(file: IndexedFile): Boolean =
            accepts(file.file, file.project ?: guessOwningProject(file.file))

        override fun acceptInput(file: VirtualFile): Boolean = accepts(file, guessOwningProject(file))
    }

    // Fallback for callers without a project: the open project whose content contains the file.
    // Never falls back to an unrelated project, whose settings (e.g. plugin disabled) would wrongly apply.
    private fun guessOwningProject(file: VirtualFile): Project? =
        ProjectManager.getInstance().openProjects
            .filter { !it.isDisposed }
            .firstOrNull { ProjectFileIndex.getInstance(it).isInContent(file) }

    private fun accepts(file: VirtualFile, project: Project?): Boolean {
        if (file.extension?.lowercase() != "json") return false
        if (project == null || project.isDisposed) return false
        // Only the project's own files: dependencies the IDE registers as libraries (node_modules,
        // vendor, Pods…) are skipped, and excluded folders (build outputs…) are never indexed.
        if (!ProjectFileIndex.getInstance(project).isInContent(file)) return false
        val settings = project.service<JsonFinderSettings>().state
        if (!settings.isEnabled) return false
        val basePath = project.basePath
            ?: ProjectRootManager.getInstance(project).contentRoots.firstOrNull()?.path
        return matchesInclude(file, settings.includePatterns, basePath) &&
            !matchesExclude(file, settings.excludePatterns, basePath)
    }

    private fun matchesInclude(file: VirtualFile, patterns: List<String>, basePath: String?): Boolean {
        if (patterns.isEmpty()) return false
        return matchesAny(file, patterns, basePath)
    }

    private fun matchesExclude(file: VirtualFile, patterns: List<String>, basePath: String?): Boolean {
        if (patterns.isEmpty()) return false
        return matchesAny(file, patterns, basePath)
    }

    // Returns true if the file matches any of the given glob patterns.
    // Patterns are matched against both the relative path from the project root (for patterns like
    // "src/i18n/**/*.json") and the absolute path (for patterns like "**/*.json").
    // Relative path is computed via string prefix removal rather than Paths.relativize() to avoid
    // IllegalArgumentException on macOS where /var/ and /private/var/ are symlinked differently.
    private fun matchesAny(file: VirtualFile, patterns: List<String>, basePath: String?): Boolean {
        val filePath = file.path
        val absolutePath = java.nio.file.Paths.get(filePath)
        val relativePath = if (basePath != null) {
            val normalizedBase = if (basePath.endsWith("/")) basePath else "$basePath/"
            if (filePath.startsWith(normalizedBase)) {
                runCatching { java.nio.file.Paths.get(filePath.removePrefix(normalizedBase)) }.getOrNull()
            } else null
        } else null
        return patterns.any { pattern ->
            runCatching {
                val fs = java.nio.file.FileSystems.getDefault()
                val matcher = fs.getPathMatcher("glob:$pattern")
                // Prepend **/ so that relative patterns like "src/**/*.json" also match against
                // absolute paths ("/project/src/i18n/en.json") when no relative path is available.
                val absoluteMatcher = fs.getPathMatcher("glob:**/$pattern")
                (relativePath != null && matcher.matches(relativePath))
                        || matcher.matches(absolutePath)
                        || absoluteMatcher.matches(absolutePath)
            }.getOrDefault(false)
        }
    }
}

/**
 * Serializer/deserializer for List<JsonKeyEntry> values stored in the FileBasedIndex.
 * Uses IOUtil for UTF I/O to handle strings longer than 65535 chars.
 */
private object JsonKeyEntryListExternalizer : DataExternalizer<List<JsonKeyEntry>> {

    override fun save(out: DataOutput, value: List<JsonKeyEntry>) {
        out.writeInt(value.size)
        for (entry in value) {
            out.writeInt(entry.offset)
            IOUtil.writeUTF(out, entry.resolvedValue)
        }
    }

    override fun read(input: DataInput): List<JsonKeyEntry> {
        val size = input.readInt()
        if (size < 0) return emptyList()
        return List(size) {
            JsonKeyEntry(
                offset = input.readInt(),
                resolvedValue = IOUtil.readUTF(input),
            )
        }
    }
}

val KEY: ID<String, List<JsonKeyEntry>> = ID.create("JsonKeyIndex")