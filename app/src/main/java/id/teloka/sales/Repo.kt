package id.teloka.sales

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.math.BigDecimal

class Price(val levelId: Long, val minQty: BigDecimal, val price: BigDecimal)

class Product(
    val id: Long,            // product_unit_id (dipakai di keranjang dan dikirim ke server)
    val productId: Long,
    val categoryId: Long?,
    val sku: String,
    val name: String,
    val unit: String,
    val trackStock: Boolean,
    val trackSerial: Boolean,
    val barcodes: List<String>,
    val taxRate: BigDecimal,
    val priceIncludesTax: Boolean,
    val prices: List<Price>,
    var stock: BigDecimal?,
) {
    /** Harga tampilan satuan pada jumlah 1: tingkat SALES, lalu ECERAN. Total sebenarnya selalu dari server (cart/quote). */
    fun listPrice(levelOrder: List<Long>, qty: BigDecimal = BigDecimal.ONE): BigDecimal? {
        for (lv in levelOrder) {
            val hit = prices.filter { it.levelId == lv && it.minQty <= qty }.maxByOrNull { it.minQty }
            if (hit != null) return hit.price
        }
        return null
    }
}

class Customer(val id: Long, val code: String, val name: String, val phone: String, val address: String, val priceLevelId: Long?, val creditLimit: BigDecimal, val outstanding: BigDecimal)

/** Salinan master (produk, pelanggan) di HP. Diunduh dari server hanya bila hash di manifest berubah. */
class Repo(context: Context, private val api: Api) {
    private val dir = context.filesDir
    var products: List<Product> = emptyList(); private set
    var customers: List<Customer> = emptyList(); private set

    private fun file(name: String) = File(dir, "master_$name.json")

    private fun readLocal(name: String): JSONObject? = try {
        file(name).takeIf { it.exists() }?.readText()?.let { JSONObject(it) }
    } catch (e: Exception) { null }

    /** Muat dari berkas lokal (cepat, tanpa jaringan). */
    suspend fun loadLocal() = withContext(Dispatchers.Default) {
        readLocal("products")?.let { products = parseProducts(it.getJSONArray("items")) }
        readLocal("customers")?.let { customers = parseCustomers(it.getJSONArray("items")) }
        readLocal("stock")?.let { applyStock(it.getJSONArray("items")) }
    }

    /** Sinkron master dari server. @return ringkasan untuk ditampilkan, mis. "1.240 barang, 85 pelanggan". */
    suspend fun refresh(onProgress: (String) -> Unit = {}): String {
        val man = api.manifest()
        for (sec in listOf("products", "customers")) {
            val want = man.getJSONObject(sec).getString("hash")
            val have = readLocal(sec)?.optString("hash")
            if (have == want) continue
            onProgress(if (sec == "products") "Mengunduh barang..." else "Mengunduh pelanggan...")
            val all = JSONArray()
            var after = 0L
            while (true) {
                val page = api.masterPage(sec, after)
                val items = page.getJSONArray("items")
                for (i in 0 until items.length()) all.put(items.get(i))
                if (page.isNull("next")) break
                after = page.getLong("next")
            }
            withContext(Dispatchers.IO) { file(sec).writeText(JSONObject().put("hash", want).put("items", all).toString()) }
        }
        onProgress("Memuat data...")
        loadLocal()
        refreshStock()
        return "${products.size} barang, ${customers.size} pelanggan"
    }

    /** Stok gudang sales (ringan, boleh sering dipanggil). */
    suspend fun refreshStock() {
        val st = api.stock()
        val items = st.getJSONArray("items")
        withContext(Dispatchers.Default) { applyStock(items) }
        withContext(Dispatchers.IO) { file("stock").writeText(JSONObject().put("items", items).toString()) }
    }

    private fun applyStock(items: JSONArray) {
        val map = HashMap<Long, BigDecimal>()
        for (i in 0 until items.length()) { val o = items.getJSONObject(i); map[o.getLong("product_id")] = BigDecimal(o.getString("qty")) }
        for (p in products) p.stock = if (p.trackStock) (map[p.productId] ?: BigDecimal.ZERO) else null
    }

    fun search(q: String, category: Long? = null, limit: Int = 60): List<Product> {
        val s = q.trim().lowercase()
        val out = ArrayList<Product>()
        for (p in products) {
            if (category != null && p.categoryId != category) continue
            if (s.isEmpty() || p.name.lowercase().contains(s) || p.sku.lowercase().contains(s) || p.barcodes.any { it == q.trim() }) {
                out.add(p)
                if (out.size >= limit) break
            }
        }
        return out
    }

    fun searchCustomers(q: String, limit: Int = 40): List<Customer> {
        val s = q.trim().lowercase()
        val digits = s.filter { it.isDigit() }
        return customers.filter {
            s.isEmpty() || it.name.lowercase().contains(s) || it.code.lowercase().contains(s) ||
                (digits.length >= 3 && it.phone.filter { c -> c.isDigit() }.contains(digits.trimStart('0')))
        }.take(limit)
    }

    private fun parseProducts(a: JSONArray): List<Product> {
        val out = ArrayList<Product>(a.length())
        for (i in 0 until a.length()) {
            val o = a.getJSONObject(i)
            val bc = o.getJSONArray("barcodes"); val pr = o.getJSONArray("prices")
            out.add(Product(
                o.getLong("id"), o.getLong("product_id"), if (o.isNull("category_id")) null else o.getLong("category_id"), o.getString("sku"), o.getString("name"), o.getString("unit"),
                o.getBoolean("track_stock"), o.getBoolean("track_serial"),
                (0 until bc.length()).map { bc.getString(it) },
                BigDecimal(o.optString("tax_rate", "0")), o.optBoolean("price_includes_tax", false),
                (0 until pr.length()).map { val p = pr.getJSONObject(it); Price(p.getLong("level_id"), BigDecimal(p.getString("min_qty")), BigDecimal(p.getString("price"))) },
                null,
            ))
        }
        return out
    }

    private fun parseCustomers(a: JSONArray): List<Customer> {
        val out = ArrayList<Customer>(a.length())
        for (i in 0 until a.length()) {
            val o = a.getJSONObject(i)
            out.add(Customer(o.getLong("id"), o.getString("code"), o.getString("name"), o.getString("phone"), o.getString("address"),
                if (o.isNull("price_level_id")) null else o.getLong("price_level_id"), BigDecimal(o.getString("credit_limit")), BigDecimal(o.optString("outstanding", "0"))))
        }
        return out
    }
}
