package com.example.expensetracker

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.widget.ImageView
import androidx.annotation.ColorRes
import androidx.annotation.DrawableRes
import androidx.core.content.ContextCompat
import androidx.core.widget.ImageViewCompat
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.GenerativeBackend
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.Executors

/**
 * Hybrid offline + online icon resolver:
 * 1) Custom user-picked icon (bundled vector OR cached Lucide SVG path)
 * 2) Instant offline keyword match across 27+ everyday English/Banglish icons
 * 3) Silent online Lucide vector / brand favicon lookup + permanent local cache
 */
object SmartIconResolver {

    data class IconChoice(
        val key: String,
        val label: String,
        @DrawableRes val iconRes: Int,
        @ColorRes val colorRes: Int,
        val tags: String = "",
        val preserveOriginalColors: Boolean = false
    )

    data class OnlineIconChoice(
        val key: String, // "lucide:<icon-name>"
        val label: String,
        val svgBody: String,
        @ColorRes val colorRes: Int
    )

    data class LocalMatch(
        @DrawableRes val iconRes: Int,
        @ColorRes val colorRes: Int,
        val preserveOriginalColors: Boolean = false
    )

    val ICON_CHOICES: List<IconChoice> = listOf(
        IconChoice("rickshaw", "Rickshaw", R.drawable.ic_kw_rickshaw, R.color.sky, "riksha auto cng van ride bhara"),
        IconChoice("bus", "Bus", R.drawable.ic_kw_bus, R.color.sky, "metro train ticket local transit bhara"),
        IconChoice("transport", "Car / Ride", R.drawable.ic_cat_transport, R.color.sky, "uber pathao taxi cab drive"),
        IconChoice("fuel", "Fuel", R.drawable.ic_kw_fuel, R.color.amber, "petrol octane gas diesel pump bike"),
        IconChoice("plane", "Travel", R.drawable.ic_kw_plane, R.color.sky, "flight air trip tour vacation Cox"),
        IconChoice("milk", "Milk", R.drawable.ic_kw_milk, R.color.sky, "dudh dairy water juice bottle drink"),
        IconChoice("coffee", "Coffee", R.drawable.ic_kw_coffee, R.color.amber, "tea cha cafe latte cold drink adda"),
        IconChoice("pizza", "Fast Food", R.drawable.ic_kw_pizza, R.color.amber, "burger snack shawarma fries momo"),
        IconChoice("food", "Meal", R.drawable.ic_cat_food, R.color.accent_text, "lunch dinner breakfast nashta kacchi biryani rice"),
        IconChoice("party", "Party", R.drawable.ic_kw_party, R.color.expense, "cake treat celebration hangout feast birthday"),
        IconChoice("grocery", "Grocery", R.drawable.ic_kw_grocery, R.color.accent_text, "bazar market vegetables fish meat egg"),
        IconChoice("shopping", "Shopping", R.drawable.ic_cat_shopping, R.color.amber, "shirt shoe dress pant bag daraz"),
        IconChoice("gift", "Gift", R.drawable.ic_kw_gift, R.color.expense, "salami present donation surprise"),
        IconChoice("home", "Rent", R.drawable.ic_kw_home, R.color.cat_violet, "vara house flat mess room hostel"),
        IconChoice("wifi", "WiFi", R.drawable.ic_kw_wifi, R.color.cat_violet, "internet broadband router net"),
        IconChoice("bolt", "Electric", R.drawable.ic_kw_bolt, R.color.amber, "current electricity desco dpdc utility"),
        IconChoice("phone", "Mobile", R.drawable.ic_kw_phone, R.color.cat_teal, "recharge flexiload sim mb data gp robi"),
        IconChoice("card", "Bank / Pay", R.drawable.ic_kw_card, R.color.income, "bkash nagad rocket atm card transfer"),
        IconChoice("bills", "Bills", R.drawable.ic_cat_bills, R.color.cat_violet, "invoice receipt gas water paper"),
        IconChoice("gym", "Gym", R.drawable.ic_kw_gym, R.color.income, "fitness workout sport football cricket"),
        IconChoice("health", "Health", R.drawable.ic_cat_health, R.color.income, "medicine oshudh pharmacy doctor hospital"),
        IconChoice("education", "Study", R.drawable.ic_cat_education, R.color.cat_teal, "book course tuition exam fee college"),
        IconChoice("laptop", "Tech / App", R.drawable.ic_kw_laptop, R.color.sky, "pc computer software domain cloud ai"),
        IconChoice("music", "Music", R.drawable.ic_kw_music, R.color.cat_violet, "spotify youtube audio headphones"),
        IconChoice("leisure", "Gaming", R.drawable.ic_cat_leisure, R.color.expense, "game steam movie netflix cinema"),
        IconChoice("salon", "Salon", R.drawable.ic_kw_scissors, R.color.cat_teal, "haircut grooming spa parlor"),
        IconChoice("antigravity", "Antigravity", R.drawable.ic_app_logo, R.color.accent_text, "agy google ide", true)
    )

