package top.wkbin.taixu.plugin.cli

import java.io.PrintStream
import java.nio.file.Files
import java.nio.file.Path
private class UsageException(message: String) : Exception(message)

class Cli(private val out: PrintStream, private val err: PrintStream) {
    fun run(arguments: Array<String>): Int {
        if (arguments.isEmpty()) {
            usage()
            return 2
        }
        return try {
            when (arguments[0]) {
                "-h", "--help", "help" -> {
                    usage()
                    0
                }
                "check" -> check(arguments)
                "pack" -> pack(arguments)
                "inspect" -> inspect(arguments)
                else -> throw UsageException("Unknown command: ${arguments[0]}")
            }
        } catch (failure: UsageException) {
            err.println(failure.message)
            usage()
            2
        } catch (failure: Exception) {
            err.println("Failed: ${failure.message ?: failure::class.java.simpleName}")
            1
        }
    }

    private fun check(arguments: Array<String>): Int {
        requireProjectArgument(arguments, "check")
        val project = PluginProject.load(Path.of(arguments[1]))
        Summary.print(out, project.manifest, project.files.values)
        val issues = project.integrityIssues()
        if (issues.isEmpty()) {
            out.println("Integrity: matches payload")
            return 0
        }
        err.println("Integrity check failed:")
        issues.forEach(err::println)
        return 1
    }

    private fun pack(arguments: Array<String>): Int {
        if (arguments.size < 2) throw UsageException("Usage: pack <project dir> [--output <plugin package>] [--write-manifest]")
        var output: Path? = null
        var writeManifest = false
        var index = 2
        while (index < arguments.size) {
            when (val option = arguments[index]) {
                "-o", "--output" -> {
                    if (index + 1 >= arguments.size) throw UsageException("Missing --output path")
                    output = Path.of(arguments[++index])
                }
                "--write-manifest" -> writeManifest = true
                else -> throw UsageException("Unknown option: $option")
            }
            index++
        }
        val project = PluginProject.load(Path.of(arguments[1]))
        val issues = project.integrityIssues()
        if (issues.isNotEmpty()) {
            out.println("Note: manifest integrity was recomputed from payload (${issues.size} differences)")
        }
        val target = output ?: project.root.resolve("dist")
            .resolve("${project.manifest.id}-${project.manifest.version}.txplugin")
        val archive = ArchiveWriter.pack(project, target, writeManifest)
        out.println("Generated: $archive")
        out.println("Size: ${formatBytes(Files.size(archive))}")
        if (writeManifest) out.println("Updated: ${project.root.resolve("manifest.json")}")
        return 0
    }

    private fun inspect(arguments: Array<String>): Int {
        if (arguments.size != 2) throw UsageException("Usage: inspect <plugin package>")
        val inspection = ArchiveInspector.inspect(Path.of(arguments[1]))
        Summary.print(out, inspection.manifest, inspection.files.values)
        out.println("Integrity: matches payload")
        return 0
    }

    private fun requireProjectArgument(arguments: Array<String>, command: String) {
        if (arguments.size != 2) throw UsageException("Usage: $command <project dir>")
    }

    private fun usage() {
        out.println(
            """
            TaiXu Plugin author tool
            Usage:
              taixu-plugin check <project dir>
              taixu-plugin pack <project dir> [--output <plugin package>] [--write-manifest]
              taixu-plugin inspect <plugin package>
            """.trimIndent(),
        )
    }
}
