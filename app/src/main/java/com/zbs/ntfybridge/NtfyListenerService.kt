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
import android.util.Log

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
                Log.e(TAG, "ntfy broadcast handling failed", t)
            }
        }
    }

    override fun onListenerConnected() {
        Log.i(TAG, "listener connected")
        registerNtfyReceiver()
    }

    override fun onListenerDisconnected() {
        Log.w(TAG, "listener disconnected")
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
        }.onFailure { Log.e(TAG, "register ntfy receiver failed", it) }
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
            Log.e(TAG, "handle failed for ${sbn.packageName}", t)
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
        Log.i(TAG, "from $packageName via $via: textLen=${text.length} -> " +
            if (code == null) "no code matched" else "code matched (len ${code.length})")
        if (code == null) return

        // 同一个验证码 30 秒内只处理一次（ntfy 会重复 post 通知，通知和广播两条路径也可能各来一次）
        val now = System.currentTimeMillis()
        if (code == lastCode && now - lastAt < 30_000) return
        lastCode = code; lastAt = now

        val label = Prefs.PRESETS[packageName] ?: runCatching {
            packageManager.getApplicationLabel(packageManager.getApplicationInfo(packageName, 0)).toString()
        }.getOrDefault(packageName)
        Prefs.setLastCode(this, code, label)
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("code", code))
        if (Prefs.autoFill(this)) AutoFillService.request(code, Prefs.autoEnter(this))
    }

    private companion object {
        const val TAG = "Madao"
        const val NTFY_ACTION = "io.heckel.ntfy.MESSAGE_RECEIVED"
    }
}