    private const val PREF_ICON_OVERRIDES = "smart_icon_overrides"
    private const val PREF_LUCIDE_CACHE = "lucide_svg_cache"

    private val executor = Executors.newFixedThreadPool(2)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val failedKeys = mutableSetOf<String>()

    fun filterLocalChoices(query: String): List<IconChoice> {
        val q = query.trim().lowercase(Locale.ROOT)
        if (q.isEmpty()) return ICON_CHOICES
        val words = q.split(Regex("\\s+")).filter { it.isNotEmpty() }
        return ICON_CHOICES.filter { choice ->
            val hay = "${choice.label} ${choice.key} ${choice.tags}".lowercase(Locale.ROOT)
            words.all { hay.contains(it) }
        }
    }

    fun setCustomIconKey(context: Context, txId: Long, iconKey: String?) {
        val prefs = context.getSharedPreferences(PREF_ICON_OVERRIDES, Context.MODE_PRIVATE)
        if (iconKey.isNullOrEmpty()) {
            prefs.edit().remove("tx_$txId").apply()
        } else {
            prefs.edit().putString("tx_$txId", iconKey).apply()
        }
    }

    fun getCustomIconKey(context: Context, txId: Long): String? {
        return context.getSharedPreferences(PREF_ICON_OVERRIDES, Context.MODE_PRIVATE)
            .getString("tx_$txId", null)
    }

    fun cacheLucideSvg(context: Context, key: String, svgBody: String) {
        context.getSharedPreferences(PREF_LUCIDE_CACHE, Context.MODE_PRIVATE)
            .edit()
            .putString(key, svgBody)
            .apply()
    }

    fun getCachedLucideSvg(context: Context, key: String?): String? {
        if (key.isNullOrEmpty() || !key.startsWith("lucide:")) return null
        return context.getSharedPreferences(PREF_LUCIDE_CACHE, Context.MODE_PRIVATE)
            .getString(key, null)
    }

    fun findChoice(key: String?): IconChoice? = ICON_CHOICES.firstOrNull { it.key == key }

