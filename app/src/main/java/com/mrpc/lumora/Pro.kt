package com.mrpc.lumora

import android.content.Context
import android.provider.Settings
import android.util.Base64
import androidx.lifecycle.ProcessLifecycleOwner
import com.farsitel.bazaar.core.BazaarSignIn
import com.farsitel.bazaar.core.callback.BazaarSignInCallback
import com.farsitel.bazaar.core.model.BazaarSignInOptions
import com.farsitel.bazaar.core.model.SignInOption
import com.farsitel.bazaar.storage.BazaarStorage
import com.farsitel.bazaar.storage.callback.BazaarStorageCallback
import androidx.activity.ComponentActivity
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import ir.cafebazaar.poolakey.Payment
import ir.cafebazaar.poolakey.config.PaymentConfiguration
import ir.cafebazaar.poolakey.config.SecurityCheck
import ir.cafebazaar.poolakey.request.PurchaseRequest
import java.security.KeyFactory
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

// از پنل توسعه‌دهندگان کافه‌بازار پر شود
private const val RSA_KEY = ""
private const val SKU = "lumora_premium"
private const val FREE_SEC = 15 * 60

@Composable fun tx(fa: String, en: String) = if (androidx.compose.ui.platform.LocalConfiguration.current.locales[0].language == "fa") fa else en

/** One-time purchase + free trial meter. */
class Pro(private val ctx: Context) {
    private val sp = ctx.getSharedPreferences("pro", 0)
    var premium by mutableStateOf(verified()); private set
    private var account = sp.getString("a", "") ?: ""
    var used by mutableIntStateOf(load()); private set
    /** true once this install has read the trial ledger of a Bazaar account */
    var bound by mutableStateOf(account.isNotEmpty()); private set
    private var pushed = -1
    private var pushingSince = 0L
    var paywall by mutableStateOf(false)
    var message by mutableStateOf("")
    val left get() = (FREE_SEC - used).coerceAtLeast(0)
    val locked get() = !premium && (!bound || left == 0)
    private val payment = if (RSA_KEY.isEmpty()) null else Payment(ctx, PaymentConfiguration(localSecurityCheck = SecurityCheck.Enable(RSA_KEY)))

