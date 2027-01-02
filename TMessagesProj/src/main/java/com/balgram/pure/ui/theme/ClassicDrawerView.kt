package com.balgram.pure.ui.theme

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.view.GravityCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.drawerlayout.widget.DrawerLayout
import com.balgram.pure.config.BalgramConfig
import com.balgram.pure.data.ayu.AyuMessageManager
import com.balgram.pure.i18n.BalgramLocale
import com.balgram.pure.ui.BalgramPureSettingsActivity
import org.telegram.PhoneFormat.PhoneFormat
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.ContactsController
import org.telegram.messenger.R
import org.telegram.messenger.UserConfig
import org.telegram.messenger.browser.Browser
import org.telegram.ui.ActionBar.ActionBar
import org.telegram.ui.ActionBar.BaseFragment
import org.telegram.ui.ActionBar.MenuDrawable
import org.telegram.ui.ActionBar.Theme
import org.telegram.ui.CallLogActivity
import org.telegram.ui.ChatActivity
import org.telegram.ui.Components.AvatarDrawable
import org.telegram.ui.Components.BackupImageView
import org.telegram.ui.Components.LayoutHelper
import org.telegram.ui.ContactsActivity
import org.telegram.ui.GroupCreateActivity
import org.telegram.ui.InviteContactsActivity
import org.telegram.ui.LaunchActivity
import org.telegram.ui.LoginActivity
import org.telegram.ui.ProfileActivity
import org.telegram.ui.SettingsActivity
import java.lang.ref.WeakReference

/**
 * Classic Telegram-style side navigation drawer for Old Classic mode.
 *
 * Performance guarantees:
 * - Menu rows are constructed ONCE in init (zero view inflation / zero requestLayout during swipe or open).
 * - Theme/account/phone changes are gated by a lightweight signature cache.
 * - Header padding and avatar image binding run only when their values actually change.
 * - DrawerLayout enables LAYER_TYPE_HARDWARE on both drawer & content strictly during DRAGGING/SETTLING.
 */
