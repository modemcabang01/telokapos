package id.teloka.sales

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothSocket
import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.ByteArrayOutputStream
import java.util.UUID

class PrintException(message: String) : Exception(message)

/** Cetak struk lewat Bluetooth (SPP/RFCOMM) langsung dari HP, tanpa aplikasi bridge. Printer harus sudah dipasangkan (pair) di pengaturan Bluetooth HP. */
class Printer(private val context: Context) {
    private val spp = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")

    private fun adapter(): BluetoothAdapter? =
        (context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter

    @SuppressLint("MissingPermission")
    fun pairedDevices(): List<BluetoothDevice> =
        try { adapter()?.bondedDevices?.toList()?.sortedBy { it.name ?: it.address } ?: emptyList() } catch (e: SecurityException) { emptyList() }

    /** Baris struk dari server: [{t: teks, b: tebal, s: ukuran 1|2}] diubah ke perintah ESC/POS. */
    fun encode(lines: JSONArray): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(byteArrayOf(0x1B, 0x40))                      // ESC @ : reset
        for (i in 0 until lines.length()) {
            val l = lines.getJSONObject(i)
            val bold = l.optBoolean("b", false)
            val big = l.optInt("s", 1) == 2
            if (bold) out.write(byteArrayOf(0x1B, 0x45, 1))     // ESC E 1
            if (big) out.write(byteArrayOf(0x1D, 0x21, 0x11))   // GS ! 0x11 : 2x lebar dan tinggi
            out.write(ascii(l.optString("t", "")))
            out.write(0x0A)
            if (big) out.write(byteArrayOf(0x1D, 0x21, 0x00))
            if (bold) out.write(byteArrayOf(0x1B, 0x45, 0))
        }
        out.write(byteArrayOf(0x1B, 0x64, 4))                   // ESC d 4 : umpan 4 baris
        return out.toByteArray()
    }

    private fun ascii(s: String): ByteArray {
        val sb = StringBuilder()
        for (ch in s) sb.append(if (ch.code in 32..126) ch else if (ch == '\t') ' ' else '?')
        return sb.toString().toByteArray(Charsets.US_ASCII)
    }

    @SuppressLint("MissingPermission")
    suspend fun print(address: String, bytes: ByteArray) = withContext(Dispatchers.IO) {
        if (address.isBlank()) throw PrintException("Printer belum dipilih (Pengaturan > Printer)")
        val ad = adapter() ?: throw PrintException("HP ini tidak punya Bluetooth")
        if (!ad.isEnabled) throw PrintException("Bluetooth mati, nyalakan dulu")
        val dev = try { ad.getRemoteDevice(address) } catch (e: IllegalArgumentException) { throw PrintException("Alamat printer tidak valid") }
        try { ad.cancelDiscovery() } catch (e: SecurityException) { /* abaikan */ }
        try {
            send(dev.createRfcommSocketToServiceRecord(spp), bytes)
        } catch (e: SecurityException) {
            throw PrintException("Izin Bluetooth belum diberikan")
        } catch (first: Exception) {
            if (first is PrintException) throw first
            try {   // jalur cadangan untuk printer murah yang menolak UUID standar
                val m = dev.javaClass.getMethod("createRfcommSocket", Int::class.javaPrimitiveType)
                send(m.invoke(dev, 1) as BluetoothSocket, bytes)
            } catch (e: Exception) {
                throw PrintException("Gagal tersambung ke printer: ${first.message ?: e.message ?: "tidak diketahui"}")
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun send(socket: BluetoothSocket, bytes: ByteArray) {
        try {
            socket.connect()
            Thread.sleep(250)
            socket.outputStream.write(bytes)
            socket.outputStream.flush()
            Thread.sleep(1200)    // beri waktu printer menerima semua data sebelum soket ditutup
        } finally {
            try { socket.close() } catch (e: Exception) { /* abaikan */ }
        }
    }
}
