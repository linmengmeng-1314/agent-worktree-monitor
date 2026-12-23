package com.linmengmeng.worktreemonitor.ui

import com.intellij.openapi.fileTypes.FileTypeManager
import com.intellij.openapi.vcs.FileStatus as PlatformFileStatus
import com.intellij.ui.ColoredTableCellRenderer
import com.intellij.ui.SimpleTextAttributes
import com.linmengmeng.worktreemonitor.AwmBundle
import com.linmengmeng.worktreemonitor.domain.MergedFileChange
import com.linmengmeng.worktreemonitor.domain.WorktreeChange
import com.linmengmeng.worktreemonitor.domain.WorktreeInfo
import com.linmengmeng.worktreemonitor.domain.statusText
import java.awt.Component
import javax.swing.JTable
import javax.swing.SwingConstants
import javax.swing.table.AbstractTableModel
import javax.swing.table.DefaultTableCellRenderer

/** 重叠表行:文件 × 涉及方(每方一行,双击直接打开该方 Diff) */
data class OverlapRow(
    val filePath: String,
    val info: WorktreeInfo,
    val change: WorktreeChange?,
    val totalOwners: Int
)

/** 模型值 "旧路径 → 新路径" 拆分为 rename 两段;非 rename 行 old 为 null */
private fun splitRename(modelValue: String): Pair<String?, String> =
    if (modelValue.contains(" → ")) {
        modelValue.substringBefore(" → ") to modelValue.substringAfter(" → ")
    } else {
        null to modelValue
    }

/** 文件明细表"文件"列:类型图标 + 文件名按状态着色 + 灰目录;rename 行显示"新名 ← 旧路径",tooltip 全路径 */
class FileTablePathCellRenderer(private val model: FileTableModel) : ColoredTableCellRenderer() {

    override fun customizeCellRenderer(
        table: JTable,
        value: Any?,
        selected: Boolean,
        hasFocus: Boolean,
        row: Int,
        column: Int
    ) {
        val full = value?.toString().orEmpty()
        val (oldPath, newPath) = splitRename(full)
        val name = newPath.substringAfterLast('/')
        val dir = newPath.substringBeforeLast('/', "")
        icon = FileTypeManager.getInstance().getFileTypeByFileName(name).icon
        val merged = model.rowAt(row)
        val attrs = if (merged?.change != null) statusAttributes(merged.change.status)
        else SimpleTextAttributes.REGULAR_ATTRIBUTES
        append(name, attrs)
        if (dir.isNotEmpty()) append("  $dir", SimpleTextAttributes.GRAYED_ATTRIBUTES)
        if (oldPath != null) append("  ← $oldPath", SimpleTextAttributes.GRAYED_ATTRIBUTES)
        toolTipText = full
    }
}

/** 重叠表"文件"列:类型图标 + 粗体文件名 + 灰目录 */
class OverlapPathCellRenderer : ColoredTableCellRenderer() {

    override fun customizeCellRenderer(
        table: JTable,
        value: Any?,
        selected: Boolean,
        hasFocus: Boolean,
        row: Int,
        column: Int
    ) {
        val full = value?.toString().orEmpty()
        val name = full.substringAfterLast('/')
        val dir = full.substringBeforeLast('/', "")
        icon = FileTypeManager.getInstance().getFileTypeByFileName(name).icon
        append(name, SimpleTextAttributes.REGULAR_BOLD_ATTRIBUTES)
        if (dir.isNotEmpty()) append("  $dir", SimpleTextAttributes.GRAYED_ATTRIBUTES)
        toolTipText = full
    }
}

/** 灰字普通列(状态 / 来源 / 另有几方) */
class GrayedTextCellRenderer : ColoredTableCellRenderer() {

    override fun customizeCellRenderer(
        table: JTable,
        value: Any?,
        selected: Boolean,
        hasFocus: Boolean,
        row: Int,
        column: Int
    ) {
        append(value?.toString().orEmpty(), SimpleTextAttributes.GRAYED_ATTRIBUTES)
        toolTipText = value?.toString()
    }
}

/** 重叠表"状态"列:有未提交修改着平台 MODIFIED 色,其余灰 */
class OverlapStatusCellRenderer(private val model: OverlapTableModel) : ColoredTableCellRenderer() {

