package com.example.expensetracker

import android.content.Intent
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView

class HistoryFragment : Fragment() {

    private enum class Filter { ALL, EXPENSE, INCOME }

    private var activeFilter = Filter.ALL
    private var query = ""
    private var allTransactions: List<Transaction> = emptyList()
    private val expandedDays = mutableSetOf("Today")
    private lateinit var adapter: TransactionAdapter
    private lateinit var rvHistory: RecyclerView
    private lateinit var tvEmpty: TextView

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? {
        return inflater.inflate(R.layout.fragment_history, container, false)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        view.applySystemBarInsets(bottom = false)

        rvHistory = view.findViewById(R.id.rvHistory)
        tvEmpty = view.findViewById(R.id.tvEmptyHistory)
        adapter = TransactionAdapter(
            showDay = false,
            onClick = { tx -> showTransactionActions(tx) },
            onLongClick = { tx -> confirmDelete(tx) },
            onHeaderClick = { day ->
                if (!expandedDays.add(day)) {
                    expandedDays.remove(day)
                }
                refreshList()
            }
        )
        rvHistory.layoutManager = LinearLayoutManager(requireContext())
        rvHistory.adapter = adapter

        val chipAll = view.findViewById<TextView>(R.id.chipAll)
        val chipExpense = view.findViewById<TextView>(R.id.chipExpense)
        val chipIncome = view.findViewById<TextView>(R.id.chipIncome)
        val chips = listOf(chipAll to Filter.ALL, chipExpense to Filter.EXPENSE, chipIncome to Filter.INCOME)

        fun updateChips(selected: Filter) {
            activeFilter = selected
            val onLime = ContextCompat.getColor(requireContext(), R.color.on_lime)
            val textPrimary = ContextCompat.getColor(requireContext(), R.color.text_primary)
            chips.forEach { (chip, filter) ->
                val isSelected = filter == selected
                chip.setBackgroundResource(if (isSelected) R.drawable.bg_tab_active else R.drawable.bg_tab_inactive)
                chip.setTextColor(if (isSelected) onLime else textPrimary)
            }
            refreshList()
        }

        chips.forEach { (chip, filter) ->
            chip.setOnClickListener {
                HapticHelper.tap(chip)
                updateChips(filter)
            }
        }

        view.findViewById<EditText>(R.id.etSearch).addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                query = s?.toString()?.trim().orEmpty()
                refreshList()
            }
            override fun afterTextChanged(s: Editable?) = Unit
        })
    }

    override fun onResume() {
        super.onResume()
        reloadFromDb()
    }

    private fun reloadFromDb() {
        allTransactions = TransactionRepository.getAll(requireContext())
        refreshList()
    }

    private fun showTransactionActions(tx: Transaction) {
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
                    reloadFromDb()
                    adapter.notifyDataSetChanged()
                    AppFeedback.show(requireActivity(), "Icon updated", AppFeedback.Tone.SUCCESS)
                }
            },
            onDelete = { confirmDelete(tx) }
        )
    }

    private fun confirmDelete(tx: Transaction) {
        AppDialogs.showDeleteTransactionDialog(requireContext(), tx) {
            TransactionRepository.delete(requireContext(), tx.id)
            reloadFromDb()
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
                    reloadFromDb()
                    AppFeedback.show(requireActivity(), "Restored", AppFeedback.Tone.SUCCESS)
                }
            )
        }
    }

    private fun refreshList() {
        val filtered = allTransactions.filter { tx ->
            val matchesFilter = when (activeFilter) {
                Filter.ALL -> true
                Filter.EXPENSE -> !tx.isIncome
                Filter.INCOME -> tx.isIncome
            }
            val matchesQuery = query.isEmpty() ||
                tx.title.contains(query, ignoreCase = true) ||
                tx.category.label.contains(query, ignoreCase = true)
            matchesFilter && matchesQuery
        }

        if (filtered.isEmpty()) {
            rvHistory.visibility = View.GONE
            tvEmpty.visibility = View.VISIBLE
            tvEmpty.text = if (allTransactions.isEmpty()) {
                "No transactions yet"
            } else {
                "No matching transactions"
            }
            return
        }

        rvHistory.visibility = View.VISIBLE
        tvEmpty.visibility = View.GONE

        val byDay = LinkedHashMap<String, MutableList<Transaction>>()
        filtered.forEach { tx ->
            val day = Format.dayLabel(tx.timeMillis)
            byDay.getOrPut(day) { ArrayList() }.add(tx)
        }

        val isSearching = query.isNotEmpty()
        val grouped = ArrayList<TransactionListItem>()
        for ((day, dayList) in byDay) {
            val isExpanded = isSearching || day in expandedDays
            val expenseSum = dayList.filter { !it.isIncome }.sumOf { it.amount }
            val incomeSum = dayList.filter { it.isIncome }.sumOf { it.amount }
            val countLabel = if (dayList.size == 1) "1 entry" else "${dayList.size} entries"
            val totalLabel = when {
                expenseSum > 0L && incomeSum == 0L -> " · − ${Format.taka(expenseSum)}"
                incomeSum > 0L && expenseSum == 0L -> " · + ${Format.taka(incomeSum)}"
                expenseSum > 0L -> " · − ${Format.taka(expenseSum)}"
                else -> ""
            }
            grouped.add(
                TransactionListItem.Header(
                    text = day,
                    summary = "$countLabel$totalLabel",
                    expanded = isExpanded
                )
            )
            if (isExpanded) {
                dayList.forEach { grouped.add(TransactionListItem.Row(it)) }
            }
        }
        adapter.submitList(grouped) {
            adapter.notifyDataSetChanged()
        }
    }
}
