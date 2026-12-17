package id.teloka.sales

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import java.util.concurrent.TimeUnit

class SyncResult(val sent: Int, val review: Int, val rejected: Int, val retry: Boolean, val authExpired: Boolean, val error: String?)

/** Mengirim antrean transaksi ke server satu per satu, urut waktu. Satu pengirim dalam satu waktu (aplikasi dan pekerja latar). */
object Sync {
    private val lock = Mutex()

    suspend fun run(api: Api, queue: SaleQueue): SyncResult = withContext(Dispatchers.IO) { lock.withLock {
        var sent = 0; var review = 0; var rejected = 0
        for (q in queue.pending()) {
            queue.mark(q.uuid, St.SYNCING, countAttempt = true)
            try {
                val r = api.push(JSONObject(q.payload))
                when (r.getString("status")) {
                    "SYNCED" -> { queue.mark(q.uuid, St.SYNCED, salesNo = r.optString("sales_no"), saleId = r.optLong("sale_id", 0L)); sent++ }
                    "NEEDS_REVIEW" -> { queue.mark(q.uuid, St.REVIEW, reason = r.optString("reason"), serverTotal = r.optString("server_total")); review++ }
                    "REJECTED" -> { queue.mark(q.uuid, St.REJECTED, reason = r.optString("reason")); rejected++ }
                    else -> { queue.mark(q.uuid, St.PENDING, reason = r.optString("reason")); return@withLock SyncResult(sent, review, rejected, true, false, r.optString("reason")) }
                }
            } catch (e: ApiException) {
                queue.mark(q.uuid, St.PENDING, reason = if (e.isNetwork) "Menunggu koneksi" else e.message.orEmpty())
                // 401: token habis, tidak ada gunanya mengulang; selain itu coba lagi nanti
                return@withLock SyncResult(sent, review, rejected, !e.isAuth, e.isAuth, e.message)
            }
        }
        queue.purgeOld()
        SyncResult(sent, review, rejected, false, false, null)
    } }

    private val net = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    /** Jadwalkan pengiriman begitu ada jaringan (dan ulang tiap 15 menit selama ada antrean). */
    fun schedule(context: Context) {
        val wm = WorkManager.getInstance(context)
        wm.enqueueUniqueWork("sync-now", ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<SyncWorker>().setConstraints(net).setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS).build())
        wm.enqueueUniquePeriodicWork("sync-periodic", ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<SyncWorker>(15, TimeUnit.MINUTES).setConstraints(net).build())
    }
}

class SyncWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val prefs = Prefs(applicationContext)
        if (prefs.token == null) return Result.success()
        val r = Sync.run(Api(prefs), SaleQueue.get(applicationContext))
        return if (r.retry) Result.retry() else Result.success()
    }
}