class ClassicDrawerView(
    context: Context,
    private val hostFragment: BaseFragment,
    private val onCloseDrawer: (animated: Boolean) -> Unit
) : ScrollView(context) {

    private class MenuRowRefs(
        val key: String,
        val root: LinearLayout,
        val icon: ImageView,
        val label: TextView,
        val isAccent: Boolean,
        val titleRu: String,
        val titleEn: String
    )

    private val rootContainer: LinearLayout
    private val headerLayout: FrameLayout
    private val avatarView: BackupImageView
    private val nameView: TextView
    private val phoneView: TextView
    private val themeToggleView: ImageView
    private val expandArrowView: ImageView
    private val accountsContainer: LinearLayout
    private val menuContainer: LinearLayout
    private val menuDivider: View
    private val menuRows = ArrayList<MenuRowRefs>(10)

    private var accountsExpanded = false
    private var topStatusBarInset = 0
    private var lastAppliedHeaderTop = -1
    private var lastThemeSignature = 0
    private var lastBoundUserId = 0L
    private var lastBoundPhotoId = 0L
    private var lastBoundName = ""
    private var lastBoundPhone = ""
    private var lastDrawerVisSig = -1
    private var lastDrawerOrderSig = ""
    private var accountsDirty = true

    init {
        isVerticalScrollBarEnabled = false
        isFillViewport = false
        isFocusableInTouchMode = true
        clipChildren = true
        clipToPadding = true

        rootContainer = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            clipChildren = true
            clipToPadding = true
        }
        addView(rootContainer, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT.toFloat()))

        headerLayout = FrameLayout(context).apply {
            clipChildren = true
            clipToPadding = true
            setOnClickListener {
                if (!BalgramConfig.isDrawerShowAccountSwitch()) return@setOnClickListener
                (parent as? ClassicDrawerLayout)?.setHardwareLayers(false)
                setAccountsExpanded(!accountsExpanded, animateArrow = true)
            }
        }
        updateHeaderPadding()

        ViewCompat.setOnApplyWindowInsetsListener(this) { _, insets ->
            val sysTop = insets.getInsets(WindowInsetsCompat.Type.statusBars()).top
            if (sysTop > 0 && sysTop != topStatusBarInset) {
                topStatusBarInset = sysTop
                updateHeaderPadding()
            }
            insets
        }

        avatarView = BackupImageView(context).apply {
            setRoundRadius(AndroidUtilities.dp(31f))
        }
        headerLayout.addView(avatarView, LayoutHelper.createFrame(62, 62, Gravity.START or Gravity.TOP))

        themeToggleView = ImageView(context).apply {
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            setPadding(AndroidUtilities.dp(9f), AndroidUtilities.dp(9f), AndroidUtilities.dp(9f), AndroidUtilities.dp(9f))
            background = Theme.getSelectorDrawable(false)
            setOnClickListener { toggleDayNight() }
        }
        headerLayout.addView(themeToggleView, LayoutHelper.createFrame(40, 40, Gravity.END or Gravity.TOP))

        val infoCol = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }
        nameView = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16f)
            typeface = AndroidUtilities.bold()
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        phoneView = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13f)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        infoCol.addView(nameView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT))
        infoCol.addView(phoneView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0f, 2f, 0f, 0f))
        headerLayout.addView(
            infoCol,
            LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT.toFloat(), Gravity.BOTTOM, 0f, 76f, 40f, 0f)
        )

        expandArrowView = ImageView(context).apply {
            setImageResource(R.drawable.msg_expand)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
        }
        headerLayout.addView(expandArrowView, LayoutHelper.createFrame(28, 28f, Gravity.END or Gravity.BOTTOM, 0f, 0f, 4f, 4f))

        rootContainer.addView(headerLayout, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT))

        accountsContainer = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            clipChildren = true
            clipToPadding = true
        }
        rootContainer.addView(accountsContainer, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT))

        menuContainer = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            clipChildren = true
            clipToPadding = true
            setPadding(0, AndroidUtilities.dp(6f), 0, AndroidUtilities.dp(20f))
        }
        menuDivider = View(context)
        buildStaticMenuOnce()
        rootContainer.addView(menuContainer, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT))

        setOnKeyListener { _, keyCode, event ->
            if (keyCode == KeyEvent.KEYCODE_BACK && event.action == KeyEvent.ACTION_UP) {
                onCloseDrawer(true)
                return@setOnKeyListener true
            }
            false
        }

        refresh(force = true)
    }

    private data class DrawerMenuSpec(
        val key: String,
        val iconRes: Int,
        val titleRu: String,
        val titleEn: String,
        val action: () -> Unit
    )

    private fun buildStaticMenuOnce() {
        val items = listOf(
            DrawerMenuSpec("profile", R.drawable.msg_openprofile, "Мой профиль", "My Profile") {
                val selfId = UserConfig.getInstance(UserConfig.selectedAccount).clientUserId
                val args = Bundle().apply { putLong("user_id", selfId) }
                hostFragment.presentFragment(ProfileActivity(args))
            },
            DrawerMenuSpec("new_group", R.drawable.msg_groups, "Новая группа", "New Group") {
                hostFragment.presentFragment(GroupCreateActivity(Bundle()))
            },
            DrawerMenuSpec("contacts", R.drawable.msg_contacts, "Контакты", "Contacts") {
                hostFragment.presentFragment(ContactsActivity(Bundle()))
            },
            DrawerMenuSpec("calls", R.drawable.msg_calls, "Звонки", "Calls") {
                hostFragment.presentFragment(CallLogActivity())
            },
            DrawerMenuSpec("saved", R.drawable.msg_saved, "Избранное", "Saved Messages") {
                val selfId = UserConfig.getInstance(UserConfig.selectedAccount).clientUserId
                val args = Bundle().apply { putLong("user_id", selfId) }
                hostFragment.presentFragment(ChatActivity(args))
            },
            DrawerMenuSpec("settings", R.drawable.msg_settings, "Настройки", "Settings") {
                hostFragment.presentFragment(SettingsActivity())
            },
            DrawerMenuSpec("invite", R.drawable.msg_contact_add, "Пригласить друзей", "Invite Friends") {
                hostFragment.presentFragment(InviteContactsActivity())
            },
            DrawerMenuSpec("features", R.drawable.msg_help, "Возможности Telegram", "Telegram Features") {
                Browser.openUrl(context, "https://telegram.org/faq")
            }
        )

        for (spec in items) {
            val refs = createMenuItem(spec.key, spec.iconRes, spec.titleRu, spec.titleEn, isAccent = false) {
                onCloseDrawer(false)
                spec.action()
            }
            menuRows.add(refs)
            menuContainer.addView(refs.root, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT))
        }

        menuContainer.addView(menuDivider, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 1, 0f, 6f, 0f, 6f))

        val pureRefs = createMenuItem("balgram", R.drawable.balgram_logo_mark, "balGram Pure", "balGram Pure", isAccent = true) {
            onCloseDrawer(false)
            hostFragment.presentFragment(BalgramPureSettingsActivity())
        }
        menuRows.add(pureRefs)
        menuContainer.addView(pureRefs.root, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT))
    }

    private fun computeDrawerVisSig(): Int {
        var mask = 0
        if (BalgramConfig.isDrawerShowProfile()) mask = mask or (1 shl 0)
        if (BalgramConfig.isDrawerShowNewGroup()) mask = mask or (1 shl 1)
        if (BalgramConfig.isDrawerShowContacts()) mask = mask or (1 shl 2)
        if (BalgramConfig.isDrawerShowCalls()) mask = mask or (1 shl 3)
        if (BalgramConfig.isDrawerShowSaved()) mask = mask or (1 shl 4)
        if (BalgramConfig.isDrawerShowSettings()) mask = mask or (1 shl 5)
        if (BalgramConfig.isDrawerShowInvite()) mask = mask or (1 shl 6)
        if (BalgramConfig.isDrawerShowFeatures()) mask = mask or (1 shl 7)
        if (BalgramConfig.isDrawerShowBalgram()) mask = mask or (1 shl 8)
        if (BalgramConfig.isDrawerShowThemeToggle()) mask = mask or (1 shl 9)
        if (BalgramConfig.isDrawerShowAccountSwitch()) mask = mask or (1 shl 10)
        return mask
    }

    private fun applyDrawerItemVisibility() {
        val order = BalgramConfig.getDrawerOrder()
        val byKey = menuRows.associateBy { it.key }
        val orderSig = order.joinToString(",")
        if (orderSig != lastDrawerOrderSig) {
            lastDrawerOrderSig = orderSig
            menuContainer.removeAllViews()
            for (k in order) {
                val refs = byKey[k] ?: continue
                if (k == "balgram") {
                    menuContainer.addView(menuDivider, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 1, 0f, 6f, 0f, 6f))
                }
                menuContainer.addView(refs.root, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT))
            }
        }
        var anyBeforeBalgram = false
        var balgramVisible = false
        var sawBalgram = false
        for (k in order) {
            val refs = byKey[k] ?: continue
            val visible = when (refs.key) {
                "profile" -> BalgramConfig.isDrawerShowProfile()
                "new_group" -> BalgramConfig.isDrawerShowNewGroup()
                "contacts" -> BalgramConfig.isDrawerShowContacts()
                "calls" -> BalgramConfig.isDrawerShowCalls()
                "saved" -> BalgramConfig.isDrawerShowSaved()
                "settings" -> BalgramConfig.isDrawerShowSettings()
                "invite" -> BalgramConfig.isDrawerShowInvite()
                "features" -> BalgramConfig.isDrawerShowFeatures()
                "balgram" -> BalgramConfig.isDrawerShowBalgram()
                else -> true
            }
            refs.root.visibility = if (visible) View.VISIBLE else View.GONE
            if (refs.key == "balgram") {
                balgramVisible = visible
                sawBalgram = true
            } else if (visible && !sawBalgram) {
                anyBeforeBalgram = true
            }
        }
        menuDivider.visibility = if (anyBeforeBalgram && balgramVisible) View.VISIBLE else View.GONE
        themeToggleView.visibility = if (BalgramConfig.isDrawerShowThemeToggle()) View.VISIBLE else View.GONE
        val showAccSwitch = BalgramConfig.isDrawerShowAccountSwitch()
        expandArrowView.visibility = if (showAccSwitch) View.VISIBLE else View.GONE
        if (!showAccSwitch && accountsExpanded) {
            setAccountsExpanded(false, animateArrow = false)
        }
    }

    internal fun collapseAccountsForClose() {
        if (accountsExpanded || accountsContainer.visibility != View.GONE || accountsContainer.childCount > 0) {
            setAccountsExpanded(false, animateArrow = false)
        }
    }

    private fun setAccountsExpanded(expanded: Boolean, animateArrow: Boolean) {
        accountsExpanded = expanded
        if (expanded) {
            if (accountsDirty || accountsContainer.childCount == 0) {
                rebuildAccounts()
            }
            accountsContainer.alpha = 1f
            accountsContainer.translationY = 0f
            accountsContainer.visibility = View.VISIBLE
        } else {
            accountsContainer.visibility = View.GONE
            accountsContainer.removeAllViews()
            accountsDirty = true
            if (width > 0) {
                accountsContainer.measure(
                    MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(0, MeasureSpec.EXACTLY)
                )
            }
        }
        accountsContainer.requestLayout()
        rootContainer.requestLayout()
        requestLayout()
        invalidate()
        expandArrowView.animate().cancel()
        if (animateArrow) {
            expandArrowView.animate().rotation(if (expanded) 180f else 0f).setDuration(160).start()
        } else {
            expandArrowView.rotation = if (expanded) 180f else 0f
        }
    }

    fun setStatusBarInset(insetTop: Int) {
        if (insetTop > 0 && insetTop != topStatusBarInset) {
            topStatusBarInset = insetTop
            updateHeaderPadding()
        }
    }

    private fun updateHeaderPadding() {
        @Suppress("DEPRECATION")
        val statusTop = maxOf(topStatusBarInset, AndroidUtilities.statusBarHeight)
        if (statusTop == lastAppliedHeaderTop) return
        lastAppliedHeaderTop = statusTop
        headerLayout.setPadding(
            AndroidUtilities.dp(16f),
            statusTop + AndroidUtilities.dp(16f),
            AndroidUtilities.dp(12f),
            AndroidUtilities.dp(14f)
        )
    }

    private fun toggleDayNight() {
        PureThemeManager.toggleDayNight(hostFragment.parentActivity ?: context)
        refresh(force = true)
    }

    fun refreshIfNeeded() {
        refresh(force = false)
    }

    fun refresh(force: Boolean = true) {
        updateHeaderPadding()

        val palette = PureThemeManager.getActivePalette()
        val drawerBg = palette?.surface ?: Theme.getColor(Theme.key_windowBackgroundWhite)
        val headerBg = palette?.accent ?: Theme.getColor(Theme.key_actionBarDefault)
        val headerFg = palette?.onAccent ?: Theme.getColor(Theme.key_actionBarDefaultTitle)
        val headerSubFg = PureThemePalette.withAlpha(headerFg, 0xCC)
        val isDark = PureThemeManager.isDarkThemeOverride() ?: Theme.isCurrentThemeDark()
        val textPrimary = Theme.getColor(Theme.key_windowBackgroundWhiteBlackText)
        val iconColor = Theme.getColor(Theme.key_windowBackgroundWhiteGrayIcon)
        val accent = PureThemeManager.getEffectiveAccentColor()
        val dividerColor = Theme.getColor(Theme.key_divider)
        val actualHeaderBg = if (isDark) (palette?.surfaceElevated ?: headerBg) else headerBg
        val actualHeaderFg = if (isDark) (palette?.textPrimary ?: headerFg) else headerFg
        val actualHeaderSub = if (isDark) (palette?.textSecondary ?: headerSubFg) else headerSubFg
        val hidePhone = BalgramConfig.isAyuHidePhoneNumber()
        val isRussian = BalgramLocale.isRussian()
        val account = UserConfig.selectedAccount
        val user = UserConfig.getInstance(account).currentUser
        val userId = user?.id ?: 0L
        val photoId = user?.photo?.photo_id ?: 0L

        var sig = 17
        sig = 31 * sig + drawerBg
        sig = 31 * sig + actualHeaderBg
        sig = 31 * sig + actualHeaderFg
        sig = 31 * sig + textPrimary
        sig = 31 * sig + iconColor
        sig = 31 * sig + accent
        sig = 31 * sig + dividerColor
        sig = 31 * sig + (if (isDark) 1 else 0)
        sig = 31 * sig + (if (hidePhone) 1 else 0)
        sig = 31 * sig + (if (isRussian) 1 else 0)
        sig = 31 * sig + account
        sig = 31 * sig + userId.hashCode()
        sig = 31 * sig + photoId.hashCode()

        val visSig = computeDrawerVisSig()
        val orderSig = BalgramConfig.getDrawerOrderCsv()
        if (!force && sig == lastThemeSignature && visSig == lastDrawerVisSig && orderSig == lastDrawerOrderSig) {
            return
        }
        if (force || visSig != lastDrawerVisSig || orderSig != lastDrawerOrderSig) {
            lastDrawerVisSig = visSig
            applyDrawerItemVisibility()
        }
        val themeChanged = (sig != lastThemeSignature)
        lastThemeSignature = sig

        if (themeChanged || force) {
            setBackgroundColor(drawerBg)
            rootContainer.setBackgroundColor(drawerBg)
            accountsContainer.setBackgroundColor(drawerBg)
            headerLayout.setBackgroundColor(actualHeaderBg)
            nameView.setTextColor(actualHeaderFg)
            phoneView.setTextColor(actualHeaderSub)
            expandArrowView.setColorFilter(actualHeaderFg)
            themeToggleView.setImageResource(if (isDark) R.drawable.ic_balgram_sun else R.drawable.ic_balgram_moon)
            themeToggleView.setColorFilter(actualHeaderFg)
            menuDivider.setBackgroundColor(dividerColor)

            for (i in 0 until menuRows.size) {
                val refs = menuRows[i]
                refs.icon.setColorFilter(if (refs.isAccent) accent else iconColor)
                refs.label.setTextColor(if (refs.isAccent) accent else textPrimary)
                refs.label.text = BalgramLocale.tr(refs.titleRu, refs.titleEn)
            }
            accountsDirty = true
        }

        if (user != null) {
            if (userId != lastBoundUserId || photoId != lastBoundPhotoId || force) {
                lastBoundUserId = userId
                lastBoundPhotoId = photoId
                avatarView.setForUserOrChat(user, AvatarDrawable(user))
            }
            val formattedName = ContactsController.formatName(user.first_name, user.last_name)
            if (formattedName != lastBoundName) {
                lastBoundName = formattedName
                nameView.text = formattedName
            }
            val rawPhone = user.phone?.takeIf { it.isNotEmpty() }?.let { PhoneFormat.getInstance().format("+$it") } ?: ""
            val masked = if (rawPhone.isNotEmpty()) AyuMessageManager.maskPhoneNumber(rawPhone) else ""
            if (masked != lastBoundPhone) {
                lastBoundPhone = masked
                phoneView.text = masked
            }
        } else {
            if (lastBoundName != "Telegram") {
                lastBoundName = "Telegram"
                nameView.text = "Telegram"
            }
            if (lastBoundPhone.isNotEmpty()) {
                lastBoundPhone = ""
                phoneView.text = ""
            }
        }

        if (accountsExpanded) {
            rebuildAccounts()
            accountsContainer.visibility = View.VISIBLE
        } else {
            accountsContainer.visibility = View.GONE
            if (accountsContainer.childCount > 0) {
                accountsContainer.removeAllViews()
                accountsDirty = true
            }
        }
    }

    private fun rebuildAccounts() {
        accountsDirty = false
        accountsContainer.removeAllViews()

        val palette = PureThemeManager.getActivePalette()
        val drawerBg = palette?.surface ?: Theme.getColor(Theme.key_windowBackgroundWhite)
        val textPrimary = palette?.textPrimary ?: Theme.getColor(Theme.key_windowBackgroundWhiteBlackText)
        val accent = PureThemeManager.getEffectiveAccentColor()
        val dividerColor = palette?.divider ?: Theme.getColor(Theme.key_divider)
        val currentAcc = UserConfig.selectedAccount
        accountsContainer.setBackgroundColor(drawerBg)

        for (i in 0 until UserConfig.MAX_ACCOUNT_COUNT) {
            val uc = UserConfig.getInstance(i)
            if (!uc.isClientActivated) continue
            val u = uc.currentUser ?: continue
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(AndroidUtilities.dp(16f), AndroidUtilities.dp(10f), AndroidUtilities.dp(16f), AndroidUtilities.dp(10f))
                background = Theme.getSelectorDrawable(false)
                setOnClickListener {
                    onCloseDrawer(false)
                    if (i != currentAcc) {
                        (hostFragment.parentActivity as? LaunchActivity)?.switchToAccount(i, true)
                    }
                }
            }
            val av = BackupImageView(context).apply {
                setRoundRadius(AndroidUtilities.dp(17f))
                setForUserOrChat(u, AvatarDrawable(u))
            }
            row.addView(av, LinearLayout.LayoutParams(AndroidUtilities.dp(34f), AndroidUtilities.dp(34f)).apply {
                rightMargin = AndroidUtilities.dp(14f)
            })
            val label = TextView(context).apply {
                text = ContactsController.formatName(u.first_name, u.last_name).ifBlank { BalgramLocale.trFmt("Аккаунт %d", "Account %d", i + 1) }
                setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14.5f)
                typeface = if (i == currentAcc) AndroidUtilities.bold() else Typeface.DEFAULT
                setTextColor(textPrimary)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }
            row.addView(label, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            if (i == currentAcc) {
                row.addView(TextView(context).apply {
                    text = "✓"
                    setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16f)
                    typeface = AndroidUtilities.bold()
                    setTextColor(accent)
                })
            }
            accountsContainer.addView(row, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT))
        }

        if (UserConfig.getActivatedAccountsCount() < UserConfig.MAX_ACCOUNT_COUNT) {
            val addRefs = createMenuItem("add_account", R.drawable.msg_add, "Добавить аккаунт", "Add Account", isAccent = false) {
                onCloseDrawer(false)
                val freeSlot = (0 until UserConfig.MAX_ACCOUNT_COUNT).firstOrNull { !UserConfig.getInstance(it).isClientActivated }
                if (freeSlot != null) {
                    hostFragment.presentFragment(LoginActivity(freeSlot))
                }
            }
            addRefs.icon.setColorFilter(accent)
            addRefs.label.setTextColor(textPrimary)
            accountsContainer.addView(addRefs.root, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT))
        }
        accountsContainer.addView(
            View(context).apply { setBackgroundColor(dividerColor) },
            LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 1)
        )
    }

    private fun createMenuItem(
        key: String,
        iconRes: Int,
        titleRu: String,
        titleEn: String,
        isAccent: Boolean,
        onClick: () -> Unit
    ): MenuRowRefs {
        val icon = ImageView(context).apply {
            setImageResource(iconRes)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
        }
        val label = TextView(context).apply {
            text = BalgramLocale.tr(titleRu, titleEn)
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15f)
            typeface = AndroidUtilities.bold()
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = AndroidUtilities.dp(48f)
            setPadding(AndroidUtilities.dp(18f), AndroidUtilities.dp(10f), AndroidUtilities.dp(18f), AndroidUtilities.dp(10f))
            background = Theme.getSelectorDrawable(false)
            setOnClickListener { onClick() }
            addView(icon, LinearLayout.LayoutParams(AndroidUtilities.dp(24f), AndroidUtilities.dp(24f)).apply {
                rightMargin = AndroidUtilities.dp(22f)
            })
            addView(label, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }
        return MenuRowRefs(key, root, icon, label, isAccent, titleRu, titleEn)
    }
}

