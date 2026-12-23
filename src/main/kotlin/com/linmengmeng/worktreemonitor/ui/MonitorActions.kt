package com.linmengmeng.worktreemonitor.ui

import com.intellij.icons.AllIcons
import com.intellij.openapi.actionSystem.AnAction
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.actionSystem.DataContext
import com.intellij.openapi.actionSystem.DefaultActionGroup
import com.intellij.openapi.actionSystem.ToggleAction
import com.intellij.openapi.actionSystem.ex.ComboBoxAction
import com.linmengmeng.worktreemonitor.AwmBundle
import javax.swing.JComponent

/**
 * 工具栏与弹出菜单动作集合。均为无状态转发:状态读取与行为回调由面板以 lambda 注入,
 * 动作自身不持有 UI 引用,可随工具栏/菜单自由组装。
 */

/** 手动刷新:扫描进行中置灰(替代旧版 refreshButton.isEnabled) */
class RefreshAction(
    private val isRefreshing: () -> Boolean,
    private val onRefresh: () -> Unit
) : AnAction(
    AwmBundle.message("action.refresh"),
    AwmBundle.message("action.refresh.description"),
    AllIcons.Actions.Refresh
) {

    override fun actionPerformed(e: AnActionEvent) = onRefresh()

    override fun update(e: AnActionEvent) {
        e.presentation.isEnabled = !isRefreshing()
    }
}

/** 自动刷新开关:选中态直接绑定 MonitorSettings.autoRefreshEnabled */
class AutoRefreshToggleAction(
    private val isAutoRefresh: () -> Boolean,
    private val onToggle: (Boolean) -> Unit
) : ToggleAction(
    AwmBundle.message("action.auto.refresh"),
    AwmBundle.message("action.auto.refresh.description"),
    AllIcons.Actions.Pause
) {

    override fun isSelected(e: AnActionEvent): Boolean = isAutoRefresh()

    override fun setSelected(e: AnActionEvent, state: Boolean) = onToggle(state)
}

/**
 * 自动刷新间隔下拉。253 平台的 ComboBoxAction 为非泛型版:
 * 弹出项经 createPopupActionGroup 组装,按钮文字在 update 中维护。
 */
class IntervalComboBoxAction(
    private val currentInterval: () -> Int,
    private val onSelect: (Int) -> Unit
) : ComboBoxAction() {

    init {
        setPopupTitle(AwmBundle.message("action.interval.popup.title"))
    }

    override fun createPopupActionGroup(button: JComponent, dataContext: DataContext): DefaultActionGroup {
        val group = DefaultActionGroup()
        for (seconds in intArrayOf(5, 10, 30, 60)) {
            group.add(object : ToggleAction(AwmBundle.message("action.interval.seconds", seconds)) {
                override fun isSelected(e: AnActionEvent) = currentInterval() == seconds

                override fun setSelected(e: AnActionEvent, state: Boolean) {
                    if (state) onSelect(seconds)
                }
            })
        }
        return group
    }

    override fun update(e: AnActionEvent) {
        e.presentation.text = AwmBundle.message("action.interval.text", currentInterval())
    }
}

/** 弹出菜单中的纯展示项(禁用),如当前基准分支信息 */
class LabelAction(text: String) : AnAction(text) {

    override fun actionPerformed(e: AnActionEvent) = Unit

    override fun update(e: AnActionEvent) {
        e.presentation.isEnabled = false
    }
}

/** 弹出菜单中的简单回调项 */
class CallbackAction(text: String, private val onRun: () -> Unit) : AnAction(text) {

    override fun actionPerformed(e: AnActionEvent) = onRun()
}
