package com.example.expensetracker

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.GenerativeBackend
import com.google.firebase.ai.type.content
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.label.ImageLabeling
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.json.JSONObject
import kotlin.math.max

/**
 * Identifies an item or receipt from a photo using Firebase AI (Gemini) when online,
 * with automatic fallback to on-device ML Kit Image Labeling when offline.
 */
object SmartSnapAnalyzer {

    data class SnapResult(
        val title: String,
        val category: Category,
        val amount: Long? = null,
        val usedCloudAi: Boolean = false
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mainHandler = Handler(Looper.getMainLooper())

    fun analyze(bitmap: Bitmap, onResult: (SnapResult) -> Unit) {
        val scaled = scaleDown(bitmap, 1280)
        scope.launch {
            val cloud = tryGemini(scaled)
            if (cloud != null) {
                mainHandler.post { onResult(cloud) }
            } else {
                runMlKitFallback(scaled, onResult)
            }
        }
    }

    private suspend fun tryGemini(bitmap: Bitmap): SnapResult? {
        return try {
            val model = Firebase.ai(backend = GenerativeBackend.googleAI())
                .generativeModel("gemini-2.5-flash")
            val prompt = """
                Identify the main expense item or service in this photo for a Bangladeshi expense tracker.
                If the photo shows a printed receipt, bill, invoice, or mobile payment screen, READ its text and use the merchant/main item as title and the grand total as amount.
                The image may be rotated, blurry, or low-light: do your best.
                Examples: Chips, Cha, Burger, Biryani, Rickshaw, CNG, Bus, Medicine, T-shirt, Notebook, Receipt item.
                Reply with ONLY valid JSON (no markdown, no explanation):
                {"title":"Short 1-3 word item name","category":"Food|Transport|Shopping|Bills|Leisure|Education|Health|Other","amount":null}
                Set "amount" to an integer in BDT ONLY if a clear total price or price tag is visible; otherwise null.
            """.trimIndent()

            val response = model.generateContent(
                content {
                    image(bitmap)
                    text(prompt)
                }
            )
            val raw = response.text?.trim().orEmpty()
            if (raw.isEmpty()) return null
            parseGeminiJson(raw)
        } catch (_: Exception) {
            null
        }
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

    private fun runMlKitFallback(bitmap: Bitmap, onResult: (SnapResult) -> Unit) {
        val image = InputImage.fromBitmap(bitmap, 0)
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
            .process(image)
            .addOnSuccessListener { visionText ->
                val ocr = parseOcrText(visionText.text)
                if (ocr != null) {
                    mainHandler.post { onResult(ocr) }
                } else {
                    runImageLabeling(bitmap, onResult)
                }
            }
            .addOnFailureListener { runImageLabeling(bitmap, onResult) }
    }

    private val OCR_AMOUNT_REGEX = Regex(
        """(?:total|grand\s*total|net\s*amount|payable|amount|bdt|tk\.?|taka|৳)\s*[:\-]?\s*([0-9][0-9,]*(?:\.[0-9]{1,2})?)""",
        RegexOption.IGNORE_CASE
    )

    private fun parseOcrText(raw: String): SnapResult? {
        val text = raw.trim()
        if (text.length < 4) return null

        val amount = OCR_AMOUNT_REGEX.findAll(text)
            .mapNotNull { it.groupValues[1].replace(",", "").toDoubleOrNull()?.toLong() }
            .filter { it in 1..10_000_000 }
            .maxOrNull()

        val low = text.lowercase()
        val category = when {
            Regex("restaurant|cafe|food|burger|pizza|kfc|tea|coffee|chicken|biryani|bakery|chaldal|shwapno|agora").containsMatchIn(low) -> Category.FOOD
            Regex("uber|pathao|fuel|petrol|ticket|bus|train|fare").containsMatchIn(low) -> Category.TRANSPORT
            Regex("pharmacy|medicine|hospital|clinic|diagnostic|tablet").containsMatchIn(low) -> Category.HEALTH
            Regex("desco|dpdc|wasa|titas|bill|electric|internet|recharge").containsMatchIn(low) -> Category.BILLS
            Regex("book|stationery|school|tuition").containsMatchIn(low) -> Category.EDUCATION
            Regex("mall|shop|fashion|garments|daraz|store").containsMatchIn(low) -> Category.SHOPPING
            else -> Category.OTHER
        }

        val title = text.lines()
            .map { it.trim() }
            .firstOrNull { line ->
                line.length in 3..28 &&
                    line.count { it.isLetter() } >= 3 &&
                    !line.contains(Regex("[0-9]{4,}")) &&
                    !line.contains(Regex("(?i)invoice|receipt|date|time|tel|phone|vat|bin"))
            }
            ?.lowercase()
            ?.split(" ")
            ?.joinToString(" ") { w -> w.replaceFirstChar { it.uppercase() } }
            ?: category.label

        if (amount == null && category == Category.OTHER) return null
        return SnapResult(title = title, category = category, amount = amount, usedCloudAi = false)
    }

    private fun runImageLabeling(bitmap: Bitmap, onResult: (SnapResult) -> Unit) {
        val image = InputImage.fromBitmap(bitmap, 0)
        val labeler = ImageLabeling.getClient(ImageLabelerOptions.DEFAULT_OPTIONS)
        labeler.process(image)
            .addOnSuccessListener { labels ->
                val best = labels
                    .filter { it.confidence >= 0.45f }
                    .sortedByDescending { it.confidence }

                var chosenCategory = Category.OTHER
                var chosenTitle = "Quick Expense"

                for (label in best) {
                    val text = label.text.trim()
                    val cat = mapMlKitLabelToCategory(text)
                    if (cat != Category.OTHER) {
                        chosenCategory = cat
                        chosenTitle = prettifyLabel(text)
                        break
                    }
                }
                if (chosenTitle == "Quick Expense" && best.isNotEmpty()) {
                    chosenTitle = prettifyLabel(best.first().text.trim())
                }

                mainHandler.post {
                    onResult(
                        SnapResult(
                            title = chosenTitle,
                            category = chosenCategory,
                            amount = null,
                            usedCloudAi = false
                        )
                    )
                }
            }
            .addOnFailureListener {
                mainHandler.post {
                    onResult(
                        SnapResult(
                            title = "Quick Expense",
                            category = Category.OTHER,
                            amount = null,
                            usedCloudAi = false
                        )
                    )
                }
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

    private fun mapMlKitLabelToCategory(label: String): Category {
        val low = label.lowercase()
        return when {
            low in setOf(
                "food", "snack", "junk food", "fast food", "meal", "dish", "cuisine",
                "drink", "beverage", "coffee", "tea", "fruit", "vegetable", "dessert",
                "bread", "cake", "baked goods", "bottle"
            ) || low.contains("food") || low.contains("drink") -> Category.FOOD

            low in setOf(
                "vehicle", "car", "bicycle", "wheel", "tire", "motorcycle", "bus",
                "train", "taxi", "transport", "transportation", "auto part"
            ) || low.contains("vehicle") || low.contains("cycle") -> Category.TRANSPORT

            low in setOf(
                "clothing", "shoe", "footwear", "bag", "handbag", "watch", "glasses",
                "sunglasses", "jeans", "shirt", "hat", "fashion", "outerwear"
            ) || low.contains("cloth") -> Category.SHOPPING

            low in setOf(
                "book", "paper", "pen", "notebook", "laptop", "computer", "desk",
                "stationary", "stationery"
            ) -> Category.EDUCATION

            low in setOf(
                "medicine", "pill", "medical", "stethoscope", "bandage"
            ) -> Category.HEALTH

            low in setOf(
                "toy", "game", "musical instrument", "guitar", "ball", "sports"
            ) -> Category.LEISURE

            else -> Category.OTHER
        }
    }

    private fun prettifyLabel(raw: String): String {
        return when (raw.lowercase()) {
            "junk food", "fast food", "snack" -> "Snacks"
            "baked goods" -> "Bakery"
            "beverage", "drink" -> "Drink"
            "bicycle", "wheel" -> "Ride"
            "vehicle", "car" -> "Transport"
            "footwear", "shoe" -> "Shoes"
            "clothing", "outerwear" -> "Clothes"
            else -> raw.replaceFirstChar { it.uppercase() }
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
