package com.linmengmeng.worktreemonitor.git

import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.file.Path
import kotlin.io.path.writeBytes
import kotlin.io.path.writeText

/**
 * 未跟踪文件行数统计的边界:超过大小上限按 0 行计,不再全量读入内存。
 */
class WorktreeScannerTest {

    @get:Rule
    val temp = TemporaryFolder()

    private val scanner = WorktreeScanner()

    private fun initRepo(): Path {
        val dir = temp.newFolder().toPath()
        ProcessBuilder("git", "init", "-q").directory(dir.toFile()).start().waitFor()
        return dir
    }

    @Test
    fun `超限未跟踪文件按 0 行计,小文件正常计数`() {
        val dir = initRepo()
        dir.resolve("small.txt").writeText("a\nb\nc\n")
        dir.resolve("big.bin").writeBytes(ByteArray(2 shl 20)) // 2MB,超 1MB 上限

        val change = scanner.scanChanges(scanner.scanWorktrees(dir).single())

        assertEquals(3, change.addedLines)
        assertEquals(3 to 0, change.lineStats["small.txt"])
        assertEquals(0 to 0, change.lineStats["big.bin"])
    }
}