    fun matchLocal(title: String, fallbackCategory: Category): LocalMatch? {
        val text = title.trim().lowercase(Locale.ROOT)
        if (text.isEmpty()) return null

        return when {
            text.contains("antigravity") ->
                LocalMatch(R.drawable.ic_app_logo, R.color.accent_text, preserveOriginalColors = true)

            hasAny(text, "rickshaw", "riksha", "rikshaw", "cng", "auto", "van") ->
                LocalMatch(R.drawable.ic_kw_rickshaw, R.color.sky)

            hasAny(text, "milk", "dudh", "dairy", "juice", "water bottle") ->
                LocalMatch(R.drawable.ic_kw_milk, R.color.sky)

            hasAny(text, "party", "cake", "celebration", "feast") ->
                LocalMatch(R.drawable.ic_kw_party, R.color.expense)

            hasAny(text, "pizza", "burger", "shawarma", "fries", "momo", "fast food", "snack") ->
                LocalMatch(R.drawable.ic_kw_pizza, R.color.amber)

            hasAny(text, "bazar", "grocery", "groceries", "vegetable", "fish", "meat") ->
                LocalMatch(R.drawable.ic_kw_grocery, R.color.accent_text)

            hasAny(text, "bus", "train", "metro", "ticket") ->
                LocalMatch(R.drawable.ic_kw_bus, R.color.sky)

            hasAny(text, "fuel", "petrol", "octane", "diesel") ->
                LocalMatch(R.drawable.ic_kw_fuel, R.color.amber)

            hasAny(text, "flight", "plane", "air", "tour", "trip") ->
                LocalMatch(R.drawable.ic_kw_plane, R.color.sky)

            hasAny(text, "electric", "electricity", "current", "desco", "dpdc") ->
                LocalMatch(R.drawable.ic_kw_bolt, R.color.amber)

            hasAny(text, "bkash", "nagad", "rocket", "card", "atm", "bank") ->
                LocalMatch(R.drawable.ic_kw_card, R.color.income)

            hasAny(text, "laptop", "computer", "pc", "software", "domain", "server") ->
                LocalMatch(R.drawable.ic_kw_laptop, R.color.sky)

            hasAny(text, "music", "spotify", "headphone", "earphone") ->
                LocalMatch(R.drawable.ic_kw_music, R.color.cat_violet)

            hasAny(text, "salon", "haircut", "barber", "parlor", "grooming") ->
                LocalMatch(R.drawable.ic_kw_scissors, R.color.cat_teal)

            hasAny(text, "coffee", "tea", "cha", "latte", "cafe", "espresso") ->
                LocalMatch(R.drawable.ic_kw_coffee, R.color.amber)

            hasAny(text, "wifi", "internet", "broadband", "router", "net bill") ->
                LocalMatch(R.drawable.ic_kw_wifi, R.color.cat_violet)

            hasAny(text, "gift", "birthday", "salami", "present", "treat") ->
                LocalMatch(R.drawable.ic_kw_gift, R.color.expense)

            hasAny(text, "rent", "vara", "house", "room", "flat", "mess") ->
                LocalMatch(R.drawable.ic_kw_home, R.color.cat_violet)

            hasAny(text, "recharge", "flexiload", "mobile", "sim", "mb", "airtime") ->
                LocalMatch(R.drawable.ic_kw_phone, R.color.cat_teal)

            hasAny(text, "gym", "fitness", "workout", "yoga") ->
                LocalMatch(R.drawable.ic_kw_gym, R.color.income)

            hasAny(text, "lunch", "dinner", "breakfast", "nashta", "kacchi", "biryani", "food") ->
                LocalMatch(R.drawable.ic_cat_food, R.color.accent_text)

            hasAny(text, "uber", "pathao", "bike", "car", "bhara", "fare") ->
                LocalMatch(R.drawable.ic_cat_transport, R.color.sky)

            hasAny(text, "medicine", "oshudh", "doctor", "pharmacy", "hospital", "clinic") ->
                LocalMatch(R.drawable.ic_cat_health, R.color.income)

            hasAny(text, "book", "course", "tuition", "exam", "pen", "college", "university") ->
                LocalMatch(R.drawable.ic_cat_education, R.color.cat_teal)

            hasAny(text, "movie", "cinema", "game", "concert", "hangout") ->
                LocalMatch(R.drawable.ic_cat_leisure, R.color.expense)

            hasAny(text, "shirt", "shoe", "dress", "pant", "bag", "shopping", "market") ->
                LocalMatch(R.drawable.ic_cat_shopping, R.color.amber)

            hasAny(text, "salary", "bonus", "freelance", "pocket", "income") ->
                LocalMatch(R.drawable.ic_quick_budget, R.color.income)

            else -> null
        }
    }

