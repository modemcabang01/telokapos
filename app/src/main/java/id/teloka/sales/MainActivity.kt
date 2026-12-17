package id.teloka.sales

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import java.math.BigDecimal

private val Green = Color(0xFF0E7A5A)
private val GreenDark = Color(0xFF0A5C44)
private val Soft = Color(0xFFE8F5F0)
private val Page = Color(0xFFF5F7F6)
private val Red = Color(0xFFB3261E)
private val Amber = Color(0xFFB26A00)
private val Card12 = RoundedCornerShape(14.dp)

class MainActivity : ComponentActivity() {
    private val vm: AppVm by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = lightColorScheme(primary = Green, secondary = Green)) {
                Surface(Modifier.fillMaxSize(), color = Page) { App(vm) }
            }
        }
    }
}

@Composable
fun App(vm: AppVm) {
    Box(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        when (vm.screen) {
            Screen.Server -> ServerScreen(vm)
            Screen.Login -> LoginScreen(vm)
            Screen.Home -> HomeScreen(vm)
            Screen.Cart -> CartScreen(vm)
            Screen.Activity -> ActivityScreen(vm)
            Screen.ShiftOpen -> ShiftOpenScreen(vm)
            Screen.ShiftClose -> ShiftCloseScreen(vm)
            Screen.Settings -> SettingsScreen(vm)
        }
        if (vm.busy) Box(Modifier.fillMaxSize().background(Color(0x33000000)), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        vm.message?.let { m ->
            AlertDialog(onDismissRequest = { vm.toast(null) }, confirmButton = { TextButton({ vm.toast(null) }) { Text("OK") } }, text = { Text(m) })
        }
    }
}

@Composable
private fun Title(text: String, sub: String? = null, onBack: (() -> Unit)? = null, action: (@Composable () -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().background(Green).padding(horizontal = 8.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        if (onBack != null) TextButton(onBack, colors = ButtonDefaults.textButtonColors(contentColor = Color.White)) { Text("<") }
        Column(Modifier.weight(1f).padding(horizontal = 8.dp)) {
            Text(text, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            if (!sub.isNullOrEmpty()) Text(sub, color = Color(0xCCFFFFFF), fontSize = 12.sp)
        }
        action?.invoke()
    }
}

@Composable
private fun Dot(color: Color) { Box(Modifier.size(8.dp).clip(CircleShape).background(color)) }

@Composable
private fun Badge(text: String, color: Color) {
    Text(text, color = color, fontSize = 11.sp, fontWeight = FontWeight.Medium,
        modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(color.copy(alpha = 0.12f)).padding(horizontal = 6.dp, vertical = 2.dp))
}

@Composable
private fun Panel(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Card(modifier.fillMaxWidth(), shape = Card12, colors = CardDefaults.cardColors(containerColor = Color.White), elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)) { content() }
}

/* ---------------- pengaturan server ---------------- */

@Composable
fun ServerScreen(vm: AppVm) {
    var url by remember { mutableStateOf(vm.prefs.serverUrl) }
    var branch by remember { mutableStateOf(vm.prefs.branch) }
    var result by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize()) {
        Title("Alamat server", onBack = if (vm.prefs.token != null) ({ vm.screen = Screen.Settings }) else null)
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Panel { Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Isi alamat server TelokaAccounting, mis. http://192.168.1.10:8080 atau alamat WireGuard/https.", fontSize = 13.sp, color = Color.Gray)
                OutlinedTextField(url, { url = it }, label = { Text("Alamat server") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri))
                OutlinedTextField(branch, { branch = it }, label = { Text("Kode cabang (kosong = cabang utama)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                if (result.isNotEmpty()) Text(result, color = if (result.startsWith("Gagal")) Red else Green)
            } }
            OutlinedButton({ vm.testServer(url, branch) { result = it } }, Modifier.fillMaxWidth(), enabled = url.isNotBlank()) { Text("Tes koneksi") }
            Button({ vm.saveServer(url, branch) }, Modifier.fillMaxWidth(), enabled = url.isNotBlank()) { Text("Simpan") }
        }
    }
}

/* ---------------- masuk ---------------- */

@Composable
fun LoginScreen(vm: AppVm) {
    var user by remember { mutableStateOf(vm.prefs.username) }
    var pass by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxWidth().background(Green).padding(vertical = 36.dp), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Teloka Sales", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold)
                Text("Penjualan keliling", color = Color(0xCCFFFFFF))
            }
        }
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Panel { Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Server: " + vm.prefs.serverUrl + (if (vm.prefs.branch.isNotEmpty()) " / " + vm.prefs.branch else ""), color = Color.Gray, fontSize = 12.sp)
                OutlinedTextField(user, { user = it }, label = { Text("Nama pengguna") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(pass, { pass = it }, label = { Text("Kata sandi") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
            } }
            Button({ vm.login(user, pass) }, Modifier.fillMaxWidth(), enabled = user.isNotBlank() && pass.isNotEmpty()) { Text("Masuk") }
            TextButton({ vm.screen = Screen.Server }) { Text("Ubah alamat server") }
        }
    }
}

/* ---------------- beranda: cari barang ---------------- */

@Composable
fun HomeScreen(vm: AppVm) {
    val count = vm.cart.size
    Column(Modifier.fillMaxSize()) {
        Title(vm.userName.ifEmpty { "Beranda" }, sub = (if (vm.mode == "KASIR") vm.shiftInfo?.optString("terminal")?.let { "Kasir | $it" } else null) ?: vm.branchName.ifEmpty { null }, action = {
            Row(Modifier.padding(end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Dot(if (vm.online) Color(0xFF7CFFB8) else Color(0xFFFFC857))
                Text(if (vm.online) " Online" else " Offline", color = Color.White, fontSize = 12.sp)
            }
            TextButton({ vm.loadActivity(); vm.screen = Screen.Activity }, colors = ButtonDefaults.textButtonColors(contentColor = Color.White)) {
                Text(if (vm.attention > 0) "Aktivitas (" + vm.attention + ")" else "Aktivitas")
            }
            TextButton({ vm.screen = Screen.Settings }, colors = ButtonDefaults.textButtonColors(contentColor = Color.White)) { Text("Atur") }
        })
        OutlinedTextField(vm.query, { vm.query = it; vm.search() }, placeholder = { Text("Cari nama, SKU, atau barcode") }, singleLine = true,
            shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 4.dp))
        if (vm.categories.isNotEmpty()) {
            LazyRow(contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item { FilterChip(vm.category == null, { vm.pickCategory(null) }, label = { Text("Semua") }) }
                items(vm.categories, key = { it.id }) { c -> FilterChip(vm.category == c.id, { vm.pickCategory(c.id) }, label = { Text(c.name) }) }
            }
        }
        if (vm.info.isNotEmpty()) Text(vm.info, color = Color.Gray, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp))
        LazyColumn(Modifier.weight(1f), contentPadding = androidx.compose.foundation.layout.PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(vm.results, key = { it.id }) { p ->
                val inCart = vm.cart.firstOrNull { it.product.id == p.id }
                Panel(Modifier.clickable { vm.add(p) }) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(p.name, fontWeight = FontWeight.Medium)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(p.sku + " | " + p.unit, color = Color.Gray, fontSize = 12.sp)
                                val st = p.stock
                                if (vm.showStock && st != null) Badge("Stok " + qtyText(st), if (st.signum() <= 0) Red else if (st < BigDecimal(5)) Amber else Green)
                            }
                            Text(rupiah(p.listPrice(vm.levelOrder)), fontWeight = FontWeight.Bold, color = Green, modifier = Modifier.padding(top = 2.dp))
                        }
                        if (inCart != null) Badge("x" + qtyText(inCart.qty), Green)
                        Spacer(Modifier.width(8.dp))
                        Box(Modifier.size(36.dp).clip(CircleShape).background(Green), contentAlignment = Alignment.Center) { Text("+", color = Color.White, fontSize = 20.sp) }
                    }
                }
            }
        }
        if (count > 0) {
            Button({ vm.screen = Screen.Cart }, Modifier.fillMaxWidth().padding(12.dp).height(52.dp), shape = RoundedCornerShape(14.dp)) {
                Text("Keranjang ($count)" + (vm.grand()?.let { "   " + rupiah(it) } ?: ""), fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

/* ---------------- keranjang dan bayar ---------------- */

@Composable
fun CartScreen(vm: AppVm) {
    var pickCustomer by remember { mutableStateOf(false) }
    var payMethod by remember { mutableStateOf<Method?>(null) }
    BackHandler { vm.screen = Screen.Home }
    Column(Modifier.fillMaxSize()) {
        Title("Keranjang", onBack = { vm.screen = Screen.Home }, action = {
            if (vm.cart.isNotEmpty()) TextButton({ vm.clearCart() }, colors = ButtonDefaults.textButtonColors(contentColor = Color.White)) { Text("Kosongkan") }
        })
        if (vm.cart.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { Text("Keranjang kosong", color = Color.Gray) }
        } else {
            Panel(Modifier.padding(12.dp).clickable { pickCustomer = true }) {
                Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Pelanggan", fontSize = 12.sp, color = Color.Gray)
                        Text(vm.customer?.name ?: "Pelanggan umum (ketuk untuk memilih)", fontWeight = FontWeight.Medium)
                        vm.customer?.let { c -> if (c.outstanding.signum() > 0) Text("Piutang " + rupiah(c.outstanding), fontSize = 12.sp, color = Amber) }
                    }
                    if (vm.customer != null) TextButton({ vm.pickCustomer(null) }) { Text("Hapus") }
                }
            }
            LazyColumn(Modifier.weight(1f), contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                itemsIndexed(vm.cart) { i, l ->
                    Panel { Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(l.product.name, fontWeight = FontWeight.Medium)
                            Text(l.product.unit, color = Color.Gray, fontSize = 12.sp)
                            Text(rupiah(vm.linePrice(i)), fontWeight = FontWeight.SemiBold, color = Green)
                        }
                        OutlinedButton({ vm.setQty(i, l.qty - BigDecimal.ONE) }, shape = CircleShape, contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp), modifier = Modifier.size(36.dp)) { Text("-") }
                        Text(qtyText(l.qty), Modifier.padding(horizontal = 10.dp), fontWeight = FontWeight.SemiBold)
                        OutlinedButton({ vm.setQty(i, l.qty + BigDecimal.ONE) }, shape = CircleShape, contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp), modifier = Modifier.size(36.dp)) { Text("+") }
                    } }
                }
            }
            Column(Modifier.fillMaxWidth().background(Color.White).padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                vm.quoteError?.let { Text(it, color = Red) }
                if (vm.localMode && vm.localQuote != null) Text("Offline: total perkiraan dari harga tersimpan. Transaksi disimpan di HP dan diperiksa server saat sinkron.", color = Amber, fontSize = 12.sp)
                vm.quote?.let { q ->
                    val disc = q.optString("discount", "0")
                    if (disc.isNotEmpty() && BigDecimal(disc).signum() > 0) Text("Diskon: " + rupiah(BigDecimal(disc)))
                    val tax = q.optString("tax", "0")
                    if (tax.isNotEmpty() && BigDecimal(tax).signum() > 0) Text("Pajak: " + rupiah(BigDecimal(tax)))
                }
                Text("Total: " + rupiah(vm.grand()), fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Text("Bayar dengan:", fontSize = 12.sp, color = Color.Gray)
                for (chunk in vm.methods.chunked(3)) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (m in chunk) Button({ payMethod = m }, Modifier.weight(1f), enabled = vm.grand() != null, shape = RoundedCornerShape(12.dp)) { Text(m.name, maxLines = 1) }
                    repeat(3 - chunk.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
    if (pickCustomer) CustomerDialog(vm, onClose = { pickCustomer = false })
    payMethod?.let { m -> PayDialog(vm, m, onClose = { payMethod = null }) }
    vm.lastSale?.let { s -> if (vm.cart.isEmpty()) DoneDialog(vm, s) }
}

@Composable
private fun CustomerDialog(vm: AppVm, onClose: () -> Unit) {
    var q by remember { mutableStateOf("") }
    val list = remember(q) { vm.repo.searchCustomers(q) }
    AlertDialog(onDismissRequest = onClose, confirmButton = { TextButton(onClose) { Text("Tutup") } }, title = { Text("Pilih pelanggan") }, text = {
        Column {
            OutlinedTextField(q, { q = it }, label = { Text("Cari nama, kode, atau telepon") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(8.dp))
            LazyColumn(Modifier.height(320.dp)) {
                items(list, key = { it.id }) { c ->
                    Column(Modifier.fillMaxWidth().clickable { vm.pickCustomer(c); onClose() }.padding(vertical = 8.dp)) {
                        Text(c.name, fontWeight = FontWeight.Medium)
                        Text(c.code + (if (c.phone.isNotEmpty()) "  |  " + c.phone else "") + (if (c.outstanding.signum() > 0) "  |  piutang " + rupiah(c.outstanding) else ""), color = Color.Gray, fontSize = 12.sp)
                    }
                    HorizontalDivider()
                }
            }
        }
    })
}

/** Dialog bayar dengan pratinjau struk. Struk final dibuat server setelah transaksi tersimpan. */
@Composable
private fun PayDialog(vm: AppVm, method: Method, onClose: () -> Unit) {
    val total = vm.grand() ?: BigDecimal.ZERO
    val isCash = method.code == "CASH"
    var amount by remember { mutableStateOf(total.setScale(0, java.math.RoundingMode.HALF_UP).toPlainString()) }
    val value = amount.filter { it.isDigit() }.takeIf { it.isNotEmpty() }?.let { BigDecimal(it) } ?: BigDecimal.ZERO
    AlertDialog(onDismissRequest = onClose,
        title = { Text(method.name + "  " + rupiah(total)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (isCash) {
                    OutlinedTextField(amount, { amount = it.filter { c -> c.isDigit() } }, label = { Text("Uang diterima") }, singleLine = true,
                        modifier = Modifier.fillMaxWidth(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                    if (value >= total) Text("Kembalian: " + rupiah(value - total), fontWeight = FontWeight.SemiBold) else Text("Kurang: " + rupiah(total - value), color = Red)
                } else if (method.code == "CREDIT" && vm.customer == null) {
                    Text("Pilih pelanggan terdaftar untuk bayar tempo.", color = Red)
                }
                Text("Pratinjau struk", fontSize = 12.sp, color = Color.Gray)
                Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(Color(0xFFFAFAF5)).padding(8.dp)) {
                    Text(vm.previewText(method.name, if (isCash) value else total), fontFamily = FontFamily.Monospace, fontSize = 10.sp, lineHeight = 13.sp)
                }
            }
        },
        confirmButton = {
            val ok = if (isCash) value >= total else !(method.code == "CREDIT" && vm.customer == null)
            Button({ onClose(); vm.pay(method, if (isCash) value else total) }, enabled = ok) { Text("Bayar") }
        },
        dismissButton = { TextButton(onClose) { Text("Batal") } })
}

@Composable
private fun DoneDialog(vm: AppVm, sale: org.json.JSONObject) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val perm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { vm.printLast(true) }
    AlertDialog(onDismissRequest = { vm.lastSale = null; vm.screen = Screen.Home },
        title = { Text(if (sale.has("local_text")) "Disimpan di HP" else "Transaksi tersimpan") },
        text = {
            Column {
                Text(sale.optString("sales_no"), fontWeight = FontWeight.Bold)
                if (sale.has("local_text")) Text("Akan dikirim otomatis begitu ada koneksi.", fontSize = 12.sp, color = Amber)
                Text("Total: " + rupiah(sale.optString("grand_total").takeIf { it.isNotEmpty() }?.let { BigDecimal(it) }))
                val change = sale.optString("change")
                if (change.isNotEmpty() && BigDecimal(change).signum() > 0) Text("Kembalian: " + rupiah(BigDecimal(change)), fontWeight = FontWeight.SemiBold)
            }
        },
        confirmButton = { Button({ vm.lastSale = null; vm.screen = Screen.Home }) { Text("Selesai") } },
        dismissButton = {
            TextButton({
                if (Build.VERSION.SDK_INT >= 31 && ContextCompat.checkSelfPermission(ctx, Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) perm.launch(Manifest.permission.BLUETOOTH_CONNECT)
                else vm.printLast(true)
            }) { Text(if (sale.has("local_text")) "Cetak struk sementara" else "Cetak ulang") }
        })
}

/* ---------------- pengaturan ---------------- */

@Composable
fun SettingsScreen(vm: AppVm) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var devices by remember { mutableStateOf(vm.printer.pairedDevices()) }
    val perm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { devices = vm.printer.pairedDevices() }
    var width by remember { mutableStateOf(vm.prefs.paperWidth) }
    var printerName by remember { mutableStateOf(vm.prefs.printerName) }
    BackHandler { vm.screen = Screen.Home }
    Column(Modifier.fillMaxSize()) {
        Title("Pengaturan", onBack = { vm.screen = Screen.Home })
        LazyColumn(contentPadding = androidx.compose.foundation.layout.PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                Panel { Column(Modifier.padding(14.dp)) {
                    Text("Server", fontWeight = FontWeight.SemiBold)
                    Text(vm.prefs.serverUrl + (if (vm.prefs.branch.isNotEmpty()) " / " + vm.prefs.branch else " (cabang utama)"))
                    TextButton({ vm.screen = Screen.Server }) { Text("Ubah alamat server atau cabang") }
                } }
            }
            item {
                Panel { Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Printer Bluetooth", fontWeight = FontWeight.SemiBold)
                    Text(if (printerName.isEmpty()) "Belum dipilih" else printerName)
                    Text("Pasangkan (pair) printer dulu di pengaturan Bluetooth HP, lalu pilih di sini.", fontSize = 12.sp, color = Color.Gray)
                    OutlinedButton({
                        if (Build.VERSION.SDK_INT >= 31 && ContextCompat.checkSelfPermission(ctx, Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) perm.launch(Manifest.permission.BLUETOOTH_CONNECT)
                        else devices = vm.printer.pairedDevices()
                    }) { Text("Muat daftar printer") }
                    for (d in devices) {
                        val nm = try { d.name ?: d.address } catch (e: SecurityException) { d.address }
                        TextButton({ vm.prefs.printerAddress = d.address; vm.prefs.printerName = nm; printerName = nm }) { Text(nm + "  (" + d.address + ")") }
                    }
                    Text("Lebar kertas", fontSize = 12.sp, color = Color.Gray)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for ((w, label) in listOf(32 to "58 mm", 42 to "80 mm (42)", 48 to "80 mm (48)")) {
                            if (width == w) Button({}) { Text(label) } else OutlinedButton({ width = w; vm.prefs.paperWidth = w }) { Text(label) }
                        }
                    }
                } }
            }
            item {
                Panel { Column(Modifier.padding(14.dp)) {
                    Text("Data", fontWeight = FontWeight.SemiBold)
                    Text(vm.info.ifEmpty { "Belum disinkronkan" })
                    TextButton({ vm.refreshMaster() }) { Text("Sinkronkan barang dan pelanggan") }
                } }
            }
            if (vm.mode == "KASIR" && vm.shiftInfo != null) item { Button({ vm.screen = Screen.ShiftClose }, Modifier.fillMaxWidth()) { Text("Tutup shift") } }
            item { OutlinedButton({ vm.logout() }, Modifier.fillMaxWidth()) { Text("Keluar") } }
            item { Text("Teloka Sales " + BuildConfig.VERSION_NAME, color = Color.Gray, fontSize = 12.sp) }
        }
    }
}

/* ---------------- aktivitas / antrean ---------------- */

private fun statusLabel(s: String): Pair<String, Color> = when (s) {
    St.SYNCED -> "Terkirim" to Green
    St.REVIEW -> "Perlu diperiksa" to Amber
    St.REJECTED -> "Ditolak" to Red
    St.SYNCING -> "Mengirim" to Amber
    else -> "Menunggu kirim" to Color.Gray
}

@Composable
fun ActivityScreen(vm: AppVm) {
    BackHandler { vm.screen = Screen.Home }
    val fmt = remember { java.text.SimpleDateFormat("dd/MM HH:mm", java.util.Locale("id", "ID")) }
    Column(Modifier.fillMaxSize()) {
        Title("Aktivitas", sub = if (vm.attention > 0) "${vm.attention} transaksi belum selesai" else "Semua transaksi sudah terkirim", onBack = { vm.screen = Screen.Home }, action = {
            TextButton({ vm.syncNow() }, colors = ButtonDefaults.textButtonColors(contentColor = Color.White)) { Text("Kirim sekarang") }
        })
        if (vm.activity.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { Text("Belum ada transaksi", color = Color.Gray) }
        } else {
            LazyColumn(Modifier.weight(1f), contentPadding = androidx.compose.foundation.layout.PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(vm.activity, key = { it.uuid }) { q ->
                    val (label, color) = statusLabel(q.status)
                    Panel { Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(q.salesNo.ifEmpty { fmt.format(java.util.Date(q.created)) }, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                            Badge(label, color)
                        }
                        Text(q.customer + "  |  " + q.method + "  |  " + rupiah(q.total.takeIf { it.isNotEmpty() }?.let { BigDecimal(it) }), fontSize = 13.sp)
                        if (q.salesNo.isNotEmpty()) Text(fmt.format(java.util.Date(q.created)), fontSize = 12.sp, color = Color.Gray)
                        if (q.status == St.REVIEW) Text("Total HP " + rupiah(BigDecimal(q.total)) + ", total server " + rupiah(q.serverTotal.takeIf { it.isNotEmpty() }?.let { BigDecimal(it) }) + ". " + q.reason, fontSize = 12.sp, color = Amber)
                        else if (q.reason.isNotEmpty() && q.status != St.SYNCED) Text(q.reason, fontSize = 12.sp, color = if (q.status == St.REJECTED) Red else Color.Gray)
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            if (q.status == St.REVIEW) Button({ vm.acceptReview(q) }, shape = RoundedCornerShape(10.dp)) { Text("Pakai total server") }
                            if (q.status == St.SYNCED && q.saleId > 0L) TextButton({ vm.reprint(q) }) { Text("Cetak ulang") }
                            if (q.status == St.REVIEW || q.status == St.REJECTED || q.status == St.SYNCED) TextButton({ vm.discard(q) }) { Text(if (q.status == St.SYNCED) "Sembunyikan" else "Buang") }
                        }
                    } }
                }
            }
        }
    }
}

