package top.wkbin.taixu.harness

/**
 * 识别命令里的 bash 专有语法。
 *
 * 沙箱的 `/bin/sh` 是 dash（Ubuntu）或 busybox ash（Alpine），模型写顺手了 bash 语法时
 * 往往会得到 "not found" / "unexpected token" 之类的间接报错，然后按参数错误去修，
 * 越修越偏。这里只在命令失败后给出定向提示，不改变执行语义、也不做自动改写。
 *
 * 规则刻意保守：命令里已经出现 `bash` 时整体跳过（作者已经显式用了 bash），
 * `$(( ))` 这类 POSIX 算术展开不算 bashism，避免把正常命令判成方言错误。
 */
internal object BashismDetector {

    internal data class Finding(val syntax: String, val hint: String)

    private data class Rule(val syntax: String, val pattern: Regex, val hint: String)

    private val RULES = listOf(
        Rule("[[ ... ]]", Regex("""\[\[(?!:)"""), "Use `[ ... ]` instead, and remember to quote operands"),
        Rule("$'...'", Regex("""\$'"""), "ANSI-C escapes are not POSIX; use normal quotes or printf"),
        Rule("<<<", Regex("""<<<"""), "here-string is not POSIX; use `echo ... |` or heredoc"),
        Rule("(( ... ))", Regex("""(?<![$])\(\([^)]"""), "Use `\$(( ... ))` or `test`/`[ ]` instead"),
        Rule("\${var//...}", Regex("""\$\{[A-Za-z_][A-Za-z0-9_]*/"""), "Use sed/tr for substitution instead"),
        Rule("\${var^^}/\${var,,}", Regex("""\$\{[A-Za-z_][A-Za-z0-9_]*(\^\^|,,)\}"""), "Use tr to convert case instead"),
        Rule("function", Regex("""\bfunction\s+[A-Za-z_]"""), "Use the `name() { ... }` form instead"),
        Rule("set -o pipefail", Regex("""set\s+-o\s+pipefail"""), "dash/ash don't support pipefail; check exit codes explicitly instead"),
        Rule("&>", Regex("""&>"""), "Use `>file 2>&1` instead"),
        Rule("shopt", Regex("""\bshopt\b"""), "shopt is a bash builtin; use set or test directly instead"),
        Rule("declare", Regex("""\bdeclare\s+-"""), "Use plain variable assignment instead"),
        Rule("read -p", Regex("""\bread\s+-[a-z]*p"""), "Use `printf` for the prompt, then read"),
        Rule("source", Regex("""(^|[;&|]\s*)source\s"""), "The POSIX form is `. file`"),
        Rule("array", Regex("""\b[A-Za-z_][A-Za-z0-9_]*=\("""), "dash/ash have no arrays; use space-separated strings instead"),
        Rule("==", Regex("""\[\s[^\]]*=="""), "POSIX `[ ]` compares strings with a single `=`"),
        Rule("let", Regex("""\blet\s+[A-Za-z_]"""), "Use `\$(( ))` arithmetic expansion instead"),
        Rule("\$RANDOM", Regex("\\\$RANDOM\\b"), "Use `od -An -N2 -tu2 /dev/urandom` instead"),
    )

    private const val MAX_FINDINGS = 4

    /** 返回可直接拼进工具结果的提示；没有命中或已经显式用 bash 时返回 null。 */
    fun explain(command: String): String? {
        val findings = detect(command)
        if (findings.isEmpty()) return null
        return buildString {
            append("[Shell dialect hint] The current /bin/sh is not bash (dash / busybox ash), and the command uses bash-only syntax:")
            findings.forEach { append("\n- `").append(it.syntax).append("`: ").append(it.hint) }
            append("\nIf you really need bash, use `bash -c '<command>'` explicitly (bash must be installed in the Sandbox); otherwise rewrite it in POSIX form.")
        }
    }

    fun detect(command: String): List<Finding> {
        val normalized = command.trim()
        if (normalized.isEmpty() || hasExplicitBash(normalized)) return emptyList()
        return RULES
            .filter { it.pattern.containsMatchIn(normalized) }
            .distinctBy { it.syntax }
            .take(MAX_FINDINGS)
            .map { Finding(it.syntax, it.hint) }
    }

    /** 作者已经把命令交给 bash 时不再提示：`bash -c`、`bash script.sh`、`#!/bin/bash`。 */
    private fun hasExplicitBash(command: String): Boolean =
        Regex("""(^|[\s;&|(])(/usr/bin/|/bin/)?bash(\s|$)""").containsMatchIn(command)
}
