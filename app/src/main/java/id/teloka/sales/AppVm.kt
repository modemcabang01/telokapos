package id.teloka.sales

import android.app.Application
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.withContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.UUID

enum class Screen { Server, Login, Home, Cart, Activity, Settings, ShiftOpen, ShiftClose }

class LocalQuote(val total: BigDecimal, val lines: List<BigDecimal>)

data class CartLine(val product: Product, val qty: BigDecimal)

class Method(val code: String, val name: String)
class Cat(val id: Long, val name: String)

/** "15000.00" -> "Rp 15.000" */
fun rupiah(v: BigDecimal?): String {
    if (v == null) return "-"
    val n = v.setScale(0, RoundingMode.HALF_UP).toLong()
    val neg = n < 0
    val s = Math.abs(n).toString().reversed().chunked(3).joinToString(".").reversed()
    return (if (neg) "-Rp " else "Rp ") + s
}

fun qtyText(v: BigDecimal): String = v.stripTrailingZeros().toPlainString()

class AppVm(app: Application) : AndroidViewModel(app) {
    val prefs = Prefs(app)
    val api = Api(prefs)
    val repo = Repo(app, api)
    val printer = Printer(app)

    var screen by mutableStateOf(Screen.Server)
    var busy by mutableStateOf(false)
    var message by mutableStateOf<String?>(null)
    var info by mutableStateOf("")                       // ringkasan master / status sinkron

    var userName by mutableStateOf("")
    var methods by mutableStateOf<List<Method>>(emptyList())
    var levelOrder: List<Long> = emptyList()
    var showStock by mutableStateOf(true)
    var mode by mutableStateOf("SALES")                   // SALES (keliling) atau KASIR (pengganti peramban)
    var shiftInfo by mutableStateOf<JSONObject?>(null)
    var terminals by mutableStateOf<List<JSONObject>>(emptyList())
    var closeResult by mutableStateOf<JSONObject?>(null)
    var branchName by mutableStateOf("")
    var categories by mutableStateOf<List<Cat>>(emptyList())
    var category by mutableStateOf<Long?>(null)
    var online by mutableStateOf(true)

    var query by mutableStateOf("")
    var results by mutableStateOf<List<Product>>(emptyList())

    val cart = mutableStateListOf<CartLine>()
    var customer by mutableStateOf<Customer?>(null)
    var quote by mutableStateOf<JSONObject?>(null)
    var quoteError by mutableStateOf<String?>(null)
    private var quoteJob: Job? = null
    val queue = SaleQueue.get(app)
    var localMode by mutableStateOf(false)               // server tidak terjangkau: total dihitung dari harga tersimpan di HP
    var localQuote by mutableStateOf<LocalQuote?>(null)
    val activity = mutableStateListOf<Queued>()
    var attention by mutableStateOf(0)                   // jumlah transaksi yang belum selesai di server (menunggu, perlu diperiksa, ditolak)
    private var lvSales: Long? = null
    private var lvEceran: Long? = null

    /** Hasil bayar terakhir (untuk dialog "Selesai" dan cetak ulang). */
    var lastSale by mutableStateOf<JSONObject?>(null)

    init {
        screen = when {
            prefs.serverUrl.isBlank() -> Screen.Server
            prefs.token == null -> Screen.Login
            else -> Screen.Home
        }
        if (screen == Screen.Home) {
            applyBootstrap(prefs.bootstrapJson)
            Sync.schedule(app)
            loadActivity()
            if (mode == "KASIR") checkShift()
            viewModelScope.launch {
                repo.loadLocal()
                search()
                refreshMaster()
            }
        }
    }

    fun toast(m: String?) { message = m }

