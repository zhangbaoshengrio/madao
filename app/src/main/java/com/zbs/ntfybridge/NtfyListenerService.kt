package com.zbs.ntfybridge

import android.annotation.SuppressLint
import android.app.Notification
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

/**
 * 事件驱动：只在有新通知 / 新广播时被系统唤醒，不轮询、不持有唤醒锁。
 *
 * 两条输入路径：
 * 1. 通知：读取已开启应用的通知文字（Android 16 会把含验证码的通知内容替换成“Sensitive notification content hidden”，
 *    这条路对这类通知拿不到验证码）。
 * 2. ntfy 广播：ntfy 设置里打开“Broadcast messages”后，它会把每条消息直接广播给本应用，不经过通知，不受上面的屏蔽影响。
 */
class NtfyListenerService : NotificationListenerService() {
    private var lastCode = ""
    private var lastAt = 0L
    private var receiverRegistered = false

    private val ntfyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action != NTFY_ACTION) return
            if (Prefs.NTFY !in Prefs.sources(context)) return
            val text = listOf(intent.getStringExtra("title"), intent.getStringExtra("message"))
                .filterNot { it.isNullOrBlank() }.joinToString("\n")
            try {
                process(text, Prefs.NTFY, "broadcast")
            } catch (t: Throwable) {
                AppLog.e("处理 ntfy 广播出错", t)
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        AppLog.init(this)
    }

    override fun onListenerConnected() {
        AppLog.i("通知监听器已连接")
        registerNtfyReceiver()
    }

    override fun onListenerDisconnected() {
        AppLog.w("通知监听器已断开")
        unregisterNtfyReceiver()
    }

    override fun onDestroy() {
        unregisterNtfyReceiver()
        super.onDestroy()
    }

    @SuppressLint("UnspecifiedRegisterReceiverFlag")
    private fun registerNtfyReceiver() {
        if (receiverRegistered) return
        val filter = IntentFilter(NTFY_ACTION)
        runCatching {
            if (Build.VERSION.SDK_INT >= 33) {
                registerReceiver(ntfyReceiver, filter, Context.RECEIVER_EXPORTED)
            } else {
                registerReceiver(ntfyReceiver, filter)
            }
            receiverRegistered = true
            AppLog.i("已注册 ntfy 广播接收器（io.heckel.ntfy.MESSAGE_RECEIVED）")
        }.onFailure { AppLog.e("注册 ntfy 广播接收器失败", it) }
    }

    private fun unregisterNtfyReceiver() {
        if (!receiverRegistered) return
        runCatching { unregisterReceiver(ntfyReceiver) }
        receiverRegistered = false
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        try {
            handle(sbn)
        } catch (t: Throwable) {
            AppLog.e("处理通知出错：${sbn.packageName}", t)
        }
    }

    private fun handle(sbn: StatusBarNotification) {
        if (sbn.packageName !in Prefs.sources(this)) return
        val e = sbn.notification.extras
        val text = listOfNotNull(
            e.getCharSequence(Notification.EXTRA_TITLE),
            e.getCharSequence(Notification.EXTRA_TEXT),
            e.getCharSequence(Notification.EXTRA_BIG_TEXT),
            e.getCharSequence(Notification.EXTRA_SUB_TEXT),
            e.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)?.joinToString("\n"),
        ).joinToString("\n")
        process(text, sbn.packageName, "notification")
    }

    /** 两条路径共用：提取 → 去重 → 记录 → 复制 → 填入。日志只记录来源和结果，不记录正文或验证码。 */
    private fun process(text: String, packageName: String, via: String) {
        val code = CodeExtractor.extract(text)
        if (code == null) {
            // 系统把含验证码的通知内容替换成占位文字时（Android 15/16 的敏感内容保护），单独标出来，方便一眼判断原因
            val osRedacted = text.contains("Sensitive notification content hidden", ignoreCase = true)
            AppLog.i("收到 $packageName（$via）：文字${text.length}字 -> 没有匹配到验证码" +
                if (osRedacted) "；系统已隐藏通知内容（os_redacted）" else "")
            return
        }

        // 同一个验证码 30 秒内只处理一次（ntfy 会重复 post 通知，通知和广播两条路径也可能各来一次）
        val now = System.currentTimeMillis()
        if (code == lastCode && now - lastAt < 30_000) {
            AppLog.i("收到 $packageName（$via）：验证码与 ${now - lastAt}ms 前的相同，已跳过")
            return
        }
        lastCode = code; lastAt = now

        val label = Prefs.PRESETS[packageName] ?: runCatching {
            packageManager.getApplicationLabel(packageManager.getApplicationInfo(packageName, 0)).toString()
        }.getOrDefault(packageName)
        Prefs.setLastCode(this, code, label)
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("code", code))
        val autoFill = Prefs.autoFill(this)
        AppLog.i("收到 $packageName（$via）：文字${text.length}字 -> 识别到${code.length}位验证码，已复制到剪贴板；" +
            "自动填入=${if (autoFill) "开" else "关"} 回车=${if (Prefs.autoEnter(this)) "开" else "关"}")
        if (autoFill) AutoFillService.request(code, Prefs.autoEnter(this))
    }

    private companion object {
        const val NTFY_ACTION = "io.heckel.ntfy.MESSAGE_RECEIVED"
    }
}
