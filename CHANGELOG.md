<!-- Keep a Changelog guide -> https://keepachangelog.com -->

# JSON Finder Changelog

## [Unreleased]

## [2.0.0] - 2026-12-23

### Added

- Settings to report unresolved keys anywhere again (1.x behavior) and to declare project-specific translation functions
- Keys passed to a translator bound to a prefix are resolved relative to it: next-intl `useTranslations('auth')` / `getTranslations('auth')`, react-i18next `useTranslation(ns, { keyPrefix })`, i18next `getFixedT(lng, ns, prefix)` and Transloco `*transloco="let t; read: 'auth'"`. `t('login.button')` then resolves to `auth.login.button` for warnings, quick-fixes, navigation and hover, and single-segment keys such as `t('title')` are checked too

### Changed

- Unresolved JSON keys are now only reported for strings used as i18n keys: translation calls (`$t`, `t`, `i18n.t`, `__`, `trans`…), i18n attributes (`i18nKey`, `keypath`, `v-t`, `translate`…), message descriptors (`<FormattedMessage id>`, `formatMessage({ id })`) and translation pipes or filters (`| translate`, `| trans`, `| t`). Config keys, event names or CSS classes that look like `word.word` are no longer flagged. Supports vue-i18n, i18next, next-intl, react-intl, Angular (ngx-translate, Transloco), svelte-i18n, Laravel, Symfony/Twig, Shopify Liquid, Ember, Rails and Flutter. Navigation and hover still work on every dotted string that matches a key
- Search Everywhere now uses the native items provider API of the new Search Everywhere popup instead of the deprecated `SearchEverywhereContributor`
- Verified compatibility with IntelliJ IDEA 2026.2 and 2026.3 (builds 262–263)
- More generated or vendored folders are excluded from indexing by default (`dist`, `coverage`, `vendor`, `.nuxt`, `.output`, `.next`, `.svelte-kit`, `.angular`…), and dependencies the IDE treats as libraries are skipped

### Fixed

- JSON files could be left out of the index, so their keys were reported as unresolved, when several projects were open: the settings of another project were sometimes used to decide whether to index a file. The index is rebuilt once after updating
- The "Replace with" quick-fix keeps the original quote style instead of always inserting double quotes, which broke Vue attributes such as `:label="$t('…')"`

### Removed

- Support for IDE versions older than 2026.2 (build 262); JSON Finder 1.1.0 remains available for IntelliJ IDEA 2025.2 to 2026.1

## [1.1.0] - 2026-12-10

### Changed

- Verified compatibility with IntelliJ IDEA 2026.1, 2026.2 and 2026.3 (builds 261–263)

### Dependency & tooling updates

- Kotlin 2.5.0
- IntelliJ Platform Gradle Plugin 2.20.1
- Qodana 2026.3.2
- Gradle wrapper 9.9.3

## [1.0.0] - 2026-06-18

### Dependency & tooling updates

- Kotlin 2.4.0
- IntelliJ Platform Gradle Plugin 2.16.0
- Qodana 2026.1.3
- Gradle wrapper 9.5.1

## [0.0.1] - 2026-06-17

### Added

- Background indexing of dotted-path JSON keys across the project using IntelliJ's `FileBasedIndex`; index updates incrementally on file change
- Cmd+Click (Ctrl+Click) navigation from any string literal containing a dotted path to the matching JSON key definition; disambiguation popup when multiple matches exist
- Hover preview showing the resolved JSON value for the key under the cursor
- Inline warnings on unresolved dotted-path keys with fuzzy "did you mean?" quick-fix suggestions (Levenshtein + segment-aware matching)
- "JSON Keys" custom search scope for filtering Find in Files results to JSON key definitions
- Search Everywhere integration — search JSON keys by name from the global search dialog
- Per-project settings UI to configure include/exclude glob patterns, restricting the index to the relevant JSON files in non-standard project structures
- Compatible with IntelliJ IDEA, WebStorm, and all JetBrains IDEs 2025.1+

[Unreleased]: https://github.com/valentincre/IntelliJ-plugin-JSON-Finder/compare/2.0.0...HEAD
[2.0.0]: https://github.com/valentincre/IntelliJ-plugin-JSON-Finder/compare/1.1.0...2.0.0
[1.1.0]: https://github.com/valentincre/IntelliJ-plugin-JSON-Finder/compare/1.0.0...1.1.0
[1.0.0]: https://github.com/valentincre/IntelliJ-plugin-JSON-Finder/compare/0.0.1...1.0.0
[0.0.1]: https://github.com/valentincre/IntelliJ-plugin-JSON-Finder/commits/0.0.1
