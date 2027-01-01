package com.zbs.ntfybridge

import android.content.Context
import android.os.Build
import android.util.Log
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 应用自己的运行日志，保存在应用私有目录 files/madao.log（最多约 512KB，自动滚动）。
 * 只记录“发生了什么”：来源、结果、是否填入成功等；绝不记录验证码或通知正文。
 * 调试版可用 `adb shell run-as com.zbs.ntfybridge cat files/madao.log` 读取。
 */
object AppLog {
    private const val TAG = "Madao"
    private const val MAX_BYTES = 256L * 1024
    @Volatile private var log: RollingLog? = null
    private val fmt = SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.US)

    @Synchronized
    fun init(context: Context) {
        if (log != null) return
        val app = context.applicationContext
        log = RollingLog(File(app.filesDir, "madao.log"), MAX_BYTES)
        val version = runCatching {
            val p = app.packageManager.getPackageInfo(app.packageName, 0)
            "${p.versionName}(${p.longVersionCode})"
        }.getOrDefault("?")
        i("=== 进程启动 码到 $version | Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT}) | ${Build.MODEL} ===")
    }

    fun i(msg: String) = write("I", msg, null)
    fun w(msg: String) = write("W", msg, null)
    fun e(msg: String, t: Throwable? = null) = write("E", msg, t)

    private fun write(level: String, msg: String, t: Throwable?) {
        when (level) {
            "E" -> Log.e(TAG, msg, t)
            "W" -> Log.w(TAG, msg)
            else -> Log.i(TAG, msg)
        }
        val tail = if (t != null) " | ${t.javaClass.simpleName}: ${t.message}" else ""
        val line = "${synchronized(fmt) { fmt.format(Date()) }} $level $msg$tail"
        log?.append(line)
    }
}
