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
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.cos
import kotlin.math.sin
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
/** how many seconds of room time may pass without Bazaar confirming them (offline hotspot parties); after that the room waits for a sync */
private const val MAX_UNSYNCED_SEC = 180

@Composable fun tx(fa: String, en: String) = if (androidx.compose.ui.platform.LocalConfiguration.current.locales[0].language == "fa") fa else en

/** One-time purchase + free trial meter. */
class Pro(private val ctx: Context) {
    private val sp = ctx.getSharedPreferences("pro", 0)
    var premium by mutableStateOf(verified()); private set
    private var account = sp.getString("a", "") ?: ""
    var used by mutableIntStateOf(load()); private set
    /** true once THIS launch of the app has read the trial ledger from the Bazaar account – every cold start must check again */
    var bound by mutableStateOf(false); private set
    /** true while the Bazaar account / trial ledger is being read */
    var checking by mutableStateOf(false); private set
    private var checkingSince = 0L
    private var pushed = -1
    private var pushingSince = 0L
    var paywall by mutableStateOf(false)
    var message by mutableStateOf("")
    val left get() = (FREE_SEC - used).coerceAtLeast(0)
    /** room time that the Bazaar cloud has not confirmed yet */
    private val unsynced get() = if (pushed < 0) 0 else (used - pushed).coerceAtLeast(0)
    val locked get() = !premium && (!bound || left == 0 || unsynced > MAX_UNSYNCED_SEC)
    private var lastTickAt = 0L
    private var carryMs = 0L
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

    /**
     * Reads the signed-in account and its ledger; no answer on a fresh install = stays locked.
     * [silent]: called at app start, so a missing sign-in is not shown as an error.
     */
    fun refresh(a: ComponentActivity, silent: Boolean = false) {
        val now = System.currentTimeMillis()
        if (checking && now - checkingSince < 8000) return
        checking = true; checkingSince = now
        val fail = { checking = false; if (!silent) message = "ورود و اینترنت را بررسی کنید / Check Bazaar sign-in and internet" }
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
        pushed = cloud; bound = true; checking = false; message = ""; persist()
    }

    /** mirrors the used time to the account's cloud storage; repeats until Bazaar confirms */
    private fun push() {
        val now = System.currentTimeMillis()
        // when the time has just run out it is sent at once, so nobody can reset the app before it is saved
        if (!bound || used <= pushed || now - pushingSince < (if (used >= FREE_SEC) 1500 else 4000)) return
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
        // real elapsed time, not "one tick = one second": a late tick still counts exactly what passed
        val now = android.os.SystemClock.elapsedRealtime()
        val dt = if (lastTickAt == 0L) 0L else (now - lastTickAt).coerceIn(0L, 5000L)
        lastTickAt = now
        if (second % 5 == 0L) premium = verified()
        if (running && !premium && bound && used < FREE_SEC) {
            carryMs += dt
            val whole = (carryMs / 1000L).toInt()
            if (whole > 0) { carryMs -= whole * 1000L; used = (used + whole).coerceAtMost(FREE_SEC); persist() }
            if (unsynced > MAX_UNSYNCED_SEC) message = "برای ادامه به اینترنت وصل شوید تا زمان شما ثبت شود / Go online so your time can be saved"
        } else carryMs = 0L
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

// ───────────────────────── premium page ─────────────────────────
private val Gold = Color(0xFFF5C451)
private val GoldDeep = Color(0xFFFF9F45)

/** Digits that roll like a counter whenever a character changes. Always drawn left-to-right ("14:59"). */
@Composable
private fun AnimDigits(text: String, size: Int, color: Color) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            text.forEachIndexed { i, ch ->
                key(text.length - i) {
                    AnimatedContent(
                        ch,
                        transitionSpec = { (slideInVertically(tween(320)) { it / 2 } + fadeIn(tween(320))) togetherWith (slideOutVertically(tween(320)) { -it / 2 } + fadeOut(tween(200))) },
                        label = "digit"
                    ) { c -> Text(c.toString(), fontSize = size.sp, fontWeight = FontWeight.Black, color = color, lineHeight = (size * 1.15f).sp) }
                }
            }
        }
    }
}

