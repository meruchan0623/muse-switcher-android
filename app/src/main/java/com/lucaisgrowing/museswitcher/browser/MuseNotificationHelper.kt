package com.lucaisgrowing.museswitcher.browser

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.lucaisgrowing.museswitcher.model.BotStatus

class MuseNotificationHelper(private val context: Context) {

    companion object {
        private const val CHANNEL_ID = "muse_bot_events"
        private const val CHANNEL_NAME = "Muse 任务与授权通知"
    }

    init {
        ensureChannel()
    }

    private fun ensureChannel() {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) == null) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                CHANNEL_NAME,
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Muse 账号回复完成、授权确认与会话状态提醒"
            }
            manager.createNotificationChannel(channel)
        }
    }

    fun notifyBotTransition(
        accountId: String,
        accountAlias: String,
        prevStatus: BotStatus?,
        nextStatus: BotStatus,
        enabled: Boolean
    ) {
        if (!enabled) return
        val (title, body) = when {
            nextStatus == BotStatus.NEEDS_AUTH && prevStatus != BotStatus.NEEDS_AUTH ->
                "需要授权确认 · $accountAlias" to "检测到工具调用或权限弹窗，请切换到该账号处理。"
            prevStatus == BotStatus.WORKING && nextStatus == BotStatus.IDLE ->
                "回复已完成 · $accountAlias" to "Muse 已完成当前生成任务，可查看结果。"
            else -> return
        }
        postNotification(accountId.hashCode(), title, body)
    }

    fun notifySessionExpired(accountId: String, accountAlias: String, enabled: Boolean) {
        if (!enabled) return
        postNotification(
            accountId.hashCode() + 1000,
            "登录态已失效 · $accountAlias",
            "检测到当前账号会话过期，请重新登录或导入 Cookie。"
        )
    }

    private fun postNotification(notificationId: Int, title: String, body: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }
        val launchIntent = context.packageManager.getLaunchIntentForPackage(context.packageName)
        val pendingIntent = if (launchIntent != null) {
            PendingIntent.getActivity(
                context,
                notificationId,
                launchIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        } else {
            null
        }
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_notify_chat)
            .setContentTitle(title)
            .setContentText(body)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .apply {
                if (pendingIntent != null) setContentIntent(pendingIntent)
            }
            .build()

        runCatching {
            NotificationManagerCompat.from(context).notify(notificationId, notification)
        }
    }
}
