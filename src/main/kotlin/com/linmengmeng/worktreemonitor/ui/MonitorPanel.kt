package com.linmengmeng.worktreemonitor.ui

import com.intellij.ide.impl.ProjectUtil
import com.intellij.openapi.Disposable
import com.intellij.openapi.actionSystem.ActionManager
import com.intellij.openapi.actionSystem.ActionToolbar
import com.intellij.openapi.actionSystem.DefaultActionGroup
import com.intellij.openapi.actionSystem.Separator
import com.intellij.openapi.application.ApplicationActivationListener
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.diagnostic.thisLogger
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.Messages
import com.intellij.openapi.ui.SimpleToolWindowPanel
import com.intellij.openapi.wm.IdeFrame
import com.intellij.ui.ListSpeedSearch
import com.intellij.ui.OnePixelSplitter
import com.intellij.ui.TableSpeedSearch
import com.intellij.ui.components.JBLabel
import com.intellij.ui.components.JBList
import com.intellij.ui.components.JBPanel
import com.intellij.ui.components.JBScrollPane
import com.intellij.ui.components.JBTabbedPane
import com.intellij.ui.table.JBTable
import com.intellij.util.ui.JBUI
import com.intellij.util.ui.UIUtil
import com.linmengmeng.worktreemonitor.domain.FileStatus
import com.linmengmeng.worktreemonitor.domain.MergedFileChange
import com.linmengmeng.worktreemonitor.domain.WorktreeInfo
import com.linmengmeng.worktreemonitor.domain.mergedFiles
import com.linmengmeng.worktreemonitor.git.OverlapDetector
import com.linmengmeng.worktreemonitor.git.OverlapItem
import com.linmengmeng.worktreemonitor.git.WorktreeScanner
import com.linmengmeng.worktreemonitor.service.DiffOpener
import com.linmengmeng.worktreemonitor.settings.MonitorSettings
import java.awt.BorderLayout
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import java.nio.file.Files
import java.nio.file.Path
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.zip.CRC32
import javax.swing.DefaultListModel
import javax.swing.JPopupMenu
import javax.swing.ListSelectionModel
import javax.swing.SwingUtilities
import javax.swing.Timer

/**
 * Agent Worktree Monitor 主面板(SimpleToolWindowPanel 骨架,平台原生组件):
 * 上:ActionToolbar(刷新 / 自动刷新开关 / 间隔下拉);中:Tab1 worktree 总览+文件明细(OnePixelSplitter)、
 * Tab2 跨 worktree 重叠;下:状态栏。
 * 所有 git 命令在后台线程执行,结果回 EDT 更新;自动刷新采用轻量签名比对,状态未变化时跳过详细扫描。
 * 着色全部走平台 FileStatus(JBColor 深浅主题自适应),空态走 StatusText,过滤走 SpeedSearch。
 */
class MonitorPanel(private val project: Project) : SimpleToolWindowPanel(true), Disposable {

    private data class ScanResult(
        val rows: List<WorktreeRow>,
        val overlaps: List<OverlapItem>,
        val signature: String
    )

    private val scanner = WorktreeScanner()
    private val executor = com.linmengmeng.worktreemonitor.git.GitCommandExecutor()
    private val diffOpener = DiffOpener(project)
    private val settings = MonitorSettings.getInstance(project)

    private val worktreeListModel = DefaultListModel<WorktreeRow>()

    /** 右键菜单依赖当前选中项,须在弹出时动态构建;init 时赋值一次会永远读到空选中 */
    private val worktreeList: JBList<WorktreeRow> = object : JBList<WorktreeRow>(worktreeListModel) {
        override fun getComponentPopupMenu(): JPopupMenu = createWorktreeMenu()
    }
    private val fileTableModel = FileTableModel()
    private val fileTable = JBTable(fileTableModel)
    private val overlapTableModel = OverlapTableModel()
    private val overlapTable = JBTable(overlapTableModel)
    private val statusLabel = JBLabel("未刷新")
    private lateinit var actionToolbar: ActionToolbar

    private val refreshing = java.util.concurrent.atomic.AtomicBoolean(false)
    private var lastWorktrees: List<WorktreeInfo> = emptyList()
    private var lastSignature: String? = null
    private var autoTimer: Timer? = null

