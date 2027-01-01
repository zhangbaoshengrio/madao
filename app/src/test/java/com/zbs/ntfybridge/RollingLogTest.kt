package com.zbs.ntfybridge

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RollingLogTest {
    private fun tempFile(): File = File.createTempFile("madao", ".log").also { it.delete(); it.deleteOnExit() }

    @Test fun appendsLines() {
        val f = tempFile()
        val log = RollingLog(f, 10_000)
        log.append("a"); log.append("b")
        assertEquals(listOf("a", "b"), f.readLines())
    }

    @Test fun rollsOverWhenTooBig() {
        val f = tempFile()
        val log = RollingLog(f, 100)
        repeat(50) { log.append("line-number-$it") }
        val backup = File(f.path + ".1")
        assertTrue("应当产生备份文件", backup.exists())
        assertTrue("当前文件不超过上限", f.length() <= 100)
        assertTrue("备份文件不超过上限", backup.length() <= 100)
        assertEquals("最新一行在当前文件里", "line-number-49", f.readLines().last())
        backup.delete()
    }
}
