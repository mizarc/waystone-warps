package dev.mizarc.waystonewarps.release

import java.io.File

/**
 * Reduces Kotlin source to its public declarations (comments, imports, bodies, private and internal members removed,
 * whitespace collapsed), one line per declaration, indented by nesting. Text based so it needs no compiler. The same
 * algorithm generated src/test/resources/api-signature.txt, so a change to what api/ declares shows up as a diff.
 */
internal object ApiSignatureNormalizer {
    private val declaration = Regex(
        "^(@\\w+(\\([^)]*\\))? )*((public|private|internal|protected|open|abstract|final|sealed|data|enum|inner|override|const|lateinit|companion|operator|infix|suspend) )*(class|interface|object|fun|val|var)\\b"
    )
    private val classLike = Regex("\\b(class|interface|object)\\b")
    private val hidden = Regex("^(@\\w+(\\([^)]*\\))? )*((public|open|abstract|final|sealed|data|enum|inner|override|const|lateinit|companion|operator|infix|suspend) )*(private|internal) ")

    fun normalize(source: String): List<String> {
        val noBlock = Regex("/\\*.*?\\*/", RegexOption.DOT_MATCHES_ALL).replace(source, "")
        val lines = noBlock.lines().map { it.substringBefore("//").trim() }.filter { it.isNotEmpty() && !it.startsWith("import ") }
        val logical = ArrayList<String>()
        var pending = ""
        var depth = 0
        for (line in lines) {
            pending = if (pending.isEmpty()) line else "$pending $line"
            depth += line.count { it == '(' } - line.count { it == ')' }
            if (depth <= 0) { logical += tidy(pending); pending = ""; depth = 0 }
        }
        if (pending.isNotEmpty()) logical += tidy(pending)

        val out = ArrayList<String>()
        val stack = ArrayList<Boolean>() // true = a class-like scope, false = a function body or other block
        for (line in logical) {
            val isDecl = line.startsWith("package ") || line.startsWith("@") || declaration.containsMatchIn(line)
            if (isDecl && stack.all { it } && !hidden.containsMatchIn(line)) out += " ".repeat(stack.size) + cutBody(line)
            val net = line.count { it == '{' } - line.count { it == '}' }
            if (net > 0) {
                val scope = isDecl && !line.startsWith("@") && classLike.containsMatchIn(cutBody(line)) && !Regex("\\bfun\\b").containsMatchIn(cutBody(line))
                repeat(net) { i -> stack += (i == 0 && scope) }
            } else repeat(-net) { if (stack.isNotEmpty()) stack.removeAt(stack.size - 1) }
        }
        return out
    }

    private fun tidy(line: String): String = line.replace(Regex("\\s+"), " ")
        .replace("( ", "(").replace(" )", ")").replace(Regex(", ?\\)"), ")")

    /** Cuts a declaration line where its body or initializer starts (a top-level `{`, `=` or ` by `). */
    private fun cutBody(line: String): String {
        var depth = 0
        for (i in line.indices) {
            val c = line[i]
            if (c == '(') depth++
            else if (c == ')') depth--
            else if (depth == 0 && (c == '{' || c == '=' || line.startsWith(" by ", i))) return line.substring(0, i).trim()
        }
        return line.trim()
    }

    /** The golden text for every .kt file under [root]: a `# path` line, then the declarations of that file. */
    fun render(root: File): String = buildString {
        for (file in root.walkTopDown().filter { it.isFile && it.name.endsWith(".kt") }.sortedBy { it.relativeTo(root).invariantSeparatorsPath }) {
            append("# ").append(file.relativeTo(root).invariantSeparatorsPath).append('\n')
            for (line in normalize(file.readText())) append(line).append('\n')
        }
    }
}