    fun categoryColorRes(category: Category): Int = when (category) {
        Category.FOOD -> R.color.accent_text
        Category.TRANSPORT -> R.color.sky
        Category.SHOPPING -> R.color.amber
        Category.BILLS -> R.color.cat_violet
        Category.HEALTH, Category.INCOME -> R.color.income
        Category.EDUCATION -> R.color.cat_teal
        Category.LEISURE -> R.color.expense
        Category.OTHER -> R.color.text_secondary
    }

    /**
     * Searches 1,500+ Lucide stroke icons online via Iconify public API and caches their SVG bodies.
     */
    fun searchOnlineLucideIcons(
        context: Context,
        query: String,
        onResult: (List<OnlineIconChoice>) -> Unit
    ) {
        val q = query.trim().lowercase(Locale.ROOT)
        if (q.length < 2) {
            onResult(emptyList())
            return
        }
        val appCtx = context.applicationContext
        executor.execute {
            var found = fetchLucideSearchResults(appCtx, q, limit = 12)
            if (found.isEmpty()) {
                val synonym = CONCEPT_SYNONYMS[q]
                if (synonym != null) {
                    found = fetchLucideSearchResults(appCtx, synonym, limit = 12)
                }
            }
            if (found.isEmpty()) {
                found = generateAiOrFallbackIcons(appCtx, q)
            }
            mainHandler.post { onResult(found) }
        }
    }

    /**
     * Automatically picks and caches a matching icon (or AI-generated SVG) for a newly
     * scanned transaction if no local bundled icon already matches its title.
     */
    fun autoAssignIconForTransaction(
        context: Context,
        txId: Long,
        title: String,
        category: Category,
        onAssigned: () -> Unit
    ) {
        if (matchLocal(title, category) != null) return
        val token = extractLookupToken(title, category) ?: return
        val appCtx = context.applicationContext
        searchOnlineLucideIcons(appCtx, token) { hits ->
            val best = hits.firstOrNull() ?: return@searchOnlineLucideIcons
            setCustomIconKey(appCtx, txId, best.key)
            onAssigned()
        }
    }

    fun bindKeyPreview(iconView: ImageView, context: Context, key: String?, @ColorRes defaultColor: Int) {
        val lucideSvg = getCachedLucideSvg(context, key)
        if (lucideSvg != null) {
            val fg = ContextCompat.getColor(context, R.color.accent_text)
            ImageViewCompat.setImageTintList(iconView, null)
            iconView.clearColorFilter()
            iconView.setImageDrawable(LucideVectorDrawable(lucideSvg, fg))
            return
        }
        val choice = findChoice(key)
        if (choice != null) {
            iconView.setImageResource(choice.iconRes)
            if (choice.preserveOriginalColors) {
                iconView.clearColorFilter()
            } else {
                iconView.setColorFilter(ContextCompat.getColor(context, choice.colorRes))
            }
        } else {
            iconView.setImageResource(R.drawable.ic_search)
            iconView.setColorFilter(ContextCompat.getColor(context, defaultColor))
        }
    }

