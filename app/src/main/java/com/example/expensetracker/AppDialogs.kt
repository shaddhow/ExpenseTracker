package com.example.expensetracker

import android.app.Dialog
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.EditText
import android.widget.GridLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.ColorRes
import androidx.annotation.DrawableRes
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.widget.ImageViewCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.bottomsheet.BottomSheetDialog
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Shared styled dialogs and bottom sheets matching the Obsidian & Lime design system.
 */
object AppDialogs {

    private fun createStyledDialog(context: Context, contentView: View): Dialog {
        val dialog = Dialog(context)
        dialog.setContentView(contentView)
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setLayout(
                (context.resources.displayMetrics.widthPixels * 0.88f).toInt(),
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        return dialog
    }

    private fun createEdgeToEdgeSheet(context: Context, contentView: View): BottomSheetDialog {
        val sheet = BottomSheetDialog(context, R.style.Theme_ExpenseTracker_BottomSheet)
        sheet.setContentView(contentView)
        sheet.window?.let { window ->
            WindowCompat.setDecorFitsSystemWindows(window, false)
            window.decorView.setPadding(0, 0, 0, 0)
            window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            window.navigationBarColor = Color.TRANSPARENT
            window.statusBarColor = Color.TRANSPARENT
        }
        sheet.behavior.maxWidth = ViewGroup.LayoutParams.MATCH_PARENT
        sheet.setOnShowListener {
            sheet.window?.decorView?.setPadding(0, 0, 0, 0)
            sheet.findViewById<View>(com.google.android.material.R.id.container)?.fitsSystemWindows = false
            sheet.findViewById<View>(com.google.android.material.R.id.coordinator)?.fitsSystemWindows = false
            sheet.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)?.let { container ->
                container.setBackgroundColor(Color.TRANSPARENT)
                container.backgroundTintList = null
                (container.layoutParams as? ViewGroup.MarginLayoutParams)?.apply {
                    width = ViewGroup.LayoutParams.MATCH_PARENT
                    setMargins(0, 0, 0, 0)
                    container.layoutParams = this
                }
            }
            sheet.behavior.state = com.google.android.material.bottomsheet.BottomSheetBehavior.STATE_EXPANDED
            sheet.behavior.skipCollapsed = true
        }
        val baseBottom = contentView.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(contentView) { v, insets ->
            val navBottom = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom
            val imeBottom = insets.getInsets(WindowInsetsCompat.Type.ime()).bottom
            v.setPadding(v.paddingLeft, v.paddingTop, v.paddingRight, baseBottom + maxOf(navBottom, imeBottom))
            insets
        }
        return sheet
    }

    private fun styleBadge(
        context: Context,
        badge: ImageView,
        @DrawableRes iconRes: Int,
        @ColorRes iconTintRes: Int,
        @ColorRes bgTintRes: Int
    ) {
        badge.setImageResource(iconRes)
        badge.backgroundTintList = ColorStateList.valueOf(ContextCompat.getColor(context, bgTintRes))
        ImageViewCompat.setImageTintList(
            badge,
            ColorStateList.valueOf(ContextCompat.getColor(context, iconTintRes))
        )
    }

    fun showResetDialog(context: Context, onConfirmReset: () -> Unit) {
        val view = LayoutInflater.from(context).inflate(R.layout.dialog_confirm, null)
        val dialog = createStyledDialog(context, view)

        val ivBadge = view.findViewById<ImageView>(R.id.ivDialogBadge)
        val tvTitle = view.findViewById<TextView>(R.id.tvDialogTitle)
        val tvMessage = view.findViewById<TextView>(R.id.tvDialogMessage)
        val chkUnderstand = view.findViewById<CheckBox>(R.id.chkUnderstand)
        val btnCancel = view.findViewById<TextView>(R.id.btnDialogCancel)
        val btnConfirm = view.findViewById<TextView>(R.id.btnDialogConfirm)

        styleBadge(context, ivBadge, R.drawable.ic_delete, R.color.expense, R.color.chip_expense_bg)
        tvTitle.text = "Reset all data?"
        tvMessage.text = "This will permanently clear your name, photo, and all saved transactions on this device. This can't be undone."

        chkUnderstand.visibility = View.VISIBLE
        btnConfirm.text = "Reset"
        btnConfirm.isEnabled = false
        btnConfirm.alpha = 0.35f

        chkUnderstand.setOnCheckedChangeListener { _, checked ->
            btnConfirm.isEnabled = checked
            btnConfirm.alpha = if (checked) 1f else 0.35f
        }

        btnCancel.setOnClickListener { dialog.dismiss() }
        btnConfirm.setOnClickListener {
            dialog.dismiss()
            onConfirmReset()
        }
        dialog.show()
    }