/** Big ring + counting-down free room time. */
@Composable
private fun TrialHero(p: Pro) {
    val cs = MaterialTheme.colorScheme
    val anim = LocalAnim.current
    val tr = rememberInfiniteTransition(label = "hero")
    val spin by tr.animateFloat(0f, 360f, infiniteRepeatable(tween(9000, easing = LinearEasing)), label = "spin")
    val pulse by tr.animateFloat(0.55f, 1f, infiniteRepeatable(tween(1600, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "pulse")
    val frac = if (p.premium) 1f else if (p.bound) p.left / FREE_SEC.toFloat() else 0f
    var armed by remember { mutableStateOf(!anim) }
    LaunchedEffect(Unit) { armed = true }
    val shown by animateFloatAsState(if (armed) frac else 0f, tween(1400, easing = FastOutSlowInEasing), label = "sweep")
    val low = !p.premium && p.bound && p.left <= 60
    val warn = !p.premium && p.bound && p.left in 61..300
    val ringColors = when {
        p.premium -> listOf(Gold, GoldDeep, Gold)
        low -> listOf(Coral, Rose, Coral)
        warn -> listOf(Amber, GoldDeep, Amber)
        else -> listOf(Violet, Indigo, Rose, Violet)
    }
    val glow = ringColors.first()
    val track = if (cs.background.luminance() < 0.5f) cs.outline.copy(alpha = 0.55f) else cs.outlineVariant

    Box(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(30.dp)).background(cs.surface)
            .border(BorderStroke(1.dp, Brush.linearGradient(listOf(glow.copy(alpha = 0.8f), cs.outlineVariant, glow.copy(alpha = 0.4f)))), RoundedCornerShape(30.dp))
    ) {
        Canvas(Modifier.matchParentSize()) {
            drawCircle(Brush.radialGradient(listOf(glow.copy(alpha = 0.22f * pulse), Color.Transparent), Offset(size.width / 2f, size.height * 0.42f), size.width * 0.8f), size.width * 0.8f, Offset(size.width / 2f, size.height * 0.42f))
        }
        Column(Modifier.fillMaxWidth().padding(vertical = 26.dp, horizontal = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                if (p.premium) tx("نسخهٔ پریمیوم فعال است", "Premium is active") else tx("زمان رایگان اتاق", "Free room time"),
                fontSize = 15.sp, fontWeight = FontWeight.Bold, color = if (p.premium) Gold else cs.onSurfaceVariant
            )
            Spacer(Modifier.height(14.dp))
            Box(Modifier.size(236.dp), contentAlignment = Alignment.Center) {
                Canvas(Modifier.fillMaxSize()) {
                    val sw = 16.dp.toPx()
                    val d = size.minDimension - sw - 8.dp.toPx()
                    val tl = Offset((size.width - d) / 2f, (size.height - d) / 2f)
                    drawArc(track, 0f, 360f, false, tl, Size(d, d), style = Stroke(sw, cap = StrokeCap.Round))
                    if (shown > 0.005f) {
                        // soft halo under the arc
                        drawArc(glow.copy(alpha = 0.28f * pulse), -90f, 360f * shown, false, tl, Size(d, d), style = Stroke(sw + 12.dp.toPx(), cap = StrokeCap.Round))
                        drawArc(Brush.sweepGradient(ringColors, center), -90f, 360f * shown, false, tl, Size(d, d), style = Stroke(sw, cap = StrokeCap.Round))
                    }
                    // little spark orbiting the ring
                    val r = d / 2f
                    val a = Math.toRadians((spin - 90f).toDouble())
                    val c = Offset(center.x + r * cos(a).toFloat(), center.y + r * sin(a).toFloat())
                    drawCircle(Brush.radialGradient(listOf(glow.copy(alpha = 0.9f), Color.Transparent), c, 14.dp.toPx()), 14.dp.toPx(), c)
                    drawCircle(Color.White.copy(alpha = 0.9f), 3.dp.toPx(), c)
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    when {
                        p.premium -> {
                            Icon(Icons.Rounded.WorkspacePremium, null, Modifier.size(70.dp).graphicsLayerScale(0.9f + 0.1f * pulse), tint = Gold)
                            Spacer(Modifier.height(6.dp))
                            Text(tx("بدون محدودیت", "Unlimited"), fontSize = 20.sp, fontWeight = FontWeight.Bold, color = cs.onSurface)
                        }
                        !p.bound -> {
                            if (p.checking) CircularProgressIndicator(Modifier.size(38.dp), color = cs.primary, strokeWidth = 4.dp)
                            else Icon(Icons.Rounded.AccessTime, null, Modifier.size(54.dp), tint = cs.onSurfaceVariant)
                            Spacer(Modifier.height(8.dp))
                            Text(if (p.checking) tx("در حال بررسی…", "Checking…") else "—:—", fontSize = if (p.checking) 16.sp else 40.sp, fontWeight = FontWeight.Bold, color = cs.onSurfaceVariant)
                        }
                        p.left == 0 -> {
                            Icon(Icons.Rounded.HourglassEmpty, null, Modifier.size(52.dp), tint = Coral)
                            Spacer(Modifier.height(6.dp))
                            Text(tx("تمام شد", "Time is up"), fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Coral)
                        }
                        else -> {
                            AnimDigits(fmtTime(p.left * 1000L), 58, if (low) Coral else cs.onSurface)
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(
                when {
                    p.premium -> tx("خرید یک‌باره، بدون محدودیت زمان", "One-time purchase, no time limit")
                    !p.bound -> tx("برای دیدن زمان رایگان با حساب بازار وارد شوید", "Sign in with Bazaar to see your free time")
                    p.left == 0 -> tx("برای ادامهٔ اتاق، پریمیوم را بخرید", "Buy Premium to keep using rooms")
                    else -> tx("از ۱۵ دقیقه رایگان اتاق (میزبان یا مهمان)", "of 15 free minutes in rooms (host or guest)")
                },
                color = cs.onSurfaceVariant, fontSize = 13.sp, textAlign = TextAlign.Center
            )
            Text(tx("حالت تکی همیشه رایگان است", "Solo mode is always free"), color = cs.onSurfaceVariant.copy(alpha = 0.8f), fontSize = 12.sp, textAlign = TextAlign.Center)
        }
    }
}

private fun Modifier.graphicsLayerScale(s: Float): Modifier = this.then(Modifier.graphicsLayer { scaleX = s; scaleY = s })

/** One cell of the comparison table: a tick, a cross or a short text. */
@Composable
private fun Cell(v: String?, ok: Boolean, premiumCol: Boolean, modifier: Modifier) {
    val cs = MaterialTheme.colorScheme
    Box(modifier, contentAlignment = Alignment.Center) {
        when {
            v != null -> Text(v, fontSize = 12.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, lineHeight = 15.sp, color = if (premiumCol) cs.primary else cs.onSurface)
            ok -> Box(Modifier.size(24.dp).clip(CircleShape).background(if (premiumCol) cs.primary else Emerald), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Check, null, Modifier.size(16.dp), tint = if (premiumCol) cs.onPrimary else Color.White)
            }
            else -> Icon(Icons.Rounded.Close, null, Modifier.size(20.dp), tint = cs.onSurfaceVariant.copy(alpha = 0.55f))
        }
    }
}

private class Feat(val icon: androidx.compose.ui.graphics.vector.ImageVector, val tint: Color, val title: String, val free: String?, val freeOk: Boolean, val pro: String?)

@Composable
private fun CompareTable(p: Pro) {
    val cs = MaterialTheme.colorScheme
    val rows = listOf(
        Feat(Icons.Rounded.PhoneAndroid, Sky, tx("حالت تکی", "Solo mode"), null, true, null),
        Feat(Icons.Rounded.Groups, Rose, tx("اتاق گروهی (میزبان و مهمان)", "Group rooms (host & guest)"), tx("۱۵ دقیقه", "15 min"), false, tx("نامحدود", "Unlimited")),
        Feat(Icons.Rounded.AutoAwesome, Violet, tx("صحنه‌های نور", "Light scenes"), tx("۵ از ۱۵", "5 of 15"), false, tx("همه ۱۵", "All 15")),
        Feat(Icons.Rounded.Shuffle, Teal, tx("ترکیب خودکار صحنه‌ها", "Auto mix of scenes"), null, false, null),
        Feat(Icons.Rounded.Tune, Indigo, tx("استودیوی ساخت افکت", "Effect studio"), null, false, null),
        Feat(Icons.Rounded.Palette, Amber, tx("ظاهر طلایی پریمیوم", "Gold premium look"), null, false, null)
    )
    val colW = 78.dp
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(cs.surface).border(0.7.dp, cs.outlineVariant, RoundedCornerShape(26.dp))) {
        Row(Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 10.dp, start = 14.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(tx("امکانات", "Features"), Modifier.weight(1f), fontWeight = FontWeight.Bold, fontSize = 13.sp, color = cs.onSurfaceVariant)
            Text(tx("رایگان", "Free"), Modifier.width(colW), textAlign = TextAlign.Center, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            Box(Modifier.width(colW).clip(RoundedCornerShape(14.dp)).background(Brush.linearGradient(listOf(cs.primary, cs.secondary))).padding(vertical = 7.dp), contentAlignment = Alignment.Center) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.WorkspacePremium, null, Modifier.size(15.dp), tint = cs.onPrimary); Spacer(Modifier.width(3.dp))
                    Text(tx("پریمیوم", "Premium"), fontWeight = FontWeight.Bold, fontSize = 12.sp, color = cs.onPrimary, maxLines = 1)
                }
            }
        }
        rows.forEachIndexed { i, f ->
            HorizontalDivider(thickness = 0.6.dp, color = cs.outlineVariant)
            Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 6.dp, top = 9.dp, bottom = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                    IconBadge(f.icon, f.tint, 32.dp); Spacer(Modifier.width(10.dp))
                    Text(f.title, fontSize = 13.sp, fontWeight = FontWeight.Medium, lineHeight = 17.sp)
                }
                Cell(f.free, f.freeOk, false, Modifier.width(colW))
                Box(Modifier.width(colW).clip(RoundedCornerShape(12.dp)).background(cs.primary.copy(alpha = 0.10f)).padding(vertical = 6.dp), contentAlignment = Alignment.Center) {
                    Cell(f.pro, true, true, Modifier)
                }
            }
        }
    }
}

