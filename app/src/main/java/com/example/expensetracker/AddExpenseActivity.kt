package com.example.expensetracker

import android.Manifest
import android.app.Activity
import android.app.DatePickerDialog
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.speech.RecognizerIntent
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.google.android.material.button.MaterialButton
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

class AddExpenseActivity : AppCompatActivity() {

    private data class IncomeSource(val label: String, val iconRes: Int, val colorRes: Int)

    private var selectedType: String = "EXPENSE"
    private var selectedCategory: Category = Category.FOOD
    private var selectedIncomeIndex: Int = 0
    private val calendar: Calendar = Calendar.getInstance()
    private var editTxId: Long = -1L
    private var pendingCustomIconKey: String? = null
    private var onSnapBitmapReady: ((Bitmap) -> Unit)? = null
    private var onVoiceTranscriptReady: ((String) -> Unit)? = null

    private val voiceSpeechLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val transcript = result.data
                ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull()
                ?.trim()
                .orEmpty()
            if (transcript.isNotEmpty()) {
                onVoiceTranscriptReady?.invoke(transcript)
            } else {
                Toast.makeText(this, "No speech detected", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private val voicePermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            launchVoiceRecognizer()
        } else {
            Toast.makeText(this, "Microphone permission denied", Toast.LENGTH_SHORT).show()
        }
    }

    private var pendingCaptureUri: Uri? = null

    private val snapCameraLauncher = registerForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { success ->
        val uri = pendingCaptureUri
        if (success && uri != null) {
            val bitmap = SnapImageUtils.decodeBitmap(this, uri)
            if (bitmap != null) onSnapBitmapReady?.invoke(bitmap)
            else Toast.makeText(this, "Could not read captured photo", Toast.LENGTH_SHORT).show()
        }
    }

    private val snapGalleryLauncher = registerForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            val bitmap = SnapImageUtils.decodeBitmap(this, uri)
            if (bitmap != null) {
                onSnapBitmapReady?.invoke(bitmap)
            } else {
                Toast.makeText(this, "Could not read selected image", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private val snapCameraPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            launchSnapCamera()
        } else {
            Toast.makeText(this, "Camera permission denied", Toast.LENGTH_SHORT).show()
        }
    }

    private fun launchSnapCamera() {
        val uri = SnapImageUtils.createCaptureUri(this)
        pendingCaptureUri = uri
        snapCameraLauncher.launch(uri)
    }

    private val incomeSources = listOf(
        IncomeSource("Salary", R.drawable.ic_kw_card, R.color.income),
        IncomeSource("Pocket", R.drawable.ic_quick_budget, R.color.accent_text),
        IncomeSource("Freelance", R.drawable.ic_kw_laptop, R.color.sky),
        IncomeSource("Tuition", R.drawable.ic_cat_education, R.color.cat_teal),
        IncomeSource("Bonus", R.drawable.ic_kw_bolt, R.color.amber),
        IncomeSource("Gift", R.drawable.ic_kw_gift, R.color.expense),
        IncomeSource("Business", R.drawable.ic_kw_grocery, R.color.cat_violet),
        IncomeSource("Other", R.drawable.ic_cat_other, R.color.text_secondary)
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_add_expense)
        findViewById<View>(R.id.addExpenseRoot).applySystemBarInsets()

        findViewById<ImageView>(R.id.btnClose).setOnClickListener { finish() }
        val btnAddAiSnap = findViewById<View>(R.id.btnAddAiSnap)
        val btnAddVoiceLog = findViewById<View>(R.id.btnAddVoiceLog)
        val btnAddPasteSms = findViewById<View>(R.id.btnAddPasteSms)

        // Segmented Type Toggle
        val toggleExpense = findViewById<TextView>(R.id.toggleExpense)
        val toggleIncome = findViewById<TextView>(R.id.toggleIncome)
        val toggleTransfer = findViewById<TextView>(R.id.toggleTransfer)
        val tvCategorySectionLabel = findViewById<TextView>(R.id.tvCategorySectionLabel)
        val btnSave = findViewById<MaterialButton>(R.id.btnSaveTransaction)
        val etNote = findViewById<EditText>(R.id.etNote)
        val typeTabs = listOf(toggleExpense to "EXPENSE", toggleIncome to "INCOME", toggleTransfer to "TRANSFER")