/**
 * Custom DrawerLayout wrapper tuned for smooth 60/120fps Old Classic drawer motion:
 * 1. Never draws a dark status bar scrim.
 * 2. Promotes drawer & content views to LAYER_TYPE_HARDWARE strictly while moving.
 * 3. Protects left-edge swipes from being stolen by ViewPagerFixed / FilterTabsView / RecyclerListView.
 * 4. Forwards WindowInsets cleanly to both contentView and drawerView without forcing layout thrashing.
 */
class ClassicDrawerLayout(context: Context) : DrawerLayout(context) {
    internal var contentChild: View? = null
    internal var drawerChild: ClassicDrawerView? = null
    private val edgeTouchPx: Int = AndroidUtilities.dp(36f)
    private val touchSlopPx: Int = android.view.ViewConfiguration.get(context).scaledTouchSlop
    private var edgeDown = false
    private var edgeDragStarted = false
    private var downX = 0f
    private var downY = 0f
    private var activePointerId = -1
    private var lastInsetTop = 0
    internal var lastDrawerState: Int = STATE_IDLE
    private var hwLayersActive = false
    internal var openFallbackRunnable: Runnable? = null

    init {
        fitsSystemWindows = false
        clipChildren = true
        clipToPadding = true
        setStatusBarBackground(null)
        setStatusBarBackgroundColor(Color.TRANSPARENT)
        setScrimColor(0x55000000)
    }

