package com.linmengmeng.worktreemonitor.git

import com.intellij.execution.configurations.GeneralCommandLine
import java.nio.charset.StandardCharsets
import java.nio.file.Path
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

data class GitCommandResult(
    val exitCode: Int,
    /** stdout 原始字节。porcelain -z 输出以 NUL 分隔,必须按字节保留,不能按行读文本 */
    val stdoutBytes: ByteArray,
    val stderr: String
) {
    val stdoutText: String get() = String(stdoutBytes, StandardCharsets.UTF_8)
    val isSuccess: Boolean get() = exitCode == 0
}

/**
 * 统一 Git 命令执行收口:
 * 1. 参数数组方式执行进程,不拼接 shell 字符串,杜绝命令注入;
 * 2. 只允许只读子命令(白名单),插件定位为只读监控工具;
 * 3. 必须在后台线程调用,禁止 EDT;
 * 4. 超时保护:超时强杀进程防止泄漏(如 git 等待凭据输入挂死)。
 */
class GitCommandExecutor {

    companion object {
        /** 只读子命令白名单,新增命令须评审 */
        private val ALLOWED_SUBCOMMANDS = setOf(
            "worktree", "status", "diff", "show", "rev-parse", "merge-base", "ls-files", "log", "branch"
        )

        /** worktree 二级子命令白名单:worktree 自带 remove/prune 等写操作,须再收一层 */
        private val ALLOWED_WORKTREE_SUBCOMMANDS = setOf("list")

        /** 单条命令超时(毫秒) */
        private const val TIMEOUT_MS = 15_000L
    }

    fun execute(workDir: Path, vararg args: String): GitCommandResult {
        val subcommand = args.firstOrNull() ?: throw IllegalArgumentException("git 参数为空")
        require(subcommand in ALLOWED_SUBCOMMANDS) { "git 子命令不在只读白名单内: $subcommand" }
        validateReadOnlyShape(subcommand, args)

        val commandLine = GeneralCommandLine("git", *args)
            .withWorkDirectory(workDir.toFile())
            .withCharset(StandardCharsets.UTF_8)
        val process = commandLine.createProcess()

        // 输出在独立线程消费,避免大输出写满管道缓冲导致主线程等待死锁
        val stdoutFuture = CompletableFuture.supplyAsync { process.inputStream.readBytes() }
        val stderrFuture = CompletableFuture.supplyAsync { process.errorStream.readBytes() }

        if (!process.waitFor(TIMEOUT_MS, TimeUnit.MILLISECONDS)) {
            process.destroyForcibly()
            return GitCommandResult(-1, ByteArray(0), "git 命令超时(${args.joinToString(" ")})")
        }
        val stdout = readFuture(stdoutFuture)
        val stderr = String(readFuture(stderrFuture), StandardCharsets.UTF_8)
        return GitCommandResult(process.exitValue(), stdout, stderr)
    }

    /**
     * 二级校验:白名单内子命令自身的写形态也须挡住。
     * - `git worktree <sub>`:仅 list 只读,remove/prune/move 等都会改磁盘;
     * - `git branch <name>`:带非选项参数即创建/删除分支,只放行全选项形态(--all/--format 等)。
     */
    private fun validateReadOnlyShape(subcommand: String, args: Array<out String>) {
        val rest = args.drop(1)
        when (subcommand) {
            "worktree" -> {
                val sub = rest.firstOrNull()
                require(sub in ALLOWED_WORKTREE_SUBCOMMANDS) {
                    "git worktree 只允许只读子命令 ${ALLOWED_WORKTREE_SUBCOMMANDS.joinToString("/")}: $sub"
                }
            }
            "branch" -> require(rest.all { it.startsWith("-") }) {
                "git branch 只允许选项参数(--all/--format 等),拒绝创建/删除分支: ${rest.joinToString(" ")}"
            }
        }
    }

    /** 读取输出 Future;ExecutionException/CompletionException 自身 message 为 null,须解包真实原因 */
    private fun readFuture(future: CompletableFuture<ByteArray>): ByteArray {
        return try {
            future.get(5, TimeUnit.SECONDS)
        } catch (e: java.util.concurrent.ExecutionException) {
            throw (e.cause ?: e)
        }
    }
}