/* ---------------- mode kasir: buka dan tutup shift ---------------- */

@Composable
fun ShiftOpenScreen(vm: AppVm) {
    var selected by remember { mutableStateOf<Long?>(null) }
    var cash by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize()) {
        Title("Buka shift", sub = vm.userName, action = {
            TextButton({ vm.logout() }, colors = ButtonDefaults.textButtonColors(contentColor = Color.White)) { Text("Keluar") }
        })
        LazyColumn(contentPadding = androidx.compose.foundation.layout.PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item { Text("Pilih terminal kasir dan isi uang awal di laci.", color = Color.Gray, fontSize = 13.sp) }
            if (vm.terminals.isEmpty()) item { Text("Tidak ada terminal yang bebas. Minta admin menambah terminal atau tutup shift terminal lain.", color = Amber) }
            items(vm.terminals, key = { it.getLong("id") }) { t ->
                val id = t.getLong("id")
                Panel(Modifier.clickable {
                    selected = id
                    cash = (if (t.optBoolean("fixed")) t.optString("opening") else t.optString("float")).takeIf { it.isNotEmpty() && it != "null" }
                        ?.let { BigDecimal(it).setScale(0, java.math.RoundingMode.HALF_UP).toPlainString() } ?: ""
                }) {
                    Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(t.optString("name"), fontWeight = FontWeight.Medium)
                            Text(t.optString("code"), color = Color.Gray, fontSize = 12.sp)
                        }
                        if (selected == id) Badge("Dipilih", Green)
                    }
                }
            }
            item {
                OutlinedTextField(cash, { cash = it.filter { c -> c.isDigit() } }, label = { Text("Uang awal di laci (Rp)") }, singleLine = true,
                    modifier = Modifier.fillMaxWidth(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
            }
            item {
                Button({ selected?.let { vm.openShift(it, cash.ifEmpty { "0" }) } }, Modifier.fillMaxWidth(), enabled = selected != null) { Text("Buka shift") }
            }
        }
    }
}

