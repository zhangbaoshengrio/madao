package com.zbs.ntfybridge

import java.io.File

/** 简单的滚动日志文件：超过 maxBytes 就把当前文件改名为 “.1”（覆盖旧备份）再重新开始，所以最多占用约 2×maxBytes。 */
class RollingLog(private val file: File, private val maxBytes: Long) {
    @Synchronized
    fun append(line: String) {
        runCatching {
            file.parentFile?.mkdirs()
            if (file.exists() && file.length() + line.length > maxBytes) {
                val backup = File(file.path + ".1")
                backup.delete()
                file.renameTo(backup)
            }
            file.appendText(line + "\n")
        }
    }
}
