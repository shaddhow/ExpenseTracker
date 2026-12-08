package com.example.expensetracker

import android.Manifest
import android.app.Activity
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.speech.RecognizerIntent
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.util.Calendar
import kotlin.math.abs

class DashboardFragment : Fragment() {

    private lateinit var recentAdapter: TransactionAdapter

    private var pendingCaptureUri: Uri? = null

    private val snapCameraLauncher = registerForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { success ->
        val uri = pendingCaptureUri
        if (success && uri != null && isAdded) {
            val bitmap = SnapImageUtils.decodeBitmap(requireContext(), uri)
            if (bitmap != null) handleSnapBitmap(bitmap)
            else AppFeedback.show(requireActivity(), "Could not read captured photo", AppFeedback.Tone.ERROR)
        }
    }

    private val snapGalleryLauncher = registerForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null && isAdded) {
            val bitmap = SnapImageUtils.decodeBitmap(requireContext(), uri)
            if (bitmap != null) {
                handleSnapBitmap(bitmap)
            } else {
                AppFeedback.show(requireActivity(), "Could not read selected image", AppFeedback.Tone.ERROR)
            }
        }
    }

    private val snapCameraPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted && isAdded) {
            launchSnapCamera()
        } else if (isAdded) {
            AppFeedback.show(requireActivity(), "Camera permission denied", AppFeedback.Tone.ERROR)
        }
    }

    private val voiceSpeechLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK && isAdded) {
            val spoken = result.data
                ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull()
                ?.trim()
                .orEmpty()
            if (spoken.isNotEmpty()) {
                handleVoiceTranscript(spoken)
            }
        }
    }

    private val voicePermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted && isAdded) {
            launchVoiceLog()
        } else if (isAdded) {
            AppFeedback.show(requireActivity(), "Microphone permission denied", AppFeedback.Tone.ERROR)
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? {
        return inflater.inflate(R.layout.fragment_dashboard, container, false)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        view.applySystemBarInsets()

        bindQuickActions(view)
        applyPremiumShadows(view)
        view.findViewById<View>(R.id.tvHeaderInsight).setOnClickListener {
            HapticHelper.tap(it)
            (activity as? MainActivity)?.openTab(2)
        }

        recentAdapter = TransactionAdapter(
            showDay = true,
            onClick = { tx -> showTransactionActions(view, tx) },
            onLongClick = { tx -> confirmDeleteRecent(view, tx) }
        )
        val list = view.findViewById<RecyclerView>(R.id.rvRecent)
        list.layoutManager = LinearLayoutManager(requireContext())
        list.adapter = recentAdapter
    }

    private fun showTransactionActions(rootView: View, tx: Transaction) {
        AppDialogs.showTransactionActionsSheet(
            context = requireContext(),
            tx = tx,
            onEdit = {
                startActivity(
                    Intent(requireContext(), AddExpenseActivity::class.java)
                        .putExtra(AddExpenseActivity.EXTRA_EDIT_TX_ID, tx.id)
                )
            },
            onChangeIcon = {
                AppDialogs.showIconPickerSheet(requireContext()) { key ->
                    SmartIconResolver.setCustomIconKey(requireContext(), tx.id, key)
                    refreshData(rootView)
                    recentAdapter.notifyDataSetChanged()
                    AppFeedback.show(requireActivity(), "Icon updated", AppFeedback.Tone.SUCCESS)
                }
            },
            onDelete = { confirmDeleteRecent(rootView, tx) }
        )
    }

    private fun confirmDeleteRecent(rootView: View, tx: Transaction) {
        AppDialogs.showDeleteTransactionDialog(requireContext(), tx) {
            TransactionRepository.delete(requireContext(), tx.id)
            refreshData(rootView)
            AppFeedback.show(
                activity = requireActivity(),
                message = "Transaction deleted",
                tone = AppFeedback.Tone.NORMAL,
                actionLabel = "UNDO",
                onAction = {
                    TransactionRepository.add(
                        context = requireContext(),
                        title = tx.title,
                        category = tx.category,
                        amount = tx.amount,
                        isIncome = tx.isIncome,
                        timeMillis = tx.timeMillis
                    )
                    refreshData(rootView)
                    AppFeedback.show(requireActivity(), "Restored", AppFeedback.Tone.SUCCESS)
                }
            )
        }
    }

    override fun onResume() {
        super.onResume()
        view?.let { refreshData(it) }
    }

    private fun refreshData(view: View) {
        val all = TransactionRepository.getAll(requireContext())
        bindGreeting(view, all)
        bindBalance(view, all)
        buildWeekChart(view, all)
        bindRecent(view, all)
    }

    // ---- Greeting + avatar + live spending insight ----------------------------------------

    private fun bindGreeting(view: View, all: List<Transaction>) {
        val now = Calendar.getInstance()
        val hour = now.get(Calendar.HOUR_OF_DAY)
        view.findViewById<TextView>(R.id.tvGreetingTime).text = when (hour) {
            in 5..11 -> "Good morning,"
            in 12..16 -> "Good afternoon,"
            in 17..20 -> "Good evening,"
            else -> "Good night,"
        }

        val fullName = UserManager.getUserName(requireContext())
        val firstName = fullName.split(" ").firstOrNull { it.isNotBlank() } ?: "Friend"
        view.findViewById<TextView>(R.id.tvDashboardName).text = firstName

        val initials = fullName.split(" ")
            .filter { it.isNotBlank() }
            .take(2)
            .joinToString("") { it.first().uppercase() }
        view.findViewById<TextView>(R.id.tvHeaderAvatar).text = initials.ifEmpty { "ET" }

        view.findViewById<TextView>(R.id.tvHeaderInsight).text = buildSmartInsight(all, now, hour)
    }

    private fun buildSmartInsight(all: List<Transaction>, now: Calendar, hour: Int): String {
        if (all.isEmpty()) {
            return if (hour in 5..11) {
                "Fresh day! Tap Add ৳ to log your first expense."
            } else {
                "No entries yet — log today's spending for live tips."
            }
        }

        val todayYear = now.get(Calendar.YEAR)
        val todayDay = now.get(Calendar.DAY_OF_YEAR)

        val yesterdayCal = (now.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -1) }
        val yestYear = yesterdayCal.get(Calendar.YEAR)
        val yestDay = yesterdayCal.get(Calendar.DAY_OF_YEAR)

        val currentMonth = now.get(Calendar.MONTH)
        val daysInMonth = now.getActualMaximum(Calendar.DAY_OF_MONTH)
        val daysLeft = (daysInMonth - now.get(Calendar.DAY_OF_MONTH) + 1).coerceAtLeast(1)

        var todayExpense = 0L
        var yesterdayExpense = 0L
        var monthExpense = 0L
        val todayCategories = mutableMapOf<String, Long>()
        val cal = Calendar.getInstance()

        for (tx in all) {
            if (tx.isIncome) continue
            cal.timeInMillis = tx.timeMillis
            val txYear = cal.get(Calendar.YEAR)
            val txDay = cal.get(Calendar.DAY_OF_YEAR)
            if (txYear == todayYear && txDay == todayDay) {
                todayExpense += tx.amount
                todayCategories[tx.category.label] = (todayCategories[tx.category.label] ?: 0L) + tx.amount
            } else if (txYear == yestYear && txDay == yestDay) {
                yesterdayExpense += tx.amount
            }
            if (txYear == todayYear && cal.get(Calendar.MONTH) == currentMonth) {
                monthExpense += tx.amount
            }
        }

        val budget = UserManager.getMonthlyBudget(requireContext()).coerceAtLeast(1L)
        val budgetUsedPct = ((monthExpense * 100) / budget).toInt()
        val remainingBudget = (budget - monthExpense).coerceAtLeast(0L)
        val dailySafe = (remainingBudget / daysLeft).coerceAtLeast(0L)
        val topTodayCategory = todayCategories.maxByOrNull { it.value }?.key

        return when {
            budgetUsedPct >= 100 ->
                "Over monthly budget by ${Format.taka(monthExpense - budget)} — cut non-essential spend tomorrow."
            budgetUsedPct >= 80 ->
                "At $budgetUsedPct% of budget · keep daily spend under ${Format.taka(dailySafe)}."
            todayExpense > 0L && yesterdayExpense > 0L && todayExpense > yesterdayExpense -> {
                val pctMore = (((todayExpense - yesterdayExpense) * 100) / yesterdayExpense).toInt()
                "Spent ${Format.taka(todayExpense)} today (+$pctMore% vs yesterday) — aim lower tomorrow."
            }
            todayExpense > 0L && yesterdayExpense > 0L ->
                "Spent ${Format.taka(todayExpense)} today — ${Format.taka(yesterdayExpense - todayExpense)} less than yesterday!"
            todayExpense > 0L && dailySafe > 0L && todayExpense > dailySafe ->
                "Spent ${Format.taka(todayExpense)} today (${topTodayCategory ?: "Total"}) — ease up tomorrow."
            todayExpense > 0L ->
                "Spent ${Format.taka(todayExpense)} today · within your ${Format.taka(dailySafe)}/day pace."
            hour in 5..11 ->
                "৳ 0 spent so far today · safe pace is ${Format.taka(dailySafe)}/day."
            hour in 12..16 ->
                if (yesterdayExpense > 0L) "No spend yet today · yesterday was ${Format.taka(yesterdayExpense)}."
                else "No spend logged today · stay on track!"
            else ->
                if (yesterdayExpense > 0L) "Zero spend today! Yesterday was ${Format.taka(yesterdayExpense)} — great control."
                else "Zero spend today — keep this streak going!"
        }
    }

    // ---- Balance card (live from SQLite) --------------------------------------------------

    private fun bindBalance(view: View, all: List<Transaction>) {
        val now = Calendar.getInstance()
        val currentMonth = now.get(Calendar.MONTH)
        val currentYear = now.get(Calendar.YEAR)
        val months = arrayOf("January", "February", "March", "April", "May", "June",
            "July", "August", "September", "October", "November", "December")
        view.findViewById<TextView>(R.id.tvBalanceLabel).text = "${months[currentMonth]} balance"

        val monthTx = all.filter { tx ->
            val cal = Calendar.getInstance().apply { timeInMillis = tx.timeMillis }
            cal.get(Calendar.MONTH) == currentMonth && cal.get(Calendar.YEAR) == currentYear
        }

        val income = monthTx.filter { it.isIncome }.sumOf { it.amount }
        val expense = monthTx.filter { !it.isIncome }.sumOf { it.amount }
        val balance = income - expense

        val budget = UserManager.getMonthlyBudget(requireContext()).coerceAtLeast(1L)
        val usedPct = ((expense * 100) / budget).toInt()
        view.findViewById<TextView>(R.id.tvHeroBudgetPill).text = "$usedPct% budget"

        val balanceText = if (balance < 0) "− ${Format.taka(abs(balance))}" else Format.taka(balance)
        view.findViewById<TextView>(R.id.tvTotalBalance).text = limeCurrency(balanceText)
        view.findViewById<TextView>(R.id.tvTotalIncome).text = Format.taka(income)
        view.findViewById<TextView>(R.id.tvTotalExpense).text = Format.taka(expense)
    }

    /** Colors the ৳ sign lime, like the design. */
    private fun limeCurrency(text: String): CharSequence {
        val idx = text.indexOf('৳')
        if (idx < 0) return text
        val spannable = SpannableString(text)
        spannable.setSpan(
            ForegroundColorSpan(ContextCompat.getColor(requireContext(), R.color.hero_currency)),
            idx, idx + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
        )
        return spannable
    }

    // ---- Weekly spending bars (Sat–Fri of current week) -----------------------------------

    private fun buildWeekChart(view: View, all: List<Transaction>) {
        val now = Calendar.getInstance()
        val daysSinceSat = (now.get(Calendar.DAY_OF_WEEK) - Calendar.SATURDAY + 7) % 7
        val startOfWeek = Calendar.getInstance().apply {
            add(Calendar.DAY_OF_YEAR, -daysSinceSat)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val weekStartMs = startOfWeek.timeInMillis
        val dayMs = 24L * 60 * 60 * 1000
        val weekEndMs = weekStartMs + 7 * dayMs

        val values = LongArray(7)
        all.filter { !it.isIncome && it.timeMillis in weekStartMs until weekEndMs }.forEach { tx ->
            val dayIndex = ((tx.timeMillis - weekStartMs) / dayMs).toInt().coerceIn(0, 6)
            values[dayIndex] += tx.amount
        }

        val labels = arrayOf("Sat", "Sun", "Mon", "Tue", "Wed", "Thu", "Fri")
        val totalWeek = values.sum()
        val maxValue = (values.maxOrNull() ?: 0L).coerceAtLeast(1L).toFloat()

        val tvWeekTotal = view.findViewById<TextView>(R.id.tvWeekTotal)
        val bars = view.findViewById<LinearLayout>(R.id.weekBars)
        val days = view.findViewById<LinearLayout>(R.id.weekDays)
        val density = resources.displayMetrics.density
        val maxHeight = 96 * density
        val minBarHeight = (7 * density).toInt()
        val barGap = (5 * density).toInt()
        var selectedBarIndex: Int? = daysSinceSat

        fun updateHeader() {
            val sel = selectedBarIndex
            if (sel != null) {
                tvWeekTotal.text = "${labels[sel]} · ${Format.taka(values[sel])}"
                tvWeekTotal.setTextColor(ContextCompat.getColor(requireContext(), R.color.accent_text))
            } else {
                tvWeekTotal.text = "Week · ${Format.taka(totalWeek)}"
                tvWeekTotal.setTextColor(ContextCompat.getColor(requireContext(), R.color.text_secondary))
            }
        }

        fun renderBars() {
            updateHeader()
            bars.removeAllViews()
            days.removeAllViews()

            values.forEachIndexed { index, value ->
                val isSelected = index == selectedBarIndex
                val isToday = index == daysSinceSat

                val column = LinearLayout(requireContext()).apply {
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
                    gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                    isClickable = true
                    isFocusable = true
                    setOnClickListener {
                        HapticHelper.tap(this)
                        selectedBarIndex = index
                        renderBars()
                        val dayStart = weekStartMs + index * dayMs
                        val dayEnd = dayStart + dayMs
                        val dayTx = all.filter { it.timeMillis in dayStart until dayEnd }
                        AppDialogs.showDayTransactionsSheet(
                            context = requireContext(),
                            dayStartMillis = dayStart,
                            shortDayLabel = labels[index],
                            transactions = dayTx,
                            onTxClick = { tx -> showTransactionActions(view, tx) },
                            onAddForDay = {
                                val targetNoon = dayStart + 12L * 60 * 60 * 1000
                                startActivity(
                                    Intent(requireContext(), AddExpenseActivity::class.java)
                                        .putExtra(AddExpenseActivity.EXTRA_INITIAL_DATE_MILLIS, targetNoon)
                                )
                            }
                        )
                    }
                }

                if (value > 0L) {
                    val barHeight = (maxHeight * value / maxValue).toInt().coerceAtLeast((16 * density).toInt())
                    val dayPalette = arrayOf(
                        intArrayOf(0xFF818CF8.toInt(), 0xFF4F46E5.toInt()), // Sat - Indigo
                        intArrayOf(0xFFFB7185.toInt(), 0xFFE11D48.toInt()), // Sun - Rose
                        intArrayOf(0xFFFBBF24.toInt(), 0xFFD97706.toInt()), // Mon - Amber
                        intArrayOf(0xFFA3E635.toInt(), 0xFF65A30D.toInt()), // Tue - Lime
                        intArrayOf(0xFF38BDF8.toInt(), 0xFF0284C7.toInt()), // Wed - Sky
                        intArrayOf(0xFFC084FC.toInt(), 0xFF9333EA.toInt()), // Thu - Violet
                        intArrayOf(0xFF34D399.toInt(), 0xFF059669.toInt())  // Fri - Emerald
                    )
                    val barDrawable = GradientDrawable(
                        GradientDrawable.Orientation.TOP_BOTTOM,
                        dayPalette[index % dayPalette.size]
                    ).apply {
                        cornerRadius = 10f * density
                    }
                    val bar = View(requireContext()).apply {
                        layoutParams = LinearLayout.LayoutParams((26 * density).toInt(), barHeight)
                        background = barDrawable
                        alpha = if (selectedBarIndex == null || isSelected) 1f else 0.78f
                        contentDescription = "${labels[index]}: ${Format.taka(value)}"
                    }
                    column.addView(bar)
                } else {
                    val emptyBar = View(requireContext()).apply {
                        layoutParams = LinearLayout.LayoutParams((30 * density).toInt(), (8 * density).toInt())
                        setBackgroundResource(R.drawable.bg_bar_inactive)
                        contentDescription = "${labels[index]}: ${Format.taka(0)}"
                    }
                    column.addView(emptyBar)
                }
                bars.addView(column)

                days.addView(TextView(requireContext()).apply {
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                        marginStart = (3 * density).toInt()
                        marginEnd = (3 * density).toInt()
                    }
                    gravity = Gravity.CENTER
                    text = labels[index]
                    textSize = 11f
                    setPadding(0, (4 * density).toInt(), 0, (4 * density).toInt())
                    if (isSelected) {
                        val pillBg = android.graphics.drawable.GradientDrawable().apply {
                            setColor(ContextCompat.getColor(requireContext(), R.color.bg_card))
                            cornerRadius = 999f * density
                            setStroke(
                                (1f * density).toInt(),
                                ContextCompat.getColor(requireContext(), R.color.border_subtle)
                            )
                        }
                        background = pillBg
                        setTextColor(ContextCompat.getColor(requireContext(), R.color.accent_text))
                        setTypeface(typeface, android.graphics.Typeface.BOLD)
                    } else if (isToday) {
                        setTextColor(ContextCompat.getColor(requireContext(), R.color.text_primary))
                        setTypeface(typeface, android.graphics.Typeface.BOLD)
                    } else {
                        setTextColor(ContextCompat.getColor(requireContext(), R.color.text_secondary))
                    }
                })
            }
        }

        renderBars()
    }

    // ---- Quick actions --------------------------------------------------------------------

    private fun bindQuickActions(view: View) {
        view.findViewById<View>(R.id.chipIncome).setOnClickListener {
            HapticHelper.tap(it)
            startActivity(
                Intent(requireContext(), AddExpenseActivity::class.java)
                    .putExtra(AddExpenseActivity.EXTRA_INITIAL_TYPE, "INCOME")
            )
        }
        view.findViewById<View>(R.id.chipExpenses).setOnClickListener {
            HapticHelper.tap(it)
            startActivity(
                Intent(requireContext(), AddExpenseActivity::class.java)
                    .putExtra(AddExpenseActivity.EXTRA_INITIAL_TYPE, "EXPENSE")
            )
        }
        view.findViewById<View>(R.id.btnQuickAdd).setOnClickListener {
            HapticHelper.tap(it)
            startActivity(Intent(requireContext(), AddExpenseActivity::class.java))
        }
        view.findViewById<View>(R.id.btnQuickAiScan).setOnClickListener {
            HapticHelper.tap(it)
            openAiSnapPicker()
        }
        view.findViewById<View>(R.id.tvSeeAllRecent).setOnClickListener {
            HapticHelper.tap(it)
            openHistory()
        }

        view.findViewById<View>(R.id.tvHeroBudgetPill).setOnClickListener {
            HapticHelper.tap(it)
            val budget = UserManager.getMonthlyBudget(requireContext())
            val spent = currentMonthExpenses()
            val pct = if (budget > 0) ((spent * 100) / budget).toInt() else 0
            AppDialogs.showBudgetDialog(
                context = requireContext(),
                currentBudget = budget,
                subtitle = "Spent ${Format.taka(spent)} of ${Format.taka(budget)} ($pct%)"
            ) { newBudget ->
                UserManager.saveMonthlyBudget(requireContext(), newBudget)
                CloudSyncManager.saveProfile(UserManager.getUserName(requireContext()), newBudget)
                refreshData(view)
                AppFeedback.show(
                    requireActivity(),
                    "Budget set to ${Format.taka(newBudget)}",
                    AppFeedback.Tone.SUCCESS
                )
            }
        }
        view.findViewById<View>(R.id.btnQuickVoice).setOnClickListener {
            HapticHelper.tap(it)
            val granted = ContextCompat.checkSelfPermission(
                requireContext(),
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
            if (granted) {
                launchVoiceLog()
            } else {
                AppDialogs.showPermissionDialog(
                    context = requireContext(),
                    iconRes = R.drawable.ic_mic,
                    title = "Allow microphone access?",
                    message = "SpendSnap uses the microphone for Voice Log so you can speak expenses naturally.",
                    onAllow = { voicePermissionLauncher.launch(Manifest.permission.RECORD_AUDIO) }
                )
            }
        }
        view.findViewById<View>(R.id.btnQuickSms).setOnClickListener {
            HapticHelper.tap(it)
            openPasteSms()
        }
    }

    private fun currentMonthExpenses(): Long {
        val now = Calendar.getInstance()
        val m = now.get(Calendar.MONTH)
        val y = now.get(Calendar.YEAR)
        return TransactionRepository.getAll(requireContext())
            .filter {
                val c = Calendar.getInstance().apply { timeInMillis = it.timeMillis }
                !it.isIncome && c.get(Calendar.MONTH) == m && c.get(Calendar.YEAR) == y
            }
            .sumOf { it.amount }
    }

    private fun applyPremiumShadows(view: View) {
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.P) return
        val isDark = UserManager.isDarkMode(requireContext())
        val spot = if (isDark) android.graphics.Color.BLACK else android.graphics.Color.parseColor("#64748B")
        val ambient = if (isDark) android.graphics.Color.BLACK else android.graphics.Color.parseColor("#94A3B8")

        val targets = listOf(
            R.id.cardHeroBalance,
            R.id.cardThisWeek,
            R.id.iconQuickAdd,
            R.id.iconQuickAiScan,
            R.id.iconQuickVoice,
            R.id.iconQuickSms
        )
        targets.forEach { id ->
            view.findViewById<View>(id)?.let { v ->
                v.outlineSpotShadowColor = spot
                v.outlineAmbientShadowColor = ambient
            }
        }
    }

    private fun openHistory() {
        (activity as? MainActivity)?.openTab(1)
    }

    // ---- Recent transactions --------------------------------------------------------------

    private fun bindRecent(view: View, all: List<Transaction>) {
        val list = view.findViewById<RecyclerView>(R.id.rvRecent)
        val empty = view.findViewById<TextView>(R.id.tvEmptyRecent)
        val btnSeeAll = view.findViewById<View>(R.id.tvSeeAllRecent)
        if (all.isEmpty()) {
            list.visibility = View.GONE
            btnSeeAll.visibility = View.GONE
            empty.visibility = View.VISIBLE
            recentAdapter.submitList(emptyList())
        } else {
            list.visibility = View.VISIBLE
            btnSeeAll.visibility = View.VISIBLE
            empty.visibility = View.GONE
            val items = all.take(5).map { TransactionListItem.Row(it) }
            recentAdapter.submitList(items) {
                recentAdapter.notifyDataSetChanged()
                list.post {
                    list.requestLayout()
                    view.requestLayout()
                }
            }
        }
    }

    // ---- AI Snap & Log --------------------------------------------------------------------

    private fun openAiSnapPicker() {
        AppDialogs.showPhotoOptionsSheet(
            context = requireContext(),
            hasPhoto = false,
            onTakePhoto = {
                val granted = ContextCompat.checkSelfPermission(
                    requireContext(),
                    Manifest.permission.CAMERA
                ) == PackageManager.PERMISSION_GRANTED
                if (granted) {
                    launchSnapCamera()
                } else {
                    AppDialogs.showPermissionDialog(
                        context = requireContext(),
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

    private fun launchSnapCamera() {
        val uri = SnapImageUtils.createCaptureUri(requireContext())
        pendingCaptureUri = uri
        snapCameraLauncher.launch(uri)
    }

    private fun decodeUriBitmap(uri: Uri): Bitmap? {
        return try {
            requireContext().contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream)
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun handleSnapBitmap(bitmap: Bitmap) {
        if (!SmartSnapAnalyzer.isOnline(requireContext())) {
            AppFeedback.show(
                requireActivity(),
                "AI Scan needs internet. Connect to Wi-Fi or mobile data.",
                AppFeedback.Tone.ERROR
            )
            return
        }
        val loadingDialog = AppDialogs.showSnapAnalyzingDialog(requireContext(), bitmap)
        SmartSnapAnalyzer.analyze(requireContext(), bitmap) { result, errorMsg ->
            if (!isAdded) {
                loadingDialog.dismiss()
                return@analyze
            }
            loadingDialog.dismiss()
            if (result == null) {
                AppFeedback.show(
                    requireActivity(),
                    errorMsg ?: "Could not identify item",
                    AppFeedback.Tone.ERROR
                )
                return@analyze
            }
            AppDialogs.showSnapQuickLogSheet(
                context = requireContext(),
                bitmap = bitmap,
                result = result,
                onSave = { title, category, amount ->
                    val newId = TransactionRepository.add(
                        context = requireContext(),
                        title = title,
                        category = category,
                        amount = amount,
                        isIncome = false,
                        timeMillis = System.currentTimeMillis()
                    )
                    NotificationHelper.checkAndNotifyBudget(requireContext())
                    view?.let { root ->
                        refreshData(root)
                        if (newId > 0L) {
                            SmartIconResolver.autoAssignIconForTransaction(
                                requireContext(),
                                newId,
                                title,
                                category
                            ) {
                                if (isAdded) recentAdapter.notifyDataSetChanged()
                            }
                        }
                    }
                    AppFeedback.show(
                        requireActivity(),
                        "Saved ${Format.taka(amount)}",
                        AppFeedback.Tone.SUCCESS
                    )
                },
                onOpenFullForm = { title, category, amount ->
                    val intent = Intent(requireContext(), AddExpenseActivity::class.java)
                        .putExtra(AddExpenseActivity.EXTRA_PREFILL_TITLE, title)
                        .putExtra(AddExpenseActivity.EXTRA_PREFILL_CATEGORY, category.name)
                    if (amount != null && amount > 0L) {
                        intent.putExtra(AddExpenseActivity.EXTRA_PREFILL_AMOUNT, amount)
                    }
                    startActivity(intent)
                }
            )
        }
    }

    // ---- Voice Log & Paste SMS ------------------------------------------------------------

    private fun launchVoiceLog() {
        if (android.speech.SpeechRecognizer.isRecognitionAvailable(requireContext())) {
            AppDialogs.showVoiceListeningSheet(requireContext()) { transcript ->
                handleVoiceTranscript(transcript)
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
            AppFeedback.show(requireActivity(), "Voice input unavailable on this device", AppFeedback.Tone.ERROR)
        }
    }

    private fun handleVoiceTranscript(transcript: String) {
        AppFeedback.show(requireActivity(), "Parsing voice...")
        SmartVoiceParser.parse(transcript) { items ->
            if (!isAdded) return@parse
            if (items.isEmpty()) {
                AppFeedback.show(requireActivity(), "Could not understand \"$transcript\"", AppFeedback.Tone.ERROR)
                return@parse
            }
            val priced = items.filter { it.amount > 0L }
            if (priced.isEmpty()) {
                val first = items.first()
                startActivity(
                    Intent(requireContext(), AddExpenseActivity::class.java)
                        .putExtra(AddExpenseActivity.EXTRA_PREFILL_TITLE, first.title)
                        .putExtra(AddExpenseActivity.EXTRA_PREFILL_CATEGORY, first.category.name)
                )
                return@parse
            }
            AppDialogs.showVoiceReviewSheet(
                context = requireContext(),
                transcript = transcript,
                items = priced,
                onSaveAll = { chosen ->
                    val nowMs = System.currentTimeMillis()
                    chosen.forEachIndexed { i, item ->
                        TransactionRepository.add(
                            context = requireContext(),
                            title = item.title,
                            category = item.category,
                            amount = item.amount,
                            isIncome = item.isIncome,
                            timeMillis = nowMs + i
                        )
                    }
                    NotificationHelper.checkAndNotifyBudget(requireContext())
                    view?.let { refreshData(it) }
                    AppFeedback.show(
                        requireActivity(),
                        "Saved ${chosen.size} ${if (chosen.size == 1) "item" else "items"} from Voice",
                        AppFeedback.Tone.SUCCESS
                    )
                }
            )
        }
    }

    private fun openPasteSms() {
        val clipboard = requireContext().getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        val clipText = clipboard?.primaryClip?.getItemAt(0)?.coerceToText(requireContext())?.toString()?.trim()
        val prefillSms = clipText?.takeIf { MfsTransactionParser.looksLikeFinancialAlert(it) }

        AppDialogs.showPasteSmsSheet(
            context = requireContext(),
            initialSms = prefillSms,
            onAutoFill = { parsed, includeFee ->
                val finalAmt = if (!parsed.isIncome && includeFee) parsed.amount + parsed.fee else parsed.amount
                val finalTitle = if (!parsed.isIncome && includeFee && parsed.fee > 0L) {
                    "${parsed.title} (+৳${parsed.fee} fee)"
                } else {
                    parsed.title
                }
                val intent = Intent(requireContext(), AddExpenseActivity::class.java)
                    .putExtra(AddExpenseActivity.EXTRA_PREFILL_TITLE, finalTitle)
                    .putExtra(AddExpenseActivity.EXTRA_PREFILL_CATEGORY, parsed.category.name)
                    .putExtra(AddExpenseActivity.EXTRA_PREFILL_AMOUNT, finalAmt)
                startActivity(intent)
            },
            onSave = { parsed, includeFee ->
                val dedupKey = parsed.trxId
                if (dedupKey != null && UserManager.hasProcessedTrxId(requireContext(), dedupKey)) {
                    AppFeedback.show(requireActivity(), "TrxID $dedupKey was already logged")
                    return@showPasteSmsSheet
                }
                if (dedupKey != null) UserManager.markProcessedTrxId(requireContext(), dedupKey)
                val finalAmt = if (!parsed.isIncome && includeFee) parsed.amount + parsed.fee else parsed.amount
                val finalTitle = if (!parsed.isIncome && includeFee && parsed.fee > 0L) {
                    "${parsed.title} (+৳${parsed.fee} fee)"
                } else {
                    parsed.title
                }
                TransactionRepository.add(
                    context = requireContext(),
                    title = finalTitle,
                    category = parsed.category,
                    amount = finalAmt,
                    isIncome = parsed.isIncome,
                    timeMillis = System.currentTimeMillis()
                )
                if (!parsed.isIncome) NotificationHelper.checkAndNotifyBudget(requireContext())
                view?.let { refreshData(it) }
                AppFeedback.show(requireActivity(), "Saved ${Format.taka(finalAmt)}", AppFeedback.Tone.SUCCESS)
            }
        )
    }
}