        // Category / Source 4x2 Grid
        val categories = listOf(
            Triple(findViewById<LinearLayout>(R.id.catFood), findViewById<ImageView>(R.id.iconFood), findViewById<TextView>(R.id.tvCatFood) to Category.FOOD),
            Triple(findViewById<LinearLayout>(R.id.catTransport), findViewById<ImageView>(R.id.iconTransport), findViewById<TextView>(R.id.tvCatTransport) to Category.TRANSPORT),
            Triple(findViewById<LinearLayout>(R.id.catShopping), findViewById<ImageView>(R.id.iconShopping), findViewById<TextView>(R.id.tvCatShopping) to Category.SHOPPING),
            Triple(findViewById<LinearLayout>(R.id.catBills), findViewById<ImageView>(R.id.iconBills), findViewById<TextView>(R.id.tvCatBills) to Category.BILLS),
            Triple(findViewById<LinearLayout>(R.id.catLeisure), findViewById<ImageView>(R.id.iconLeisure), findViewById<TextView>(R.id.tvCatLeisure) to Category.LEISURE),
            Triple(findViewById<LinearLayout>(R.id.catEducation), findViewById<ImageView>(R.id.iconEducation), findViewById<TextView>(R.id.tvCatEducation) to Category.EDUCATION),
            Triple(findViewById<LinearLayout>(R.id.catHealth), findViewById<ImageView>(R.id.iconHealth), findViewById<TextView>(R.id.tvCatHealth) to Category.HEALTH),
            Triple(findViewById<LinearLayout>(R.id.catOther), findViewById<ImageView>(R.id.iconOther), findViewById<TextView>(R.id.tvCatOther) to Category.OTHER)
        )

        val iconOther = findViewById<ImageView>(R.id.iconOther)
        val btnPickCustomIcon = findViewById<ImageView>(R.id.btnPickCustomIcon)

        fun applyCustomIconPreview(key: String?) {
            SmartIconResolver.bindKeyPreview(btnPickCustomIcon, this, key, R.color.accent_text)
        }

        fun updateOtherLiveIcon(noteText: String) {
            val lucideSvg = SmartIconResolver.getCachedLucideSvg(this, pendingCustomIconKey)
            if (lucideSvg != null) {
                iconOther.clearColorFilter()
                iconOther.setImageDrawable(
                    LucideVectorDrawable(lucideSvg, ContextCompat.getColor(this, R.color.accent_text))
                )
                return
            }
            val customChoice = SmartIconResolver.findChoice(pendingCustomIconKey)
            if (customChoice != null) {
                iconOther.setImageResource(customChoice.iconRes)
                if (customChoice.preserveOriginalColors) iconOther.clearColorFilter()
                else iconOther.setColorFilter(ContextCompat.getColor(this, customChoice.colorRes))
                return
            }
            val match = SmartIconResolver.matchLocal(noteText, Category.OTHER)
            if (match != null) {
                iconOther.setImageResource(match.iconRes)
                if (match.preserveOriginalColors) {
                    iconOther.clearColorFilter()
                } else {
                    iconOther.setColorFilter(ContextCompat.getColor(this, match.colorRes))
                }
            } else {
                iconOther.setImageResource(Category.OTHER.icon)
                iconOther.setColorFilter(ContextCompat.getColor(this, R.color.text_secondary))
            }
        }

        fun renderGrid() {
            val activeColor = ContextCompat.getColor(this, R.color.text_primary)
            val inactiveColor = ContextCompat.getColor(this, R.color.text_secondary)
            val isIncomeMode = selectedType == "INCOME"

            categories.forEachIndexed { index, (tile, icon, textPair) ->
                val (label, cat) = textPair
                if (isIncomeMode) {
                    val src = incomeSources[index]
                    val isSelected = index == selectedIncomeIndex
                    tile.setBackgroundResource(if (isSelected) R.drawable.bg_tag_selected else R.drawable.bg_tag_unselected)
                    label.text = src.label
                    label.setTextColor(if (isSelected) activeColor else inactiveColor)
                    if (index == 7 && (pendingCustomIconKey != null || etNote.text.isNotEmpty())) {
                        updateOtherLiveIcon(etNote.text.toString())
                    } else {
                        icon.setImageResource(src.iconRes)
                        icon.setColorFilter(ContextCompat.getColor(this, src.colorRes))
                    }
                    icon.alpha = if (isSelected) 1f else 0.78f
                } else {
                    val isSelected = cat == selectedCategory
                    tile.setBackgroundResource(if (isSelected) R.drawable.bg_tag_selected else R.drawable.bg_tag_unselected)
                    label.text = cat.label
                    label.setTextColor(if (isSelected) activeColor else inactiveColor)
                    if (cat == Category.OTHER) {
                        updateOtherLiveIcon(etNote.text.toString())
                    } else {
                        icon.setImageResource(cat.icon)
                        icon.setColorFilter(ContextCompat.getColor(this, SmartIconResolver.categoryColorRes(cat)))
                    }
                    icon.alpha = if (isSelected) 1f else 0.78f
                }
            }
        }

