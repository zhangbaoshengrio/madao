package com.zbs.ntfybridge

import android.accessibilityservice.AccessibilityService
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

/** 无事件订阅；仅在收到验证码请求后，尝试若干次把它填入当前焦点输入框。 */
class AutoFillService : AccessibilityService() {
    private val handler = Handler(Looper.getMainLooper())

    override fun onCreate() {
        super.onCreate()
        AppLog.init(this)
    }

    override fun onServiceConnected() {
        instance = this
        AppLog.i("无障碍服务已连接")
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        handler.removeCallbacksAndMessages(null)
        AppLog.w("无障碍服务已销毁")
        super.onDestroy()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit
    override fun onInterrupt() = Unit

    private fun fill(enter: Boolean, code: String, attempt: Int = 0, startedAt: Long = System.currentTimeMillis()) {
        val root = rootInActiveWindow
        val node = root?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
        val windowPkg = root?.packageName?.toString() ?: "-"
        if (node != null && node.isEditable) {
            val args = Bundle().apply {
                putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, code)
            }
            val ok = node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
            AppLog.i("填入输入框：window=$windowPkg class=${node.className} 第${attempt + 1}次尝试 ${System.currentTimeMillis() - startedAt}ms -> ${if (ok) "成功" else "被拒绝(performAction=false)"}")
            if (ok && enter) handler.postDelayed({ pressEnter() }, 150)
            if (ok) return
        } else if (attempt == 0 || attempt % 5 == 0) {
            AppLog.i("等待输入框焦点：window=$windowPkg 有焦点节点=${node != null} 可编辑=${node?.isEditable} (第${attempt + 1}次)")
        }
        // 用户可能还在切换到目标 App：每 500ms 重试，最多约 10 秒
        if (attempt < 20) {
            handler.postDelayed({ fill(enter, code, attempt + 1, startedAt) }, 500)
        } else {
            AppLog.w("放弃填入：约 10 秒内没有找到获得焦点的可编辑输入框（window=$windowPkg）；验证码仍在剪贴板里")
        }
    }

    private fun pressEnter() {
        val root = rootInActiveWindow
        val node = root?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
        if (node == null) {
            AppLog.w("回车：填入后找不到焦点输入框，未发送回车")
            return
        }
        val ok = node.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
        AppLog.i("回车(ACTION_IME_ENTER)：window=${root.packageName} -> ${if (ok) "已执行" else "被拒绝(performAction=false)，该页面可能忽略回车"}")
    }

    companion object {
        @Volatile private var instance: AutoFillService? = null
        fun isRunning() = instance != null
        fun request(code: String, enter: Boolean) {
            val s = instance
            if (s == null) {
                AppLog.w("填入请求被丢弃：无障碍服务没有在运行")
                return
            }
            s.handler.removeCallbacksAndMessages(null)
            s.handler.post { s.fill(enter, code) }
        }
    }
}