    private fun applyBootstrap(json: String?) {
        if (json == null) return
        try {
            val b = JSONObject(json)
            userName = b.getJSONObject("user").optString("name")
            val pm = b.getJSONArray("payment_methods")
            methods = (0 until pm.length()).map { Method(pm.getJSONObject(it).getString("code"), pm.getJSONObject(it).getString("name")) }
            val lv = b.getJSONArray("price_levels")
            val ids = HashMap<String, Long>()
            for (i in 0 until lv.length()) ids[lv.getJSONObject(i).getString("code")] = lv.getJSONObject(i).getLong("id")
            levelOrder = listOfNotNull(ids["SALES"], ids["ECERAN"])
            lvSales = ids["SALES"]; lvEceran = ids["ECERAN"]
            mode = b.optString("mode", "SALES")
            if (mode == "KASIR") { lvSales = null; levelOrder = listOfNotNull(ids["ECERAN"]) }   // kasir: harga eceran/tingkat pelanggan, bukan harga sales
            shiftInfo = if (mode == "KASIR") b.optJSONObject("shift") else null
            showStock = b.getJSONObject("settings").optBoolean("show_stock", true)
            b.optJSONObject("branch")?.let { branchName = it.optString("name").ifEmpty { it.optString("code") } }
            val cs = b.optJSONArray("categories")
            if (cs != null) categories = (0 until cs.length()).map { Cat(cs.getJSONObject(it).getLong("id"), cs.getJSONObject(it).getString("name")) }
        } catch (e: Exception) { /* salinan rusak: diganti saat login berikutnya */ }
    }

    /* ---------------- server dan login ---------------- */

    fun testServer(url: String, branch: String, done: (String) -> Unit) {
        prefs.serverUrl = url; prefs.branch = branch
        viewModelScope.launch {
            busy = true
            try {
                val p = api.ping()
                val br = p.optJSONObject("branch")
                done("Tersambung. Cabang: " + (br?.optString("name")?.ifEmpty { br.optString("code") } ?: "-"))
            } catch (e: ApiException) {
                done("Gagal: " + e.message)
            } finally { busy = false }
        }
    }

    fun saveServer(url: String, branch: String) {
        prefs.serverUrl = url; prefs.branch = branch
        screen = if (prefs.token == null) Screen.Login else Screen.Home
    }

    fun login(username: String, password: String) {
        viewModelScope.launch {
            busy = true
            try {
                val r = api.login(username.trim(), password, Build.MODEL + "-" + prefs.deviceId)
                prefs.token = r.getString("token")
                prefs.username = username.trim()
                r.remove("token")
                prefs.bootstrapJson = r.toString()
                applyBootstrap(prefs.bootstrapJson)
                screen = if (mode == "KASIR" && shiftInfo == null) Screen.ShiftOpen else Screen.Home
                if (screen == Screen.ShiftOpen) loadTerminals()
                Sync.schedule(getApplication<Application>())
                loadActivity()
                repo.loadLocal()
                refreshMaster()
                search()
            } catch (e: ApiException) {
                message = e.message
            } finally { busy = false }
        }
    }

    fun logout() {
        viewModelScope.launch {
            busy = true
            api.logout()
            prefs.token = null
            prefs.bootstrapJson = null
            cart.clear(); customer = null; quote = null; localMode = false; localQuote = null; shiftInfo = null; mode = "SALES"
            busy = false
            screen = Screen.Login
        }
    }

    /** Sesi habis (401): kembali ke layar masuk. */
    private fun sessionExpired() {
        prefs.token = null
        screen = Screen.Login
        message = "Sesi berakhir, silakan masuk lagi"
    }

    /* ---------------- master ---------------- */

    fun refreshMaster() {
        viewModelScope.launch {
            busy = true
            try {
                info = repo.refresh { info = it }
                online = true
                search()
            } catch (e: ApiException) {
                if (e.isAuth) sessionExpired()
                else { online = !e.isNetwork; info = (if (e.isNetwork) "Offline, memakai data tersimpan. " else "") + e.message.orEmpty() }
            } finally { busy = false }
        }
    }

    fun search() { results = repo.search(query, category) }

    fun pickCategory(id: Long?) { category = id; search() }

    fun refreshStockOnly() {
        viewModelScope.launch { try { repo.refreshStock(); search() } catch (e: ApiException) { if (e.isAuth) sessionExpired() } }
    }

    /* ---------------- keranjang ---------------- */

    private fun changed() { requote() }

    fun add(p: Product) {
        lastSale = null
        val i = cart.indexOfFirst { it.product.id == p.id }
        if (i >= 0) cart[i] = cart[i].copy(qty = cart[i].qty + BigDecimal.ONE) else cart.add(CartLine(p, BigDecimal.ONE))
        changed()
    }

    fun setQty(index: Int, qty: BigDecimal) {
        if (index !in cart.indices) return
        if (qty.signum() <= 0) cart.removeAt(index) else cart[index] = cart[index].copy(qty = qty)
        changed()
    }

