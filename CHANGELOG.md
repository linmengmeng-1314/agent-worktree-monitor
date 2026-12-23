# Changelog

## 0.2.7

- Localization: the UI is now bilingual — English by default, Simplified Chinese when the IDE language is Chinese; all panel, menu, dialog, empty-state and status-bar texts moved to a resource bundle
- Behavior: refresh requests arriving while a scan is running are no longer dropped — one follow-up lightweight rescan runs after the current scan finishes, so changes made mid-scan are picked up promptly
- Polish: empty states offer a "Rescan" action link; the list/details splitter position is remembered across restarts

## 0.2.6

- Feature: right-click a worktree to open it in a new IDEA window as a project — native commit / push / log stay one click away while the panel remains read-only
- UI: the tool window is rebuilt on native platform components — `SimpleToolWindowPanel` skeleton, icon `ActionToolbar` (refresh / auto-refresh toggle / interval combo), `JBTabbedPane`, one-pixel splitter, and an `ActionPopupMenu` for the right-click menu
- UI: rendering switched from hand-built HTML to `SimpleColoredComponent` with platform `FileStatus` colors — light/dark theme aware and following the IDE's VCS color settings; file names carry type icons; +/- line counts are colored
- UI: empty states via status text (no changes / no overlap / scan failed); type-to-filter (SpeedSearch) on the worktree list and both tables
- UX: the tool window opens automatically on first run in a multi-worktree project
- Docs: bilingual README screenshots (dark-theme overview, double-click diff, context menu)
- The plugin now depends on the `com.intellij.modules.vcs` platform module (source of the shared file-status colors)

## 0.2.5

- Compatibility: `since-build` lowered to 253 — the plugin now installs on IntelliJ IDEA 2025.3 and newer (previously required 2026.2+)
- Fixed: the right-click base-branch menu is now built when it opens (it was constructed once at startup and never became usable)
- Hardening: git whitelist second-level validation — `git worktree` only permits `list`; `git branch` rejects non-option arguments, blocking write forms such as worktree remove or branch creation
- Performance: untracked-file line counting caps file size at 1 MB (larger files count as 0 lines), so auto refresh no longer reads large files fully into memory

## 0.2.4

- Fixed: plugin icon now located at `META-INF/pluginIcon.svg` (required by the IDE; previously at the JAR root it always showed a placeholder plug)
- Fixed: full exception details are now logged and shown when a scan fails (previously displayed as "扫描失败:null")
- Git executor unwraps asynchronous read failures to report the real cause

## 0.2.3

- Plugin icon flattened to solid colors: the IDE Plugins list failed to render the gradient version and showed a placeholder
- What's New (Marketplace / plugin details) is now populated automatically from this changelog

## 0.2.2

- Marketplace readiness: English-first plugin description, vendor contact info, 40×40 plugin icon
- Git process timeout (15 s) to prevent leaked processes; atomic refresh guard
- Documentation: English README, Chinese README (README.zh-CN.md), EULA, this changelog
- CI (GitHub Actions): build + test on push

## 0.2.1

- File list shows the file name first with the directory as a gray suffix; full relative path on hover (matches the built-in Git tool window); applied to the Overlap tab as well
- Renamed files display as `new name ← old path`

## 0.2.0

- Base branch per worktree (right-click to configure; defaults to the main worktree branch), committed change statistics via `base...HEAD`, merged with uncommitted changes per file without double counting
- Cross-worktree overlap detection (files modified by two or more worktrees) with an Overlap tab
- Auto refresh (5/10/30/60 s, signature-based, refresh on window activation, can be disabled)
- Distinct tool window icon

## 0.1.0

- Initial release: worktree discovery, overview panel, change file list, native diff on double-click, manual refresh
