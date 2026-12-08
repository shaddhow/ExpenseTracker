package com.example.expensetracker

import android.content.Context
import android.graphics.Bitmap
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.GenerativeBackend
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.json.JSONObject
import kotlin.math.max

/**
 * Pure Gemini Vision analyzer for Smart Scan.
 * Requires an active internet connection so it never shows low-accuracy offline guesses.
 */
object SmartSnapAnalyzer {

    private const val TAG = "SmartSnapAnalyzer"

    data class SnapResult(
        val title: String,
        val category: Category,
        val amount: Long? = null,
        val usedCloudAi: Boolean = true
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mainHandler = Handler(Looper.getMainLooper())

    fun isOnline(context: Context): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val net = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(net) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    fun analyze(
        context: Context,
        bitmap: Bitmap,
        onResult: (result: SnapResult?, errorMessage: String?) -> Unit
    ) {
        if (!isOnline(context)) {
            onResult(null, "AI Scan needs internet. Connect to Wi-Fi or mobile data.")
            return
        }

        val scaled = scaleDown(bitmap, 1280)
        scope.launch {
            var firstError: Exception? = null
            for (modelName in listOf("gemini-3.5-flash-lite", "gemini-3.5-flash")) {
                try {
                    val parsed = callGemini(modelName, scaled)
                    if (parsed != null) {
                        mainHandler.post { onResult(parsed, null) }
                        return@launch
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Gemini ($modelName) failed: ${e.message}", e)
                    if (firstError == null) firstError = e
                }
            }

            val friendlyError = when {
                firstError?.message?.contains("App Check", ignoreCase = true) == true ||
                    firstError?.message?.contains("403", ignoreCase = true) == true ->
                    "AI Scan temporarily blocked by App Check. Try again shortly."
                firstError?.message?.contains("Unable to resolve host", ignoreCase = true) == true ||
                    firstError?.message?.contains("timeout", ignoreCase = true) == true ->
                    "Network error while scanning. Check your internet and try again."
                else ->
                    "Could not identify item (${firstError?.localizedMessage?.take(90) ?: "Try a clearer photo"})."
            }
            mainHandler.post { onResult(null, friendlyError) }
        }
    }

    private suspend fun callGemini(modelName: String, bitmap: Bitmap): SnapResult? {
        val model = Firebase.ai(backend = GenerativeBackend.googleAI())
            .generativeModel(
                modelName = modelName,
                generationConfig = generationConfig {
                    responseMimeType = "application/json"
                }
            )

        val prompt = """
            You are an expense scanner for a Bangladeshi personal finance app (SpendSnap, BDT).
            Look carefully at the MAIN foreground item, product, medicine, food, vehicle, or printed receipt/payment screenshot.
            IMPORTANT:
            - Completely IGNORE any human hand, fingers, skin, table, carpet, or floor in the background.
            - Read any visible label, brand, or text on packaging/bills (e.g. Vaseline, Napa, Chips, Cha, Burger, Rickshaw, DESCO, Shwapno, bKash).
            - Pick the best matching category:
              * Food: snacks, chips, tea/cha, coffee, meals, drinks, groceries
              * Health: medicine, tablets, strips, syrup, ointment, pharmacy, clinic
              * Shopping: cosmetics, lotion, Vaseline, clothes, shoes, electronics, household items
              * Transport: rickshaw, CNG, bus, Uber, Pathao, fuel, ticket
              * Bills: electricity/gas/water/internet bills, mobile recharge
              * Education: books, notebooks, pens, stationery
              * Leisure: movies, games, outings
              * Other: anything else
            Reply ONLY with valid JSON (no markdown, no extra text):
            {"title":"Short 1-3 word item name","category":"Food|Transport|Shopping|Bills|Leisure|Education|Health|Other","amount":null}
            Set "amount" to an integer in BDT ONLY if a clear price tag or receipt total is visible; otherwise null.
        """.trimIndent()

        val response = model.generateContent(
            content {
                image(bitmap)
                text(prompt)
            }
        )
        val raw = response.text?.trim().orEmpty()
        if (raw.isEmpty()) return null
        return parseGeminiJson(raw)
    }

    private fun parseGeminiJson(raw: String): SnapResult? {
        val cleaned = raw
            .removePrefix("```json")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
        val start = cleaned.indexOf('{')
        val end = cleaned.lastIndexOf('}')
        if (start < 0 || end <= start) return null

        return try {
            val json = JSONObject(cleaned.substring(start, end + 1))
            val title = json.optString("title", "").trim().ifEmpty { "Quick Expense" }
            val catRaw = json.optString("category", "Other").trim()
            val category = mapCategoryName(catRaw)
            val amount = if (!json.isNull("amount")) {
                json.optLong("amount", 0L).takeIf { it > 0L }
            } else {
                null
            }
            SnapResult(
                title = title,
                category = category,
                amount = amount,
                usedCloudAi = true
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun mapCategoryName(name: String): Category {
        return when (name.lowercase()) {
            "food", "foods", "dining", "snack", "snacks", "grocery" -> Category.FOOD
            "transport", "travel", "ride", "commute" -> Category.TRANSPORT
            "shopping", "clothes", "clothing", "fashion" -> Category.SHOPPING
            "bills", "bill", "utility", "utilities", "recharge" -> Category.BILLS
            "leisure", "entertainment", "fun", "movies", "games" -> Category.LEISURE
            "education", "study", "books", "stationery" -> Category.EDUCATION
            "health", "medical", "medicine", "pharmacy" -> Category.HEALTH
            else -> Category.OTHER
        }
    }

    private fun scaleDown(bitmap: Bitmap, maxDim: Int): Bitmap {
        val largest = max(bitmap.width, bitmap.height)
        if (largest <= maxDim) return bitmap
        val ratio = maxDim.toFloat() / largest.toFloat()
        val w = (bitmap.width * ratio).toInt().coerceAtLeast(1)
        val h = (bitmap.height * ratio).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bitmap, w, h, true)
    }
}