    fun bindTransactionIcon(iconView: ImageView, tx: Transaction) {
        val context = iconView.context
        val tagKey = "${tx.id}_${tx.title}"
        iconView.tag = tagKey
        val fallbackColor = categoryColorRes(tx.category)

        val customKey = getCustomIconKey(context, tx.id)
        val cachedCustomSvg = getCachedLucideSvg(context, customKey)
        if (cachedCustomSvg != null) {
            applyLucideBadge(iconView, context, cachedCustomSvg, R.color.accent_text)
            return
        }

        val customChoice = findChoice(customKey)
        if (customChoice != null) {
            applyVectorBadge(
                iconView = iconView,
                context = context,
                iconRes = customChoice.iconRes,
                colorRes = customChoice.colorRes,
                preserveOriginalColors = customChoice.preserveOriginalColors
            )
            return
        }

        val local = matchLocal(tx.title, tx.category)
        if (local != null) {
            applyVectorBadge(
                iconView = iconView,
                context = context,
                iconRes = local.iconRes,
                colorRes = local.colorRes,
                preserveOriginalColors = local.preserveOriginalColors
            )
            return
        }

        // Immediate category fallback (zero flicker)
        applyVectorBadge(iconView, context, tx.category.icon, fallbackColor, preserveOriginalColors = false)

        val token = extractLookupToken(tx.title, tx.category) ?: return

        // Check cached auto-matched Lucide SVG first
        val autoLucideKey = "lucide:auto_$token"
        val autoSvg = getCachedLucideSvg(context, autoLucideKey)
        if (autoSvg != null) {
            applyLucideBadge(iconView, context, autoSvg, fallbackColor)
            return
        }

        val cacheFile = File(File(context.cacheDir, "smart_icons"), "$token.png")
        if (cacheFile.exists()) {
            val bmp = BitmapFactory.decodeFile(cacheFile.absolutePath)
            if (bmp != null) {
                applyBitmapBadge(iconView, context, bmp, fallbackColor)
                return
            }
        }

        if (failedKeys.contains(token)) return
        val appCtx = context.applicationContext

        executor.execute {
            // 1) Try matching a crisp Lucide stroke vector online
            val lucideHit = fetchLucideSearchResults(appCtx, token, limit = 1).firstOrNull()
            if (lucideHit != null) {
                cacheLucideSvg(appCtx, autoLucideKey, lucideHit.svgBody)
                mainHandler.post {
                    if (iconView.tag == tagKey) {
                        applyLucideBadge(iconView, context, lucideHit.svgBody, fallbackColor)
                    }
                }
                return@execute
            }

            // 2) Otherwise try brand/app favicon
            val bmp = fetchBrandIcon(token)
            if (bmp != null) {
                cacheFile.parentFile?.mkdirs()
                try {
                    FileOutputStream(cacheFile).use { out ->
                        bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
                    }
                } catch (_: Exception) {
                }
                mainHandler.post {
                    if (iconView.tag == tagKey) {
                        applyBitmapBadge(iconView, context, bmp, fallbackColor)
                    }
                }
            } else {
                failedKeys.add(token)
            }
        }
    }

    private val CONCEPT_SYNONYMS = mapOf(
        "farming" to "tractor",
        "agriculture" to "sprout",
        "garden" to "flower",
        "gardening" to "flower",
        "bazar" to "shopping-basket",
        "cha" to "coffee",
        "tea" to "coffee",
        "fuchka" to "utensils",
        "rickshaw" to "bike",
        "tuition" to "graduation-cap",
        "mess" to "home",
        "hostel" to "bed",
        "medicine" to "pill",
        "doctor" to "stethoscope",
        "cricket" to "trophy",
        "football" to "trophy",
        "gym" to "dumbbell",
        "petrol" to "fuel",
        "fuel" to "fuel",
        "salary" to "wallet",
        "freelance" to "laptop"
    )