    init {
        worktreeList.cellRenderer = WorktreeListRenderer()
        worktreeList.selectionMode = ListSelectionModel.SINGLE_SELECTION
        worktreeList.fixedCellHeight = JBUI.scale(40)
        worktreeList.setEmptyText("未刷新")
        worktreeList.addListSelectionListener { updateFileTable() }
        ListSpeedSearch(worktreeList) { row -> row.info.branchDisplayName + " " + row.info.path }

        fileTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION)
        fileTable.rowHeight = JBUI.scale(24)
        fileTable.columnModel.getColumn(0).apply {
            preferredWidth = 380
            cellRenderer = FileTablePathCellRenderer(fileTableModel)
        }
        fileTable.columnModel.getColumn(1).apply {
            preferredWidth = 100
            cellRenderer = GrayedTextCellRenderer()
        }
        fileTable.columnModel.getColumn(2).apply {
            preferredWidth = 110
            cellRenderer = GrayedTextCellRenderer()
        }
        fileTable.columnModel.getColumn(3).apply {
            preferredWidth = 60
            cellRenderer = LineCountCellRenderer(added = true)
        }
        fileTable.columnModel.getColumn(4).apply {
            preferredWidth = 60
            cellRenderer = LineCountCellRenderer(added = false)
        }
        fileTable.emptyText.text = "选择上方 worktree 查看明细"
        fileTable.addMouseListener(object : MouseAdapter() {
            override fun mouseClicked(e: MouseEvent) {
                if (e.clickCount == 2) openSelectedFileDiff()
            }
        })
        TableSpeedSearch(fileTable)

        overlapTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION)
        overlapTable.rowHeight = JBUI.scale(24)
        overlapTable.columnModel.getColumn(0).apply {
            preferredWidth = 340
            cellRenderer = OverlapPathCellRenderer()
        }
        overlapTable.columnModel.getColumn(1).preferredWidth = 140
        overlapTable.columnModel.getColumn(2).apply {
            preferredWidth = 120
            cellRenderer = OverlapStatusCellRenderer(overlapTableModel)
        }
        overlapTable.columnModel.getColumn(3).apply {
            preferredWidth = 110
            cellRenderer = GrayedTextCellRenderer()
        }
        overlapTable.emptyText.text = "无跨 worktree 重叠修改的文件"
        overlapTable.addMouseListener(object : MouseAdapter() {
            override fun mouseClicked(e: MouseEvent) {
                if (e.clickCount == 2) openSelectedOverlapDiff()
            }
        })
        TableSpeedSearch(overlapTable)

        val toolbarGroup = DefaultActionGroup(
            RefreshAction({ refreshing.get() }) { scheduleScan(light = false) },
            Separator.create(),
            AutoRefreshToggleAction({ settings.autoRefreshEnabled }) { enabled ->
                settings.autoRefreshEnabled = enabled
                restartAutoRefresh()
            },
            IntervalComboBoxAction({ settings.autoRefreshIntervalSeconds }) { seconds ->
                settings.autoRefreshIntervalSeconds = seconds
                restartAutoRefresh()
            }
        )
        actionToolbar = ActionManager.getInstance()
            .createActionToolbar("AgentWorktreeMonitorToolbar", toolbarGroup, true)
        actionToolbar.setTargetComponent(this)
        setToolbar(actionToolbar.component)

        // vertical=true 为上下堆叠(与 IDEA Commit 面板同构):上 worktree 列表 45%、下文件明细 55%
        val splitter = OnePixelSplitter(true, 0.45f).apply {
            firstComponent = JBScrollPane(worktreeList)
            secondComponent = JBScrollPane(fileTable)
        }
        val tabs = JBTabbedPane().apply {
            addTab("Worktrees", splitter)
            addTab("重叠", JBScrollPane(overlapTable))
        }

        statusLabel.foreground = UIUtil.getContextHelpForeground()
        statusLabel.border = JBUI.Borders.empty(2, 8)
        val center = JBPanel<JBPanel<*>>(BorderLayout()).apply {
            add(tabs, BorderLayout.CENTER)
            add(statusLabel, BorderLayout.SOUTH)
        }
        setContent(center)

        ApplicationManager.getApplication().messageBus.connect(this).subscribe(
            ApplicationActivationListener.TOPIC,
            object : ApplicationActivationListener {
                override fun applicationActivated(ideFrame: IdeFrame) {
                    scheduleScan(light = true)
                }
            }
        )
        restartAutoRefresh()
    }

    /** 手动刷新入口 */
    fun refresh() = scheduleScan(light = false)

    // ---------- 扫描 ----------

    private fun scheduleScan(light: Boolean) {
        val projectDir = project.basePath?.let { Path.of(it) }
        if (projectDir == null) {
            statusLabel.text = "当前项目无本地目录,无法扫描"
            return
        }
        if (!refreshing.compareAndSet(false, true)) return
        if (!light) statusLabel.text = "扫描中…"
        SwingUtilities.invokeLater { updateToolbarActions() }

        ApplicationManager.getApplication().executeOnPooledThread {
            try {
                if (light) {
                    val signature = computeSignature(projectDir)
                    if (signature != null && signature == lastSignature) {
                        return@executeOnPooledThread
                    }
                }
                val result = fullScan(projectDir)
                SwingUtilities.invokeLater { updateUi(result, projectDir, light) }
            } catch (e: Exception) {
                thisLogger().warn("AgentWorktreeMonitor 扫描失败", e)
                val msg = e.message ?: e.javaClass.simpleName
                SwingUtilities.invokeLater { statusLabel.text = "扫描失败:$msg" }
            } finally {
                refreshing.set(false)
                SwingUtilities.invokeLater { updateToolbarActions() }
            }
        }
    }

    /** 扫描起止时刷新工具栏(RefreshAction 的置灰依赖 presentation 更新,不主动刷会保持旧态;须在 EDT 调用) */
    private fun updateToolbarActions() {
        if (this::actionToolbar.isInitialized) actionToolbar.updateActionsImmediately()
    }

    private fun fullScan(projectDir: Path): ScanResult {
        val worktrees = scanner.scanWorktrees(projectDir)
        lastWorktrees = worktrees

        val defaultBase = worktrees.firstOrNull()
            ?.takeIf { !it.isDetached }?.branchDisplayName
        val rows = worktrees.map { wt ->
            try {
                val explicitBase = settings.baseBranchFor(wt.path)
                val base = explicitBase ?: if (wt.isMainWorktree) null else defaultBase
                WorktreeRow(wt, scanner.scanChanges(wt, base), null)
            } catch (e: Exception) {
                thisLogger().warn("AgentWorktreeMonitor worktree 扫描失败: ${wt.path}", e)
                WorktreeRow(wt, null, e.message ?: e.javaClass.simpleName)
            }
        }
        val overlaps = OverlapDetector.detect(rows.mapNotNull { it.change })
        return ScanResult(rows, overlaps, computeSignature(projectDir) ?: "")
    }

    /**
     * 轻量签名:worktree 列表 + 各 worktree status 输出的 CRC。
     * 签名不变则跳过详细扫描(numstat / 分支 diff / log 都不执行)。
     */
    private fun computeSignature(projectDir: Path): String? {
        return try {
            val sb = StringBuilder()
            val wtResult = executor.execute(projectDir, "worktree", "list", "--porcelain", "-z")
            sb.append(crc(wtResult.stdoutBytes)).append('|')
            for (wt in lastWorktrees) {
                val st = executor.execute(Path.of(wt.path), "status", "--porcelain=v1", "-z", "--untracked-files=all")
                sb.append(crc(st.stdoutBytes)).append('|')
            }
            sb.toString()
        } catch (e: Exception) {
            null
        }
    }

    private fun crc(bytes: ByteArray): Long = CRC32().apply { update(bytes) }.value

    // ---------- UI 更新 ----------

    private fun updateUi(result: ScanResult, projectDir: Path, light: Boolean) {
        lastSignature = result.signature.ifEmpty { null }
        worktreeListModel.removeAllElements()
        result.rows.forEach { worktreeListModel.addElement(it) }
        if (result.rows.isNotEmpty() && worktreeList.selectedIndex < 0) {
            worktreeList.selectedIndex = 0
        }
        overlapTableModel.setRows(flattenOverlaps(result.rows, result.overlaps))
        if (result.rows.isEmpty()) worktreeList.setEmptyText("未发现关联 worktree")

        thisLogger().info(
            "AgentWorktreeMonitor scanned ${result.rows.size} worktrees" +
                ", overlaps=${result.overlaps.size}" + if (light) " (auto)" else ""
        )
        val time = LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm:ss"))
        val overlapPart = if (result.overlaps.isEmpty()) "" else " | 重叠 ${result.overlaps.size} 文件"
        statusLabel.text = "$projectDir | ${result.rows.size} 个 worktree$overlapPart | $time"
    }

    private fun flattenOverlaps(rows: List<WorktreeRow>, overlaps: List<OverlapItem>): List<OverlapRow> =
        overlaps.flatMap { item ->
            item.worktrees.map { info ->
                OverlapRow(item.filePath, info, rows.find { it.info.path == info.path }?.change, item.worktrees.size)
            }
        }

    private fun updateFileTable() {
        val row = worktreeList.selectedValue
        if (row == null || row.change == null) {
            fileTableModel.setRows(emptyList())
            fileTable.emptyText.text = if (row?.error != null) "该 worktree 扫描失败" else "选择上方 worktree 查看明细"
            return
        }
        val files = row.change.mergedFiles()
        fileTableModel.setRows(files)
        fileTable.emptyText.text = if (files.isEmpty()) "该 worktree 无变更" else ""
    }

    // ---------- Diff ----------

    private fun openSelectedFileDiff() {
        val wtRow = worktreeList.selectedValue ?: return
        val merged = fileTableModel.rowAt(fileTable.selectedRow) ?: return
        openDiffFor(wtRow, merged)
    }

    private fun openSelectedOverlapDiff() {
        val row = overlapTableModel.rowAt(overlapTable.selectedRow) ?: return
        val wtRow = WorktreeRow(row.info, row.change, null)
        val change = row.change?.files?.firstOrNull { it.path == row.filePath }
        openDiffFor(
            wtRow,
            MergedFileChange(row.filePath, committed = change == null, change = change, added = 0, deleted = 0)
        )
    }

    private fun openDiffFor(wtRow: WorktreeRow, merged: MergedFileChange) {
        val change = merged.change
        if (change != null && (change.status == FileStatus.DELETED || change.status == FileStatus.RENAMED)) {
            Messages.showInfoMessage(
                "删除/重命名文件的 Diff 对比将在后续版本支持",
                "Agent Worktree Monitor"
            )
            return
        }
        val worktreePath = Path.of(wtRow.info.path)
        if (change != null) {
            diffOpener.openDiff(worktreePath, change.path, change.untracked, leftRef = "HEAD")
        } else {
            // 仅存在于已提交变更中:左侧用基准分支版本
            val base = wtRow.change?.baseBranch
            if (base == null) {
                Messages.showInfoMessage("该 worktree 未配置基准分支,无法查看已提交变更 Diff", "Agent Worktree Monitor")
                return
            }
            diffOpener.openDiff(worktreePath, merged.path, untracked = false, leftRef = base)
        }
    }

    // ---------- 右键菜单(在 IDEA 打开 / 基准分支配置) ----------

    private fun createWorktreeMenu(): JPopupMenu {
        val group = DefaultActionGroup()
        val selected = worktreeList.selectedValue
        if (selected == null) {
            group.add(LabelAction("(请先选中一个 worktree)"))
            return popupMenu(group)
        }
        group.add(CallbackAction("在 IDEA 新窗口打开") { openWorktreeInNewWindow(selected) })
        group.add(Separator.getInstance())
        val current = settings.baseBranchFor(selected.info.path)
        group.add(
            LabelAction(
                if (current != null) "当前基准分支:$current" else "未显式配置(默认按主 worktree 分支推断)"
            )
        )
        group.add(Separator.getInstance())
        group.add(CallbackAction("设置基准分支…") { showBaseBranchChooser(selected) })
        if (current != null) {
            group.add(CallbackAction("清除配置(恢复默认推断)") {
                settings.setBaseBranch(selected.info.path, null)
                scheduleScan(light = false)
            })
        }
        return popupMenu(group)
    }

    private fun popupMenu(group: DefaultActionGroup): JPopupMenu =
        ActionManager.getInstance().createActionPopupMenu("AgentWorktreeMonitorPopup", group).component

    /** 在独立 IDEA 窗口打开该 worktree(作为工程),提交/推送/log 走原生 UI;面板本体保持只读 */
    private fun openWorktreeInNewWindow(row: WorktreeRow) {
        val path = Path.of(row.info.path)
        if (!Files.isDirectory(path)) {
            Messages.showInfoMessage("目录不存在:${row.info.path}", "Agent Worktree Monitor")
            return
        }
        ProjectUtil.openOrImport(path, projectToClose = null, forceOpenInNewFrame = true)
    }

    private fun showBaseBranchChooser(row: WorktreeRow) {
        ApplicationManager.getApplication().executeOnPooledThread {
            val branchList = scanner.listBranches(Path.of(row.info.path))
            SwingUtilities.invokeLater {
                if (branchList.isEmpty()) {
                    Messages.showInfoMessage("未获取到分支列表", "Agent Worktree Monitor")
                    return@invokeLater
                }
                val chosen = Messages.showEditableChooseDialog(
                    "为 ${row.info.branchDisplayName} 选择基准分支:",
                    "设置基准分支",
                    Messages.getQuestionIcon(),
                    branchList.toTypedArray(),
                    row.change?.baseBranch ?: branchList.firstOrNull(),
                    null
                )
                if (chosen != null) {
                    settings.setBaseBranch(row.info.path, chosen)
                    scheduleScan(light = false)
                }
            }
        }
    }

    // ---------- 自动刷新 ----------

    private fun restartAutoRefresh() {
        autoTimer?.stop()
        autoTimer = null
        if (!settings.autoRefreshEnabled) return
        val intervalSeconds = settings.autoRefreshIntervalSeconds.coerceAtLeast(5)
        autoTimer = Timer(intervalSeconds * 1000) { scheduleScan(light = true) }.apply { start() }
    }

    override fun dispose() {
        autoTimer?.stop()
        autoTimer = null
    }
}
