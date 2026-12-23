package com.linmengmeng.worktreemonitor.ui

import com.intellij.openapi.vcs.FileStatus as PlatformFileStatus
import com.intellij.ui.SimpleColoredComponent
import com.intellij.ui.SimpleTextAttributes
import com.intellij.ui.speedSearch.SpeedSearchUtil
import com.intellij.util.ui.JBUI
import com.linmengmeng.worktreemonitor.AwmBundle
import com.linmengmeng.worktreemonitor.domain.WorktreeChange
import com.linmengmeng.worktreemonitor.domain.WorktreeInfo
import java.awt.BorderLayout
import java.awt.Component
import javax.swing.JList
import javax.swing.JPanel
import javax.swing.ListCellRenderer

/** 列表行模型:worktree 元信息 + 扫描结果(change 与 error 互斥,error 非空即该行展示失败态) */
data class WorktreeRow(
    val info: WorktreeInfo,
    val change: WorktreeChange?,
    val error: String?
)

/**
 * worktree 两行渲染器(对标内置变更视图的 SimpleColoredComponent 着色模式,无 HTML):
 * 行 1 分支名加粗(detached 斜体)+ 主目录 / locked / base 灰段;
 * 行 2 变更摘要着色(未提交绿、已提交蓝、错误红)+ 尾缀短 SHA 灰段。
 * 完整路径放 tooltip(路径过长,行内只保留高信息密度字段)。
 * 选中态只换背景,文字属性保留(与平台树选中行为一致);行 1 参与 SpeedSearch 高亮。
 */
class WorktreeListRenderer : JPanel(BorderLayout()), ListCellRenderer<WorktreeRow> {

    private val line1 = SimpleColoredComponent()
    private val line2 = SimpleColoredComponent()

    init {
        add(line1, BorderLayout.NORTH)
        add(line2, BorderLayout.CENTER)
        border = JBUI.Borders.empty(3, 8)
        isOpaque = true
        line1.isOpaque = false
        line2.isOpaque = false
    }

    override fun getListCellRendererComponent(
        list: JList<out WorktreeRow>,
        value: WorktreeRow,
        index: Int,
        selected: Boolean,
        hasFocus: Boolean
    ): Component {
        background = if (selected) list.selectionBackground else list.background
        renderLine1(value)
        renderLine2(value)
        toolTipText = value.info.path
        SpeedSearchUtil.applySpeedSearchHighlighting(list, line1, true, selected)
        return this
    }

    private fun renderLine1(row: WorktreeRow) {
        line1.clear()
        val branchAttr = if (row.info.isDetached) {
            SimpleTextAttributes(SimpleTextAttributes.STYLE_ITALIC, null)
        } else {
            SimpleTextAttributes.REGULAR_BOLD_ATTRIBUTES
        }
        line1.append(row.info.branchDisplayName, branchAttr)
        if (row.info.isMainWorktree) {
            line1.append("  " + AwmBundle.message("list.main.worktree"), SimpleTextAttributes.GRAYED_ATTRIBUTES)
        }
        if (row.info.isLocked) {
            line1.append("  " + AwmBundle.message("list.locked"), SimpleTextAttributes.GRAYED_ATTRIBUTES)
        }
        val base = row.change?.baseBranch
        if (base != null && !row.info.isMainWorktree) {
            line1.append("  (base: $base)", SimpleTextAttributes.GRAYED_ATTRIBUTES)
        }
    }

    private fun renderLine2(row: WorktreeRow) {
        line2.clear()
        val change = row.change
        when {
            change == null -> line2.append(
                row.error ?: AwmBundle.message("list.read.failed"),
                SimpleTextAttributes.ERROR_ATTRIBUTES
            )
            else -> {
                if (!change.hasChanges) {
                    line2.append(AwmBundle.message("list.no.uncommitted"), SimpleTextAttributes.GRAYED_ATTRIBUTES)
                } else {
                    line2.append(
                        AwmBundle.message(
                            "list.uncommitted.summary",
                            change.files.size, change.addedLines, change.deletedLines
                        ),
                        ADDED_ATTRIBUTES
                    )
                    if (change.untrackedCount > 0) {
                        line2.append(
                            "  " + AwmBundle.message("list.untracked.count", change.untrackedCount),
                            SimpleTextAttributes.GRAYED_ATTRIBUTES
                        )
                    }
                }
                if (change.hasCommittedChanges) {
                    line2.append(
                        "  " + AwmBundle.message(
                            "list.committed.summary",
                            change.commitCount, change.committedAdded, change.committedDeleted
                        ),
                        MODIFIED_ATTRIBUTES
                    )
                }
                line2.append("  ${row.info.headShort}", SimpleTextAttributes.GRAYED_ATTRIBUTES)
            }
        }
    }

    private companion object {
        /** 摘要着色沿用旧版语义(未提交绿 / 已提交蓝),色值改由平台 FileStatus 提供,深浅主题自适应 */
        private val ADDED_ATTRIBUTES =
            SimpleTextAttributes(SimpleTextAttributes.STYLE_PLAIN, PlatformFileStatus.ADDED.color)
        private val MODIFIED_ATTRIBUTES =
            SimpleTextAttributes(SimpleTextAttributes.STYLE_PLAIN, PlatformFileStatus.MODIFIED.color)
    }
}