    override fun drawChild(canvas: Canvas, child: View, drawingTime: Long): Boolean {
        if (child === drawerChild) {
            if (child.visibility != View.VISIBLE || child.right <= 0) {
                return false
            }
            val save = canvas.save()
            canvas.clipRect(0, 0, minOf(width, child.right), height)
            val res = super.drawChild(canvas, child, drawingTime)
            canvas.restoreToCount(save)
            return res
        }
        return super.drawChild(canvas, child, drawingTime)
    }

    fun bindChildren(content: View, drawer: ClassicDrawerView) {
        contentChild = content
        drawerChild = drawer
    }

    internal fun cancelOpenFallback() {
        openFallbackRunnable?.let {
            removeCallbacks(it)
            openFallbackRunnable = null
        }
    }

    internal fun setHardwareLayers(enabled: Boolean) {
        if (hwLayersActive == enabled) return
        hwLayersActive = enabled
        val type = if (enabled) View.LAYER_TYPE_HARDWARE else View.LAYER_TYPE_NONE
        drawerChild?.setLayerType(type, null)
        contentChild?.setLayerType(type, null)
    }

    internal fun isDrawerActuallyOpen(dv: View): Boolean {
        return isDrawerOpen(dv) && dv.visibility == View.VISIBLE && dv.right > AndroidUtilities.dp(10f)
    }

    private fun readFirstLayout(): Boolean {
        return try {
            val f = DrawerLayout::class.java.getDeclaredField("mFirstLayout")
            f.isAccessible = true
            f.getBoolean(this)
        } catch (_: Throwable) {
            false
        }
    }

    private fun setFirstLayout(value: Boolean) {
        try {
            val f = DrawerLayout::class.java.getDeclaredField("mFirstLayout")
            f.isAccessible = true
            f.setBoolean(this, value)
        } catch (_: Throwable) {
        }
    }

    private fun resetDragHelper(fieldName: String) {
        try {
            val draggerField = DrawerLayout::class.java.getDeclaredField(fieldName)
            draggerField.isAccessible = true
            val dragger = draggerField.get(this) ?: return
            val cls = dragger.javaClass
            try {
                cls.getMethod("cancel").invoke(dragger)
            } catch (_: Throwable) {
            }
            try {
                val scrollerField = cls.getDeclaredField("mScroller")
                scrollerField.isAccessible = true
                val scroller = scrollerField.get(dragger) as? android.widget.OverScroller
                scroller?.abortAnimation()
            } catch (_: Throwable) {
            }
            try {
                val idleField = cls.getDeclaredField("mSetIdleRunnable")
                idleField.isAccessible = true
                val idleRunnable = idleField.get(dragger) as? Runnable
                if (idleRunnable != null) {
                    removeCallbacks(idleRunnable)
                }
            } catch (_: Throwable) {
            }
            try {
                val dragStateField = cls.getDeclaredField("mDragState")
                dragStateField.isAccessible = true
                dragStateField.setInt(dragger, STATE_IDLE)
            } catch (_: Throwable) {
            }
            try {
                val capturedField = cls.getDeclaredField("mCapturedView")
                capturedField.isAccessible = true
                capturedField.set(dragger, null)
            } catch (_: Throwable) {
            }
            try {
                val activePtrField = cls.getDeclaredField("mActivePointerId")
                activePtrField.isAccessible = true
                activePtrField.setInt(dragger, -1)
            } catch (_: Throwable) {
            }
        } catch (_: Throwable) {
        }
    }

