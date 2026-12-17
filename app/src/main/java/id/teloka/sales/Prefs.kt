package id.teloka.sales

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Enkripsi AES-GCM dengan kunci di Android Keystore (kunci tidak bisa diekspor). Dipakai untuk token login. */
object SecureBox {
    private const val ALIAS = "teloka_sales_key"

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build()
        )
        return gen.generateKey()
    }

    fun encrypt(plain: String): String {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, key())
        val out = c.iv + c.doFinal(plain.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(out, Base64.NO_WRAP)
    }

    fun decrypt(text: String): String? = try {
        val all = Base64.decode(text, Base64.NO_WRAP)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, all, 0, 12))
        String(c.doFinal(all, 12, all.size - 12), Charsets.UTF_8)
    } catch (e: Exception) {
        null
    }
}

/** Pengaturan aplikasi. Alamat server dan cabang diisi di layar Pengaturan server. */
class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("teloka_sales", Context.MODE_PRIVATE)

    /** Contoh: http://192.168.1.10:8080 atau https://toko.example.com (tanpa /kasir). */
    var serverUrl: String
        get() = sp.getString("server", "") ?: ""
        set(v) { sp.edit().putString("server", v.trim().trimEnd('/')).apply() }

    /** Kode cabang; kosong = cabang utama. */
    var branch: String
        get() = sp.getString("branch", "") ?: ""
        set(v) { sp.edit().putString("branch", v.trim().trim('/')).apply() }

    var token: String?
        get() = sp.getString("token", null)?.let { SecureBox.decrypt(it) }
        set(v) { sp.edit().apply { if (v == null) remove("token") else putString("token", SecureBox.encrypt(v)) }.apply() }

    var username: String
        get() = sp.getString("username", "") ?: ""
        set(v) { sp.edit().putString("username", v).apply() }

    /** Salinan bootstrap terakhir (JSON) supaya aplikasi bisa dibuka walau server sedang tidak terjangkau. */
    var bootstrapJson: String?
        get() = sp.getString("bootstrap", null)
        set(v) { sp.edit().apply { if (v == null) remove("bootstrap") else putString("bootstrap", v) }.apply() }

    var printerAddress: String
        get() = sp.getString("printer", "") ?: ""
        set(v) { sp.edit().putString("printer", v).apply() }

    var printerName: String
        get() = sp.getString("printer_name", "") ?: ""
        set(v) { sp.edit().putString("printer_name", v).apply() }

    /** Lebar struk dalam kolom: 32 (58 mm), 42 atau 48 (80 mm). */
    var paperWidth: Int
        get() = sp.getInt("paper", 32)
        set(v) { sp.edit().putInt("paper", v).apply() }

    var deviceId: String
        get() {
            var id = sp.getString("device_id", null)
            if (id == null) { id = java.util.UUID.randomUUID().toString().take(8); sp.edit().putString("device_id", id).apply() }
            return id
        }
        set(_) {}
}
