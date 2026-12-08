package com.example.expensetracker

import android.os.Handler
import android.os.Looper
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.GenerativeBackend
import com.google.firebase.ai.type.generationConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.json.JSONArray
import java.util.Locale
import kotlin.math.roundToLong

/**
 * Parses natural speech transcripts (English, Banglish, or Bangla) into one or more
 * structured transactions using Gemini AI, with an offline rule-based fallback.
 */
object SmartVoiceParser {

    data class VoiceItem(
        val title: String,
        val category: Category,
        val amount: Long,
        val isIncome: Boolean = false
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mainHandler = Handler(Looper.getMainLooper())

    fun parse(transcript: String, onResult: (List<VoiceItem>) -> Unit) {
        val trimmed = transcript.trim()
        if (trimmed.isEmpty()) {
            onResult(emptyList())
            return
        }
        scope.launch {
            val aiItems = tryGeminiParse(trimmed)
            val finalItems = if (!aiItems.isNullOrEmpty()) aiItems else parseOffline(trimmed)
            mainHandler.post { onResult(finalItems) }
        }
    }

    private suspend fun tryGeminiParse(transcript: String): List<VoiceItem>? {
        return try {
            val model = Firebase.ai(backend = GenerativeBackend.googleAI())
                .generativeModel(
                    modelName = "gemini-3.5-flash-lite",
                    generationConfig = generationConfig {
                        responseMimeType = "application/json"
                    }
                )
            val prompt = """
                Extract all expenses or incomes mentioned in this spoken text (may be English, Banglish, or Bangla):
                "$transcript"
                Rules:
                - Always convert Bangla script item names to clean English or standard Banglish (e.g. "মেডিসিন" -> "Medicine", "চা" -> "Cha", "রিকশা" -> "Rickshaw", "ভাত" -> "Lunch").
                - If the user did not mention any price/amount (e.g. just "Medicine" or "Rickshaw"), still return 1 item with "amount":0.
                - Example: "Cha 20 taka ar rickshaw 40 taka, lunch 180" -> 3 items.
                Reply ONLY with a valid JSON array:
                [{"title":"Short English/Banglish item name","category":"Food|Transport|Shopping|Bills|Leisure|Education|Health|Other|Income","amount":20,"isIncome":false}]
            """.trimIndent()

            val raw = model.generateContent(prompt).text?.trim().orEmpty()
            val start = raw.indexOf('[')
            val end = raw.lastIndexOf(']')
            if (start < 0 || end <= start) return null

            val arr = JSONArray(raw.substring(start, end + 1))
            val list = ArrayList<VoiceItem>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val amount = obj.optLong("amount", 0L).coerceAtLeast(0L)
                val isIncome = obj.optBoolean("isIncome", false)
                val catName = obj.optString("category", "Other")
                val category = if (isIncome) Category.INCOME else mapCategory(catName)
                val title = obj.optString("title", "").trim().ifEmpty { category.label }
                list.add(VoiceItem(title, category, amount, isIncome))
            }
            list
        } catch (_: Exception) {
            null
        }
    }

    fun parseOffline(transcript: String): List<VoiceItem> {
        val normalized = normalizeBanglaDigits(transcript)
        val segments = normalized
            .split(Regex("""(?:\s*,\s*|\s+\band\b\s+|\s+\bar\b\s+|\s+\bebong\b\s+|\s+আর\s+|\s+এবং\s+|\s*\+\s*)""", RegexOption.IGNORE_CASE))
            .map { it.trim() }
            .filter { it.isNotEmpty() }

        val numberRegex = Regex("""([0-9]+(?:\.[0-9]+)?)""")
        val out = ArrayList<VoiceItem>()

        for (seg in segments) {
            val numMatch = numberRegex.find(seg)
            val amount = numMatch?.groupValues?.get(1)?.toDoubleOrNull()?.roundToLong()?.coerceAtLeast(0L) ?: 0L

            val rawTitle = (if (numMatch != null) seg.replace(numMatch.value, " ") else seg)
                .replace(Regex("""\b(taka|tk|bdt|spent|paid|for|got|received|er|ta|kore)\b""", RegexOption.IGNORE_CASE), " ")
                .replace(Regex("""(টাকা|পয়সা|পয়সা|দিয়েছি|দিয়েছি|খরচ|পেয়েছি|পেয়েছি|করে|টা)"""), " ")
                .replace(Regex("""\s+"""), " ")
                .trim()

            val low = seg.lowercase(Locale.ROOT)
            val isIncome = low.contains("salary") || low.contains("income") ||
                low.contains("received") || low.contains("paisi") ||
                low.contains("bonus") || low.contains("pocket") ||
                seg.contains("বেতন") || seg.contains("আয়") || seg.contains("আয়") ||
                seg.contains("পেয়েছি") || seg.contains("পেয়েছি")

            val category = if (isIncome) Category.INCOME else inferCategory(low, seg)
            val cleanTitle = translateBanglaWord(rawTitle).ifEmpty { category.label }
                .replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.ROOT) else it.toString() }