    private fun hmac(key: String, text: String): String {
        val m = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(key.toByteArray(), "HmacSHA256")) }
        return Base64.encodeToString(m.doFinal(text.toByteArray()), Base64.NO_WRAP)
    }
    private fun mac(v: Int) = hmac("lm" + Settings.Secure.getString(ctx.contentResolver, Settings.Secure.ANDROID_ID), "$account|$v")
    private fun persist() { sp.edit().putString("a", account).putInt("u", used).putString("m", mac(used)).apply() }
    /** same key on every install, so the record survives reinstall */
    private fun record(v: Int) = "v1|$v|" + hmac("lumora-cloud", "$account|$v")

    fun signInIntent() = runCatching { BazaarSignIn.getClient(ctx, BazaarSignInOptions.Builder(SignInOption.DEFAULT_SIGN_IN).build()).getSignInIntent() }.getOrNull()

    /** reads the signed-in account and its ledger; no answer on a fresh install = stays locked */
    fun refresh(a: ComponentActivity) {
        val fail = { message = "ورود و اینترنت را بررسی کنید / Check Bazaar sign-in and internet" }
        runCatching {
            BazaarSignIn.getLastSignedInAccount(a, a, BazaarSignInCallback { resp ->
                val id = resp?.data?.accountId
                if (id.isNullOrEmpty()) { fail(); return@BazaarSignInCallback }
                BazaarStorage.getSavedData(context = a, owner = a, callback = BazaarStorageCallback { r ->
                    if (r == null) fail() else a.runOnUiThread { bind(id, r.data?.let { String(it) }.orEmpty().trim()) }
                })
            })
        }.onFailure { fail() }
    }

    private fun bind(id: String, text: String) {
        account = id
        val part = text.split("|")
        val cloud = if (text.isEmpty()) 0 else part.getOrNull(1)?.toIntOrNull()?.takeIf { text == record(it) } ?: FREE_SEC
        used = maxOf(used, cloud).coerceIn(0, FREE_SEC)
        pushed = cloud; bound = true; message = ""; persist()
    }

    /** mirrors the used time to the account's cloud storage; repeats until Bazaar confirms */
    private fun push() {
        val now = System.currentTimeMillis()
        if (!bound || used <= pushed || now - pushingSince < 5000) return
        val v = used; pushingSince = now
        runCatching {
            BazaarStorage.saveData(context = ctx, owner = ProcessLifecycleOwner.get(), data = record(v).toByteArray(),
                callback = BazaarStorageCallback { r -> if (r != null) pushed = maxOf(pushed, v); pushingSince = 0 })
        }
    }
    /** an edited counter counts as a finished trial */
    private fun load(): Int {
        if (!sp.contains("u")) return 0
        val v = sp.getInt("u", FREE_SEC)
        return if (sp.getString("m", "") == mac(v)) v else FREE_SEC
    }
    /** the cached receipt is trusted only while Bazaar's RSA signature still matches it */
    private fun verified(): Boolean = runCatching {
        val json = sp.getString("json", null)!!
        val o = org.json.JSONObject(json)
        val key = KeyFactory.getInstance("RSA").generatePublic(X509EncodedKeySpec(Base64.decode(RSA_KEY, Base64.DEFAULT)))
        o.getString("productId") == SKU && o.getString("packageName") == ctx.packageName &&
            Signature.getInstance("SHA1withRSA").run { initVerify(key); update(json.toByteArray()); verify(Base64.decode(sp.getString("sig", "")!!, Base64.DEFAULT)) }
    }.getOrDefault(false)

    fun receipt(): org.json.JSONObject? = sp.getString("json", null)?.let { runCatching { org.json.JSONObject(it) }.getOrNull() }

    /** called once a second by the view model */
    fun tick(running: Boolean, second: Long) {
        if (second % 5 == 0L) premium = verified()
        if (running && !premium && used < FREE_SEC) { used++; persist() }
        push()
    }

    private fun save(json: String?, sig: String?) { sp.edit().putString("json", json).putString("sig", sig).apply(); premium = verified() }

    /** asks Bazaar which products this account owns (also removes refunded ones) */
    fun restore() {
        val p = payment ?: run { message = "RSA key is not set"; return }
        p.connect {
            connectionSucceed {
                p.getPurchasedProducts {
                    querySucceed { list -> val i = list.firstOrNull { it.productId == SKU }; save(i?.originalJson, i?.dataSignature); message = if (i == null) "خریدی پیدا نشد / No purchase found" else "✓" }
                    queryFailed { message = it.message ?: "error" }
                }
            }
            connectionFailed { message = "کافه‌بازار در دسترس نیست / Bazaar unavailable" }
        }
    }

    fun buy(a: ComponentActivity) {
        val p = payment ?: run { message = "RSA key is not set"; return }
        p.connect {
            connectionSucceed {
                p.purchaseProduct(a.activityResultRegistry, PurchaseRequest(SKU, "lumora")) {
                    purchaseSucceed { save(it.originalJson, it.dataSignature) }
                    purchaseFailed { message = it.message ?: "error" }
                    failedToBeginFlow { message = it.message ?: "error" }
                }
            }
            connectionFailed { message = "کافه‌بازار را نصب و وارد حساب شوید / Install Bazaar and sign in" }
        }
    }
}