    fun showDeleteTransactionDialog(
        context: Context,
        tx: Transaction,
        onConfirmDelete: () -> Unit
    ) {
        val view = LayoutInflater.from(context).inflate(R.layout.dialog_confirm, null)
        val dialog = createStyledDialog(context, view)

        val ivBadge = view.findViewById<ImageView>(R.id.ivDialogBadge)
        val tvTitle = view.findViewById<TextView>(R.id.tvDialogTitle)
        val tvMessage = view.findViewById<TextView>(R.id.tvDialogMessage)
        val layoutPreview = view.findViewById<View>(R.id.layoutTxPreview)
        val ivCategory = view.findViewById<ImageView>(R.id.ivPreviewCategory)
        val tvPreviewTitle = view.findViewById<TextView>(R.id.tvPreviewTitle)
        val tvPreviewSub = view.findViewById<TextView>(R.id.tvPreviewSubtitle)
        val tvPreviewAmt = view.findViewById<TextView>(R.id.tvPreviewAmount)
        val btnCancel = view.findViewById<TextView>(R.id.btnDialogCancel)
        val btnConfirm = view.findViewById<TextView>(R.id.btnDialogConfirm)

        styleBadge(context, ivBadge, R.drawable.ic_delete, R.color.expense, R.color.chip_expense_bg)
        tvTitle.text = "Delete this transaction?"
        tvMessage.text = "You can undo this right after."

        layoutPreview.visibility = View.VISIBLE
        ivCategory.setImageResource(tx.category.icon)
        ImageViewCompat.setImageTintList(
            ivCategory,
            ColorStateList.valueOf(ContextCompat.getColor(context, R.color.text_primary))
        )
        tvPreviewTitle.text = tx.title.ifEmpty { tx.category.label }
        tvPreviewSub.text = "${Format.dayLabel(tx.timeMillis)}, ${Format.time(tx.timeMillis)}"
        tvPreviewAmt.text = Format.signedTaka(tx)
        tvPreviewAmt.setTextColor(
            ContextCompat.getColor(context, if (tx.isIncome) R.color.income else R.color.expense)
        )

        btnConfirm.text = "Delete"
        btnCancel.setOnClickListener { dialog.dismiss() }
        btnConfirm.setOnClickListener {
            dialog.dismiss()
            onConfirmDelete()
        }
        dialog.show()
    }

    fun showLogOutDialog(context: Context, onConfirmLogOut: () -> Unit) {
        val view = LayoutInflater.from(context).inflate(R.layout.dialog_confirm, null)
        val dialog = createStyledDialog(context, view)

        val ivBadge = view.findViewById<ImageView>(R.id.ivDialogBadge)
        val tvTitle = view.findViewById<TextView>(R.id.tvDialogTitle)
        val tvMessage = view.findViewById<TextView>(R.id.tvDialogMessage)
        val btnCancel = view.findViewById<TextView>(R.id.btnDialogCancel)
        val btnConfirm = view.findViewById<TextView>(R.id.btnDialogConfirm)

        styleBadge(context, ivBadge, R.drawable.ic_logout, R.color.warn, R.color.warn_soft)
        tvTitle.text = "Log out?"
        tvMessage.text = "You will be signed out of Google. Your local transactions will stay on this device."
        btnConfirm.text = "Log out"

        btnCancel.setOnClickListener { dialog.dismiss() }
        btnConfirm.setOnClickListener {
            dialog.dismiss()
            onConfirmLogOut()
        }
        dialog.show()
    }

    fun showDeleteAccountDialog(context: Context, onConfirmDelete: () -> Unit) {
        val view = LayoutInflater.from(context).inflate(R.layout.dialog_confirm, null)
        val dialog = createStyledDialog(context, view)

        val ivBadge = view.findViewById<ImageView>(R.id.ivDialogBadge)
        val tvTitle = view.findViewById<TextView>(R.id.tvDialogTitle)
        val tvMessage = view.findViewById<TextView>(R.id.tvDialogMessage)
        val btnCancel = view.findViewById<TextView>(R.id.btnDialogCancel)
        val btnConfirm = view.findViewById<TextView>(R.id.btnDialogConfirm)

        styleBadge(context, ivBadge, R.drawable.ic_delete, R.color.expense, R.color.chip_expense_bg)
        tvTitle.text = "Delete account?"
        tvMessage.text = "This permanently deletes your cloud backup, local transactions, and SpendSnap account. This cannot be undone."
        btnConfirm.text = "Delete"

        btnCancel.setOnClickListener { dialog.dismiss() }
        btnConfirm.setOnClickListener {
            dialog.dismiss()
            onConfirmDelete()
        }
        dialog.show()
    }

