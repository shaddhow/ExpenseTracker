package com.example.expensetracker

import android.Manifest
import android.content.Intent
import android.content.res.ColorStateList
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.widget.ImageViewCompat
import androidx.fragment.app.Fragment
import androidx.viewpager2.adapter.FragmentStateAdapter
import androidx.viewpager2.widget.ViewPager2
import java.util.Calendar
import kotlin.math.abs

class MainActivity : AppCompatActivity() {

    enum class BannerTone { WARN, SUCCESS, ERROR, INFO }

    private lateinit var bottomNav: CurvedBottomNavView
    private lateinit var viewPager: ViewPager2
    private lateinit var bannerCard: View
    private lateinit var ivBannerBadge: ImageView
    private lateinit var tvBannerTitle: TextView
    private lateinit var tvBannerMessage: TextView
    private lateinit var pbBannerProgress: ProgressBar
    private val bannerHandler = Handler(Looper.getMainLooper())
    private val hideBannerRunnable = Runnable { dismissBanner() }

    private val requestNotificationPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            NotificationHelper.scheduleDailyReminder(this)
            NotificationHelper.checkAndNotifyBudget(this)
            AppFeedback.show(this, "Notifications enabled", AppFeedback.Tone.SUCCESS)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        // First time? Show the Welcome screen before anything else.
        if (UserManager.isFirstTime(this)) {
            val intent = Intent(this, WelcomeActivity::class.java)
            intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            startActivity(intent)
            finish()
            return
        }

        setContentView(R.layout.activity_main)

        bottomNav = findViewById(R.id.bottomNav)
        viewPager = findViewById(R.id.viewPager)
        bannerCard = findViewById(R.id.inAppBannerCard)
        ivBannerBadge = findViewById(R.id.ivBannerBadge)
        tvBannerTitle = findViewById(R.id.tvBannerTitle)
        tvBannerMessage = findViewById(R.id.tvBannerMessage)
        pbBannerProgress = findViewById(R.id.pbBannerProgress)

        findViewById<View>(R.id.bannerHost).applySystemBarInsets(bottom = false)
        findViewById<View>(R.id.btnBannerDismiss).setOnClickListener { dismissBanner() }