    override fun customizeCellRenderer(
        table: JTable,
        value: Any?,
        selected: Boolean,
        hasFocus: Boolean,
        row: Int,
        column: Int
    ) {
        val overlap = model.rowAt(row)
        val hasUncommitted = overlap?.change?.files?.any { it.path == overlap.filePath } == true
        append(
            value?.toString().orEmpty(),
            if (hasUncommitted) SimpleTextAttributes(SimpleTextAttributes.STYLE_PLAIN, PlatformFileStatus.MODIFIED.color)
            else SimpleTextAttributes.GRAYED_ATTRIBUTES
        )
    }
}

/** 行数列:右对齐,增行绿 / 删行红(平台 FileStatus 色,选中态保持着色,与变更树一致) */
class LineCountCellRenderer(private val added: Boolean) : DefaultTableCellRenderer() {

    init {
        horizontalAlignment = SwingConstants.RIGHT
    }

    override fun getTableCellRendererComponent(
        table: JTable,
        value: Any?,
        isSelected: Boolean,
        hasFocus: Boolean,
        row: Int,
        column: Int
    ): Component {
        val c = super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column)
        foreground = if (added) PlatformFileStatus.ADDED.color else PlatformFileStatus.DELETED.color
        return c
    }
}

/** 变更文件表模型:文件 / 状态 / 来源 / +行 / -行(已提交与未提交合并视图) */
class FileTableModel : AbstractTableModel() {

    private var rows: List<MergedFileChange> = emptyList()

    fun setRows(files: List<MergedFileChange>) {
        rows = files
        fireTableDataChanged()
    }

    fun rowAt(index: Int): MergedFileChange? = rows.getOrNull(index)

    override fun getRowCount(): Int = rows.size

    override fun getColumnCount(): Int = 5

    override fun getColumnName(column: Int): String =
        arrayOf(
            AwmBundle.message("table.column.file"),
            AwmBundle.message("table.column.status"),
            AwmBundle.message("table.column.source"),
            "+", "-"
        )[column]

    override fun isCellEditable(rowIndex: Int, columnIndex: Int): Boolean = false

    override fun getValueAt(rowIndex: Int, columnIndex: Int): Any {
        val row = rows[rowIndex]
        return when (columnIndex) {
            0 -> row.change?.oldPath?.let { "${row.change.oldPath} → ${row.path}" } ?: row.path
            1 -> row.change?.statusText ?: AwmBundle.message("table.source.committed")
            2 -> when {
                row.committed && row.change != null -> AwmBundle.message("table.source.both")
                row.committed -> AwmBundle.message("table.source.committed")
                else -> AwmBundle.message("table.source.uncommitted")
            }
            3 -> row.added.toString()
            4 -> row.deleted.toString()
            else -> ""
        }
    }
}

/** 重叠表模型:文件 / 分支 / 状态 / 另有几方 */
class OverlapTableModel : AbstractTableModel() {

    private var rows: List<OverlapRow> = emptyList()

    fun setRows(rows: List<OverlapRow>) {
        this.rows = rows
        fireTableDataChanged()
    }

    fun rowAt(index: Int): OverlapRow? = rows.getOrNull(index)

    override fun getRowCount(): Int = rows.size

    override fun getColumnCount(): Int = 4

    override fun getColumnName(column: Int): String =
        arrayOf(
            AwmBundle.message("table.column.file"),
            AwmBundle.message("table.column.branch"),
            AwmBundle.message("table.column.status"),
            AwmBundle.message("table.column.other.worktrees")
        )[column]

    override fun isCellEditable(rowIndex: Int, columnIndex: Int): Boolean = false

    override fun getValueAt(rowIndex: Int, columnIndex: Int): Any {
        val row = rows[rowIndex]
        return when (columnIndex) {
            0 -> row.filePath
            1 -> row.info.branchDisplayName
            2 -> when {
                row.change?.files?.any { it.path == row.filePath } == true -> AwmBundle.message("table.overlap.uncommitted")
                row.change != null -> AwmBundle.message("table.overlap.committed")
                else -> AwmBundle.message("table.overlap.unknown")
            }
            3 -> (row.totalOwners - 1).toString()
            else -> ""
        }
    }
}