            if (amount > 0L || segments.size == 1) {
                out.add(VoiceItem(title = cleanTitle, category = category, amount = amount, isIncome = isIncome))
            }
        }
        return out
    }

    private fun translateBanglaWord(raw: String): String {
        return when (raw.trim()) {
            "মেডিসিন", "ওষুধ" -> "Medicine"
            "ডাক্তার" -> "Doctor"
            "চা" -> "Cha"
            "রিকশা" -> "Rickshaw"
            "ভাড়া", "ভাড়া" -> "Transport"
            "খাবার", "ভাত" -> "Food"
            "বিরিয়ানি", "বিরিয়ানি" -> "Biryani"
            "নাস্তা" -> "Snacks"
            "দুধ" -> "Milk"
            "চিপস" -> "Chips"
            "বাজার" -> "Bazar"
            "বিল" -> "Bill"
            "রিচার্জ" -> "Recharge"
            "বেতন" -> "Salary"
            else -> raw
        }
    }

    private fun normalizeBanglaDigits(input: String): String {
        val bn = charArrayOf('০', '১', '২', '৩', '৪', '৫', '৬', '৭', '৮', '৯')
        val sb = StringBuilder(input.length)
        for (ch in input) {
            val idx = bn.indexOf(ch)
            sb.append(if (idx >= 0) ('0' + idx) else ch)
        }
        return sb.toString()
    }

    private fun inferCategory(low: String, raw: String): Category {
        return when {
            low.contains("cha") || low.contains("tea") || low.contains("coffee") ||
                low.contains("chips") || low.contains("lunch") || low.contains("dinner") ||
                low.contains("breakfast") || low.contains("food") || low.contains("biryani") ||
                low.contains("fuchka") || low.contains("burger") || low.contains("milk") ||
                raw.contains("চা") || raw.contains("খাবার") || raw.contains("ভাত") ||
                raw.contains("বিরিয়ানি") || raw.contains("বিরিয়ানি") || raw.contains("নাস্তা") ||
                raw.contains("দুধ") || raw.contains("চিপস") -> Category.FOOD
            low.contains("rickshaw") || low.contains("bus") || low.contains("cng") ||
                low.contains("uber") || low.contains("pathao") || low.contains("train") ||
                low.contains("bhara") || low.contains("metro") ||
                raw.contains("রিকশা") || raw.contains("বাস") || raw.contains("ভাড়া") ||
                raw.contains("ভাড়া") || raw.contains("সিএনজি") || raw.contains("ট্রেন") -> Category.TRANSPORT
            low.contains("shirt") || low.contains("jeans") || low.contains("shoe") ||
                low.contains("shop") || low.contains("bazar") ||
                raw.contains("বাজার") || raw.contains("কেনাকাটা") || raw.contains("জামা") -> Category.SHOPPING
            low.contains("bill") || low.contains("wifi") || low.contains("net") ||
                low.contains("recharge") || low.contains("current") || low.contains("gas") ||
                raw.contains("বিল") || raw.contains("রিচার্জ") || raw.contains("গ্যাস") ||
                raw.contains("বিদ্যুৎ") -> Category.BILLS
            low.contains("medicine") || low.contains("doctor") || low.contains("pharmacy") ||
                raw.contains("ওষুধ") || raw.contains("ডাক্তার") -> Category.HEALTH
            low.contains("book") || low.contains("pen") || low.contains("tuition") ||
                raw.contains("বই") || raw.contains("খাতা") || raw.contains("টিউশন") -> Category.EDUCATION
            low.contains("movie") || low.contains("game") ||
                raw.contains("সিনেমা") || raw.contains("গেম") -> Category.LEISURE
            else -> Category.OTHER
        }
    }

    private fun mapCategory(name: String): Category {
        return when (name.lowercase(Locale.ROOT)) {
            "food" -> Category.FOOD
            "transport" -> Category.TRANSPORT
            "shopping" -> Category.SHOPPING
            "bills" -> Category.BILLS
            "leisure" -> Category.LEISURE
            "education" -> Category.EDUCATION
            "health" -> Category.HEALTH
            "income" -> Category.INCOME
            else -> Category.OTHER
        }
    }
}