        fun updateTypeSelection(type: String) {
            selectedType = type
            val primaryColor = ContextCompat.getColor(this, R.color.text_primary)
            val secondaryColor = ContextCompat.getColor(this, R.color.text_secondary)
            typeTabs.forEach { (tab, tabType) ->
                val isSelected = tabType == type
                tab.setBackgroundResource(
                    if (isSelected) R.drawable.bg_segment_expense_selected
                    else R.drawable.bg_segment_unselected
                )
                tab.elevation = if (isSelected) 4f else 0f
                tab.setTextColor(if (isSelected) primaryColor else secondaryColor)
            }
            val verb = if (editTxId > 0L) "Update" else "Save"
            when (type) {
                "INCOME" -> {
                    tvCategorySectionLabel.text = "Income source"
                    btnSave.text = "$verb Income"
                    etNote.hint = "Add a note (e.g. Monthly salary)"
                }
                "TRANSFER" -> {
                    tvCategorySectionLabel.text = "Category"
                    btnSave.text = "$verb Transfer"
                    etNote.hint = "Add a note (optional)"
                }
                else -> {
                    tvCategorySectionLabel.text = "Category"
                    btnSave.text = "$verb Expense"
                    etNote.hint = "Add a note (optional)"
                }
            }
            renderGrid()
        }

        typeTabs.forEach { (tab, tabType) ->
            tab.setOnClickListener {
                HapticHelper.tap(tab)
                updateTypeSelection(tabType)
            }
        }

        fun selectCategory(category: Category) {
            selectedCategory = category
            renderGrid()
            if (category == Category.OTHER) {
                etNote.hint = "What is this for? (e.g. Gift, WiFi, Gym)"
                etNote.requestFocus()
            } else {
                etNote.hint = "Add a note (optional)"
            }
        }

        categories.forEachIndexed { index, (tile, _, textPair) ->
            tile.setOnClickListener {
                HapticHelper.tap(tile)
                if (selectedType == "INCOME") {
                    selectedIncomeIndex = index
                    renderGrid()
                    if (index == 7) {
                        etNote.hint = "Where is this income from?"
                        etNote.requestFocus()
                    }
                } else {
                    selectCategory(textPair.second)
                }
            }
        }

        intent.getStringExtra(EXTRA_INITIAL_TYPE)?.let { initial ->
            if (initial == "INCOME" || initial == "EXPENSE" || initial == "TRANSFER") {
                selectedType = initial
            }
        }
        updateTypeSelection(selectedType)

