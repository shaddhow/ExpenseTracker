package com.example.expensetracker

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.fragment.app.Fragment
import com.google.android.material.button.MaterialButton
import com.google.android.material.floatingactionbutton.FloatingActionButton
import com.google.android.material.switchmaterial.SwitchMaterial
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.abs

class ProfileFragment : Fragment() {

    private lateinit var ivProfileImage: ImageView
    private lateinit var tvProfileInitials: TextView
    private lateinit var tvProfileName: TextView
    private lateinit var tvAccountStatus: TextView
    private lateinit var btnRemovePhoto: TextView
    private lateinit var tvStatTxCount: TextView
    private lateinit var tvStatBudgetUsed: TextView
    private lateinit var tvStatNetBalance: TextView
    private lateinit var layoutGuestCloudCard: View
    private lateinit var layoutSignedInCloudCard: View
    private lateinit var btnProfileGoogleSignIn: MaterialButton
    private lateinit var rowCloudSync: View
    private lateinit var rowExportCsv: View
    private lateinit var rowPrivacyPolicy: View
    private lateinit var rowLogOut: View
    private lateinit var dividerLogOut: View
    private lateinit var rowDeleteAccount: View
    private lateinit var dividerDeleteAccount: View
    private lateinit var rowResetProfile: View

    private val pickImageLauncher = registerForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null && isAdded) {
            val savedUri = persistPickedImage(uri) ?: uri.toString()
            UserManager.saveProfileImageUri(requireContext(), savedUri)
            updateProfileAvatar(savedUri)
            AppFeedback.show(requireActivity(), "Profile picture updated", AppFeedback.Tone.SUCCESS)
        }
    }

    private val takePhotoLauncher = registerForActivityResult(
        ActivityResultContracts.TakePicturePreview()
    ) { bitmap: Bitmap? ->
        if (bitmap != null && isAdded) {
            val file = File(requireContext().filesDir, "profile_avatar.jpg")
            FileOutputStream(file).use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 90, out)
            }
            val uriString = Uri.fromFile(file).toString()
            UserManager.saveProfileImageUri(requireContext(), uriString)
            updateProfileAvatar(uriString)
            AppFeedback.show(requireActivity(), "Profile picture updated", AppFeedback.Tone.SUCCESS)
        }
    }

    private val requestCameraPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted && isAdded) {
            takePhotoLauncher.launch(null)
        } else if (isAdded) {
            AppFeedback.show(requireActivity(), "Camera permission denied", AppFeedback.Tone.ERROR)
        }
    }

    private val googleSignInLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            AuthManager.handleSignInResult(
                context = requireContext(),
                data = result.data,
                onSuccess = { user ->
                    val name = UserManager.getUserName(requireContext()).ifEmpty { user.displayName ?: "" }
                    tvProfileName.text = name.ifEmpty { "Guest" }
                    updateInitials(name)
                    updateAuthUI()
                    AppFeedback.show(requireActivity(), "Signed in! Syncing data...", AppFeedback.Tone.SUCCESS)
                    CloudSyncManager.syncNow(requireContext()) { ok, msg ->
                        if (isAdded) {
                            refreshStats()
                            if (ok) {
                                (activity as? MainActivity)?.showBanner(
                                    MainActivity.BannerTone.SUCCESS,
                                    "Backup complete",
                                    msg
                                )
                            } else {
                                AppFeedback.show(requireActivity(), msg, AppFeedback.Tone.ERROR)
                            }
                        }
                    }
                },
                onError = { msg ->
                    if (isAdded) AppFeedback.show(requireActivity(), msg, AppFeedback.Tone.ERROR)
                }
            )
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? {
        return inflater.inflate(R.layout.fragment_profile, container, false)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        view.applySystemBarInsets()

        ivProfileImage = view.findViewById(R.id.ivProfileImage)
        tvProfileInitials = view.findViewById(R.id.tvProfileInitials)
        tvProfileName = view.findViewById(R.id.tvProfileName)
        tvAccountStatus = view.findViewById(R.id.tvAccountStatus)
        btnRemovePhoto = view.findViewById(R.id.btnRemovePhoto)
        tvStatTxCount = view.findViewById(R.id.tvStatTxCount)
        tvStatBudgetUsed = view.findViewById(R.id.tvStatBudgetUsed)
        tvStatNetBalance = view.findViewById(R.id.tvStatNetBalance)
        layoutGuestCloudCard = view.findViewById(R.id.layoutGuestCloudCard)
        layoutSignedInCloudCard = view.findViewById(R.id.layoutSignedInCloudCard)
        btnProfileGoogleSignIn = view.findViewById(R.id.btnProfileGoogleSignIn)
        rowCloudSync = view.findViewById(R.id.rowCloudSync)
        rowExportCsv = view.findViewById(R.id.rowExportCsv)
        rowPrivacyPolicy = view.findViewById(R.id.rowPrivacyPolicy)
        rowLogOut = view.findViewById(R.id.rowLogOut)
        dividerLogOut = view.findViewById(R.id.dividerLogOut)
        rowDeleteAccount = view.findViewById(R.id.rowDeleteAccount)
        dividerDeleteAccount = view.findViewById(R.id.dividerDeleteAccount)
        rowResetProfile = view.findViewById(R.id.rowResetProfile)
        ivProfileImage.clipToOutline = true

        val fabChangePhoto = view.findViewById<FloatingActionButton>(R.id.fabChangePhoto)
        val rowProfileNameHeader = view.findViewById<View>(R.id.rowProfileNameHeader)
        val switchThemeMode = view.findViewById<SwitchMaterial>(R.id.switchThemeMode)
        val switchDailyReminder = view.findViewById<SwitchMaterial>(R.id.switchDailyReminder)
        val switchHaptic = view.findViewById<SwitchMaterial>(R.id.switchHaptic)
        val rowMonthlyBudget = view.findViewById<View>(R.id.rowMonthlyBudget)
        val tvProfileBudgetValue = view.findViewById<TextView>(R.id.tvProfileBudgetValue)

        fun styleSwitch(sw: SwitchMaterial, checked: Boolean) {
            val thumbColor = if (checked) {
                android.graphics.Color.WHITE
            } else {
                ContextCompat.getColor(requireContext(), R.color.text_secondary)
            }
            val trackColor = ContextCompat.getColor(
                requireContext(),
                if (checked) R.color.lime else R.color.bg_chip
            )
            sw.thumbTintList = android.content.res.ColorStateList.valueOf(thumbColor)
            sw.trackTintList = android.content.res.ColorStateList.valueOf(trackColor)
        }

        // Theme switch
        val isDark = UserManager.isDarkMode(requireContext())
        switchThemeMode.isChecked = isDark
        styleSwitch(switchThemeMode, isDark)
        switchThemeMode.setOnCheckedChangeListener { _, checked ->
            HapticHelper.tap(switchThemeMode)
            styleSwitch(switchThemeMode, checked)
            UserManager.setDarkMode(requireContext(), checked)
        }

        // Daily reminder switch
        val reminderOn = UserManager.isDailyReminderEnabled(requireContext())
        switchDailyReminder.isChecked = reminderOn
        styleSwitch(switchDailyReminder, reminderOn)
        switchDailyReminder.setOnCheckedChangeListener { _, checked ->
            HapticHelper.tap(switchDailyReminder)
            styleSwitch(switchDailyReminder, checked)
            UserManager.setDailyReminderEnabled(requireContext(), checked)
            if (checked) {
                (activity as? MainActivity)?.requestNotificationsWithRationale()
                AppFeedback.show(requireActivity(), "Daily reminder enabled", AppFeedback.Tone.SUCCESS)
            } else {
                NotificationHelper.cancelDailyReminder(requireContext())
                AppFeedback.show(requireActivity(), "Daily reminder turned off")
            }
        }

        // Haptic feedback switch
        val hapticOn = UserManager.isHapticEnabled(requireContext())
        switchHaptic.isChecked = hapticOn
        styleSwitch(switchHaptic, hapticOn)
        switchHaptic.setOnCheckedChangeListener { _, checked ->
            styleSwitch(switchHaptic, checked)
            UserManager.setHapticEnabled(requireContext(), checked)
            if (checked) {
                HapticHelper.tap(switchHaptic)
                AppFeedback.show(requireActivity(), "Haptic feedback enabled", AppFeedback.Tone.SUCCESS)
            } else {
                AppFeedback.show(requireActivity(), "Haptic feedback turned off")
            }
        }

        // Monthly budget dialog
        fun updateBudgetLabel() {
            val budget = UserManager.getMonthlyBudget(requireContext())
            tvProfileBudgetValue.text = "${Format.taka(budget)} ›"
        }
        updateBudgetLabel()

        rowMonthlyBudget.setOnClickListener {
            HapticHelper.tap(rowMonthlyBudget)
            val currentBudget = UserManager.getMonthlyBudget(requireContext())
            AppDialogs.showBudgetDialog(requireContext(), currentBudget) { newBudget ->
                UserManager.saveMonthlyBudget(requireContext(), newBudget)
                updateBudgetLabel()
                refreshStats()
                CloudSyncManager.saveProfile(UserManager.getUserName(requireContext()), newBudget)
                AppFeedback.show(
                    requireActivity(),
                    "Budget set to ${Format.taka(newBudget)}",
                    AppFeedback.Tone.SUCCESS
                )
            }
        }

        // Populate current user info
        val currentName = UserManager.getUserName(requireContext())
        tvProfileName.text = currentName.ifEmpty { "Guest" }
        updateProfileAvatar(UserManager.getProfileImageUri(requireContext()))
        updateAuthUI()
        refreshStats()

        rowProfileNameHeader.setOnClickListener {
            HapticHelper.tap(rowProfileNameHeader)
            showEditNameDialog()
        }

        fabChangePhoto.setOnClickListener {
            HapticHelper.tap(fabChangePhoto)
            val hasPhoto = !UserManager.getProfileImageUri(requireContext()).isNullOrEmpty()
            AppDialogs.showPhotoOptionsSheet(
                context = requireContext(),
                hasPhoto = hasPhoto,
                onTakePhoto = { handleTakePhoto() },
                onChooseGallery = { pickImageLauncher.launch("image/*") },
                onRemovePhoto = {
                    UserManager.saveProfileImageUri(requireContext(), null)
                    updateProfileAvatar(null)
                    AppFeedback.show(requireActivity(), "Photo removed")
                }
            )
        }

        btnRemovePhoto.setOnClickListener {
            HapticHelper.tap(btnRemovePhoto)
            UserManager.saveProfileImageUri(requireContext(), null)
            updateProfileAvatar(null)
            AppFeedback.show(requireActivity(), "Photo removed")
        }

        btnProfileGoogleSignIn.setOnClickListener {
            HapticHelper.tap(btnProfileGoogleSignIn)
            googleSignInLauncher.launch(AuthManager.signInIntent(requireActivity()))
        }

        rowCloudSync.setOnClickListener {
            HapticHelper.tap(rowCloudSync)
            AppFeedback.show(requireActivity(), "Syncing with cloud...")
            CloudSyncManager.syncNow(requireContext()) { ok, msg ->
                if (isAdded) {
                    refreshStats()
                    if (ok) {
                        (activity as? MainActivity)?.showBanner(
                            MainActivity.BannerTone.SUCCESS,
                            "Backup complete",
                            msg
                        )
                    } else {
                        AppFeedback.show(
                            requireActivity(),
                            msg,
                            AppFeedback.Tone.ERROR,
                            actionLabel = "RETRY",
                            onAction = { rowCloudSync.performClick() }
                        )
                    }
                }
            }
        }

        rowExportCsv.setOnClickListener {
            HapticHelper.tap(rowExportCsv)
            exportTransactionsCsv()
        }
        rowPrivacyPolicy.setOnClickListener {
            HapticHelper.tap(rowPrivacyPolicy)
            AppDialogs.showPrivacyPolicyDialog(requireContext())
        }
        rowLogOut.setOnClickListener {
            HapticHelper.tap(rowLogOut)
            confirmLogOut()
        }
        rowDeleteAccount.setOnClickListener {
            HapticHelper.tap(rowDeleteAccount)
            confirmDeleteAccount()
        }
        rowResetProfile.setOnClickListener {
            HapticHelper.tap(rowResetProfile)
            confirmReset()
        }
    }

    override fun onResume() {
        super.onResume()
        if (isAdded) {
            refreshStats()
            updateAuthUI()
        }
    }

    private fun handleTakePhoto() {
        val granted = ContextCompat.checkSelfPermission(
            requireContext(),
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED

        if (granted) {
            takePhotoLauncher.launch(null)
        } else {
            AppDialogs.showPermissionDialog(
                context = requireContext(),
                iconRes = R.drawable.ic_camera,
                title = "Allow camera access?",
                message = "SpendSnap uses the camera only to take your profile photo. Photos stay on this device.",
                onAllow = {
                    requestCameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                }
            )
        }
    }

    private fun showEditNameDialog() {
        AppDialogs.showEditNameDialog(
            context = requireContext(),
            currentName = UserManager.getUserName(requireContext())
        ) { updatedName ->
            UserManager.saveUserName(requireContext(), updatedName)
            tvProfileName.text = updatedName
            updateInitials(updatedName)
            CloudSyncManager.saveProfile(updatedName, UserManager.getMonthlyBudget(requireContext()))
            AppFeedback.show(requireActivity(), "Changes saved", AppFeedback.Tone.SUCCESS)
        }
    }

    private fun refreshStats() {
        val transactions = TransactionRepository.getAll(requireContext())
        tvStatTxCount.text = transactions.size.toString()

        val now = Calendar.getInstance()
        val currentMonth = now.get(Calendar.MONTH)
        val currentYear = now.get(Calendar.YEAR)

        var monthExpense = 0L
        var totalIncome = 0L
        var totalExpense = 0L
        val txCal = Calendar.getInstance()

        for (tx in transactions) {
            if (tx.isIncome) {
                totalIncome += tx.amount
            } else {
                totalExpense += tx.amount
                txCal.timeInMillis = tx.timeMillis
                if (txCal.get(Calendar.MONTH) == currentMonth && txCal.get(Calendar.YEAR) == currentYear) {
                    monthExpense += tx.amount
                }
            }
        }

        val budget = UserManager.getMonthlyBudget(requireContext()).coerceAtLeast(1L)
        val usedPercent = ((monthExpense * 100) / budget).toInt()
        tvStatBudgetUsed.text = "$usedPercent%"

        val net = totalIncome - totalExpense
        tvStatNetBalance.text = if (net < 0) "− ${Format.taka(abs(net))}" else Format.taka(net)
    }

    private fun updateAuthUI() {
        val user = AuthManager.currentUser()
        if (user != null) {
            val email = user.email ?: "Connected"
            tvAccountStatus.text = "$email · Cloud Sync On"
            layoutGuestCloudCard.visibility = View.GONE
            layoutSignedInCloudCard.visibility = View.VISIBLE
            rowLogOut.visibility = View.VISIBLE
            dividerLogOut.visibility = View.VISIBLE
            rowDeleteAccount.visibility = View.VISIBLE
            dividerDeleteAccount.visibility = View.VISIBLE
        } else {
            tvAccountStatus.text = "Offline Mode · Guest"
            layoutGuestCloudCard.visibility = View.VISIBLE
            layoutSignedInCloudCard.visibility = View.GONE
            rowLogOut.visibility = View.GONE
            dividerLogOut.visibility = View.GONE
            rowDeleteAccount.visibility = View.GONE
            dividerDeleteAccount.visibility = View.GONE
        }
    }

    private fun confirmLogOut() {
        AppDialogs.showLogOutDialog(requireContext()) {
            HapticHelper.confirm(rowLogOut)
            val appCtx = requireContext().applicationContext
            AuthManager.signOut(appCtx) {
                UserManager.setFirstTimeRequired(appCtx)
                if (!isAdded) return@signOut
                val intent = Intent(requireContext(), WelcomeActivity::class.java)
                intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                startActivity(intent)
                requireActivity().finish()
            }
        }
    }

    private fun exportTransactionsCsv() {
        val transactions = TransactionRepository.getAll(requireContext())
        if (transactions.isEmpty()) {
            AppFeedback.show(requireActivity(), "No transactions to export yet")
            return
        }

        try {
            val exportsDir = File(requireContext().cacheDir, "exports").apply { mkdirs() }
            val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
            val csvFile = File(exportsDir, "SpendSnap_$stamp.csv")
            val dateFmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)

            csvFile.bufferedWriter().use { out ->
                out.appendLine("ID,Date,Title,Category,Type,Amount (BDT)")
                for (tx in transactions) {
                    val date = dateFmt.format(Date(tx.timeMillis))
                    val safeTitle = "\"${tx.title.replace("\"", "\"\"")}\""
                    val type = if (tx.isIncome) "Income" else "Expense"
                    out.appendLine("${tx.id},$date,$safeTitle,${tx.category.label},$type,${tx.amount}")
                }
            }

            val uri = FileProvider.getUriForFile(
                requireContext(),
                "${requireContext().packageName}.fileprovider",
                csvFile
            )
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/csv"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, "SpendSnap Transactions ($stamp)")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(shareIntent, "Export SpendSnap CSV"))
        } catch (e: Exception) {
            AppFeedback.show(requireActivity(), e.localizedMessage ?: "Export failed", AppFeedback.Tone.ERROR)
        }
    }

    private fun confirmDeleteAccount() {
        AppDialogs.showDeleteAccountDialog(requireContext()) {
            HapticHelper.confirm(rowDeleteAccount)
            val appCtx = requireContext().applicationContext
            AppFeedback.show(requireActivity(), "Deleting account...")
            CloudSyncManager.deleteAllCloudData { cloudOk, cloudErr ->
                if (!cloudOk) {
                    if (isAdded) {
                        AppFeedback.show(
                            requireActivity(),
                            cloudErr ?: "Failed to delete cloud data",
                            AppFeedback.Tone.ERROR
                        )
                    }
                    return@deleteAllCloudData
                }
                AuthManager.deleteAccount(
                    context = appCtx,
                    onSuccess = {
                        TransactionRepository.clearAll(appCtx)
                        UserManager.resetUserData(appCtx)
                        NotificationHelper.cancelDailyReminder(appCtx)
                        File(appCtx.filesDir, "profile_avatar.jpg").delete()
                        if (!isAdded) return@deleteAccount
                        val intent = Intent(requireContext(), WelcomeActivity::class.java)
                        intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                        startActivity(intent)
                        requireActivity().finish()
                    },
                    onError = { msg ->
                        if (isAdded) AppFeedback.show(requireActivity(), msg, AppFeedback.Tone.ERROR)
                    }
                )
            }
        }
    }

    private fun confirmReset() {
        AppDialogs.showResetDialog(requireContext()) {
            HapticHelper.confirm(rowResetProfile)
            val appCtx = requireContext().applicationContext
            TransactionRepository.clearAll(appCtx)
            UserManager.resetUserData(appCtx)
            NotificationHelper.cancelDailyReminder(appCtx)
            File(appCtx.filesDir, "profile_avatar.jpg").delete()
            AuthManager.signOut(appCtx) {
                if (!isAdded) return@signOut
                val intent = Intent(requireContext(), WelcomeActivity::class.java)
                intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                startActivity(intent)
                requireActivity().finish()
            }
        }
    }

    private fun persistPickedImage(uri: Uri): String? {
        return try {
            val file = File(requireContext().filesDir, "profile_avatar.jpg")
            requireContext().contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(file).use { output ->
                    input.copyTo(output)
                }
            } ?: return null
            Uri.fromFile(file).toString()
        } catch (_: Exception) {
            null
        }
    }

    private fun updateProfileAvatar(uriString: String?) {
        val name = UserManager.getUserName(requireContext())
        if (!uriString.isNullOrEmpty()) {
            try {
                ivProfileImage.setImageURI(null)
                ivProfileImage.setImageURI(Uri.parse(uriString))
                ivProfileImage.visibility = View.VISIBLE
                tvProfileInitials.visibility = View.GONE
                btnRemovePhoto.visibility = View.VISIBLE
                return
            } catch (_: Exception) {
            }
        }

        ivProfileImage.visibility = View.GONE
        tvProfileInitials.visibility = View.VISIBLE
        btnRemovePhoto.visibility = View.GONE
        updateInitials(name)
    }

    private fun updateInitials(name: String) {
        val initials = name.split(" ")
            .filter { it.isNotEmpty() }
            .take(2)
            .joinToString("") { it.first().uppercase() }
        tvProfileInitials.text = initials.ifEmpty { "SS" }
    }
}