        // Keep the bar above the gesture area, and hide it while the keyboard is open.
        val navHost = findViewById<View>(R.id.navHost)
        navHost.applySystemBarInsets(top = false)
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.mainRootLayout)) { _, insets ->
            val imeOpen = insets.isVisible(WindowInsetsCompat.Type.ime())
            navHost.visibility = if (imeOpen) View.GONE else View.VISIBLE
            insets
        }

        viewPager.adapter = object : FragmentStateAdapter(this) {
            override fun getItemCount(): Int = 4
            override fun createFragment(position: Int): Fragment = when (position) {
                0 -> DashboardFragment()
                1 -> HistoryFragment()
                2 -> NotificationsFragment()
                else -> ProfileFragment()
            }
        }
        viewPager.offscreenPageLimit = 1
        viewPager.setPageTransformer { page, position ->
            val absPos = abs(position)
            page.alpha = 1f - (absPos * 0.28f).coerceAtMost(0.28f)
            val scale = 1f - (absPos * 0.03f).coerceAtMost(0.03f)
            page.scaleX = scale
            page.scaleY = scale
        }

        val intentTab = intent.getIntExtra(EXTRA_OPEN_TAB, -1)
        val startIndex = when {
            intentTab in 0..3 -> intentTab
            savedInstanceState != null -> savedInstanceState.getInt(KEY_TAB_INDEX)
            else -> 0
        }
        viewPager.setCurrentItem(startIndex, false)
        bottomNav.select(startIndex, animate = false)

        viewPager.registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) {
                if (bottomNav.selectedIndex != position) {
                    bottomNav.select(position, animate = true, notify = false)
                    HapticHelper.tap(bottomNav)
                }
            }
        })

        bottomNav.onItemSelected = { index ->
            viewPager.setCurrentItem(index, true)
        }

        // Back button: go to Home first, then leave the app.
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (bottomNav.selectedIndex != 0) {
                    bottomNav.select(0, animate = true, notify = true)
                } else {
                    finish()
                }
            }
        })

        if (savedInstanceState == null) {
            ensureNotificationSetup()
            checkBudgetBannerOnLaunch()
        }
    }

    override fun onResume() {
        super.onResume()
        NotificationHelper.checkAndNotifyBudget(this)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        if (::bottomNav.isInitialized) {
            outState.putInt(KEY_TAB_INDEX, bottomNav.selectedIndex)
        }
    }

    /** Lets a fragment (for example Dashboard quick actions) switch tabs. */
    fun openTab(index: Int) {
        bottomNav.select(index, animate = true, notify = false)
        viewPager.setCurrentItem(index, true)
    }

    fun requestNotificationsWithRationale() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !NotificationHelper.hasNotificationPermission(this)
        ) {
            AppDialogs.showPermissionDialog(
                context = this,
                iconRes = R.drawable.ic_bell,
                title = "Allow notifications?",
                message = "Get an alert when you reach 80% of your monthly budget and a gentle daily reminder.",
                onAllow = {
                    requestNotificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            )
        } else {
            NotificationHelper.scheduleDailyReminder(this)
        }
    }

    private fun ensureNotificationSetup() {
        if (NotificationHelper.hasNotificationPermission(this)) {
            NotificationHelper.scheduleDailyReminder(this)
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            requestNotificationsWithRationale()
        }
    }

    private fun checkBudgetBannerOnLaunch() {
        val budget = UserManager.getMonthlyBudget(this)
        if (budget <= 0L) return
        val now = Calendar.getInstance()
        val m = now.get(Calendar.MONTH)
        val y = now.get(Calendar.YEAR)
        val txCal = Calendar.getInstance()
        val spent = TransactionRepository.getAll(this)
            .filter { !it.isIncome }
            .filter {
                txCal.timeInMillis = it.timeMillis
                txCal.get(Calendar.MONTH) == m && txCal.get(Calendar.YEAR) == y
            }
            .sumOf { it.amount }

        val pct = ((spent * 100) / budget).toInt()
        if (pct >= 80) {
            showBanner(
                tone = BannerTone.WARN,
                title = "Monthly budget at $pct%",
                message = "${Format.taka(spent)} of ${Format.taka(budget)} used.",
                progressPercent = pct.coerceIn(0, 100),
                onClick = { openTab(3) }
            )
        }
    }

    fun showBanner(
        tone: BannerTone,
        title: String,
        message: String,
        progressPercent: Int? = null,
        onClick: (() -> Unit)? = null
    ) {
        if (!::bannerCard.isInitialized) return
        bannerHandler.removeCallbacks(hideBannerRunnable)

        val (iconRes, iconTintRes, bgTintRes) = when (tone) {
            BannerTone.WARN -> Triple(R.drawable.ic_warning, R.color.warn, R.color.warn_soft)
            BannerTone.SUCCESS -> Triple(R.drawable.ic_check, R.color.accent_text, R.color.lime_soft)
            BannerTone.ERROR -> Triple(R.drawable.ic_warning, R.color.expense, R.color.chip_expense_bg)
            BannerTone.INFO -> Triple(R.drawable.ic_info, R.color.info, R.color.info_soft)
        }
        ivBannerBadge.setImageResource(iconRes)
        ivBannerBadge.backgroundTintList = ColorStateList.valueOf(ContextCompat.getColor(this, bgTintRes))
        ImageViewCompat.setImageTintList(
            ivBannerBadge,
            ColorStateList.valueOf(ContextCompat.getColor(this, iconTintRes))
        )
        tvBannerTitle.text = title
        tvBannerMessage.text = message

        if (progressPercent != null) {
            pbBannerProgress.visibility = View.VISIBLE
            pbBannerProgress.progress = progressPercent.coerceIn(0, 100)
        } else {
            pbBannerProgress.visibility = View.GONE
        }

        bannerCard.setOnClickListener {
            dismissBanner()
            onClick?.invoke()
        }

        bannerCard.visibility = View.VISIBLE
        bannerCard.translationY = -bannerCard.height.toFloat().coerceAtLeast(180f)
        bannerCard.alpha = 0f
        bannerCard.animate()
            .translationY(0f)
            .alpha(1f)
            .setDuration(280)
            .start()

        bannerHandler.postDelayed(hideBannerRunnable, 4500)
    }

    fun dismissBanner() {
        if (!::bannerCard.isInitialized || bannerCard.visibility != View.VISIBLE) return
        bannerHandler.removeCallbacks(hideBannerRunnable)
        bannerCard.animate()
            .translationY(-180f)
            .alpha(0f)
            .setDuration(220)
            .withEndAction { bannerCard.visibility = View.GONE }
            .start()
    }

    companion object {
        private const val KEY_TAB_INDEX = "selected_tab_index"
        const val EXTRA_OPEN_TAB = "extra_open_tab"
    }
}
