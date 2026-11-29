package com.mahithpaulin.primalspace

import java.io.File
import java.util.concurrent.TimeUnit
import org.json.JSONArray
import org.json.JSONObject

object PythonWorkload {
    private const val MAX_OUTPUT = 65536
    private val INTERPRETERS = listOf(
        "/data/data/com.termux/files/usr/bin/python3",
        "/data/data/com.termux/files/usr/bin/python",
        "/usr/bin/python3",
        "/usr/bin/python",
        "/system/bin/python3",
    )

    fun interpreter(): String? {
        for (path in INTERPRETERS) {
            val file = File(path)
            if (file.exists() && file.canExecute()) return path
        }
        val path = System.getenv("PATH") ?: return null
        for (dir in path.split(":")) {
            if (dir.isBlank()) continue
            for (name in listOf("python3", "python")) {
                val candidate = File(dir, name)
                if (candidate.exists() && candidate.canExecute()) return candidate.absolutePath
            }
        }
        return null
    }

    fun detect(): List<String> {
        val workloads = mutableListOf("http", "shell")
        if (interpreter() != null) workloads.add("python")
        return workloads
    }

    fun execute(params: JSONObject, maxSeconds: Int, workDir: File): JSONObject {
        val python = interpreter() ?: throw IllegalStateException("python_not_available")
        val code = params.optString("code")
        require(code.isNotBlank()) { "python_code_required" }
        val args = params.opt("args")
        val items = params.opt("items")
        val payload = JSONObject()
            .put("args", args ?: items ?: JSONArray())
            .put("shard_index", params.optInt("shard_index", 0))
            .put("shard_count", params.optInt("shard_count", 1))
        workDir.mkdirs()
        val stamp = System.nanoTime()
        val argsFile = File(workDir, "args-$stamp.json")
        val codeFile = File(workDir, "task-$stamp.py")
        val runnerFile = File(workDir, "runner-$stamp.py")
        argsFile.writeText(payload.toString())
        codeFile.writeText(code)
        runnerFile.writeText(wrapper())
        val outFile = File(workDir, "out-$stamp.txt")
        val process = ProcessBuilder(
            python,
            runnerFile.absolutePath,
            codeFile.absolutePath,
            argsFile.absolutePath,
        )
            .directory(workDir)
            .redirectErrorStream(true)
            .redirectOutput(outFile)
            .start()
        val finished = process.waitFor(maxSeconds.coerceIn(1, 60).toLong(), TimeUnit.SECONDS)
        if (!finished) {
            process.destroy()
            if (!process.waitFor(1, TimeUnit.SECONDS)) process.destroyForcibly()
            cleanup(argsFile, codeFile, runnerFile, outFile)
            throw IllegalStateException("python_timed_out")
        }
        val output = outFile.takeIf { it.exists() }?.readText()?.take(MAX_OUTPUT) ?: ""
        cleanup(argsFile, codeFile, runnerFile, outFile)
        val text = output.trim()
        val marker = text.lastIndexOf("<<PRIMAL_RESULT>>")
        if (marker < 0) {
            throw IllegalStateException("python_no_result: ${text.take(180)}")
        }
        val resultText = text.substring(marker + "<<PRIMAL_RESULT>>".length).trim()
        val parsed = try {
            JSONObject("{\"value\":$resultText}")
        } catch (error: Exception) {
            throw IllegalStateException("python_bad_result: ${resultText.take(180)}")
        }
        return JSONObject()
            .put("value", parsed.opt("value"))
            .put("stdout", text.substring(0, marker).take(MAX_OUTPUT))
            .put("interpreter", python)
    }

    private fun wrapper(): String {
        return """
            import json, sys

            def _run():
                with open(sys.argv[2], "r", encoding="utf-8") as handle:
                    payload = json.load(handle)
                args = payload.get("args")
                with open(sys.argv[1], "r", encoding="utf-8") as handle:
                    body = handle.read()
                namespace = {"__name__": "__main__", "args": args}
                exec(compile(body, "task.py", "exec"), namespace)
                main = namespace.get("main")
                if main is None:
                    raise SystemExit("main_not_defined")
                return main(args)

            try:
                result = _run()
            except Exception as error:
                sys.stdout.write(str(error))
                raise
            sys.stdout.write("\n<<PRIMAL_RESULT>>")
            sys.stdout.write(json.dumps(result, default=str))
        """.trimIndent()
    }

    private fun cleanup(vararg files: File) {
        for (file in files) {
            try {
                file.delete()
            } catch (_: Exception) {
            }
        }
    }
}
