package com.example.expensetracker

import android.content.res.ColorStateList
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import java.util.Calendar

class NotificationsFragment : Fragment() {

    private var selectedPeriod = 1 // 0 = Week, 1 = Month, 2 = Year

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? {
        return inflater.inflate(R.layout.fragment_notifications, container, false)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        view.applySystemBarInsets()

        val tabWeek = view.findViewById<TextView>(R.id.tabWeek)
        val tabMonth = view.findViewById<TextView>(R.id.tabMonth)
        val tabYear = view.findViewById<TextView>(R.id.tabYear)
        val tabs = listOf(tabWeek to 0, tabMonth to 1, tabYear to 2)

        tabs.forEach { (tab, index) ->
            tab.setOnClickListener {
                HapticHelper.tap(tab)
                selectedPeriod = index
                renderPeriod(view)
            }
        }

        view.findViewById<View>(R.id.cardBudgetLeft).setOnClickListener {
            HapticHelper.tap(it)
            val current = UserManager.getMonthlyBudget(requireContext())
            AppDialogs.showBudgetDialog(requireContext(), current) { newBudget ->
                UserManager.saveMonthlyBudget(requireContext(), newBudget)
                CloudSyncManager.saveProfile(UserManager.getUserName(requireContext()), newBudget)
                renderPeriod(view)
                AppFeedback.show(
                    requireActivity(),
                    "Budget set to ${Format.taka(newBudget)}",
                    AppFeedback.Tone.SUCCESS
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        view?.let { renderPeriod(it) }
    }

    private fun renderPeriod(view: View) {
        val tabWeek = view.findViewById<TextView>(R.id.tabWeek)
        val tabMonth = view.findViewById<TextView>(R.id.tabMonth)
        val tabYear = view.findViewById<TextView>(R.id.tabYear)
        val tabs = listOf(tabWeek to 0, tabMonth to 1, tabYear to 2)

        val primaryColor = ContextCompat.getColor(requireContext(), R.color.text_primary)
        val secondaryColor = ContextCompat.getColor(requireContext(), R.color.text_secondary)
        tabs.forEach { (tab, index) ->
            val isSelected = index == selectedPeriod
            tab.setBackgroundResource(
                if (isSelected) R.drawable.bg_segment_expense_selected
                else R.drawable.bg_segment_unselected
            )
            tab.elevation = if (isSelected) 4f else 0f
            tab.setTextColor(if (isSelected) primaryColor else secondaryColor)
        }

        val expenses = filterExpensesForPeriod(selectedPeriod)
        val total = expenses.sumOf { it.amount }
        val tvCenterLabel = view.findViewById<TextView>(R.id.tvAnalyticsCenterLabel)
        val tvCenterTotal = view.findViewById<TextView>(R.id.tvAnalyticsTotal)
        tvCenterLabel.text = "Total spent"
        tvCenterTotal.text = Format.taka(total)

        val grouped = expenses
            .groupBy { it.category }
            .map { (cat, list) -> cat to list.sumOf { it.amount } }
            .sortedByDescending { it.second }

        val donut = view.findViewById<DonutChartView>(R.id.donutChart)
        donut.setSlices(
            grouped.map { (cat, amt) ->
                DonutChartView.Slice(amt.toFloat(), ContextCompat.getColor(requireContext(), colorFor(cat)), cat.label)
            }
        )
        donut.onSliceSelected = { idx ->
            if (idx != null && idx in grouped.indices) {
                val (cat, amt) = grouped[idx]
                val pct = ((amt * 100) / total.coerceAtLeast(1L)).toInt()
                tvCenterLabel.text = "${cat.label} · $pct%"
                tvCenterTotal.text = Format.taka(amt)
            } else {
                tvCenterLabel.text = "Total spent"
                tvCenterTotal.text = Format.taka(total)
            }
        }

        val container = view.findViewById<LinearLayout>(R.id.breakdownContainer)
        container.removeAllViews()

        val tvEmpty = view.findViewById<TextView>(R.id.tvAnalyticsEmpty)
        val tvDailyAvg = view.findViewById<TextView>(R.id.tvMetricDailyAvg)
        val tvTopSpend = view.findViewById<TextView>(R.id.tvMetricTopSpend)
        val tvBudgetLeft = view.findViewById<TextView>(R.id.tvMetricBudgetLeft)
        val tvBudgetSub = view.findViewById<TextView>(R.id.tvMetricBudgetSub)
        val pbBudget = view.findViewById<ProgressBar>(R.id.pbAnalyticsBudget)

        val monthSpent = filterExpensesForPeriod(1).sumOf { it.amount }
        val budget = UserManager.getMonthlyBudget(requireContext()).coerceAtLeast(1L)
        val budgetLeft = budget - monthSpent
        val usedPct = ((monthSpent * 100) / budget).toInt().coerceIn(0, 100)

        tvBudgetSub.text = "${Format.taka(monthSpent)} / ${Format.taka(budget)} ›"
        pbBudget.progress = usedPct
        val barColor = when {
            usedPct >= 100 -> R.color.expense
            usedPct >= 80 -> R.color.warn
            else -> R.color.lime
        }
        pbBudget.progressTintList = ColorStateList.valueOf(ContextCompat.getColor(requireContext(), barColor))

        if (budgetLeft < 0) {
            tvBudgetLeft.text = "Over ${Format.taka(kotlin.math.abs(budgetLeft))}"
            tvBudgetLeft.setTextColor(ContextCompat.getColor(requireContext(), R.color.expense))
        } else {
            tvBudgetLeft.text = "${Format.taka(budgetLeft)} left"
            tvBudgetLeft.setTextColor(primaryColor)
        }

        if (grouped.isEmpty()) {
            tvEmpty.visibility = View.VISIBLE
            tvDailyAvg.text = Format.taka(0)
            tvTopSpend.text = "—"
            return
        }
        tvEmpty.visibility = View.GONE

        val maxAmount = grouped.maxOf { it.second }.toFloat().coerceAtLeast(1f)
        val density = resources.displayMetrics.density

        grouped.forEachIndexed { i, (cat, amt) ->
            val color = ContextCompat.getColor(requireContext(), colorFor(cat))
            val row = LinearLayout(requireContext()).apply {
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    if (i < grouped.lastIndex) bottomMargin = (16 * density).toInt()
                }
                gravity = Gravity.CENTER_VERTICAL
                orientation = LinearLayout.HORIZONTAL
            }

            val dot = View(requireContext()).apply {
                layoutParams = LinearLayout.LayoutParams((12 * density).toInt(), (12 * density).toInt())
                setBackgroundResource(R.drawable.bg_dot)
                backgroundTintList = ColorStateList.valueOf(color)
            }

            val name = TextView(requireContext()).apply {
                layoutParams = LinearLayout.LayoutParams((92 * density).toInt(), ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    marginStart = (10 * density).toInt()
                }
                text = cat.label
                textSize = 15f
                setTextColor(primaryColor)
                setTypeface(typeface, android.graphics.Typeface.BOLD)
            }

            val progress = ProgressBar(requireContext(), null, android.R.attr.progressBarStyleHorizontal).apply {
                layoutParams = LinearLayout.LayoutParams(0, (10 * density).toInt(), 1f).apply {
                    marginStart = (8 * density).toInt()
                    marginEnd = (12 * density).toInt()
                }
                progressDrawable = ContextCompat.getDrawable(requireContext(), R.drawable.bg_progress_bar)
                max = 100
                progress = ((amt / maxAmount) * 100).toInt().coerceAtLeast(4)
                progressTintList = ColorStateList.valueOf(color)
            }

            val amount = TextView(requireContext()).apply {
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                text = Format.taka(amt)
                textSize = 15f
                fontFeatureSettings = "tnum"
                setTextColor(primaryColor)
                setTypeface(typeface, android.graphics.Typeface.BOLD)
            }

            row.addView(dot)
            row.addView(name)
            row.addView(progress)
            row.addView(amount)
            row.setOnClickListener { donut.selectSlice(i) }
            container.addView(row)
        }

        val topCat = grouped.first()
        val pct = ((topCat.second * 100) / total.coerceAtLeast(1L)).toInt()
        tvTopSpend.text = "${topCat.first.label} · $pct%"

        val now = Calendar.getInstance()
        val daysInPeriod = when (selectedPeriod) {
            0 -> ((now.get(Calendar.DAY_OF_WEEK) - Calendar.SATURDAY + 7) % 7 + 1).coerceAtLeast(1)
            2 -> now.get(Calendar.DAY_OF_YEAR).coerceAtLeast(1)
            else -> now.get(Calendar.DAY_OF_MONTH).coerceAtLeast(1)
        }
        tvDailyAvg.text = Format.taka(total / daysInPeriod)
    }

    private fun filterExpensesForPeriod(period: Int): List<Transaction> {
        val now = Calendar.getInstance()
        val startMs = when (period) {
            0 -> Calendar.getInstance().apply {
                val daysSinceSat = (get(Calendar.DAY_OF_WEEK) - Calendar.SATURDAY + 7) % 7
                add(Calendar.DAY_OF_YEAR, -daysSinceSat)
                set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            }.timeInMillis
            2 -> Calendar.getInstance().apply {
                set(Calendar.MONTH, Calendar.JANUARY)
                set(Calendar.DAY_OF_MONTH, 1)
                set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            }.timeInMillis
            else -> Calendar.getInstance().apply {
                set(Calendar.DAY_OF_MONTH, 1)
                set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            }.timeInMillis
        }
        val endMs = now.timeInMillis + 24L * 60 * 60 * 1000
        return TransactionRepository.getAll(requireContext())
            .filter { !it.isIncome && it.timeMillis in startMs..endMs }
    }

    private fun colorFor(category: Category): Int = when (category) {
        Category.FOOD -> R.color.lime
        Category.TRANSPORT -> R.color.sky
        Category.SHOPPING -> R.color.amber
        Category.BILLS -> R.color.cat_violet
        Category.HEALTH -> R.color.income
        Category.EDUCATION -> R.color.cat_teal
        Category.LEISURE -> R.color.expense
        else -> R.color.text_secondary
    }
}