        etNote.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                if ((selectedType == "INCOME" && selectedIncomeIndex == 7) ||
                    (selectedType != "INCOME" && selectedCategory == Category.OTHER)
                ) {
                    updateOtherLiveIcon(s?.toString().orEmpty())
                }
            }
        })

        btnPickCustomIcon.setOnClickListener {
            AppDialogs.showIconPickerSheet(this) { key ->
                pendingCustomIconKey = key
                applyCustomIconPreview(key)
                updateOtherLiveIcon(etNote.text.toString())
            }
        }

        // Date Picker
        val initialDateMillis = intent.getLongExtra(EXTRA_INITIAL_DATE_MILLIS, -1L)
        if (initialDateMillis > 0L) {
            calendar.timeInMillis = initialDateMillis
        }
        val tvSelectedDate = findViewById<TextView>(R.id.tvSelectedDate)
        val dateFormat = SimpleDateFormat("d MMM yyyy", Locale.getDefault())
        tvSelectedDate.text = dateFormat.format(calendar.time)

        findViewById<LinearLayout>(R.id.layoutDateSelect).setOnClickListener {
            DatePickerDialog(
                this,
                { _, year, month, dayOfMonth ->
                    calendar.set(Calendar.YEAR, year)
                    calendar.set(Calendar.MONTH, month)
                    calendar.set(Calendar.DAY_OF_MONTH, dayOfMonth)
                    tvSelectedDate.text = dateFormat.format(calendar.time)
                },
                calendar.get(Calendar.YEAR),
                calendar.get(Calendar.MONTH),
                calendar.get(Calendar.DAY_OF_MONTH)
            ).show()
        }

        // Save / Update Button -> Persist to SQLite database
        val etBigAmount = findViewById<EditText>(R.id.etBigAmount)
        val tvTitle = findViewById<TextView>(R.id.tvAddTxTitle)

        editTxId = intent.getLongExtra(EXTRA_EDIT_TX_ID, -1L)
        if (editTxId > 0L) {
            val existing = TransactionRepository.getById(this, editTxId)
            if (existing != null) {
                tvTitle.text = "Edit Transaction"
                etBigAmount.setText(existing.amount.toString())
                etNote.setText(existing.title)
                if (existing.isIncome) {
                    val idx = incomeSources.indexOfFirst {
                        existing.title.contains(it.label, ignoreCase = true)
                    }
                    selectedIncomeIndex = if (idx >= 0) idx else 0
                    updateTypeSelection("INCOME")
                } else {
                    if (existing.category != Category.INCOME) {
                        selectedCategory = existing.category
                    }
                    updateTypeSelection("EXPENSE")
                }
                calendar.timeInMillis = existing.timeMillis
                tvSelectedDate.text = dateFormat.format(calendar.time)
                pendingCustomIconKey = SmartIconResolver.getCustomIconKey(this, editTxId)
                applyCustomIconPreview(pendingCustomIconKey)
                renderGrid()
            } else {
                editTxId = -1L
            }
        } else {
            val prefillTitle = intent.getStringExtra(EXTRA_PREFILL_TITLE)
            val prefillCatName = intent.getStringExtra(EXTRA_PREFILL_CATEGORY)
            val prefillAmount = intent.getLongExtra(EXTRA_PREFILL_AMOUNT, -1L)
            if (!prefillTitle.isNullOrEmpty()) {
                etNote.setText(prefillTitle)
                etNote.setSelection(prefillTitle.length)
            }
            if (!prefillCatName.isNullOrEmpty()) {
                val cat = Category.entries.firstOrNull { it.name == prefillCatName }
                if (cat != null && cat != Category.INCOME) {
                    selectedCategory = cat
                    updateTypeSelection("EXPENSE")
                }
            }
            if (prefillAmount > 0L) {
                val amtStr = prefillAmount.toString()
                etBigAmount.setText(amtStr)
                etBigAmount.setSelection(amtStr.length)
            }
        }

        onSnapBitmapReady = { bitmap ->
            if (!SmartSnapAnalyzer.isOnline(this)) {
                Toast.makeText(
                    this,
                    "AI Scan needs internet. Connect to Wi-Fi or mobile data.",
                    Toast.LENGTH_LONG
                ).show()
            } else {
                val loading = AppDialogs.showSnapAnalyzingDialog(this, bitmap)
                SmartSnapAnalyzer.analyze(this, bitmap) { result, errorMsg ->
                    if (!isFinishing && !isDestroyed) {
                        loading.dismiss()
                        if (result == null) {
                            Toast.makeText(
                                this,
                                errorMsg ?: "Could not identify item",
                                Toast.LENGTH_LONG
                            ).show()
                            return@analyze
                        }
                        etNote.setText(result.title)
                        etNote.setSelection(result.title.length)
                        if (result.category != Category.INCOME) {
                            selectedCategory = result.category
                        }
                        updateTypeSelection("EXPENSE")
                        if (result.amount != null && result.amount > 0L) {
                            val amtStr = result.amount.toString()
                            etBigAmount.setText(amtStr)
                            etBigAmount.setSelection(amtStr.length)
                        } else {
                            etBigAmount.requestFocus()
                        }
                        HapticHelper.confirm(btnAddAiSnap)
                        Toast.makeText(
                            this,
                            "Detected: ${result.title} (${result.category.label})",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            }
        }

        btnAddAiSnap.setOnClickListener {
            HapticHelper.tap(it)
            AppDialogs.showPhotoOptionsSheet(
                context = this,
                hasPhoto = false,
                onTakePhoto = {
                    val granted = ContextCompat.checkSelfPermission(
                        this,
                        Manifest.permission.CAMERA
                    ) == PackageManager.PERMISSION_GRANTED
                    if (granted) {
                        launchSnapCamera()
                    } else {
                        AppDialogs.showPermissionDialog(
                            context = this,
                            iconRes = R.drawable.ic_camera,
                            title = "Allow camera access?",
                            message = "SpendSnap uses the camera to scan items and receipts for quick logging.",
                            onAllow = { snapCameraPermissionLauncher.launch(Manifest.permission.CAMERA) }
                        )
                    }
                },
                onChooseGallery = { snapGalleryLauncher.launch("image/*") },
                onRemovePhoto = {}
            )
        }

        onVoiceTranscriptReady = { transcript ->
            Toast.makeText(this, "Parsing voice...", Toast.LENGTH_SHORT).show()
            SmartVoiceParser.parse(transcript) { items ->
                if (isFinishing || isDestroyed) return@parse
                if (items.isEmpty()) {
                    Toast.makeText(this, "Could not understand \"$transcript\"", Toast.LENGTH_LONG).show()
                    return@parse
                }
                if (items.size == 1) {
                    val single = items.first()
                    etNote.setText(single.title)
                    etNote.setSelection(single.title.length)
                    if (single.isIncome) {
                        updateTypeSelection("INCOME")
                    } else {
                        selectedCategory = single.category
                        updateTypeSelection("EXPENSE")
                    }
                    if (single.amount > 0L) {
                        val amtStr = single.amount.toString()
                        etBigAmount.setText(amtStr)
                        etBigAmount.setSelection(amtStr.length)
                    } else {
                        etBigAmount.requestFocus()
                    }
                    HapticHelper.confirm(btnAddVoiceLog)
                    Toast.makeText(this, "Voice filled: ${single.title}", Toast.LENGTH_SHORT).show()
                } else {
                    val pricedItems = items.filter { it.amount > 0L }
                    if (pricedItems.isEmpty()) {
                        val first = items.first()
                        etNote.setText(first.title)
                        selectedCategory = first.category
                        updateTypeSelection("EXPENSE")
                        etBigAmount.requestFocus()
                        return@parse
                    }
                    AppDialogs.showVoiceReviewSheet(
                        context = this,
                        transcript = transcript,
                        items = pricedItems,
                        onSaveAll = { chosen ->
                            val nowMs = System.currentTimeMillis()
                            chosen.forEachIndexed { i, item ->
                                TransactionRepository.add(
                                    context = this,
                                    title = item.title,
                                    category = item.category,
                                    amount = item.amount,
                                    isIncome = item.isIncome,
                                    timeMillis = nowMs + i
                                )
                            }
                            NotificationHelper.checkAndNotifyBudget(this)
                            Toast.makeText(this, "Saved ${chosen.size} items from Voice", Toast.LENGTH_SHORT).show()
                            finish()
                        }
                    )
                }
            }
        }

        btnAddVoiceLog.setOnClickListener {
            HapticHelper.tap(it)
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
            if (granted) {
                launchVoiceRecognizer()
            } else {
                AppDialogs.showPermissionDialog(
                    context = this,
                    iconRes = R.drawable.ic_mic,
                    title = "Allow microphone access?",
                    message = "SpendSnap uses the microphone for Voice Log so you can speak expenses naturally.",
                    onAllow = { voicePermissionLauncher.launch(Manifest.permission.RECORD_AUDIO) }
                )
            }
        }

        btnAddPasteSms.setOnClickListener {
            HapticHelper.tap(it)
            val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            val clipText = clipboard?.primaryClip?.getItemAt(0)?.coerceToText(this)?.toString()?.trim()
            val prefillSms = clipText?.takeIf { MfsTransactionParser.looksLikeFinancialAlert(it) }

            AppDialogs.showPasteSmsSheet(
                context = this,
                initialSms = prefillSms,
                onAutoFill = { parsed, includeFee ->
                    val finalAmt = if (!parsed.isIncome && includeFee) parsed.amount + parsed.fee else parsed.amount
                    val finalTitle = if (!parsed.isIncome && includeFee && parsed.fee > 0L) {
                        "${parsed.title} (+৳${parsed.fee} fee)"
                    } else {
                        parsed.title
                    }
                    etNote.setText(finalTitle)
                    etNote.setSelection(finalTitle.length)
                    if (parsed.isIncome) {
                        updateTypeSelection("INCOME")
                    } else {
                        selectedCategory = parsed.category
                        updateTypeSelection("EXPENSE")
                    }
                    val amtStr = finalAmt.toString()
                    etBigAmount.setText(amtStr)
                    etBigAmount.setSelection(amtStr.length)
                },
                onSave = { parsed, includeFee ->
                    val dedupKey = parsed.trxId
                    if (dedupKey != null && UserManager.hasProcessedTrxId(this, dedupKey)) {
                        Toast.makeText(this, "TrxID $dedupKey was already logged", Toast.LENGTH_SHORT).show()
                        return@showPasteSmsSheet
                    }
                    if (dedupKey != null) UserManager.markProcessedTrxId(this, dedupKey)
                    val finalAmt = if (!parsed.isIncome && includeFee) parsed.amount + parsed.fee else parsed.amount
                    val finalTitle = if (!parsed.isIncome && includeFee && parsed.fee > 0L) {
                        "${parsed.title} (+৳${parsed.fee} fee)"
                    } else {
                        parsed.title
                    }
                    TransactionRepository.add(
                        context = this,
                        title = finalTitle,
                        category = parsed.category,
                        amount = finalAmt,
                        isIncome = parsed.isIncome,
                        timeMillis = calendar.timeInMillis
                    )
                    if (!parsed.isIncome) NotificationHelper.checkAndNotifyBudget(this)
                    Toast.makeText(this, "Saved ${Format.taka(finalAmt)}", Toast.LENGTH_SHORT).show()
                    finish()
                }
            )
        }

        btnSave.setOnClickListener {
            HapticHelper.confirm(it)
            val amount = etBigAmount.text.toString().trim().toLongOrNull()
            if (amount == null || amount <= 0) {
                etBigAmount.error = "Please enter a valid amount"
                etBigAmount.requestFocus()
                return@setOnClickListener
            }

            val isIncome = selectedType == "INCOME"
            val categoryToSave = if (isIncome) Category.INCOME else selectedCategory
            val note = etNote.text.toString().trim()
            val title = when {
                note.isNotEmpty() -> note
                isIncome -> incomeSources[selectedIncomeIndex].label
                selectedType == "TRANSFER" -> "Transfer (${categoryToSave.label})"
                else -> categoryToSave.label
            }

            if (editTxId > 0L) {
                TransactionRepository.update(
                    context = this,
                    id = editTxId,
                    title = title,
                    category = categoryToSave,
                    amount = amount,
                    isIncome = isIncome,
                    timeMillis = calendar.timeInMillis
                )
                SmartIconResolver.setCustomIconKey(this, editTxId, pendingCustomIconKey)
                NotificationHelper.checkAndNotifyBudget(this)
                Toast.makeText(this, "Updated ${Format.taka(amount)}", Toast.LENGTH_SHORT).show()
            } else {
                val newId = TransactionRepository.add(
                    context = this,
                    title = title,
                    category = categoryToSave,
                    amount = amount,
                    isIncome = isIncome,
                    timeMillis = calendar.timeInMillis
                )
                if (newId > 0L && pendingCustomIconKey != null) {
                    SmartIconResolver.setCustomIconKey(this, newId, pendingCustomIconKey)
                }
                NotificationHelper.checkAndNotifyBudget(this)
                Toast.makeText(this, "Saved ${Format.taka(amount)}", Toast.LENGTH_SHORT).show()
            }
            finish()
        }
    }

    private fun launchVoiceRecognizer() {
        if (android.speech.SpeechRecognizer.isRecognitionAvailable(this)) {
            AppDialogs.showVoiceListeningSheet(this) { transcript ->
                onVoiceTranscriptReady?.invoke(transcript)
            }
            return
        }
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-US")
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak expenses (e.g. Cha 20, Rickshaw 40)")
        }
        try {
            voiceSpeechLauncher.launch(intent)
        } catch (_: Exception) {
            Toast.makeText(this, "Voice input is not available on this device", Toast.LENGTH_SHORT).show()
        }
    }

    companion object {
        const val EXTRA_INITIAL_TYPE = "extra_initial_type"
        const val EXTRA_EDIT_TX_ID = "extra_edit_tx_id"
        const val EXTRA_INITIAL_DATE_MILLIS = "extra_initial_date_millis"
        const val EXTRA_PREFILL_TITLE = "extra_prefill_title"
        const val EXTRA_PREFILL_CATEGORY = "extra_prefill_category"
        const val EXTRA_PREFILL_AMOUNT = "extra_prefill_amount"
    }
}