    fun showPrivacyPolicyDialog(context: Context) {
        val view = LayoutInflater.from(context).inflate(R.layout.dialog_confirm, null)
        val dialog = createStyledDialog(context, view)

        val ivBadge = view.findViewById<ImageView>(R.id.ivDialogBadge)
        val tvTitle = view.findViewById<TextView>(R.id.tvDialogTitle)
        val tvMessage = view.findViewById<TextView>(R.id.tvDialogMessage)
        val btnCancel = view.findViewById<TextView>(R.id.btnDialogCancel)
        val btnConfirm = view.findViewById<TextView>(R.id.btnDialogConfirm)

        styleBadge(context, ivBadge, R.drawable.ic_info, R.color.info, R.color.info_soft)
        tvTitle.text = "Privacy & Data"
        tvMessage.text = "SpendSnap stores your transactions locally on your device. If you sign in with Google, your data syncs securely to your private Firebase account.\n\nCamera & Microphone are used only when you tap AI Scan or Voice Log. MFS Auto-Detect (if enabled) only reads financial alerts to log transactions and never shares personal messages."

        btnCancel.visibility = View.GONE
        btnConfirm.text = "Got it"
        btnConfirm.setBackgroundResource(R.drawable.bg_lime_button_14)
        btnConfirm.setTextColor(ContextCompat.getColor(context, R.color.on_lime))
        btnConfirm.setOnClickListener { dialog.dismiss() }
        dialog.show()
    }

    fun showPermissionDialog(
        context: Context,
        @DrawableRes iconRes: Int,
        title: String,
        message: String,
        onAllow: () -> Unit
    ) {
        val view = LayoutInflater.from(context).inflate(R.layout.dialog_confirm, null)
        val dialog = createStyledDialog(context, view)

        val ivBadge = view.findViewById<ImageView>(R.id.ivDialogBadge)
        val tvTitle = view.findViewById<TextView>(R.id.tvDialogTitle)
        val tvMessage = view.findViewById<TextView>(R.id.tvDialogMessage)
        val btnCancel = view.findViewById<TextView>(R.id.btnDialogCancel)
        val btnConfirm = view.findViewById<TextView>(R.id.btnDialogConfirm)

        styleBadge(context, ivBadge, iconRes, R.color.info, R.color.info_soft)
        tvTitle.text = title
        tvMessage.text = message

        btnCancel.text = "Not now"
        btnConfirm.text = "Allow"
        btnConfirm.setBackgroundResource(R.drawable.bg_lime_button_14)
        btnConfirm.setTextColor(ContextCompat.getColor(context, R.color.on_lime))

        btnCancel.setOnClickListener { dialog.dismiss() }
        btnConfirm.setOnClickListener {
            dialog.dismiss()
            onAllow()
        }
        dialog.show()
    }

    fun showBudgetDialog(
        context: Context,
        currentBudget: Long,
        subtitle: String? = null,
        onSave: (Long) -> Unit
    ) {
        val view = LayoutInflater.from(context).inflate(R.layout.dialog_input, null)
        val dialog = createStyledDialog(context, view)

        val ivBadge = view.findViewById<ImageView>(R.id.ivInputBadge)
        styleBadge(context, ivBadge, R.drawable.ic_quick_budget, R.color.accent_text, R.color.lime_soft)
        if (!subtitle.isNullOrBlank()) {
            view.findViewById<TextView>(R.id.tvInputSubtitle).text = subtitle
        }

        val etInput = view.findViewById<EditText>(R.id.etDialogInput)
        val btnCancel = view.findViewById<TextView>(R.id.btnInputCancel)
        val btnSave = view.findViewById<TextView>(R.id.btnInputSave)

        etInput.inputType = InputType.TYPE_CLASS_NUMBER
        etInput.setText(currentBudget.toString())
        etInput.setSelection(etInput.text.length)

        view.findViewById<TextView>(R.id.chip20k).setOnClickListener {
            etInput.setText("20000")
            etInput.setSelection(etInput.text.length)
        }
        view.findViewById<TextView>(R.id.chip30k).setOnClickListener {
            etInput.setText("30000")
            etInput.setSelection(etInput.text.length)
        }
        view.findViewById<TextView>(R.id.chip40k).setOnClickListener {
            etInput.setText("40000")
            etInput.setSelection(etInput.text.length)
        }

        btnCancel.setOnClickListener { dialog.dismiss() }
        btnSave.setOnClickListener {
            val amount = etInput.text.toString().trim().replace(",", "").toLongOrNull()
            if (amount != null && amount > 0) {
                dialog.dismiss()
                onSave(amount)
            } else {
                etInput.error = "Enter a valid amount"
            }
        }
        dialog.show()
    }

    fun showEditNameDialog(
        context: Context,
        currentName: String,
        onSave: (String) -> Unit
    ) {
        val view = LayoutInflater.from(context).inflate(R.layout.dialog_input, null)
        val dialog = createStyledDialog(context, view)

        val ivBadge = view.findViewById<ImageView>(R.id.ivInputBadge)
        styleBadge(context, ivBadge, R.drawable.ic_edit, R.color.accent_text, R.color.lime_soft)
        view.findViewById<TextView>(R.id.tvInputTitle).text = "Display name"
        view.findViewById<TextView>(R.id.tvInputSubtitle).text = "Shown on your dashboard and profile."
        view.findViewById<TextView>(R.id.tvInputPrefix).visibility = View.GONE
        view.findViewById<LinearLayout>(R.id.layoutBudgetChips).visibility = View.GONE

        val etInput = view.findViewById<EditText>(R.id.etDialogInput)
        val params = etInput.layoutParams as LinearLayout.LayoutParams
        params.marginStart = 0
        etInput.layoutParams = params
        etInput.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
        etInput.textSize = 18f
        etInput.hint = "Enter your name"
        etInput.setText(currentName)
        etInput.setSelection(etInput.text.length)

        view.findViewById<TextView>(R.id.btnInputCancel).setOnClickListener { dialog.dismiss() }
        view.findViewById<TextView>(R.id.btnInputSave).setOnClickListener {
            val name = etInput.text.toString().trim()
            if (name.isEmpty()) {
                etInput.error = "Name cannot be empty"
            } else {
                dialog.dismiss()
                onSave(name)
            }
        }
        dialog.show()
    }