    private fun fetchLucideSearchResults(
        context: Context,
        query: String,
        limit: Int
    ): List<OnlineIconChoice> {
        return try {
            val encoded = URLEncoder.encode(query, "UTF-8")
            val searchUrl = URL("https://api.iconify.design/search?query=$encoded&prefixes=lucide,tabler&limit=$limit")
            val searchConn = (searchUrl.openConnection() as HttpURLConnection).apply {
                connectTimeout = 3500
                readTimeout = 3500
            }
            if (searchConn.responseCode != HttpURLConnection.HTTP_OK) return emptyList()
            val searchJson = JSONObject(searchConn.inputStream.bufferedReader().use { it.readText() })
            val iconsArr = searchJson.optJSONArray("icons") ?: return emptyList()
            if (iconsArr.length() == 0) return emptyList()

            val byPrefix = LinkedHashMap<String, MutableList<String>>()
            for (i in 0 until iconsArr.length()) {
                val raw = iconsArr.optString(i)
                val colonIdx = raw.indexOf(':')
                if (colonIdx <= 0) continue
                val prefix = raw.substring(0, colonIdx)
                val shortName = raw.substring(colonIdx + 1)
                if (shortName.isNotBlank()) {
                    byPrefix.getOrPut(prefix) { ArrayList() }.add(shortName)
                }
            }
            if (byPrefix.isEmpty()) return emptyList()

            val palette = listOf(
                R.color.accent_text,
                R.color.sky,
                R.color.amber,
                R.color.cat_violet,
                R.color.cat_teal,
                R.color.income,
                R.color.expense
            )

            val out = ArrayList<OnlineIconChoice>()
            var colorIdx = 0
            for ((prefix, names) in byPrefix) {
                val batchUrl = URL("https://api.iconify.design/$prefix.json?icons=${names.joinToString(",")}")
                val batchConn = (batchUrl.openConnection() as HttpURLConnection).apply {
                    connectTimeout = 3500
                    readTimeout = 3500
                }
                if (batchConn.responseCode != HttpURLConnection.HTTP_OK) continue
                val batchJson = JSONObject(batchConn.inputStream.bufferedReader().use { it.readText() })
                val iconsObj = batchJson.optJSONObject("icons") ?: continue

                for (name in names) {
                    val body = iconsObj.optJSONObject(name)?.optString("body")
                    if (!body.isNullOrBlank()) {
                        val key = "$prefix:$name"
                        cacheLucideSvg(context, key, body)
                        val pretty = name.replace('-', ' ')
                            .replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.ROOT) else it.toString() }
                        out.add(
                            OnlineIconChoice(
                                key = key,
                                label = pretty,
                                svgBody = body,
                                colorRes = palette[colorIdx++ % palette.size]
                            )
                        )
                    }
                }
            }
            out
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun generateAiOrFallbackIcons(
        context: Context,
        query: String
    ): List<OnlineIconChoice> {
        val slug = query.replace(Regex("[^a-z0-9]+"), "_").trim('_').ifEmpty { "custom" }
        val pretty = query.replaceFirstChar {
            if (it.isLowerCase()) it.titlecase(Locale.ROOT) else it.toString()
        }

        // 1) Try Firebase AI (Gemini) to either map to Iconify keywords or generate a 24x24 SVG
        try {
            val aiResponse = runBlocking {
                val model = Firebase.ai(backend = GenerativeBackend.googleAI())
                    .generativeModel("gemini-3.5-flash-lite")
                val prompt = """
                    User wants a minimalist 24x24 stroke icon for "$query".
                    Reply ONLY with valid JSON (no markdown):
                    {"keyword":"single-english-icon-word","svg":"<path d=\"...\"/>"}
                    Rules for svg: viewBox 0 0 24 24, stroke-only <path>, <circle>, <rect>, or <line> elements, no <svg> wrapper, no fill attributes.
                """.trimIndent()
                model.generateContent(prompt).text?.trim().orEmpty()
            }
            val start = aiResponse.indexOf('{')
            val end = aiResponse.lastIndexOf('}')
            if (start >= 0 && end > start) {
                val json = JSONObject(aiResponse.substring(start, end + 1))
                val keyword = json.optString("keyword", "").trim().lowercase(Locale.ROOT)
                val svg = json.optString("svg", "").trim()

                val results = ArrayList<OnlineIconChoice>()
                if (svg.isNotBlank() && LucideVectorDrawable.parseSvgBody(svg).isNotEmpty()) {
                    val aiKey = "ai:$slug"
                    cacheLucideSvg(context, aiKey, svg)
                    results.add(
                        OnlineIconChoice(
                            key = aiKey,
                            label = pretty,
                            svgBody = svg,
                            colorRes = R.color.accent_text
                        )
                    )
                }
                if (keyword.isNotBlank() && keyword != query) {
                    results.addAll(fetchLucideSearchResults(context, keyword, limit = 6))
                }
                if (results.isNotEmpty()) return results
            }
        } catch (_: Exception) {
        }

        // 2) Guaranteed offline custom vector fallback so search is never empty
        val fallbackSvg = """<rect x="3" y="3" width="18" height="18" rx="5"/><circle cx="12" cy="12" r="3.5"/>"""
        val genKey = "gen:$slug"
        cacheLucideSvg(context, genKey, fallbackSvg)
        return listOf(
            OnlineIconChoice(
                key = genKey,
                label = pretty,
                svgBody = fallbackSvg,
                colorRes = R.color.accent_text
            )
        )
    }

