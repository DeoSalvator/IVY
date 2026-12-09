package com.salva.ivy.fomo

import android.content.Context
import android.util.Log
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Properties
import java.util.concurrent.TimeUnit

/**
 * Emails a copy of an alert to the owner through the Omnibox server (idiaxion.com), which sends it
 * from a signed mailbox. The endpoint and token live in assets/fomo.properties, added to the APK at
 * signing time — never in the source repository. Queued with WorkManager so a copy written while
 * offline goes out as soon as the phone is back on a network.
 */
object EmailRelay {
    private const val TAG = "FOMO/Email"

    data class Config(val endpoint: String, val token: String)

    fun config(context: Context): Config? = try {
        context.assets.open("fomo.properties").use { s ->
            val p = Properties().apply { load(s) }
            val e = p.getProperty("endpoint")?.trim().orEmpty(); val t = p.getProperty("token")?.trim().orEmpty()
            if (e.startsWith("https://") && t.isNotEmpty()) Config(e, t) else null
        }
    } catch (_: Exception) { null }

    fun send(context: Context, kind: String, subject: String, from: String, text: String, whenText: String?, where: String?) {
        if (config(context) == null) { Log.i(TAG, "No email config in this build; skipping copy"); return }
        val req = OneTimeWorkRequestBuilder<EmailWorker>()
            .setInputData(workDataOf("kind" to kind, "subject" to subject.take(160), "from" to from.take(120), "text" to text.take(2000), "when" to (whenText ?: ""), "where" to (where ?: "")))
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(context).enqueue(req)
    }

    /** Returns the HTTP status (or -1 on a network error). */
    suspend fun post(context: Context, body: JSONObject): Int = withContext(Dispatchers.IO) {
        val cfg = config(context) ?: return@withContext 0
        try {
            val c = (URL(cfg.endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"; connectTimeout = 15000; readTimeout = 20000; doOutput = true
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("Authorization", "Bearer ${cfg.token}")
            }
            c.outputStream.use { it.write(body.toString().toByteArray()) }
            val code = c.responseCode
            c.disconnect(); code
        } catch (t: Throwable) { Log.w(TAG, "Email copy failed: ${t.message}"); -1 }
    }
}

class EmailWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val d = inputData
        val body = JSONObject()
            .put("kind", d.getString("kind") ?: "offer")
            .put("subject", d.getString("subject") ?: "FOMO alert")
            .put("from", d.getString("from") ?: "")
            .put("text", d.getString("text") ?: "")
            .put("when", d.getString("when") ?: "")
            .put("where", d.getString("where") ?: "")
        return when (val code = EmailRelay.post(applicationContext, body)) {
            in 200..299, 0 -> Result.success()
            401, 400 -> Result.failure() // wrong token / bad data: retrying won't help
            else -> if (runAttemptCount < 6) Result.retry() else Result.failure().also { android.util.Log.w("FOMO/Email", "giving up, last status $code") }
        }
    }
}