    private fun removeCallbackPeek(fieldName: String) {
        try {
            val cbField = DrawerLayout::class.java.getDeclaredField(fieldName)
            cbField.isAccessible = true
            val cb = cbField.get(this) ?: return
            cb.javaClass.getMethod("removeCallbacks").invoke(cb)
        } catch (_: Throwable) {
        }
    }

    private fun ensureLeftEdgeSize() {
        try {
            val draggerField = DrawerLayout::class.java.getDeclaredField("mLeftDragger")
            draggerField.isAccessible = true
            val dragger = draggerField.get(this) ?: return
            val cls = dragger.javaClass
            val currentEdge = try {
                cls.getMethod("getEdgeSize").invoke(dragger) as? Int ?: 0
            } catch (_: Throwable) {
                0
            }
            val desiredEdge = maxOf(currentEdge, edgeTouchPx)
            cls.getMethod("setEdgeSize", Int::class.javaPrimitiveType).invoke(dragger, desiredEdge)
        } catch (_: Throwable) {
        }
    }

    private fun captureLeftDrawer(dv: ClassicDrawerView, pointerId: Int): Boolean {
        return try {
            val draggerField = DrawerLayout::class.java.getDeclaredField("mLeftDragger")
            draggerField.isAccessible = true
            val dragger = draggerField.get(this) ?: return false
            dragger.javaClass.getMethod(
                "captureChildView",
                View::class.java,
                Int::class.javaPrimitiveType
            ).invoke(dragger, dv, pointerId)
            true
        } catch (_: Throwable) {
            false
        }
    }

    private fun isLeftDraggerIdleAndClean(): Boolean {
        return try {
            val draggerField = DrawerLayout::class.java.getDeclaredField("mLeftDragger")
            draggerField.isAccessible = true
            val dragger = draggerField.get(this) ?: return true
            val dragState = dragger.javaClass.getMethod("getViewDragState").invoke(dragger) as? Int ?: STATE_IDLE
            val canceledField = DrawerLayout::class.java.getDeclaredField("mChildrenCanceledTouch")
            canceledField.isAccessible = true
            val canceled = canceledField.getBoolean(this)
            val stateField = DrawerLayout::class.java.getDeclaredField("mDrawerState")
            stateField.isAccessible = true
            val drawerState = stateField.getInt(this)
            dragState == STATE_IDLE && !canceled && drawerState == STATE_IDLE
        } catch (_: Throwable) {
            lastDrawerState == STATE_IDLE
        }
    }

    private fun setDrawerLayoutParamsState(dv: View, onScreen: Float, openState: Int) {
        try {
            val lp = dv.layoutParams as? LayoutParams ?: return
            val onScreenField = LayoutParams::class.java.getDeclaredField("onScreen")
            onScreenField.isAccessible = true
            onScreenField.setFloat(lp, onScreen)
            val openStateField = LayoutParams::class.java.getDeclaredField("openState")
            openStateField.isAccessible = true
            openStateField.setInt(lp, openState)
        } catch (_: Throwable) {
        }
    }

    private fun setScrimOpacity(value: Float) {
        try {
            val f = DrawerLayout::class.java.getDeclaredField("mScrimOpacity")
            f.isAccessible = true
            f.setFloat(this, value)
        } catch (_: Throwable) {
        }
    }

    private fun ensureDrawerOnTop(dv: View) {
        val count = childCount
        if (count > 1 && getChildAt(count - 1) !== dv) {
            bringChildToFront(dv)
        }
    }

    /**
     * Safely resets both ViewDragHelpers, pending peek/idle callbacks, and DrawerLayout flags
     * so repeated opens (swipe or hamburger button) always succeed without restarting the app.
     */
    internal fun resetDraggerAndState() {
        removeCallbackPeek("mLeftCallback")
        removeCallbackPeek("mRightCallback")
        resetDragHelper("mLeftDragger")
        resetDragHelper("mRightDragger")
        try {
            val canceledField = DrawerLayout::class.java.getDeclaredField("mChildrenCanceledTouch")
            canceledField.isAccessible = true
            canceledField.setBoolean(this, false)
        } catch (_: Throwable) {
        }
        try {
            val stateField = DrawerLayout::class.java.getDeclaredField("mDrawerState")
            stateField.isAccessible = true
            stateField.setInt(this, STATE_IDLE)
        } catch (_: Throwable) {
        }
        try {
            val inLayoutField = DrawerLayout::class.java.getDeclaredField("mInLayout")
            inLayoutField.isAccessible = true
            inLayoutField.setBoolean(this, false)
        } catch (_: Throwable) {
        }
        lastDrawerState = STATE_IDLE
        edgeDown = false
        edgeDragStarted = false
        activePointerId = -1
        setHardwareLayers(false)
        if (PureUiStyleHelper.isOldClassic()) {
            ensureLeftEdgeSize()
        }
    }

    internal fun forceCloseImmediately(dv: View?) {
        cancelOpenFallback()
        // Reset draggers first so close/layout does not emit stale onViewPositionChanged callbacks.
        resetDraggerAndState()
        if (dv != null) {
            if (dv is ClassicDrawerView) {
                dv.collapseAccountsForClose()
            }
            setDrawerLayoutParamsState(dv, 0f, 0)
            dv.translationX = 0f
            dv.translationY = 0f
            dv.alpha = 1f
            dv.visibility = View.INVISIBLE
            dv.clearFocus()
            if (width > 0 && height > 0 && dv.measuredWidth > 0) {
                dv.layout(-dv.measuredWidth, 0, 0, height)
            }
        }
        setScrimOpacity(0f)
        if (PureUiStyleHelper.isOldClassic()) {
            setDrawerLockMode(LOCK_MODE_UNLOCKED)
            setDrawerLockMode(LOCK_MODE_UNLOCKED, GravityCompat.START)
        }
        invalidate()
    }