    fun showPhotoOptionsSheet(
        context: Context,
        hasPhoto: Boolean,
        onTakePhoto: () -> Unit,
        onChooseGallery: () -> Unit,
        onRemovePhoto: () -> Unit
    ) {
        val view = LayoutInflater.from(context).inflate(R.layout.dialog_photo_sheet, null)
        val sheet = createEdgeToEdgeSheet(context, view)

        view.findViewById<View>(R.id.optTakePhoto).setOnClickListener {
            sheet.dismiss()
            onTakePhoto()
        }
        view.findViewById<View>(R.id.optChooseGallery).setOnClickListener {
            sheet.dismiss()
            onChooseGallery()
        }

        val removeRow = view.findViewById<View>(R.id.optRemovePhoto)
        if (hasPhoto) {
            removeRow.visibility = View.VISIBLE
            removeRow.setOnClickListener {
                sheet.dismiss()
                onRemovePhoto()
            }
        }
        sheet.show()
    }

    fun showTransactionActionsSheet(
        context: Context,
        tx: Transaction,
        onEdit: () -> Unit,
        onChangeIcon: () -> Unit,
        onDelete: () -> Unit
    ) {
        val view = LayoutInflater.from(context).inflate(R.layout.dialog_tx_actions_sheet, null)
        val sheet = createEdgeToEdgeSheet(context, view)

        val ivIcon = view.findViewById<ImageView>(R.id.ivSheetTxIcon)
        SmartIconResolver.bindTransactionIcon(ivIcon, tx)
        view.findViewById<TextView>(R.id.tvSheetTxTitle).text = tx.title.ifEmpty { tx.category.label }
        view.findViewById<TextView>(R.id.tvSheetTxSubtitle).text =
            "${Format.dayLabel(tx.timeMillis)}, ${Format.time(tx.timeMillis)}"
        val tvAmt = view.findViewById<TextView>(R.id.tvSheetTxAmount)
        tvAmt.text = Format.signedTaka(tx)
        tvAmt.setTextColor(
            ContextCompat.getColor(context, if (tx.isIncome) R.color.income else R.color.expense)
        )

        view.findViewById<View>(R.id.optTxEdit).setOnClickListener {
            sheet.dismiss()
            onEdit()
        }
        view.findViewById<View>(R.id.optTxChangeIcon).setOnClickListener {
            sheet.dismiss()
            onChangeIcon()
        }
        view.findViewById<View>(R.id.optTxDelete).setOnClickListener {
            sheet.dismiss()
            onDelete()
        }
        sheet.show()
    }

    fun showIconPickerSheet(
        context: Context,
        onSelectIconKey: (String) -> Unit
    ) {
        val view = LayoutInflater.from(context).inflate(R.layout.dialog_icon_picker_sheet, null)
        val sheet = createEdgeToEdgeSheet(context, view)

        val etSearch = view.findViewById<EditText>(R.id.etIconSearch)
        val tvStatus = view.findViewById<TextView>(R.id.tvIconSearchStatus)
        val grid = view.findViewById<GridLayout>(R.id.gridIconChoices)
        val density = context.resources.displayMetrics.density
        val handler = Handler(Looper.getMainLooper())
        var searchToken = 0

        fun addTile(
            key: String,
            labelText: String,
            fgColor: Int,
            bindIcon: (ImageView) -> Unit
        ) {
            val tile = LinearLayout(context).apply {
                layoutParams = GridLayout.LayoutParams().apply {
                    width = 0
                    columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                    setMargins(
                        (4 * density).toInt(),
                        (4 * density).toInt(),
                        (4 * density).toInt(),
                        (8 * density).toInt()
                    )
                }
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(
                    (6 * density).toInt(),
                    (10 * density).toInt(),
                    (6 * density).toInt(),
                    (10 * density).toInt()
                )
                setBackgroundResource(R.drawable.bg_tag_unselected)
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    sheet.dismiss()
                    onSelectIconKey(key)
                }
            }

            val icon = ImageView(context).apply {
                layoutParams = LinearLayout.LayoutParams((36 * density).toInt(), (36 * density).toInt())
                setPadding((7 * density).toInt(), (7 * density).toInt(), (7 * density).toInt(), (7 * density).toInt())
                setBackgroundResource(R.drawable.bg_icon_soft)
                backgroundTintList = ColorStateList.valueOf(
                    Color.argb(38, Color.red(fgColor), Color.green(fgColor), Color.blue(fgColor))
                )
                bindIcon(this)
            }

            val label = TextView(context).apply {
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = (6 * density).toInt() }
                text = labelText
                textSize = 11f
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                setTextColor(ContextCompat.getColor(context, R.color.text_secondary))
            }