@Composable
fun PremiumScreen(vm: LumoraVM, back: () -> Unit) {
    val p = vm.pro
    val act = LocalContext.current as ComponentActivity
    Screen(tx("نسخهٔ پریمیوم", "Premium"), back) {
        Group {
            MenuRow(Icons.Rounded.WorkspacePremium, Amber,
                if (p.premium) tx("پریمیوم فعال است", "Premium is active") else tx("نسخهٔ رایگان", "Free version"),
                if (p.premium) tx("خرید یک‌باره، بدون محدودیت زمان", "One-time purchase, no time limit")
                else tx("حالت تکی رایگان است. زمان رایگان اتاق: ", "Solo is free. Free room time: ") + fmtTime(p.left * 1000L), {}, trailing = {})
        }
        SectionTitle(tx("چه چیزی می‌خرید", "What you get"))
        Group {
            listOf(
                Icons.Rounded.AllInclusive to tx("اتاق نامحدود برای میزبان و مهمان", "Unlimited rooms, hosting and joining"),
                Icons.Rounded.AutoAwesome to tx("همهٔ صحنه‌های نور و ترکیب خودکار", "All light scenes and auto mix"),
                Icons.Rounded.Tune to tx("استودیوی ساخت افکت", "Effect studio"),
                Icons.Rounded.Palette to tx("ظاهر طلایی پریمیوم", "Gold premium look")
            ).forEach { (i, t) -> MenuRow(i, Violet, t, null, {}, trailing = {}) }
        }
        p.receipt()?.takeIf { p.premium }?.let { r ->
            SectionTitle(tx("رسید خرید", "Receipt"))
            InfoText("${r.optString("orderId")}\n${java.text.DateFormat.getDateInstance().format(java.util.Date(r.optLong("purchaseTime")))}")
        }
        if (!p.premium) PrimaryButton(tx("خرید یک‌باره از کافه‌بازار", "Buy once from Cafe Bazaar"), { p.buy(act) }, icon = Icons.Rounded.ShoppingCart)
        TonalButton(tx("بازیابی خرید", "Restore purchase"), { p.restore() })
        if (p.message.isNotEmpty()) InfoText(p.message)
    }
}

/** Tells the user about the free room time: when a room opens, at 5 and 1 minute, and when it ends. */
@Composable
fun RoomTrial(vm: LumoraVM) {
    val p = vm.pro
    val inRoom = vm.group.role != GroupRole.NONE
    if (p.premium || !p.bound) return
    val stage = when { p.left == 0 -> 3; !inRoom -> -1; p.left <= 60 -> 2; p.left <= 300 -> 1; else -> 0 }
    var seen by remember { mutableIntStateOf(-1) }
    var open by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(stage) {
        // "ended" is announced only if this run saw the room time running out
        if (stage > seen && (stage < 3 || seen >= 0)) open = stage
        if (stage >= 0) seen = stage
    }
    val s = open ?: return
    AlertDialog(onDismissRequest = { open = null },
        title = { Text(if (s == 3) tx("زمان رایگان تمام شد", "Free time is over") else tx("زمان رایگان اتاق", "Free room time")) },
        text = { Text(if (s == 3) tx("برای ادامهٔ استفاده از اتاق باید نسخهٔ پریمیوم را بخرید (یک بار برای همیشه).", "Buy Premium once to keep using rooms.")
            else tx("${fmtTime(p.left * 1000L)} دقیقه باقی مانده است. بعد از ۱۵ دقیقه باید نسخهٔ پریمیوم را بخرید.", "${fmtTime(p.left * 1000L)} left. After 15 minutes you need Premium.")) },
        confirmButton = { TextButton({ open = null; p.paywall = true }) { Text(tx("خرید", "Buy")) } },
        dismissButton = { TextButton({ open = null }) { Text(tx("باشه", "OK")) } })
}

/** Classic, rings, sun rays, aurora and equalizer are free; the other scenes need Premium. */
val FREE_SCENES = setOf(0, 1, 2, 3, 7)

@Composable
fun StudioLocked(vm: LumoraVM, back: () -> Unit) {
    Screen(tx("استودیو افکت", "Effect studio"), back) {
        InfoText(tx("🔒 در استودیو رقص نور خودتان را مرحله‌به‌مرحله می‌سازید: رنگ، زمان و فلاش هر قدم. این بخش مخصوص پریمیوم است.", "🔒 Build your own light show step by step: colour, time and flash. Premium only."))
        PrimaryButton(tx("دیدن نسخهٔ پریمیوم", "See Premium"), { vm.pro.paywall = true }, icon = Icons.Rounded.WorkspacePremium)
    }
}