    internal fun prepareForOpen(dv: ClassicDrawerView) {
        isEnabled = true
        visibility = View.VISIBLE
        alpha = 1f
        translationX = 0f
        translationY = 0f
        contentChild?.let {
            it.isEnabled = true
            it.alpha = 1f
        }
        dv.isEnabled = true
        dv.alpha = 1f
        dv.translationX = 0f
        dv.translationY = 0f
        ensureDrawerOnTop(dv)
        resetDraggerAndState()
        setDrawerLockMode(LOCK_MODE_UNLOCKED)
        setDrawerLockMode(LOCK_MODE_UNLOCKED, GravityCompat.START)
        ensureLeftEdgeSize()
        if (readFirstLayout()) {
            val contentOk = contentChild?.let { it.width > 0 && it.height > 0 } ?: true
            val desiredW = if (dv.measuredWidth > 0) dv.measuredWidth else ClassicDrawerHelper.computeDrawerWidthPx(context, width)
            if (width > 0 && height > 0 && contentOk && desiredW > 0) {
                if (dv.measuredWidth != desiredW || dv.measuredHeight != height) {
                    dv.measure(
                        MeasureSpec.makeMeasureSpec(desiredW, MeasureSpec.EXACTLY),
                        MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY)
                    )
                }
                dv.layout(-desiredW, 0, 0, height)
                setFirstLayout(false)
            } else {
                requestLayout()
            }
        } else if (width > 0 && height > 0 && dv.width <= 0) {
            val desiredW = ClassicDrawerHelper.computeDrawerWidthPx(context, width)
            dv.measure(
                MeasureSpec.makeMeasureSpec(desiredW, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY)
            )
            dv.layout(-desiredW, 0, 0, height)
        }
    }

    internal fun forceOpenImmediately(dv: ClassicDrawerView) {
        cancelOpenFallback()
        resetDraggerAndState()
        setDrawerLockMode(LOCK_MODE_UNLOCKED)
        setDrawerLockMode(LOCK_MODE_UNLOCKED, GravityCompat.START)
        val desiredW = if (dv.measuredWidth > 0) dv.measuredWidth else ClassicDrawerHelper.computeDrawerWidthPx(context, width)
        if (width > 0 && height > 0 && desiredW > 0) {
            if (dv.measuredWidth != desiredW || dv.measuredHeight != height) {
                dv.measure(
                    MeasureSpec.makeMeasureSpec(desiredW, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY)
                )
            }
            dv.layout(0, 0, desiredW, height)
            setFirstLayout(false)
        }
        setDrawerLayoutParamsState(dv, 1f, 1)
        setScrimOpacity(1f)
        dv.visibility = View.VISIBLE
        dv.alpha = 1f
        dv.translationX = 0f
        dv.translationY = 0f
        dv.isEnabled = true
        ensureDrawerOnTop(dv)
        requestLayout()
        invalidate()
        dv.requestFocus()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        cancelOpenFallback()
        val dv = drawerChild
        if (dv != null && !isDrawerActuallyOpen(dv)) {
            forceCloseImmediately(dv)
        } else {
            resetDraggerAndState()
        }
        ClassicDrawerHelper.onReturnedToRoot(this)
        if (lastInsetTop == 0) {
            ViewCompat.requestApplyInsets(this)
        }
        // Ensure DrawerLayout.onLayout runs after re-attachment from ActionBarLayout.removeViewInLayout.
        requestLayout()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w > 0 && w != oldw) {
            val dv = drawerChild ?: return
            val lp = dv.layoutParams ?: return
            val desiredW = ClassicDrawerHelper.computeDrawerWidthPx(context, w)
            if (lp.width != desiredW) {
                lp.width = desiredW
                dv.layoutParams = lp
            }
        }
    }

    override fun onDetachedFromWindow() {
        cancelOpenFallback()
        val dv = drawerChild
        if (dv != null && (isDrawerOpen(dv) || isDrawerVisible(dv) || lastDrawerState != STATE_IDLE)) {
            forceCloseImmediately(dv)
        } else {
            resetDraggerAndState()
        }
        super.onDetachedFromWindow()
    }

    override fun requestDisallowInterceptTouchEvent(disallowIntercept: Boolean) {
        if (disallowIntercept && edgeDown && PureUiStyleHelper.isOldClassic()) {
            // Left-edge swipe belongs exclusively to the Old Classic side drawer
            return
        }
        super.requestDisallowInterceptTouchEvent(disallowIntercept)
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        if (!PureUiStyleHelper.isOldClassic()) {
            edgeDown = false
            edgeDragStarted = false
            activePointerId = -1
            return false
        }
        val dv = drawerChild
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.x
                downY = ev.y
                activePointerId = ev.getPointerId(0)
                edgeDown = ev.x <= edgeTouchPx && (dv == null || !isDrawerActuallyOpen(dv))
                edgeDragStarted = false
                if (getDrawerLockMode(GravityCompat.START) != LOCK_MODE_UNLOCKED) {
                    setDrawerLockMode(LOCK_MODE_UNLOCKED)
                    setDrawerLockMode(LOCK_MODE_UNLOCKED, GravityCompat.START)
                }
                if (edgeDown && dv != null) {
                    if (!isDrawerActuallyOpen(dv) && (!isLeftDraggerIdleAndClean() || dv.visibility != View.INVISIBLE)) {
                        forceCloseImmediately(dv)
                    }
                    ensureLeftEdgeSize()
                    ensureDrawerOnTop(dv)
                    if (readFirstLayout() && width > 0 && height > 0 && dv.measuredWidth > 0) {
                        dv.layout(-dv.measuredWidth, 0, 0, height)
                        setFirstLayout(false)
                    }
                    super.requestDisallowInterceptTouchEvent(false)
                    parent?.requestDisallowInterceptTouchEvent(true)
                }
            }
            MotionEvent.ACTION_MOVE -> {
                if (edgeDown && !edgeDragStarted && dv != null && !isDrawerActuallyOpen(dv)) {
                    val idx = if (activePointerId != -1) ev.findPointerIndex(activePointerId) else 0
                    if (idx >= 0) {
                        val dx = ev.getX(idx) - downX
                        val dy = kotlin.math.abs(ev.getY(idx) - downY)
                        if (dx > touchSlopPx && dx > dy * 1.15f) {
                            parent?.requestDisallowInterceptTouchEvent(true)
                            prepareForOpen(dv)
                            dv.refreshIfNeeded()
                            dv.visibility = View.VISIBLE
                            try {
                                super.onInterceptTouchEvent(ev)
                            } catch (_: Throwable) {
                            }
                            if (captureLeftDrawer(dv, ev.getPointerId(idx))) {
                                edgeDragStarted = true
                                setHardwareLayers(true)
                                return true
                            }
                        } else if (dy > touchSlopPx && dy > dx * 1.5f) {
                            edgeDown = false
                            parent?.requestDisallowInterceptTouchEvent(false)
                        }
                    }
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (edgeDown) {
                    parent?.requestDisallowInterceptTouchEvent(false)
                }
                edgeDown = false
                edgeDragStarted = false
                activePointerId = -1
            }
        }
        return try {
            super.onInterceptTouchEvent(ev)
        } catch (_: Throwable) {
            false
        }
    }

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        if (!PureUiStyleHelper.isOldClassic()) {
            edgeDown = false
            edgeDragStarted = false
            activePointerId = -1
            return false
        }
        if (ev.actionMasked == MotionEvent.ACTION_UP || ev.actionMasked == MotionEvent.ACTION_CANCEL) {
            if (edgeDown) {
                parent?.requestDisallowInterceptTouchEvent(false)
            }
            edgeDown = false
            edgeDragStarted = false
            activePointerId = -1
        }
        return try {
            super.onTouchEvent(ev)
        } catch (_: Throwable) {
            false
        }
    }

    fun forwardWindowInsets(insets: WindowInsetsCompat): WindowInsetsCompat {
        val sysTop = insets.getInsets(WindowInsetsCompat.Type.statusBars()).top
        if (sysTop > 0) {
            lastInsetTop = sysTop
        }
        drawerChild?.setStatusBarInset(sysTop)
        contentChild?.let { ViewCompat.dispatchApplyWindowInsets(it, insets) }
        drawerChild?.let { ViewCompat.dispatchApplyWindowInsets(it, insets) }
        return WindowInsetsCompat.CONSUMED
    }
}

