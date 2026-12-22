package com.linmengmeng.worktreemonitor.ui

import com.intellij.openapi.vcs.FileStatus as PlatformFileStatus
import com.intellij.ui.SimpleTextAttributes
import com.linmengmeng.worktreemonitor.domain.FileStatus

/**
 * 插件文件状态 -> 平台 FileStatus 着色映射。
 * 平台色为 JBColor(深浅主题自适应),且跟随用户在 Settings -> Version Control -> File Status Colors 的自定义,
 * 与内置 Git 变更窗口同源。平台无 RENAMED / COPIED / TYPE_CHANGED 常量,均回退 MODIFIED。
 */
val FileStatus.platformStatus: PlatformFileStatus
    get() = when (this) {
        FileStatus.ADDED, FileStatus.UNTRACKED -> PlatformFileStatus.ADDED
        FileStatus.MODIFIED, FileStatus.RENAMED, FileStatus.COPIED, FileStatus.TYPE_CHANGED -> PlatformFileStatus.MODIFIED
        FileStatus.DELETED -> PlatformFileStatus.DELETED
        FileStatus.UNKNOWN -> PlatformFileStatus.UNKNOWN
    }

/** 按状态着色的文字属性;平台通行写法即 SimpleTextAttributes(STYLE_PLAIN, FileStatus.getColor()) */
fun statusAttributes(status: FileStatus): SimpleTextAttributes =
    SimpleTextAttributes(SimpleTextAttributes.STYLE_PLAIN, status.platformStatus.color)