@Composable
fun PremiumScreen(vm: LumoraVM, back: () -> Unit) {
    val p = vm.pro
    val act = LocalContext.current as ComponentActivity
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { p.refresh(act) }
    Screen(tx("نسخهٔ پریمیوم", "Premium"), back) {
        TrialHero(p)
        if (!p.premium && !p.bound && !p.checking)
            PrimaryButton(tx("ورود با حساب بازار", "Sign in with Bazaar"), { p.signInIntent()?.let { runCatching { launcher.launch(it) } } ?: p.refresh(act) }, Modifier.fillMaxWidth(), icon = Icons.Rounded.Login)
        SectionTitle(tx("رایگان یا پریمیوم؟", "Free or Premium?"))
        CompareTable(p)
        p.receipt()?.takeIf { p.premium }?.let { r ->
            SectionTitle(tx("رسید خرید", "Receipt"))
            Group { Column(Modifier.padding(16.dp)) {
                Text(r.optString("orderId"), fontWeight = FontWeight.Medium, fontSize = 14.sp)
                InfoText(java.text.DateFormat.getDateInstance().format(java.util.Date(r.optLong("purchaseTime"))))
            } }
        }
        if (!p.premium) {
            Text(tx("یک بار پرداخت، برای همیشه", "Pay once, keep it forever"), Modifier.fillMaxWidth(), textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
            PrimaryButton(tx("خرید یک‌باره از کافه‌بازار", "Buy once from Cafe Bazaar"), { p.buy(act) }, Modifier.fillMaxWidth(), icon = Icons.Rounded.ShoppingCart)
        }
        TonalButton(tx("بازیابی خرید", "Restore purchase"), { p.restore() }, Modifier.fillMaxWidth(), icon = Icons.Rounded.Restore)
        if (p.message.isNotEmpty()) InfoText(p.message, Modifier.fillMaxWidth())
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
    AppDialog(
        onDismiss = { open = null },
        icon = if (s == 3) Icons.Rounded.HourglassEmpty else Icons.Rounded.Timer,
        tint = when (s) { 3, 2 -> Coral; 1 -> Amber; else -> Violet }, danger = s == 3,
        title = if (s == 3) tx("زمان رایگان تمام شد", "Free time is over") else tx("زمان رایگان اتاق", "Free room time"),
        message = if (s == 3) tx("برای ادامهٔ استفاده از اتاق باید نسخهٔ پریمیوم را بخرید (یک بار برای همیشه).", "Buy Premium once to keep using rooms.")
            else tx("${fmtTime(p.left * 1000L)} دقیقه باقی مانده است. بعد از ۱۵ دقیقه باید نسخهٔ پریمیوم را بخرید.", "${fmtTime(p.left * 1000L)} left. After 15 minutes you need Premium."),
        confirmText = tx("خرید", "Buy"), onConfirm = { open = null; p.paywall = true },
        dismissText = tx("باشه", "OK"))
}

/** Classic, rings, sun rays, aurora and equalizer are free; the other scenes need Premium. */
val FREE_SCENES = setOf(0, 1, 2, 3, 7)

@Composable
fun StudioLocked(vm: LumoraVM, back: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val t by frameSeconds()
    val tr = rememberInfiniteTransition(label = "lock")
    val pulse by tr.animateFloat(0.6f, 1f, infiniteRepeatable(tween(1500, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "p")
    Screen(tx("استودیو افکت", "Effect studio"), back) {
        // animated teaser of what the studio makes
        Box(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(30.dp)).background(cs.surface)
                .border(BorderStroke(1.dp, Brush.linearGradient(listOf(Gold.copy(alpha = 0.8f), cs.outlineVariant, Violet.copy(alpha = 0.6f)))), RoundedCornerShape(30.dp))
        ) {
            Canvas(Modifier.matchParentSize()) {
                val tt = t
                for (i in 0 until 3) {
                    val cx = size.width * (0.2f + 0.3f * i + 0.06f * sin(tt * 0.9f + i))
                    val cy = size.height * (0.35f + 0.1f * cos(tt * 0.7f + i * 2f))
                    val col = Color(Palettes.sample(4, tt * 0.06f + i * 0.3f, 0))
                    drawCircle(Brush.radialGradient(listOf(col.copy(alpha = 0.30f), Color.Transparent), Offset(cx, cy), size.width * 0.5f), size.width * 0.5f, Offset(cx, cy))
                }
            }
            Column(Modifier.fillMaxWidth().padding(22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(84.dp), contentAlignment = Alignment.Center) {
                    Canvas(Modifier.fillMaxSize()) {
                        drawCircle(Brush.radialGradient(listOf(Gold.copy(alpha = 0.55f * pulse), Color.Transparent), center, size.minDimension / 2f), size.minDimension / 2f)
                    }
                    Box(Modifier.size(64.dp).clip(CircleShape).background(Brush.linearGradient(listOf(Gold, GoldDeep))), contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.AutoFixHigh, null, Modifier.size(34.dp), tint = Color(0xFF231800))
                    }
                }
                Spacer(Modifier.height(14.dp))
                Text(tx("رقص نور خودتان را بسازید", "Build your own light show"), fontSize = 21.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                Spacer(Modifier.height(6.dp))
                Text(tx("مرحله‌به‌مرحله رنگ، زمان و فلاش هر قدم را بچینید و افکت خودتان را ذخیره و با دوستانتان به اشتراک بگذارید.", "Pick colour, time and flash for every step, then save and share your own effect."), color = cs.onSurfaceVariant, fontSize = 14.sp, lineHeight = 21.sp, textAlign = TextAlign.Center)
                Spacer(Modifier.height(16.dp))
                // a mini effect timeline that keeps changing colour
                Row(Modifier.fillMaxWidth().height(14.dp).clip(RoundedCornerShape(7.dp))) {
                    listOf(2f, 1f, 3f, 1.5f, 2.5f).forEachIndexed { i, w ->
                        Box(Modifier.weight(w).fillMaxHeight().background(Color(Palettes.sample(4, t * 0.12f + i * 0.2f, 0))))
                    }
                }
            }
        }
        SectionTitle(tx("در استودیو چه می‌کنید", "What you can do"))
        Group {
            MenuRow(Icons.Rounded.Palette, Rose, tx("رنگ هر مرحله", "Colour for every step"), tx("از پالت یا طیف رنگی انتخاب کنید", "Pick from the palette or the full hue bar"), {}, trailing = {})
            RowDivider(66.dp)
            MenuRow(Icons.Rounded.Timer, Sky, tx("زمان‌بندی دقیق", "Precise timing"), tx("مدت هر قدم از ۰٫۲ تا ۱۰ ثانیه", "Each step from 0.2 to 10 seconds"), {}, trailing = {})
            RowDivider(66.dp)
            MenuRow(Icons.Rounded.FlashOn, Amber, tx("فلاش و محو شدن", "Flash and fade"), tx("خاموش، روشن یا چشمک‌زن", "Off, on or blinking"), {}, trailing = {})
            RowDivider(66.dp)
            MenuRow(Icons.Rounded.Share, Teal, tx("ذخیره و اشتراک‌گذاری", "Save and share"), tx("افکت‌هایتان را برای دوستان بفرستید", "Send your effects to friends"), {}, trailing = {})
        }
        PrimaryButton(tx("باز کردن قفل با پریمیوم", "Unlock with Premium"), { vm.pro.paywall = true }, Modifier.fillMaxWidth(), icon = Icons.Rounded.WorkspacePremium)
    }
}