/**
 * Lightweight bridge allowing DialogsActivity, MainTabsActivity, and ActionBarLayout to coordinate
 * the Old Classic side drawer reliably across fragment pushes, pops, theme changes, and returns.
 */
object ClassicDrawerHelper {
    private var drawerRef: WeakReference<DrawerLayout>? = null
    private var drawerViewRef: WeakReference<ClassicDrawerView>? = null

    @JvmStatic
    fun isDrawerLayout(view: View?): Boolean = view is ClassicDrawerLayout

    @JvmStatic
    fun isDrawerOpen(): Boolean {
        val dl = drawerRef?.get() ?: return false
        return dl.isDrawerOpen(GravityCompat.START) || dl.isDrawerVisible(GravityCompat.START)
    }

    @JvmStatic
    fun computeDrawerWidthPx(context: Context, containerWidthPx: Int): Int {
        val screenW = if (containerWidthPx > 0) containerWidthPx else context.resources.displayMetrics.widthPixels
        val capped = (screenW * 0.82f).toInt()
        return minOf(AndroidUtilities.dp(300f), capped).coerceAtLeast(AndroidUtilities.dp(180f))
    }

    @JvmStatic
    fun wrapIfNeeded(
        context: Context,
        hostFragment: BaseFragment,
        contentView: View
    ): DrawerLayout {
        if (contentView is ClassicDrawerLayout) {
            drawerRef = WeakReference(contentView)
            contentView.drawerChild?.let { drawerViewRef = WeakReference(it) }
            syncLockState(contentView)
            return contentView
        }
        val existingParent = contentView.parent
        if (existingParent is ClassicDrawerLayout) {
            existingParent.contentChild = contentView
            drawerRef = WeakReference(existingParent)
            existingParent.drawerChild?.let { drawerViewRef = WeakReference(it) }
            syncLockState(existingParent)
            return existingParent
        }
        if (existingParent is ViewGroup) {
            existingParent.removeView(contentView)
        }
        val drawerLayout = ClassicDrawerLayout(context)
        val drawerView = ClassicDrawerView(context, hostFragment) { animated ->
            if (!animated) {
                drawerLayout.forceCloseImmediately(drawerLayout.drawerChild)
            } else if (drawerLayout.isDrawerOpen(GravityCompat.START) || drawerLayout.isDrawerVisible(GravityCompat.START)) {
                drawerLayout.closeDrawer(GravityCompat.START, true)
            }
        }
        drawerLayout.bindChildren(contentView, drawerView)
        drawerLayout.addView(
            contentView,
            DrawerLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        )
        drawerLayout.addView(
            drawerView,
            DrawerLayout.LayoutParams(computeDrawerWidthPx(context, 0), ViewGroup.LayoutParams.MATCH_PARENT, GravityCompat.START)
        )

        ViewCompat.setOnApplyWindowInsetsListener(drawerLayout) { _, insets ->
            drawerLayout.forwardWindowInsets(insets)
        }

        drawerLayout.addDrawerListener(object : DrawerLayout.SimpleDrawerListener() {
            override fun onDrawerSlide(drawerViewObj: View, slideOffset: Float) {
                val shouldBeVisible = slideOffset > 0.001f
                val targetVis = if (shouldBeVisible) View.VISIBLE else View.INVISIBLE
                if (drawerViewObj.visibility != targetVis) {
                    drawerViewObj.visibility = targetVis
                }
                drawerLayout.invalidate()
            }

            override fun onDrawerStateChanged(newState: Int) {
                drawerLayout.lastDrawerState = newState
                val moving = newState == DrawerLayout.STATE_DRAGGING || newState == DrawerLayout.STATE_SETTLING
                drawerLayout.setHardwareLayers(moving)
                if (newState == DrawerLayout.STATE_IDLE && PureUiStyleHelper.isOldClassic()) {
                    if (drawerLayout.getDrawerLockMode(GravityCompat.START) != DrawerLayout.LOCK_MODE_UNLOCKED) {
                        drawerLayout.setDrawerLockMode(DrawerLayout.LOCK_MODE_UNLOCKED)
                        drawerLayout.setDrawerLockMode(DrawerLayout.LOCK_MODE_UNLOCKED, GravityCompat.START)
                    }
                }
            }

            override fun onDrawerOpened(drawerViewObj: View) {
                drawerViewObj.visibility = View.VISIBLE
                drawerLayout.setHardwareLayers(false)
                drawerView.requestFocus()
            }

            override fun onDrawerClosed(drawerViewObj: View) {
                drawerView.clearFocus()
                drawerView.collapseAccountsForClose()
                drawerViewObj.visibility = View.INVISIBLE
                drawerLayout.setHardwareLayers(false)
                drawerLayout.lastDrawerState = DrawerLayout.STATE_IDLE
                if (PureUiStyleHelper.isOldClassic()) {
                    drawerLayout.setDrawerLockMode(DrawerLayout.LOCK_MODE_UNLOCKED)
                    drawerLayout.setDrawerLockMode(DrawerLayout.LOCK_MODE_UNLOCKED, GravityCompat.START)
                }
                drawerLayout.invalidate()
            }
        })
        drawerRef = WeakReference(drawerLayout)
        drawerViewRef = WeakReference(drawerView)
        syncLockState(drawerLayout)
        return drawerLayout
    }

    private fun resolveDrawerLayout(anchorView: View?): DrawerLayout? {
        var current = anchorView
        while (current != null) {
            if (current is DrawerLayout) {
                drawerRef = WeakReference(current)
                return current
            }
            current = current.parent as? View
        }
        return drawerRef?.get()
    }

    private fun resolveDrawerView(dl: DrawerLayout): ClassicDrawerView? {
        val cached = drawerViewRef?.get()
        if (cached != null && cached.parent === dl) return cached
        for (i in 0 until dl.childCount) {
            val child = dl.getChildAt(i)
            if (child is ClassicDrawerView) {
                drawerViewRef = WeakReference(child)
                return child
            }
        }
        return null
    }

    @JvmStatic
    fun refresh() {
        val dl = drawerRef?.get() ?: return
        resolveDrawerView(dl)?.refresh(force = true)
    }

    @JvmStatic
    fun onReturnedToRoot(anchorView: View?) {
        val dl = resolveDrawerLayout(anchorView) ?: return
        val dv = resolveDrawerView(dl)
        if (PureUiStyleHelper.isOldClassic()) {
            dl.isEnabled = true
            dl.visibility = View.VISIBLE
            dl.alpha = 1f
            dl.translationX = 0f
            dl.translationY = 0f
            dl.setDrawerLockMode(DrawerLayout.LOCK_MODE_UNLOCKED)
            dl.setDrawerLockMode(DrawerLayout.LOCK_MODE_UNLOCKED, GravityCompat.START)
            if (dl is ClassicDrawerLayout) {
                dl.contentChild?.let {
                    it.isEnabled = true
                    it.alpha = 1f
                }
                if (dv != null) {
                    dv.isEnabled = true
                    dv.alpha = 1f
                    if (!dl.isDrawerActuallyOpen(dv)) {
                        dl.forceCloseImmediately(dv)
                    } else {
                        dl.resetDraggerAndState()
                    }
                } else {
                    dl.resetDraggerAndState()
                }
            } else if (dv != null && dl.isDrawerOpen(dv) && !dl.isDrawerVisible(dv)) {
                dl.closeDrawer(dv, false)
            }
            dv?.refreshIfNeeded()
        } else {
            syncLockState(dl)
        }
    }

