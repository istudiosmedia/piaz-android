package news.piaz.shared

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

/**
 * Breaking news alerts.
 *
 * Editors mark a story Breaking on the website; it appears as "breaking" in app-config.json. Until the server
 * push function exists (and, on Google Play, a Firebase project for FCM), both builds check every 15 minutes
 * with WorkManager. Choices: Breaking only (default once asked), Daily Brief, or Off.
 * TVs never post notifications; they show the same story as a banner inside the app.
 */
object Breaking {
    enum class Mode(val title: String) { Breaking("Breaking only"), Brief("Breaking and the Daily Brief"), Off("Off") }
    private const val CHANNEL = "breaking"
    private const val WORK = "breaking-check"
    private lateinit var app: Context
    private val prefs get() = app.getSharedPreferences("alerts", Context.MODE_PRIVATE)

    fun init(ctx: Context) {
        app = ctx.applicationContext
        if (mode != Mode.Off && asked) schedule()
    }

    private var counted = false
    /** App launches counted (once per process, not per screen re-creation) so the app asks only from the second visit on. */
    fun visit() {
        if (counted) return
        counted = true
        prefs.edit().putInt("visits", prefs.getInt("visits", 0) + 1).apply()
    }
    val asked get() = prefs.getBoolean("asked", false)
    /** The prompt comes up from the second launch, so a first-time reader sees the news first. */
    val shouldAsk get() = !asked && prefs.getInt("visits", 0) >= 2

    var mode: Mode
        get() = runCatching { Mode.valueOf(prefs.getString("mode", "Off")!!) }.getOrDefault(Mode.Off)
        set(v) {
            prefs.edit().putString("mode", v.name).putBoolean("asked", true).apply()
            if (v == Mode.Off) WorkManager.getInstance(app).cancelUniqueWork(WORK) else schedule()
        }

    private fun schedule() {
        val req = PeriodicWorkRequestBuilder<CheckWorker>(15, TimeUnit.MINUTES)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build()
        WorkManager.getInstance(app).enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.KEEP, req)
    }

    /** The breaking story to show as a banner, if it has not expired. */
    fun banner(cfg: AppConfig = Config.current): AppConfig.Breaking? = cfg.breaking?.takeIf { it.title.isNotEmpty() }

    internal suspend fun check(ctx: Context) {
        Config.refresh(force = true)
        val p = ctx.getSharedPreferences("alerts", Context.MODE_PRIVATE)
        banner()?.let { b ->
            val key = b.id.ifEmpty { b.url }
            if (key.isNotEmpty() && p.getString("lastBreaking", null) != key) {
                p.edit().putString("lastBreaking", key).apply()
                notify(ctx, 1, "Breaking", b.title, b.url)
            }
        }
        if (mode == Mode.Brief) runCatching { Feeds.episodes().firstOrNull() }.getOrNull()?.let { e ->
            val last = p.getString("lastBrief", null)
            if (last != e.id) {
                p.edit().putString("lastBrief", e.id).apply()
                if (last != null) notify(ctx, 2, e.kind, e.headline, "piaz://play")
            }
        }
    }

    private fun notify(ctx: Context, id: Int, title: String, text: String, url: String) {
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val nm = ctx.getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(NotificationChannel(CHANNEL, "Breaking news", NotificationManager.IMPORTANCE_HIGH))
        val open = ctx.packageManager.getLaunchIntentForPackage(ctx.packageName)?.apply { data = Uri.parse(url) } ?: return
        val pi = PendingIntent.getActivity(ctx, id, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = NotificationCompat.Builder(ctx, CHANNEL).setSmallIcon(R.drawable.mark).setContentTitle(title).setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text)).setContentIntent(pi).setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH).build()
        runCatching { NotificationManagerCompat.from(ctx).notify(id, n) }
    }

    class CheckWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
        override suspend fun doWork(): Result { runCatching { check(applicationContext) }; return Result.success() }
    }
}