    fun clearCart() { lastSale = null; cart.clear(); customer = null; changed() }

    fun pickCustomer(c: Customer?) { customer = c; changed() }

    private fun itemsJson(): JSONArray {
        val a = JSONArray()
        for (l in cart) a.put(JSONObject().put("product_unit_id", l.product.id).put("qty", qtyText(l.qty)))
        return a
    }

    /** Perkiraan total dari harga tersimpan di HP (dipakai saat offline). Server tetap menghitung ulang saat sinkron. */
    private fun computeLocal(): LocalQuote? {
        val order = listOfNotNull(lvSales, customer?.priceLevelId, lvEceran).distinct()
        var total = BigDecimal.ZERO
        val lines = ArrayList<BigDecimal>()
        for (l in cart) {
            val price = l.product.listPrice(order, l.qty) ?: return null
            val base = price.multiply(l.qty)
            val tax = if (!l.product.priceIncludesTax && l.product.taxRate.signum() > 0) base.multiply(l.product.taxRate).divide(BigDecimal(100)) else BigDecimal.ZERO
            val line = (base + tax).setScale(2, RoundingMode.HALF_UP)
            lines.add(line); total += line
        }
        return LocalQuote(total, lines)
    }

    /** Hitung ulang harga di server (harga, diskon, pajak dari server). Tanpa koneksi: pakai perkiraan lokal. */
    private fun requote() {
        quoteJob?.cancel()
        if (cart.isEmpty()) { quote = null; quoteError = null; localQuote = null; return }
        if (localMode) localQuote = computeLocal()
        quoteJob = viewModelScope.launch {
            delay(250)
            try {
                quote = api.quote(customer?.id, itemsJson())
                quoteError = null
                localMode = false; localQuote = null
                online = true
            } catch (e: ApiException) {
                if (e.isAuth) { sessionExpired(); return@launch }
                quote = null
                if (e.isNetwork) {
                    online = false
                    localMode = true
                    localQuote = computeLocal()
                    quoteError = if (localQuote == null) "Offline: ada barang tanpa harga tersimpan" else null
                } else {
                    quoteError = e.message
                }
            }
        }
    }

    fun grand(): BigDecimal? = if (localMode) localQuote?.total else quote?.optString("grand")?.takeIf { it.isNotEmpty() }?.let { BigDecimal(it) }

    fun linePrice(i: Int): BigDecimal? =
        if (localMode) localQuote?.lines?.getOrNull(i)
        else quote?.optJSONArray("lines")?.optJSONObject(i)?.optString("total")?.takeIf { it.isNotEmpty() }?.let { BigDecimal(it) }

    /* ---------------- bayar ---------------- */