    @JvmStatic
    fun syncLockState() {
        syncLockState(null)
    }

    @JvmStatic
    fun syncLockState(anchorView: View?) {
        val dl = resolveDrawerLayout(anchorView) ?: return
        val dv = resolveDrawerView(dl)
        if (PureUiStyleHelper.isOldClassic()) {
            if (dl.getDrawerLockMode(GravityCompat.START) != DrawerLayout.LOCK_MODE_UNLOCKED) {
                dl.setDrawerLockMode(DrawerLayout.LOCK_MODE_UNLOCKED)
                dl.setDrawerLockMode(DrawerLayout.LOCK_MODE_UNLOCKED, GravityCompat.START)
            }
            if (dl is ClassicDrawerLayout) {
                dl.contentChild?.isEnabled = true
                if (dv != null) {
                    dv.isEnabled = true
                    if (!dl.isDrawerActuallyOpen(dv) && (dl.isDrawerOpen(dv) || dl.isDrawerVisible(dv) || dl.lastDrawerState != DrawerLayout.STATE_IDLE)) {
                        dl.forceCloseImmediately(dv)
                    }
                }
            } else if (dv != null && dl.isDrawerOpen(dv) && !dl.isDrawerVisible(dv)) {
                dl.closeDrawer(dv, false)
            }
            dv?.refreshIfNeeded()
        } else {
            if (dl is ClassicDrawerLayout) {
                dl.forceCloseImmediately(dv)
            } else if (dl.isDrawerOpen(GravityCompat.START)) {
                dl.closeDrawer(GravityCompat.START, false)
            }
            if (dl.getDrawerLockMode(GravityCompat.START) != DrawerLayout.LOCK_MODE_LOCKED_CLOSED) {
                dl.setDrawerLockMode(DrawerLayout.LOCK_MODE_LOCKED_CLOSED)
                dl.setDrawerLockMode(DrawerLayout.LOCK_MODE_LOCKED_CLOSED, GravityCompat.START)
            }
        }
    }

    @JvmStatic
    fun openDrawer(): Boolean = openDrawer(null)

    @JvmStatic
    fun openDrawer(anchorView: View?): Boolean {
        val dl = resolveDrawerLayout(anchorView) ?: return false
        if (!PureUiStyleHelper.isOldClassic()) return false
        val dv = resolveDrawerView(dl) ?: return false

        dl.setDrawerLockMode(DrawerLayout.LOCK_MODE_UNLOCKED)
        dl.setDrawerLockMode(DrawerLayout.LOCK_MODE_UNLOCKED, GravityCompat.START)
        // Only apply lightweight style/text updates if signature changed; zero requestLayout on open!
        dv.refreshIfNeeded()
        dv.alpha = 1f
        dv.isEnabled = true

        val isOpen = if (dl is ClassicDrawerLayout) {
            dl.isDrawerActuallyOpen(dv)
        } else {
            dl.isDrawerOpen(dv) && dl.isDrawerVisible(dv)
        }
        if (isOpen) {
            dl.closeDrawer(dv, true)
        } else {
            if (dl is ClassicDrawerLayout) {
                dl.cancelOpenFallback()
                dl.prepareForOpen(dv)
                if (dl.isDrawerOpen(dv) || dl.isDrawerVisible(dv) || dv.visibility != View.INVISIBLE || dl.lastDrawerState != DrawerLayout.STATE_IDLE) {
                    dl.forceCloseImmediately(dv)
                    dl.prepareForOpen(dv)
                }
                dl.setHardwareLayers(true)
            } else if (dl.isDrawerOpen(dv)) {
                dl.closeDrawer(dv, false)
            }
            dl.openDrawer(dv, true)
            if (dl is ClassicDrawerLayout) {
                if (dl.lastDrawerState == DrawerLayout.STATE_IDLE && !dl.isDrawerActuallyOpen(dv)) {
                    dl.forceOpenImmediately(dv)
                } else {
                    val fallback = Runnable {
                        dl.openFallbackRunnable = null
                        if (PureUiStyleHelper.isOldClassic() &&
                            dl.isAttachedToWindow &&
                            !dl.isDrawerActuallyOpen(dv) &&
                            dl.lastDrawerState == DrawerLayout.STATE_IDLE
                        ) {
                            dl.forceOpenImmediately(dv)
                        }
                    }
                    dl.openFallbackRunnable = fallback
                    dl.postDelayed(fallback, 110L)
                }
            }
        }
        return true
    }

    @JvmStatic
    fun restoreHamburgerButton(actionBar: ActionBar?) {
        if (actionBar == null || !PureUiStyleHelper.isOldClassic()) return
        val backBtn = actionBar.backButtonImageView ?: return
        if (backBtn.drawable !is MenuDrawable) {
            actionBar.setBackButtonDrawable(MenuDrawable())
        }
        if (backBtn.visibility != View.VISIBLE) {
            backBtn.visibility = View.VISIBLE
        }
        if (backBtn.alpha != 1f) {
            backBtn.alpha = 1f
        }
        if (!backBtn.isEnabled) backBtn.isEnabled = true
        if (!backBtn.isClickable) backBtn.isClickable = true
        val iconColor = Theme.getColor(Theme.key_actionBarDefaultIcon)
        (backBtn.drawable as? MenuDrawable)?.setIconColor(iconColor)
        backBtn.setColorFilter(iconColor)
    }

    @JvmStatic
    fun onDialogsResumed(
        actionBar: ActionBar?,
        fragmentView: View?,
        searching: Boolean,
        isRootDialogsScreen: Boolean,
        onApplyPureDialogsStyle: Runnable
    ) {
        PureUiStyleHelper.applyActionBarStyle(actionBar)
        onApplyPureDialogsStyle.run()
        if (PureUiStyleHelper.isOldClassic()) {
            actionBar?.isEnabled = true
            onReturnedToRoot(fragmentView)
            if (!searching && (actionBar == null || !actionBar.isActionModeShowed)) {
                restoreHamburgerButton(actionBar)
            }
        } else {
            syncLockState(fragmentView)
            if (!searching && isRootDialogsScreen && actionBar != null && !actionBar.isActionModeShowed) {
                if (actionBar.backButton != null && actionBar.backButton.drawable is MenuDrawable) {
                    actionBar.setBackButtonDrawable(null)
                }
            }
        }
    }

    @JvmStatic
    fun refreshDrawer() {
        val dl = drawerRef?.get()
        if (dl != null) {
            resolveDrawerView(dl)?.refresh(force = true)
        } else {
            drawerViewRef?.get()?.refresh(force = true)
        }
    }
}
