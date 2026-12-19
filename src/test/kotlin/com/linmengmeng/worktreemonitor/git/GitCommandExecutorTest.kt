package com.linmengmeng.worktreemonitor.git

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.file.Path

/**
 * 白名单二级校验:白名单子命令自身的写形态也必须被挡住。
 * 拒绝路径在进程创建前即抛出,不依赖真实 git 仓库。
 */
class GitCommandExecutorTest {

    private val executor = GitCommandExecutor()

    @get:Rule
    val temp = TemporaryFolder()

    private val anyDir: Path get() = Path.of(".")

    @Test
    fun `worktree 仅放行 list 二级子命令`() {
        assertThrows(IllegalArgumentException::class.java) {
            executor.execute(anyDir, "worktree", "remove", "/tmp/some-worktree")
        }
        assertThrows(IllegalArgumentException::class.java) {
            executor.execute(anyDir, "worktree", "prune")
        }
        assertThrows(IllegalArgumentException::class.java) {
            executor.execute(anyDir, "worktree", "move", "/tmp/a", "/tmp/b")
        }
    }

    @Test
    fun `branch 拒绝创建删除分支的非选项参数`() {
        assertThrows(IllegalArgumentException::class.java) {
            executor.execute(anyDir, "branch", "feature/new")
        }
        assertThrows(IllegalArgumentException::class.java) {
            executor.execute(anyDir, "branch", "-d", "feature/old")
        }
        assertThrows(IllegalArgumentException::class.java) {
            executor.execute(anyDir, "branch", "-D", "feature/old")
        }
    }

    @Test
    fun `branch 全选项只读形态放行`() {
        // 只验证白名单校验通过(不抛),真实执行见下方仓库冒烟
        val dir = temp.newFolder().toPath()
        ProcessBuilder("git", "init", "-q").directory(dir.toFile()).start().waitFor()
        val result = executor.execute(dir, "branch", "--all", "--format=%(refname:short)")
        assert(result.isSuccess)
    }

    @Test
    fun `真实仓库只读命令冒烟`() {
        val dir = temp.newFolder().toPath()
        ProcessBuilder("git", "init", "-q").directory(dir.toFile()).start().waitFor()
        val status = executor.execute(dir, "status", "--porcelain=v1", "-z", "--untracked-files=all")
        assert(status.isSuccess)
        assertEquals("", status.stdoutText)
        // 未出生 HEAD:rev-parse --verify --quiet 安静失败但不报错,是调用方约定
        val verify = executor.execute(dir, "rev-parse", "--verify", "--quiet", "HEAD")
        assertFalse(verify.isSuccess)
    }
}
