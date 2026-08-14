package com.habitcabbit

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

/**
 * Per-habit daily reminders — each habit can have up to a few times. Every (habit, time) gets its
 * own inexact alarm (setAndAllowWhileIdle — no exact-alarm permission). When one fires we re-arm it
 * for the next day and only notify if the habit isn't already done today.
 */
object Reminders {
    const val CHANNEL_ID = "habit_reminders"
    private const val ACTION_FIRE = "com.habitcabbit.REMINDER"
    private const val ACTION_NUDGE = "com.habitcabbit.NUDGE"
    private const val EXTRA_NAME = "habit_name"
    private const val EXTRA_TIME = "habit_time"
    private const val PREF = "reminders"
    private const val KEY_CODES = "scheduled_codes"   // request codes we currently have alarms for
    // General daily nudge — config lives in the shared "settings" prefs.
    private const val SETTINGS = "settings"
    const val KEY_NUDGE_ON = "nudgeEnabled"
    const val KEY_NUDGE_TIME = "nudgeTime"
    // Fixed request/notification id for the single global nudge. ponytail: a per-habit alarm could
    // in theory collide with this hash, but the odds are negligible for a small habit list.
    private const val NUDGE_CODE = 0x4E5544

    // One notification per habit; one alarm per (habit, time).
    private fun notifyId(name: String) = name.hashCode()
    private fun alarmCode(name: String, time: String) = "$name@$time".hashCode()

    private fun pending(ctx: Context, code: Int, name: String?, time: String?): PendingIntent {
        val intent = Intent(ctx, ReminderReceiver::class.java).setAction(ACTION_FIRE)
        if (name != null) intent.putExtra(EXTRA_NAME, name)
        if (time != null) intent.putExtra(EXTRA_TIME, time)
        return PendingIntent.getBroadcast(
            ctx, code, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun nextTriggerMillis(time: LocalTime): Long {
        val zone = ZoneId.systemDefault()
        var next = LocalDateTime.of(LocalDate.now(zone), time)
        if (!next.isAfter(LocalDateTime.now(zone))) next = next.plusDays(1)
        return next.atZone(zone).toInstant().toEpochMilli()
    }

    private fun alarm(ctx: Context) = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager

    private fun schedule(ctx: Context, name: String, time: String) {
        alarm(ctx).setAndAllowWhileIdle(
            AlarmManager.RTC_WAKEUP, nextTriggerMillis(LocalTime.parse(time)),
            pending(ctx, alarmCode(name, time), name, time)
        )
    }

    /** Reconcile all alarms with the current habit list. Safe to call any time habits change. */
    fun sync(ctx: Context, habits: List<Habit>) {
        ensureChannel(ctx)
        val prefs = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        // Cancel every alarm we scheduled before (covers removed times / renamed / archived), then re-arm.
        (prefs.getStringSet(KEY_CODES, emptySet()) ?: emptySet()).forEach { c ->
            c.toIntOrNull()?.let { alarm(ctx).cancel(pending(ctx, it, null, null)) }
        }
        val current = mutableSetOf<String>()
        habits.forEach { h ->
            if (!h.archived) h.reminders.forEach { t ->
                schedule(ctx, h.name, t)
                current.add(alarmCode(h.name, t).toString())
            }
        }
        prefs.edit().putStringSet(KEY_CODES, current).apply()
    }

    fun ensureChannel(ctx: Context) {
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Habit reminders", NotificationManager.IMPORTANCE_DEFAULT)
            )
        }
    }

    // ---- General daily nudge (one notification about unfinished habits) ----

    private fun nudgePending(ctx: Context): PendingIntent = PendingIntent.getBroadcast(
        ctx, NUDGE_CODE, Intent(ctx, ReminderReceiver::class.java).setAction(ACTION_NUDGE),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    /** Persist the general-nudge config and (re)arm or cancel its alarm. */
    fun setGeneralNudge(ctx: Context, enabled: Boolean, time: String) {
        ctx.getSharedPreferences(SETTINGS, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_NUDGE_ON, enabled).putString(KEY_NUDGE_TIME, time).apply()
        syncGeneral(ctx)
    }

    /** Reconcile the general-nudge alarm from stored config. Safe to call any time. */
    fun syncGeneral(ctx: Context) {
        ensureChannel(ctx)
        val p = ctx.getSharedPreferences(SETTINGS, Context.MODE_PRIVATE)
        val pi = nudgePending(ctx)
        if (p.getBoolean(KEY_NUDGE_ON, false)) {
            val time = LocalTime.parse(p.getString(KEY_NUDGE_TIME, "20:00")!!)
            alarm(ctx).setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, nextTriggerMillis(time), pi)
        } else {
            alarm(ctx).cancel(pi)
        }
    }

    internal fun onNudge(ctx: Context) {
        val today = LocalDate.now().toString()
        val pending = HabitStore.load(File(ctx.filesDir, "habits.json"))
            .count { !it.archived && today !in it.done }
        if (pending > 0) notifyNudge(ctx, pending)   // skip if everything's already done
        syncGeneral(ctx)   // re-arm for tomorrow
    }

    private fun notifyNudge(ctx: Context, count: Int) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val open = PendingIntent.getActivity(
            ctx, 0, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        val text = if (count == 1) "1 habit left today" else "$count habits left today"
        val n = Notification.Builder(ctx, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_popup_reminder)
            .setContentTitle("Habit Cabbit")
            .setContentText(text)
            .setAutoCancel(true)
            .setContentIntent(open)
            .build()
        (ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).notify(NUDGE_CODE, n)
    }

    /** Called from the receiver when a (habit, time) alarm fires. */
    internal fun onFire(ctx: Context, name: String, time: String) {
        val habit = HabitStore.load(File(ctx.filesDir, "habits.json")).find { it.name == name }
        if (habit == null || habit.archived || time !in habit.reminders) return   // stale, let it die
        if (LocalDate.now().toString() !in habit.done) notify(ctx, name)   // smart skip if already done
        schedule(ctx, name, time)   // re-arm for tomorrow
    }

    private fun notify(ctx: Context, name: String) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val open = PendingIntent.getActivity(
            ctx, 0, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        val n = Notification.Builder(ctx, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_popup_reminder)
            .setContentTitle(name)
            .setContentText("Not done yet today — keep the streak going")
            .setAutoCancel(true)
            .setContentIntent(open)
            .build()
        (ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).notify(notifyId(name), n)
    }

    internal const val ACTION = ACTION_FIRE
    internal const val ACTION_DAILY_NUDGE = ACTION_NUDGE
    internal const val NAME = EXTRA_NAME
    internal const val TIME = EXTRA_TIME
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED -> {
                Reminders.sync(ctx, HabitStore.load(File(ctx.filesDir, "habits.json")))
                Reminders.syncGeneral(ctx)
            }
            Reminders.ACTION -> {
                val name = intent.getStringExtra(Reminders.NAME) ?: return
                val time = intent.getStringExtra(Reminders.TIME) ?: return
                Reminders.onFire(ctx, name, time)
            }
            Reminders.ACTION_DAILY_NUDGE -> Reminders.onNudge(ctx)
        }
    }
}
