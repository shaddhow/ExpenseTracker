package com.example.expensetracker

import android.os.Handler
import android.os.Looper
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.GenerativeBackend
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.util.Locale
import kotlin.math.roundToLong

/**
 * Parses Bangladeshi MFS (bKash, Nagad, Rocket, Upay, CellFin, Tap) and Bank/Card
 * SMS or notification messages into structured transactions, with Gemini AI fallback.
 */
object MfsTransactionParser {

    data class ParsedMfsTx(
        val provider: String,
        val actionLabel: String,
        val title: String,
        val category: Category,
        val amount: Long,
        val fee: Long = 0L,
        val isIncome: Boolean = false,
        val trxId: String? = null
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mainHandler by lazy { Handler(Looper.getMainLooper()) }

    private val AMOUNT_REGEX = Regex(
        """(?:bdt|tk\.?|taka|৳)\s*([0-9][0-9,]*(?:\.[0-9]{1,2})?)""",
        RegexOption.IGNORE_CASE
    )
    private val FEE_REGEX = Regex(
        """(?:fee|charge|vat|comm(?:ission)?)\s*(?:is|of|:)?\s*(?:bdt|tk\.?|taka|৳)?\s*([0-9][0-9,]*(?:\.[0-9]{1,2})?)""",
        RegexOption.IGNORE_CASE
    )
    private val TRX_ID_REGEX = Regex(
        """(?:trxid|txnid|trx\s*id|ref(?:\s*no)?)\s*[:#]?\s*([A-Z0-9]{5,20})""",
        RegexOption.IGNORE_CASE
    )
    private val MERCHANT_TO_REGEX = Regex(
        """\b(?:to|at|merchant)\s+([A-Za-z0-9][A-Za-z0-9 .&'_-]{1,30}?)(?=\s+(?:on|at|via|fee|charge|trxid|txnid|balance|bal|ref|tk|bdt|$)|[.,\n]|$)""",
        RegexOption.IGNORE_CASE
    )

    private val PROVIDERS = listOf(
        "bkash" to "bKash",
        "nagad" to "Nagad",
        "rocket" to "Rocket",
        "upay" to "Upay",
        "cellfin" to "CellFin",
        "tap" to "Tap",
        "dbbl" to "DBBL",
        "dutch-bangla" to "DBBL",
        "brac" to "BRAC Bank",
        "city bank" to "City Bank",
        "citytouch" to "City Bank",
        "ebl" to "EBL",
        "islami bank" to "Islami Bank",
        "ucb" to "UCB",
        "mtb" to "MTB",
        "prime bank" to "Prime Bank",
        "trust bank" to "Trust Bank",
        "pubali" to "Pubali Bank",
        "sonali" to "Sonali Bank",
        "bank asia" to "Bank Asia",
        "visa" to "Visa Card",
        "mastercard" to "Mastercard"
    )

    private val BILLERS = listOf(
        "desco", "dpdc", "nesco", "wzpdcl", "bpdb", "reb", "polli bidyut",
        "wasa", "titas", "bakhrabad", "jalalabad", "karnaphuli", "akash",
        "amberit", "link3", "carnival", "grameenphone", "robi", "banglalink",
        "teletalk", "airtel", "skitto"
    )

    fun looksLikeFinancialAlert(text: String): Boolean {
        val low = text.lowercase(Locale.ROOT)
        val hasProviderOrTerm = PROVIDERS.any { low.contains(it.first) } ||
            low.contains("trxid") || low.contains("txnid") ||
            low.contains("cash out") || low.contains("cash in") ||
            low.contains("send money") || low.contains("pay bill") ||
            low.contains("bill payment") || low.contains("debited") ||
            low.contains("credited") || low.contains("mobile recharge")
        val hasMoney = AMOUNT_REGEX.containsMatchIn(text)
        return hasProviderOrTerm && hasMoney
    }

    fun parseLocal(text: String): ParsedMfsTx? {
        if (text.isBlank()) return null
        val low = text.lowercase(Locale.ROOT)

        // Ignore OTP / verification messages
        if (low.contains("otp") || low.contains("verification code") || low.contains("pin is")) {
            return null
        }

        val amount = extractFirstAmount(text) ?: return null
        if (amount <= 0L) return null

        val fee = extractFee(text)
        val trxId = TRX_ID_REGEX.find(text)?.groupValues?.getOrNull(1)?.uppercase(Locale.ROOT)
        val provider = PROVIDERS.firstOrNull { low.contains(it.first) }?.second ?: "Bank/Wallet"

        val isIncome = when {
            low.contains("cash in") || low.contains("cash-in") ||
                low.contains("you have received") || low.contains("received tk") ||
                low.contains("received bdt") || low.contains("credited") ||
                low.contains("deposited") || low.contains("cashback") ||
                low.contains("refund") || low.contains("salary") -> true
            else -> false
        }

        val actionLabel = when {
            low.contains("cash out") || low.contains("cash-out") -> "Cash Out"
            low.contains("pay bill") || low.contains("bill payment") || BILLERS.any { low.contains(it) } -> "Pay Bill"
            low.contains("recharge") || low.contains("top-up") || low.contains("topup") -> "Recharge"
            low.contains("send money") || low.contains("transferred") -> "Send Money"
            low.contains("payment") || low.contains("paid") || low.contains("purchase") || low.contains("pos") -> "Payment"
            low.contains("atm") || low.contains("withdrawn") -> "ATM Withdrawal"
            low.contains("cash in") || low.contains("cash-in") -> "Cash In"
            low.contains("received") -> "Received"
            low.contains("cashback") -> "Cashback"
            low.contains("credited") || low.contains("deposited") -> "Credited"
            low.contains("debited") -> "Debited"
            isIncome -> "Income"
            else -> "Payment"
        }

        val merchant = extractMerchant(text, actionLabel, low)
        val title = when {
            isIncome && merchant != null -> "$provider $actionLabel ($merchant)"
            isIncome -> "$provider $actionLabel"
            merchant != null -> "$merchant ($provider)"
            else -> "$provider $actionLabel"
        }

        val category = when {
            isIncome -> Category.INCOME
            actionLabel == "Pay Bill" || actionLabel == "Recharge" -> Category.BILLS
            merchant != null -> inferCategoryFromText("$merchant $low")
            else -> inferCategoryFromText(low)
        }

        return ParsedMfsTx(
            provider = provider,
            actionLabel = actionLabel,
            title = title,
            category = category,
            amount = amount,
            fee = if (fee == amount) 0L else fee,
            isIncome = isIncome,
            trxId = trxId
        )
    }

    fun parseAsync(text: String, allowAiFallback: Boolean = true, onResult: (ParsedMfsTx?) -> Unit) {
        val local = parseLocal(text)
        if (local != null || !allowAiFallback) {
            onResult(local)
            return
        }
        scope.launch {
            val aiResult = tryGeminiParse(text)
            mainHandler.post { onResult(aiResult) }
        }
    }

    private suspend fun tryGeminiParse(text: String): ParsedMfsTx? {
        return try {
            val model = Firebase.ai(backend = GenerativeBackend.googleAI())
                .generativeModel("gemini-3.5-flash-lite")
            val prompt = """
                Parse this Bangladeshi mobile wallet (bKash, Nagad, Rocket, Upay, CellFin) or bank/card SMS/notification into JSON.
                Message: "$text"
                Reply ONLY with valid JSON (no markdown):
                {"provider":"bKash|Nagad|Rocket|Bank","action":"Cash Out|Payment|Pay Bill|Send Money|Recharge|Cash In|Credited","title":"concise title","category":"Food|Transport|Shopping|Bills|Leisure|Education|Health|Other|Income","amount":0,"fee":0,"isIncome":false,"trxId":null}
                If this is an OTP or not a real financial transaction, return {"amount":0}.
            """.trimIndent()
            val raw = model.generateContent(prompt).text?.trim().orEmpty()
            val start = raw.indexOf('{')
            val end = raw.lastIndexOf('}')
            if (start < 0 || end <= start) return null
            val json = JSONObject(raw.substring(start, end + 1))
            val amount = json.optLong("amount", 0L)
            if (amount <= 0L) return null
            val isIncome = json.optBoolean("isIncome", false)
            val catName = json.optString("category", "Other")
            val category = if (isIncome) Category.INCOME else mapCategory(catName)
            ParsedMfsTx(
                provider = json.optString("provider", "Wallet").ifBlank { "Wallet" },
                actionLabel = json.optString("action", "Payment").ifBlank { "Payment" },
                title = json.optString("title", "Transaction").ifBlank { "Transaction" },
                category = category,
                amount = amount,
                fee = json.optLong("fee", 0L).coerceAtLeast(0L),
                isIncome = isIncome,
                trxId = json.optString("trxId", "").takeIf { it.isNotBlank() && it != "null" }
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun extractFirstAmount(text: String): Long? {
        val match = AMOUNT_REGEX.find(text) ?: return null
        val numStr = match.groupValues[1].replace(",", "")
        return numStr.toDoubleOrNull()?.roundToLong()
    }

    private fun extractFee(text: String): Long {
        val match = FEE_REGEX.find(text) ?: return 0L
        val numStr = match.groupValues[1].replace(",", "")
        return numStr.toDoubleOrNull()?.roundToLong() ?: 0L
    }

    private fun extractMerchant(text: String, actionLabel: String, low: String): String? {
        val matchedBiller = BILLERS.firstOrNull { low.contains(it) }
        if (matchedBiller != null) {
            return matchedBiller.uppercase(Locale.ROOT)
        }
        val m = MERCHANT_TO_REGEX.find(text)?.groupValues?.getOrNull(1)?.trim() ?: return null
        // Ignore raw phone numbers like 01712345678 unless it's Send Money
        val digitsOnly = m.replace(Regex("[^0-9]"), "")
        if (digitsOnly.length >= 10 && actionLabel != "Send Money") return null
        return m.takeIf { it.length >= 2 }
    }

    private fun inferCategoryFromText(low: String): Category {
        return when {
            low.contains("food") || low.contains("panda") || low.contains("kfc") ||
                low.contains("burger") || low.contains("pizza") || low.contains("cafe") ||
                low.contains("restaurant") || low.contains("chaldal") || low.contains("shwapno") ||
                low.contains("unimart") || low.contains("meena") || low.contains("agora") -> Category.FOOD
            low.contains("uber") || low.contains("pathao") || low.contains("obhai") ||
                low.contains("shohoz") || low.contains("bus") || low.contains("train") ||
                low.contains("fuel") || low.contains("metro") -> Category.TRANSPORT
            low.contains("aarong") || low.contains("daraz") || low.contains("bata") ||
                low.contains("apex") || low.contains("ecstasy") || low.contains("yellow") -> Category.SHOPPING
            low.contains("pharmacy") || low.contains("lazz") || low.contains("hospital") ||
                low.contains("clinic") || low.contains("diagnostic") -> Category.HEALTH
            low.contains("cineplex") || low.contains("netflix") || low.contains("spotify") -> Category.LEISURE
            low.contains("bill") || low.contains("recharge") || low.contains("internet") -> Category.BILLS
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
