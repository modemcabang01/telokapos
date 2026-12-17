package id.teloka.sales

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** status 0 = tidak tersambung ke server (jaringan/alamat salah). */
class ApiException(val status: Int, message: String) : Exception(message) {
    val isNetwork get() = status == 0
    val isAuth get() = status == 401
}

/** Klien Mobile API v1 (docs/MOBILE_API.md di server). Jawaban server: {"data": ...} atau {"error": "..."}. */
class Api(private val prefs: Prefs) {

    /** Alamat dasar API, mis. http://192.168.1.10:8080/cabang2/kasir/api . Cabang utama tanpa kode cabang. */
    fun base(): String {
        val b = prefs.branch
        return prefs.serverUrl + (if (b.isNotEmpty()) "/$b" else "") + "/kasir/api"
    }

    private suspend fun call(method: String, path: String, body: JSONObject?, auth: Boolean, timeoutMs: Int = 20000): Any? =
        withContext(Dispatchers.IO) {
            if (prefs.serverUrl.isBlank()) throw ApiException(0, "Alamat server belum diisi")
            val conn = try {
                URL(base() + path).openConnection() as HttpURLConnection
            } catch (e: Exception) {
                throw ApiException(0, "Alamat server tidak valid")
            }
            try {
                conn.requestMethod = method
                conn.connectTimeout = 10000
                conn.readTimeout = timeoutMs
                conn.setRequestProperty("Accept", "application/json")
                if (auth) {
                    val t = prefs.token ?: throw ApiException(401, "Silakan masuk dulu")
                    conn.setRequestProperty("Authorization", "Bearer $t")
                }
                if (body != null) {
                    conn.doOutput = true
                    conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                    conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
                }
                val code = conn.responseCode
                val stream = if (code >= 400) conn.errorStream else conn.inputStream
                val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
                val json = try { JSONTokener(text).nextValue() } catch (e: Exception) { null }
                val obj = json as? JSONObject
                if (code >= 400) {
                    val msg = obj?.optString("error")?.takeIf { it.isNotEmpty() } ?: "Server menjawab HTTP $code"
                    throw ApiException(code, msg)
                }
                if (obj == null || !obj.has("data")) throw ApiException(code, "Jawaban server tidak dikenal (periksa alamat dan kode cabang)")
                obj.get("data")
            } catch (e: ApiException) {
                throw e
            } catch (e: IOException) {
                throw ApiException(0, "Tidak bisa tersambung ke server: ${e.message ?: "periksa jaringan"}")
            } finally {
                conn.disconnect()
            }
        }

    private fun m(path: String) = "/m/v1$path"

    suspend fun ping(): JSONObject = call("GET", m("/ping"), null, false, 8000) as JSONObject

    suspend fun login(username: String, password: String, device: String): JSONObject {
        val b = JSONObject().put("username", username).put("password", password).put("device", device)
            .put("app_version", BuildConfig.VERSION_CODE)
        return call("POST", m("/auth/login"), b, false) as JSONObject
    }

    suspend fun bootstrap(): JSONObject = call("GET", m("/bootstrap") + "?app_version=${BuildConfig.VERSION_CODE}", null, true) as JSONObject
    suspend fun manifest(): JSONObject = call("GET", m("/master/manifest"), null, true) as JSONObject
    suspend fun masterPage(section: String, after: Long, limit: Int = 500): JSONObject =
        call("GET", m("/master/$section?after=$after&limit=$limit"), null, true, 60000) as JSONObject

    suspend fun stock(): JSONObject = call("GET", m("/master/stock"), null, true) as JSONObject

    suspend fun quote(customerId: Long?, items: JSONArray): JSONObject {
        val b = JSONObject().put("items", items)
        if (customerId != null) b.put("customer_id", customerId)
        return call("POST", "/cart/quote", b, true) as JSONObject
    }

    suspend fun push(sale: JSONObject): JSONObject {
        val r = call("POST", m("/sync/push"), JSONObject().put("sales", JSONArray().put(sale)), true, 60000) as JSONObject
        return r.getJSONArray("results").getJSONObject(0)
    }

    suspend fun status(uuid: String): JSONObject =
        (call("POST", m("/sync/status"), JSONObject().put("client_uuids", JSONArray().put(uuid)), true) as JSONObject)
            .getJSONArray("results").getJSONObject(0)

    /** retry = true: cetak ulang langsung setelah transaksi (server mengizinkan tanpa izin cetak ulang). */
    suspend fun receipt(saleId: Long, width: Int, retry: Boolean = false): JSONObject =
        call("POST", "/sales/$saleId/receipt", JSONObject().put("width", width).put("retry", retry), true) as JSONObject

    /** Mode kasir: sesi memuat `shift` (null bila belum dibuka). */
    suspend fun session(): JSONObject = call("GET", "/session", null, true) as JSONObject
    suspend fun terminals(): JSONArray = call("GET", "/terminals", null, true) as JSONArray
    suspend fun shiftOpen(terminalId: Long, cash: String): JSONObject =
        call("POST", "/shift/open", JSONObject().put("terminal_id", terminalId).put("opening_cash", cash), true) as JSONObject
    suspend fun shiftClose(counted: String, note: String, width: Int): JSONObject =
        call("POST", "/shift/close", JSONObject().put("counted_cash", counted).put("note", note).put("width", width), true, 60000) as JSONObject

    suspend fun logout() { try { call("POST", "/logout", JSONObject(), true) } catch (e: ApiException) { /* tetap keluar */ } }
}