    fun applyLucideBadge(
        iconView: ImageView,
        context: Context,
        svgBody: String,
        @ColorRes colorRes: Int
    ) {
        val fgColor = ContextCompat.getColor(context, colorRes)
        val softBg = Color.argb(38, Color.red(fgColor), Color.green(fgColor), Color.blue(fgColor))
        ImageViewCompat.setImageTintList(iconView, null)
        iconView.clearColorFilter()
        iconView.backgroundTintList = ColorStateList.valueOf(softBg)
        iconView.setImageDrawable(LucideVectorDrawable(svgBody, fgColor))
    }

    private fun applyVectorBadge(
        iconView: ImageView,
        context: Context,
        @DrawableRes iconRes: Int,
        @ColorRes colorRes: Int,
        preserveOriginalColors: Boolean
    ) {
        iconView.clearColorFilter()
        iconView.setImageResource(iconRes)
        val fgColor = ContextCompat.getColor(context, colorRes)
        val softBg = Color.argb(38, Color.red(fgColor), Color.green(fgColor), Color.blue(fgColor))
        iconView.backgroundTintList = ColorStateList.valueOf(softBg)
        if (preserveOriginalColors) {
            ImageViewCompat.setImageTintList(iconView, null)
        } else {
            ImageViewCompat.setImageTintList(iconView, ColorStateList.valueOf(fgColor))
        }
    }

    private fun applyBitmapBadge(
        iconView: ImageView,
        context: Context,
        bitmap: Bitmap,
        @ColorRes fallbackColorRes: Int
    ) {
        ImageViewCompat.setImageTintList(iconView, null)
        iconView.clearColorFilter()
        iconView.setImageBitmap(bitmap)
        val fgColor = ContextCompat.getColor(context, fallbackColorRes)
        val softBg = Color.argb(32, Color.red(fgColor), Color.green(fgColor), Color.blue(fgColor))
        iconView.backgroundTintList = ColorStateList.valueOf(softBg)
    }

    private fun extractLookupToken(title: String, category: Category): String? {
        val clean = title.trim().lowercase(Locale.ROOT)
        if (clean.isEmpty() || clean == category.label.lowercase(Locale.ROOT)) return null
        return clean.split(Regex("\\s+"))
            .map { it.replace(Regex("[^a-z0-9]"), "") }
            .firstOrNull { it.length >= 3 && it !in STOP_WORDS }
    }

    private fun fetchBrandIcon(token: String): Bitmap? {
        return try {
            val url = URL("https://www.google.com/s2/favicons?domain=$token.com&sz=128")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = 3500
                readTimeout = 3500
                instanceFollowRedirects = true
            }
            if (conn.responseCode != HttpURLConnection.HTTP_OK) return null
            val bytes = conn.inputStream.use { it.readBytes() }
            if (bytes.size < 450) return null
            val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
            if (bmp.width <= 16 || bmp.height <= 16) null else bmp
        } catch (_: Exception) {
            null
        }
    }

    private fun hasAny(text: String, vararg keywords: String): Boolean {
        return keywords.any { text.contains(it) }
    }

    private val STOP_WORDS = setOf("for", "the", "and", "with", "bill", "fee", "app", "pay", "paid")
}
