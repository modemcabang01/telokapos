package id.teloka.sales

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/** Status transaksi di HP. PENDING_SYNC dan SYNCING = belum sampai ke server. */
object St {
    const val PENDING = "PENDING_SYNC"
    const val SYNCING = "SYNCING"
    const val REVIEW = "NEEDS_REVIEW"
    const val SYNCED = "SYNCED"
    const val REJECTED = "REJECTED"
}

class Queued(
    val uuid: String, val created: Long, val customer: String, val method: String, val total: String,
    val payload: String, val status: String, val reason: String, val serverTotal: String, val salesNo: String, val saleId: Long,
)

/** Antrean transaksi lokal (SQLite bawaan Android). Transaksi disimpan di sini dulu, baru dikirim ke server. */
class SaleQueue private constructor(context: Context) : SQLiteOpenHelper(context.applicationContext, "teloka_queue.db", null, 1) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE sale(uuid TEXT PRIMARY KEY, created INTEGER NOT NULL, customer TEXT NOT NULL, method TEXT NOT NULL, total TEXT NOT NULL, " +
                "payload TEXT NOT NULL, status TEXT NOT NULL, reason TEXT NOT NULL DEFAULT '', server_total TEXT NOT NULL DEFAULT '', " +
                "sales_no TEXT NOT NULL DEFAULT '', sale_id INTEGER NOT NULL DEFAULT 0, attempts INTEGER NOT NULL DEFAULT 0)"
        )
        db.execSQL("CREATE INDEX idx_sale_status ON sale(status)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {}

    @Synchronized
    fun add(uuid: String, customer: String, method: String, total: String, payload: String) {
        val v = ContentValues().apply {
            put("uuid", uuid); put("created", System.currentTimeMillis()); put("customer", customer); put("method", method)
            put("total", total); put("payload", payload); put("status", St.PENDING)
        }
        writableDatabase.insertWithOnConflict("sale", null, v, SQLiteDatabase.CONFLICT_IGNORE)
    }

    private fun read(c: android.database.Cursor): Queued = Queued(
        c.getString(0), c.getLong(1), c.getString(2), c.getString(3), c.getString(4), c.getString(5), c.getString(6),
        c.getString(7), c.getString(8), c.getString(9), c.getLong(10),
    )

    private val cols = "uuid, created, customer, method, total, payload, status, reason, server_total, sales_no, sale_id"

    @Synchronized
    fun list(limit: Int = 200): List<Queued> {
        val out = ArrayList<Queued>()
        readableDatabase.rawQuery("SELECT $cols FROM sale ORDER BY created DESC LIMIT $limit", null).use { while (it.moveToNext()) out.add(read(it)) }
        return out
    }

    /** Yang perlu dikirim: PENDING_SYNC, dan SYNCING yang tertinggal (aplikasi mati saat mengirim; aman karena server idempotent). */
    @Synchronized
    fun pending(): List<Queued> {
        val out = ArrayList<Queued>()
        readableDatabase.rawQuery("SELECT $cols FROM sale WHERE status IN ('${St.PENDING}','${St.SYNCING}') ORDER BY created", null).use { while (it.moveToNext()) out.add(read(it)) }
        return out
    }

    @Synchronized
    fun get(uuid: String): Queued? =
        readableDatabase.rawQuery("SELECT $cols FROM sale WHERE uuid = ?", arrayOf(uuid)).use { if (it.moveToFirst()) read(it) else null }

    /** Jumlah per status. */
    @Synchronized
    fun counts(): Map<String, Int> {
        val m = HashMap<String, Int>()
        readableDatabase.rawQuery("SELECT status, COUNT(*) FROM sale GROUP BY status", null).use { while (it.moveToNext()) m[it.getString(0)] = it.getInt(1) }
        return m
    }

    @Synchronized
    fun mark(uuid: String, status: String, reason: String = "", serverTotal: String = "", salesNo: String = "", saleId: Long = 0, countAttempt: Boolean = false) {
        val v = ContentValues().apply { put("status", status); put("reason", reason); put("server_total", serverTotal); put("sales_no", salesNo); put("sale_id", saleId) }
        val db = writableDatabase
        db.update("sale", v, "uuid = ?", arrayOf(uuid))
        if (countAttempt) db.execSQL("UPDATE sale SET attempts = attempts + 1 WHERE uuid = ?", arrayOf(uuid))
    }

    @Synchronized
    fun updatePayload(uuid: String, payload: String) {
        writableDatabase.update("sale", ContentValues().apply { put("payload", payload) }, "uuid = ?", arrayOf(uuid))
    }

    @Synchronized
    fun delete(uuid: String) { writableDatabase.delete("sale", "uuid = ?", arrayOf(uuid)) }

    /** Buang transaksi yang sudah SYNCED lebih dari 14 hari. */
    @Synchronized
    fun purgeOld() {
        writableDatabase.delete("sale", "status = ? AND created < ?", arrayOf(St.SYNCED, (System.currentTimeMillis() - 14L * 86400000L).toString()))
    }

    companion object {
        @Volatile private var inst: SaleQueue? = null
        fun get(context: Context): SaleQueue = inst ?: synchronized(this) { inst ?: SaleQueue(context).also { inst = it } }
    }
}
