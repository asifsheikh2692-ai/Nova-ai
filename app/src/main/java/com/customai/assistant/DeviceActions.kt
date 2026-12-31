package com.customai.assistant

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.media.AudioManager
import android.os.BatteryManager
import android.provider.AlarmClock
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class DeviceActions(private val context: Context) {

    fun getBatteryStatus(): String {
        val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
        val pct = if (level >= 0 && scale > 0) (level * 100) / scale else -1
        return "Battery is at $pct% (${if (charging) "Charging" else "Not charging"})."
    }

    fun getTimeAndDate(): String {
        val fmt = SimpleDateFormat("EEEE, d MMM yyyy • h:mm a", Locale.getDefault())
        return "It's ${fmt.format(Date())}."
    }

    fun openApp(appName: String): String {
        val pm = context.packageManager
        val apps = pm.getInstalledApplications(PackageManager.GET_META_DATA)
        val match = apps.firstOrNull {
            pm.getApplicationLabel(it).toString().equals(appName.trim(), ignoreCase = true) &&
                pm.getLaunchIntentForPackage(it.packageName) != null
        } ?: apps.firstOrNull {
            pm.getApplicationLabel(it).toString().contains(appName.trim(), ignoreCase = true) &&
                pm.getLaunchIntentForPackage(it.packageName) != null
        } ?: return "Could not find an app matching '$appName'."

        val launch = pm.getLaunchIntentForPackage(match.packageName)
            ?: return "App '${match.packageName}' has no launch screen."
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(launch)
        return "Opened ${pm.getApplicationLabel(match)}."
    }

    fun setAlarm(hour: Int, minute: Int, label: String = "Nova Alarm"): String {
        val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
            putExtra(AlarmClock.EXTRA_HOUR, hour.coerceIn(0, 23))
            putExtra(AlarmClock.EXTRA_MINUTES, minute.coerceIn(0, 59))
            putExtra(AlarmClock.EXTRA_MESSAGE, label)
            putExtra(AlarmClock.EXTRA_SKIP_UI, true)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            context.startActivity(intent)
            String.format("Alarm set for %02d:%02d (%s).", hour, minute, label)
        } catch (e: Exception) {
            "Failed to set alarm: ${e.message}"
        }
    }

    fun setMediaVolumePercent(percent: Int): String {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val clamped = percent.coerceIn(0, 100)
        val target = ((clamped / 100f) * max).toInt()
        am.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
        return "Media volume set to $clamped%."
    }
}