@Composable
fun ShiftCloseScreen(vm: AppVm) {
    var counted by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    BackHandler { vm.screen = Screen.Settings }
    val sh = vm.shiftInfo
    Column(Modifier.fillMaxSize()) {
        Title("Tutup shift", onBack = { vm.screen = Screen.Settings })
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (sh != null) Panel { Column(Modifier.padding(14.dp)) {
                Text(sh.optString("terminal"), fontWeight = FontWeight.SemiBold)
                Text("Dibuka " + sh.optString("opened_at") + ", uang awal " + rupiah(sh.optString("opening_cash").takeIf { it.isNotEmpty() }?.let { BigDecimal(it) }), fontSize = 13.sp, color = Color.Gray)
            } }
            Text("Hitung uang di laci, lalu isi jumlahnya. Selisih dihitung oleh server.", fontSize = 13.sp, color = Color.Gray)
            OutlinedTextField(counted, { counted = it.filter { c -> c.isDigit() } }, label = { Text("Uang di laci (Rp)") }, singleLine = true,
                modifier = Modifier.fillMaxWidth(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
            OutlinedTextField(note, { note = it }, label = { Text("Catatan (opsional)") }, modifier = Modifier.fillMaxWidth())
            Button({ vm.closeShift(counted, note.trim()) }, Modifier.fillMaxWidth(), enabled = counted.isNotEmpty() && sh != null) { Text("Tutup shift") }
        }
    }
    vm.closeResult?.let { r ->
        val diff = r.optString("difference").takeIf { it.isNotEmpty() }?.let { BigDecimal(it) }
        AlertDialog(onDismissRequest = {}, title = { Text("Shift ditutup") },
            text = { Column {
                Text("Selisih kas: " + rupiah(diff), fontWeight = FontWeight.Bold, color = if (diff != null && diff.signum() != 0) Red else Green)
                Text("Laporan shift bisa dicetak sekarang.", fontSize = 12.sp, color = Color.Gray)
            } },
            confirmButton = { Button({ vm.afterClose() }) { Text("Selesai") } },
            dismissButton = { TextButton({ vm.printCloseReport() }) { Text("Cetak laporan") } })
    }
}