    /**
     * Transaksi SELALU disimpan di antrean HP dulu (tahan mati listrik/sinyal), lalu langsung dikirim bila server terjangkau.
     * Server aman terhadap kirim ulang (client_uuid), jadi koneksi putus di tengah jalan tidak membuat transaksi ganda.
     * @param amount jumlah diterima (tunai boleh lebih besar dari total).
     */
    fun pay(method: Method, amount: BigDecimal) {
        val g = grand()
        if (cart.isEmpty() || g == null) { message = "Total belum bisa dihitung."; return }
        if (mode == "KASIR" && (localMode || shiftInfo == null)) { message = if (shiftInfo == null) "Buka shift dulu." else "Mode kasir butuh koneksi ke server."; return }
        val paid = if (method.code == "CASH") amount else g
        val change = if (method.code == "CASH" && amount > g) amount - g else BigDecimal.ZERO
        val offline = localMode
        val localText = previewText(method.name, paid)
        val customerName = customer?.name ?: "Umum"
        val uuid = UUID.randomUUID().toString()
        val sale = JSONObject()
            .put("client_uuid", uuid)
            .put("items", itemsJson())
            .put("payments", JSONArray().put(JSONObject().put("method", method.code).put("amount", paid.setScale(2, RoundingMode.HALF_UP).toPlainString())))
            .put("expected_total", g.setScale(2, RoundingMode.HALF_UP).toPlainString())
            .put("created_at", java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssZ", java.util.Locale.US).format(java.util.Date()))
        customer?.let { sale.put("customer_id", it.id) }
        viewModelScope.launch {
            busy = true
            try {
                withContext(Dispatchers.IO) { queue.add(uuid, customerName, method.name, g.setScale(2, RoundingMode.HALF_UP).toPlainString(), sale.toString()) }
                cart.clear(); customer = null; quote = null; localQuote = null; quoteError = null
                if (!offline) {
                    val r = Sync.run(api, queue)
                    if (r.authExpired) { sessionExpired(); return@launch }
                }
                val q = withContext(Dispatchers.IO) { queue.get(uuid) } ?: return@launch
                val done = JSONObject().put("grand_total", g.toPlainString()).put("change", change.toPlainString())
                when (q.status) {
                    St.SYNCED -> { done.put("sale_id", q.saleId).put("sales_no", q.salesNo); lastSale = done; refreshStockOnly(); printLast(true) }
                    St.REVIEW -> message = "Total di server berbeda (" + rupiah(q.serverTotal.takeIf { it.isNotEmpty() }?.let { BigDecimal(it) }) + "). Transaksi ditahan di Aktivitas untuk Anda periksa."
                    St.REJECTED -> message = "Ditolak server: " + q.reason + ". Lihat di Aktivitas."
                    else -> {
                        Sync.schedule(getApplication<Application>())
                        done.put("sales_no", "Menunggu sinkron").put("local_text", localText)
                        lastSale = done
                    }
                }
            } finally {
                busy = false
                loadActivity()
            }
        }
    }

    /* ---------------- mode kasir: shift ---------------- */

    /** Tanya server apakah kasir ini punya shift terbuka; bila tidak, ke layar buka shift. */
    fun checkShift() {
        viewModelScope.launch {
            try {
                shiftInfo = api.session().optJSONObject("shift")
                if (shiftInfo == null) { screen = Screen.ShiftOpen; loadTerminals() }
            } catch (e: ApiException) { if (e.isAuth) sessionExpired() }
        }
    }

    fun loadTerminals() {
        viewModelScope.launch {
            busy = true
            try {
                val a = api.terminals()
                terminals = (0 until a.length()).map { a.getJSONObject(it) }
            } catch (e: ApiException) { if (e.isAuth) sessionExpired() else message = e.message } finally { busy = false }
        }
    }

    fun openShift(terminalId: Long, cash: String) {
        viewModelScope.launch {
            busy = true
            try {
                val r = api.shiftOpen(terminalId, cash)
                shiftInfo = r.optJSONObject("shift")
                // metode bayar, gudang dan stok mengikuti terminal shift: ambil ulang bootstrap dan master
                val b = api.bootstrap(); prefs.bootstrapJson = b.toString(); applyBootstrap(prefs.bootstrapJson)
                screen = Screen.Home
                refreshMaster()
            } catch (e: ApiException) { if (e.isAuth) sessionExpired() else message = e.message } finally { busy = false }
        }
    }

    fun closeShift(counted: String, note: String) {
        viewModelScope.launch {
            busy = true
            try {
                closeResult = api.shiftClose(counted, note, prefs.paperWidth)
                shiftInfo = null
                cart.clear(); customer = null; quote = null
            } catch (e: ApiException) { if (e.isAuth) sessionExpired() else message = e.message } finally { busy = false }
        }
    }

    /** Selesai melihat hasil tutup shift: kembali ke layar buka shift. */
    fun afterClose() { closeResult = null; screen = Screen.ShiftOpen; loadTerminals() }

    fun printCloseReport() {
        val text = closeResult?.optString("text").orEmpty()
        if (text.isEmpty()) return
        if (prefs.printerAddress.isBlank()) { message = "Printer belum dipilih (Pengaturan > Printer)"; return }
        viewModelScope.launch {
            try {
                val a = JSONArray()
                for (t in text.split("\n")) a.put(JSONObject().put("t", t))
                printer.print(prefs.printerAddress, printer.encode(a))
            } catch (e: PrintException) { message = e.message }
        }
    }

    /* ---------------- aktivitas / antrean ---------------- */

    fun loadActivity() {
        viewModelScope.launch {
            val (list, counts) = withContext(Dispatchers.IO) { queue.list() to queue.counts() }
            activity.clear(); activity.addAll(list)
            attention = (counts[St.PENDING] ?: 0) + (counts[St.SYNCING] ?: 0) + (counts[St.REVIEW] ?: 0) + (counts[St.REJECTED] ?: 0)
        }
    }

    fun syncNow() {
        viewModelScope.launch {
            busy = true
            try {
                val r = Sync.run(api, queue)
                if (r.authExpired) sessionExpired()
                else message = when {
                    r.error != null && r.retry -> "Belum tersambung ke server. Transaksi tetap aman di HP."
                    else -> "Terkirim: ${r.sent}" + (if (r.review > 0) ", perlu diperiksa: ${r.review}" else "") + (if (r.rejected > 0) ", ditolak: ${r.rejected}" else "")
                }
            } finally { busy = false; loadActivity() }
        }
    }

    /** Terima total dari server untuk transaksi NEEDS_REVIEW, lalu kirim ulang. */
    fun acceptReview(q: Queued) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                queue.updatePayload(q.uuid, JSONObject(q.payload).put("accept_total", true).toString())
                queue.mark(q.uuid, St.PENDING)
            }
            syncNow()
        }
    }

    fun discard(q: Queued) {
        if (q.status == St.PENDING || q.status == St.SYNCING) return   // yang belum sampai ke server tidak boleh dibuang
        viewModelScope.launch { withContext(Dispatchers.IO) { queue.delete(q.uuid) }; loadActivity() }
    }

    fun reprint(q: Queued) {
        if (q.saleId <= 0L) return
        lastSale = JSONObject().put("sale_id", q.saleId).put("sales_no", q.salesNo).put("grand_total", q.total).put("change", "0")
        printLast(true)
    }

    /** Cetak struk transaksi terakhir lewat Bluetooth. Transaksi yang belum sinkron dicetak sebagai struk sementara. */
    fun printLast(retry: Boolean = false) {
        val sale = lastSale ?: return
        if (prefs.printerAddress.isBlank()) { message = "Printer belum dipilih (Pengaturan > Printer)"; return }
        val local = sale.optString("local_text")
        val id = sale.optLong("sale_id", 0L)
        if (local.isEmpty() && id <= 0L) return
        viewModelScope.launch {
            busy = true
            try {
                val lines = if (local.isNotEmpty()) {
                    val a = JSONArray()
                    a.put(JSONObject().put("t", "*** STRUK SEMENTARA ***").put("b", true))
                    a.put(JSONObject().put("t", "Belum sinkron ke server"))
                    for (t in local.split("\n")) a.put(JSONObject().put("t", t))
                    a
                } else api.receipt(id, prefs.paperWidth, retry).getJSONArray("lines")
                printer.print(prefs.printerAddress, printer.encode(lines))
            } catch (e: ApiException) {
                message = "Struk gagal diambil: " + e.message
            } catch (e: PrintException) {
                message = e.message
            } finally { busy = false }
        }
    }

    /** Pratinjau struk (32 kolom) dari data keranjang. Struk final dibuat server dan dicetak setelah bayar. */
    fun previewText(methodName: String, paid: BigDecimal?): String {
        val w = 32
        fun row(l: String, r: String): String { val gap = w - l.length - r.length; return if (gap >= 1) l + " ".repeat(gap) + r else l.take(w - r.length - 1) + " " + r }
        val sb = StringBuilder()
        sb.append((branchName.ifEmpty { "TOKO" }).take(w).let { " ".repeat(maxOf(0, (w - it.length) / 2)) + it }).append('\n')
        sb.append("-".repeat(w)).append('\n')
        sb.append(row("Sales", userName)).append('\n')
        sb.append(row("Pelanggan", customer?.name ?: "Umum")).append('\n')
        sb.append("-".repeat(w)).append('\n')
        for ((i, l) in cart.withIndex()) {
            sb.append(l.product.name.take(w)).append('\n')
            sb.append(row("  " + qtyText(l.qty) + " " + l.product.unit, rupiah(linePrice(i)))).append('\n')
        }
        sb.append("-".repeat(w)).append('\n')
        val q = quote
        val disc = q?.optString("discount").orEmpty()
        if (disc.isNotEmpty() && BigDecimal(disc).signum() > 0) sb.append(row("Diskon", "-" + rupiah(BigDecimal(disc)))).append('\n')
        sb.append(row("TOTAL", rupiah(grand()))).append('\n')
        sb.append(row(methodName, rupiah(paid ?: grand()))).append('\n')
        val g = grand()
        if (paid != null && g != null && paid > g) sb.append(row("Kembali", rupiah(paid - g))).append('\n')
        return sb.toString().trimEnd()
    }
}