            tile.addView(icon)
            tile.addView(label)
            grid.addView(tile)
        }

        fun renderGrid(
            localItems: List<SmartIconResolver.IconChoice>,
            onlineItems: List<SmartIconResolver.OnlineIconChoice>
        ) {
            grid.removeAllViews()
            val localNames = localItems.map { it.label.lowercase() }.toSet()

            localItems.forEach { choice ->
                val fg = ContextCompat.getColor(context, choice.colorRes)
                addTile(choice.key, choice.label, fg) { iv ->
                    iv.setImageResource(choice.iconRes)
                    if (!choice.preserveOriginalColors) {
                        ImageViewCompat.setImageTintList(iv, ColorStateList.valueOf(fg))
                    }
                }
            }

            onlineItems.filter { it.label.lowercase() !in localNames }.forEach { online ->
                val fg = ContextCompat.getColor(context, online.colorRes)
                addTile(online.key, online.label, fg) { iv ->
                    iv.setImageDrawable(LucideVectorDrawable(online.svgBody, fg))
                }
            }
        }

        renderGrid(SmartIconResolver.ICON_CHOICES, emptyList())

        var pendingRunnable: Runnable? = null
        etSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                val query = s?.toString().orEmpty().trim()
                val localMatches = SmartIconResolver.filterLocalChoices(query)
                renderGrid(localMatches, emptyList())

                pendingRunnable?.let { handler.removeCallbacks(it) }
                val currentToken = ++searchToken

                if (query.length < 2) {
                    tvStatus.visibility = View.GONE
                    return
                }

                tvStatus.text = "Searching & generating icons for \"$query\"..."
                tvStatus.visibility = View.VISIBLE

                val r = Runnable {
                    SmartIconResolver.searchOnlineLucideIcons(context, query) { onlineResults ->
                        if (currentToken != searchToken || !sheet.isShowing) return@searchOnlineLucideIcons
                        renderGrid(localMatches, onlineResults)
                        tvStatus.visibility = if (localMatches.isEmpty() && onlineResults.isEmpty()) {
                            tvStatus.text = "No matching icons found"
                            View.VISIBLE
                        } else {
                            View.GONE
                        }
                    }
                }
                pendingRunnable = r
                handler.postDelayed(r, 320L)
            }
        })

        sheet.setOnDismissListener {
            pendingRunnable?.let { handler.removeCallbacks(it) }
        }
        sheet.show()
    }

    fun showDayTransactionsSheet(
        context: Context,
        dayStartMillis: Long,
        shortDayLabel: String,
        transactions: List<Transaction>,
        onTxClick: (Transaction) -> Unit,
        onAddForDay: () -> Unit
    ) {
        val view = LayoutInflater.from(context).inflate(R.layout.dialog_day_tx_sheet, null)
        val sheet = createEdgeToEdgeSheet(context, view)

        val dayName = SimpleDateFormat("EEEE", Locale.getDefault()).format(Date(dayStartMillis))
        val dateText = SimpleDateFormat("d MMM yyyy", Locale.getDefault()).format(Date(dayStartMillis))
        val spent = transactions.filter { !it.isIncome }.sumOf { it.amount }

        view.findViewById<TextView>(R.id.tvDaySheetTitle).text = dayName
        view.findViewById<TextView>(R.id.tvDaySheetDate).text = dateText

        val tvTotal = view.findViewById<TextView>(R.id.tvDaySheetTotal)
        if (spent > 0L) {
            tvTotal.text = "Spent ${Format.taka(spent)}"
            tvTotal.setTextColor(ContextCompat.getColor(context, R.color.expense))
        } else {
            tvTotal.text = Format.taka(0)
            tvTotal.setTextColor(ContextCompat.getColor(context, R.color.text_secondary))
        }

        val rv = view.findViewById<RecyclerView>(R.id.rvDaySheetTransactions)
        val tvEmpty = view.findViewById<TextView>(R.id.tvDaySheetEmpty)
        if (transactions.isEmpty()) {
            rv.visibility = View.GONE
            tvEmpty.visibility = View.VISIBLE
            tvEmpty.text = "No transactions on $dayName."
        } else {
            rv.visibility = View.VISIBLE
            tvEmpty.visibility = View.GONE
            val dayAdapter = TransactionAdapter(
                showDay = false,
                onClick = { tx ->
                    sheet.dismiss()
                    onTxClick(tx)
                }
            )
            rv.layoutManager = LinearLayoutManager(context)
            rv.adapter = dayAdapter
            dayAdapter.submitList(transactions.map { TransactionListItem.Row(it) })
        }

        val btnAdd = view.findViewById<TextView>(R.id.btnDaySheetAdd)
        btnAdd.text = "Add for $shortDayLabel"
        btnAdd.setOnClickListener {
            sheet.dismiss()
            onAddForDay()
        }

        sheet.show()
    }

    fun showSnapAnalyzingDialog(context: Context, bitmap: android.graphics.Bitmap): Dialog {
        val view = LayoutInflater.from(context).inflate(R.layout.dialog_snap_analyzing, null)
        val thumb = view.findViewById<ImageView>(R.id.ivSnapAnalyzingThumb)
        thumb.clipToOutline = true
        thumb.setImageBitmap(bitmap)
        val dialog = createStyledDialog(context, view)
        dialog.setCancelable(false)
        dialog.show()
        return dialog
    }

    fun showSnapQuickLogSheet(
        context: Context,
        bitmap: android.graphics.Bitmap,
        result: SmartSnapAnalyzer.SnapResult,
        onSave: (title: String, category: Category, amount: Long) -> Unit,
        onOpenFullForm: (title: String, category: Category, amount: Long?) -> Unit
    ) {
        val view = LayoutInflater.from(context).inflate(R.layout.dialog_snap_quick_log, null)
        val sheet = createEdgeToEdgeSheet(context, view)

        val ivThumb = view.findViewById<ImageView>(R.id.ivSnapThumb)
        val tvBadge = view.findViewById<TextView>(R.id.tvSnapBadge)
        val etTitle = view.findViewById<EditText>(R.id.etSnapTitle)
        val etAmount = view.findViewById<EditText>(R.id.etSnapAmount)
        val catContainer = view.findViewById<LinearLayout>(R.id.snapCategoryContainer)
        val btnFullForm = view.findViewById<TextView>(R.id.btnSnapFullForm)
        val btnSave = view.findViewById<TextView>(R.id.btnSnapSave)

        ivThumb.clipToOutline = true
        ivThumb.setImageBitmap(bitmap)

        var selectedCategory = result.category
        tvBadge.text = if (result.usedCloudAi) {
            "AI Detected · ${selectedCategory.label}"
        } else {
            "Smart Scan · ${selectedCategory.label}"
        }

        etTitle.setText(result.title)
        etTitle.setSelection(result.title.length)
        if (result.amount != null && result.amount > 0L) {
            val amtText = result.amount.toString()
            etAmount.setText(amtText)
            etAmount.setSelection(amtText.length)
        }

        val expenseCategories = listOf(
            Category.FOOD, Category.TRANSPORT, Category.SHOPPING,
            Category.BILLS, Category.LEISURE, Category.EDUCATION,
            Category.HEALTH, Category.OTHER
        )
        val density = context.resources.displayMetrics.density
        val onLime = ContextCompat.getColor(context, R.color.on_lime)
        val textPrimary = ContextCompat.getColor(context, R.color.text_primary)
        val chipViews = mutableListOf<Pair<TextView, Category>>()

        fun refreshCategoryChips() {
            chipViews.forEach { (chip, cat) ->
                val active = cat == selectedCategory
                chip.setBackgroundResource(if (active) R.drawable.bg_tab_active else R.drawable.bg_tab_inactive)
                chip.setTextColor(if (active) onLime else textPrimary)
            }
            tvBadge.text = if (result.usedCloudAi) {
                "AI Detected · ${selectedCategory.label}"
            } else {
                "Smart Scan · ${selectedCategory.label}"
            }
        }

        expenseCategories.forEach { cat ->
            val chip = TextView(context).apply {
                text = cat.label
                textSize = 12.5f
                setTypeface(null, android.graphics.Typeface.BOLD)
                setPadding(
                    (14 * density).toInt(),
                    (8 * density).toInt(),
                    (14 * density).toInt(),
                    (8 * density).toInt()
                )
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    marginEnd = (8 * density).toInt()
                }
                setOnClickListener {
                    HapticHelper.tap(this)
                    selectedCategory = cat
                    refreshCategoryChips()
                }
            }
            chipViews.add(chip to cat)
            catContainer.addView(chip)
        }
        refreshCategoryChips()

        btnFullForm.setOnClickListener {
            HapticHelper.tap(it)
            val title = etTitle.text.toString().trim().ifEmpty { selectedCategory.label }
            val amt = etAmount.text.toString().trim().toLongOrNull()
            sheet.dismiss()
            onOpenFullForm(title, selectedCategory, amt)
        }

        btnSave.setOnClickListener {
            val title = etTitle.text.toString().trim().ifEmpty { selectedCategory.label }
            val amount = etAmount.text.toString().trim().toLongOrNull()
            if (amount == null || amount <= 0L) {
                etAmount.error = "Enter valid amount"
                etAmount.requestFocus()
                return@setOnClickListener
            }
            HapticHelper.confirm(it)
            sheet.dismiss()
            onSave(title, selectedCategory, amount)
        }

        sheet.window?.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE)
        sheet.show()
        etAmount.requestFocus()
    }

    fun showVoiceReviewSheet(
        context: Context,
        transcript: String,
        items: List<SmartVoiceParser.VoiceItem>,
        onSaveAll: (List<SmartVoiceParser.VoiceItem>) -> Unit
    ) {
        val view = LayoutInflater.from(context).inflate(R.layout.dialog_voice_review_sheet, null)
        val sheet = createEdgeToEdgeSheet(context, view)

        view.findViewById<TextView>(R.id.tvVoiceTranscript).text = "\"$transcript\""
        val container = view.findViewById<LinearLayout>(R.id.voiceItemsContainer)
        val btnSaveAll = view.findViewById<TextView>(R.id.btnVoiceSaveAll)
        val remaining = items.toMutableList()
        val density = context.resources.displayMetrics.density

        fun renderItems() {
            container.removeAllViews()
            btnSaveAll.text = if (remaining.size == 1) "Save 1 Item" else "Save All (${remaining.size})"
            remaining.forEachIndexed { idx, item ->
                val row = LinearLayout(context).apply {
                    setBackgroundResource(R.drawable.bg_tab_inactive)
                    gravity = android.view.Gravity.CENTER_VERTICAL
                    orientation = LinearLayout.HORIZONTAL
                    setPadding((12 * density).toInt(), (10 * density).toInt(), (12 * density).toInt(), (10 * density).toInt())
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { bottomMargin = (8 * density).toInt() }
                }
                val infoCol = LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                }
                val tvTitle = TextView(context).apply {
                    text = item.title
                    textSize = 14f
                    setTypeface(null, android.graphics.Typeface.BOLD)
                    setTextColor(ContextCompat.getColor(context, R.color.text_primary))
                }
                val tvSub = TextView(context).apply {
                    val kind = if (item.isIncome) "Income" else item.category.label
                    text = "$kind · ${Format.taka(item.amount)}"
                    textSize = 12f
                    setTextColor(
                        ContextCompat.getColor(
                            context,
                            if (item.isIncome) R.color.income else R.color.text_secondary
                        )
                    )
                }
                infoCol.addView(tvTitle)
                infoCol.addView(tvSub)

                val btnRemove = TextView(context).apply {
                    text = "×"
                    textSize = 18f
                    setTypeface(null, android.graphics.Typeface.BOLD)
                    setTextColor(ContextCompat.getColor(context, R.color.expense))
                    setPadding((10 * density).toInt(), (4 * density).toInt(), (6 * density).toInt(), (4 * density).toInt())
                    setOnClickListener {
                        HapticHelper.tap(this)
                        remaining.removeAt(idx)
                        if (remaining.isEmpty()) sheet.dismiss() else renderItems()
                    }
                }

                row.addView(infoCol)
                row.addView(btnRemove)
                container.addView(row)
            }
        }
        renderItems()

        btnSaveAll.setOnClickListener {
            if (remaining.isEmpty()) return@setOnClickListener
            HapticHelper.confirm(it)
            sheet.dismiss()
            onSaveAll(remaining.toList())
        }

        sheet.show()
    }

    fun showPasteSmsSheet(
        context: Context,
        initialSms: String? = null,
        onAutoFill: (MfsTransactionParser.ParsedMfsTx, includeFee: Boolean) -> Unit,
        onSave: (MfsTransactionParser.ParsedMfsTx, includeFee: Boolean) -> Unit
    ) {
        val view = LayoutInflater.from(context).inflate(R.layout.dialog_paste_sms, null)
        val sheet = createEdgeToEdgeSheet(context, view)

        val etSms = view.findViewById<EditText>(R.id.etSmsInput)
        val cbFee = view.findViewById<android.widget.CheckBox>(R.id.cbIncludeFee)
        val btnFill = view.findViewById<TextView>(R.id.btnSmsFillForm)
        val btnSave = view.findViewById<TextView>(R.id.btnSmsParseSave)

        if (!initialSms.isNullOrBlank()) {
            etSms.setText(initialSms)
            etSms.setSelection(initialSms.length)
        }

        fun parseAndHandle(isSave: Boolean) {
            val raw = etSms.text.toString().trim()
            if (raw.isEmpty()) {
                etSms.error = "Paste a transaction SMS first"
                etSms.requestFocus()
                return
            }
            btnFill.isEnabled = false
            btnSave.isEnabled = false
            btnSave.text = "Parsing..."
            MfsTransactionParser.parseAsync(raw, allowAiFallback = true) { parsed ->
                if (!sheet.isShowing) return@parseAsync
                btnFill.isEnabled = true
                btnSave.isEnabled = true
                btnSave.text = "Parse & Save"
                if (parsed == null) {
                    etSms.error = "Could not detect a valid transaction"
                    return@parseAsync
                }
                HapticHelper.confirm(if (isSave) btnSave else btnFill)
                sheet.dismiss()
                if (isSave) onSave(parsed, cbFee.isChecked) else onAutoFill(parsed, cbFee.isChecked)
            }
        }

        btnFill.setOnClickListener { parseAndHandle(isSave = false) }
        btnSave.setOnClickListener { parseAndHandle(isSave = true) }

        sheet.window?.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE)
        sheet.show()
        etSms.requestFocus()
    }

    fun showVoiceListeningSheet(
        context: Context,
        onTranscriptReady: (String) -> Unit
    ) {
        val view = LayoutInflater.from(context).inflate(R.layout.dialog_voice_listening, null)
        val sheet = createEdgeToEdgeSheet(context, view)

        val tvLang = view.findViewById<TextView>(R.id.tvVoiceLangToggle)
        val tvStatus = view.findViewById<TextView>(R.id.tvVoiceStatus)
        val tvLiveText = view.findViewById<TextView>(R.id.tvVoiceLiveText)
        val vPulse = view.findViewById<View>(R.id.vVoicePulse)
        val bars = listOf(
            view.findViewById<View>(R.id.barVoice1),
            view.findViewById<View>(R.id.barVoice2),
            view.findViewById<View>(R.id.barVoice3),
            view.findViewById<View>(R.id.barVoice4),
            view.findViewById<View>(R.id.barVoice5)
        )
        val btnCancel = view.findViewById<TextView>(R.id.btnVoiceCancel)
        val btnDone = view.findViewById<TextView>(R.id.btnVoiceDone)

        var useBangla = false
        var latestTranscript = ""
        var delivered = false
        val recognizer = android.speech.SpeechRecognizer.createSpeechRecognizer(context)

        fun startListening() {
            val langTag = if (useBangla) "bn-BD" else "en-US"
            val intent = android.content.Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(
                    android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                    android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                )
                putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE, langTag)
                putExtra(android.speech.RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(android.speech.RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            }
            tvStatus.text = "Listening..."
            recognizer.startListening(intent)
        }

        fun submitIfReady() {
            if (delivered) return
            delivered = true
            val text = latestTranscript.trim()
            sheet.dismiss()
            if (text.isNotEmpty()) {
                onTranscriptReady(text)
            }
        }

        recognizer.setRecognitionListener(object : android.speech.RecognitionListener {
            override fun onReadyForSpeech(params: android.os.Bundle?) {
                tvStatus.text = "Listening..."
            }

            override fun onBeginningOfSpeech() {
                tvStatus.text = "Hearing you..."
            }

            override fun onRmsChanged(rmsdB: Float) {
                val level = ((rmsdB + 2f) / 12f).coerceIn(0.15f, 1.4f)
                vPulse.scaleX = 0.92f + level * 0.25f
                vPulse.scaleY = 0.92f + level * 0.25f
                val factors = floatArrayOf(0.55f, 0.85f, 1.15f, 0.85f, 0.55f)
                bars.forEachIndexed { i, bar ->
                    bar.scaleY = (0.4f + level * factors[i]).coerceIn(0.4f, 1.8f)
                }
            }

            override fun onBufferReceived(buffer: ByteArray?) = Unit

            override fun onEndOfSpeech() {
                tvStatus.text = "Processing..."
            }

            override fun onError(error: Int) {
                if (!sheet.isShowing || delivered) return
                if (latestTranscript.isNotBlank()) {
                    submitIfReady()
                } else {
                    tvStatus.text = "Tap Done or switch language & speak"
                }
            }

            override fun onResults(results: android.os.Bundle?) {
                val spoken = results
                    ?.getStringArrayList(android.speech.SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    ?.trim()
                    .orEmpty()
                if (spoken.isNotEmpty()) {
                    latestTranscript = spoken
                    tvLiveText.text = spoken
                    tvLiveText.setTextColor(ContextCompat.getColor(context, R.color.text_primary))
                }
                submitIfReady()
            }

            override fun onPartialResults(partialResults: android.os.Bundle?) {
                val partial = partialResults
                    ?.getStringArrayList(android.speech.SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    ?.trim()
                    .orEmpty()
                if (partial.isNotEmpty()) {
                    latestTranscript = partial
                    tvLiveText.text = partial
                    tvLiveText.setTextColor(ContextCompat.getColor(context, R.color.text_primary))
                }
            }

            override fun onEvent(eventType: Int, params: android.os.Bundle?) = Unit
        })

        tvLang.setOnClickListener {
            HapticHelper.tap(it)
            useBangla = !useBangla
            tvLang.text = if (useBangla) "বাংলা (BN)" else "English (EN)"
            tvLiveText.text = if (useBangla) {
                "বলুন: \"চা ২০ টাকা, রিকশা ৪০\""
            } else {
                "Say e.g. \"Cha 20, Rickshaw 40\" or \"Medicine 100\""
            }
            tvLiveText.setTextColor(ContextCompat.getColor(context, R.color.text_secondary))
            latestTranscript = ""
            recognizer.cancel()
            startListening()
        }

        btnCancel.setOnClickListener {
            HapticHelper.tap(it)
            delivered = true
            sheet.dismiss()
        }

        btnDone.setOnClickListener {
            HapticHelper.confirm(it)
            if (latestTranscript.isNotBlank()) {
                submitIfReady()
            } else {
                recognizer.stopListening()
            }
        }

        sheet.setOnDismissListener {
            try {
                recognizer.destroy()
            } catch (_: Exception) {
            }
        }

        sheet.show()
        startListening()
    }
}
