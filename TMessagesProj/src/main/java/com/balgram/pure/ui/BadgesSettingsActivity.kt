package com.balgram.pure.ui

import android.content.Context
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.balgram.pure.badges.BalgramBadgeDrawable
import com.balgram.pure.badges.BalgramBadgeManager
import com.balgram.pure.badges.BalgramBadgeManager.BadgeType
import com.balgram.pure.config.BalgramConfig
import com.balgram.pure.i18n.BalgramLocale
import com.balgram.pure.relay.BalgramRelayConfig
import com.balgram.pure.relay.DeviceSecureStorage
import com.balgram.pure.relay.DonorAuthManager
import com.balgram.pure.ui.common.BalgramSettingsUi
import com.balgram.pure.ui.theme.PureDrawableFactory
import com.balgram.pure.ui.theme.PureThemePalette
import org.json.JSONObject
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.R
import org.telegram.messenger.UserConfig
import org.telegram.messenger.UserObject
import org.telegram.ui.ActionBar.ActionBar
import org.telegram.ui.ActionBar.BaseFragment
import org.telegram.ui.Components.AvatarDrawable
import org.telegram.ui.Components.BackupImageView
import org.telegram.ui.Components.LayoutHelper
import java.util.concurrent.Executors

/**
 * Dedicated preview and registry screen for balGram Pure minimalist badges:
 * DEVELOPER, SUPPORTER, OFFICIAL, GOLD, DIAMOND, EMERALD.
 */
class BadgesSettingsActivity : BaseFragment(), BalgramBadgeManager.Listener, DonorAuthManager.Listener {

    private var rootScroll: ScrollView? = null
    private var contentLayout: LinearLayout? = null
    private var previewParticleStyle: Int = 0
    private var particleSaving = false
    private val ioExecutor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "balgram-badges-ui").apply { isDaemon = true }
    }

    override fun onFragmentCreate(): Boolean {
        BalgramBadgeManager.addListener(this)
        DonorAuthManager.addListener(this)
        val selfUser = UserConfig.getInstance(currentAccount).currentUser
        previewParticleStyle = selfUser?.let { BalgramBadgeManager.getParticleForUser(it.id) } ?: 0
        return super.onFragmentCreate()
    }

    override fun onFragmentDestroy() {
        BalgramBadgeManager.removeListener(this)
        DonorAuthManager.removeListener(this)
        ioExecutor.shutdownNow()
        super.onFragmentDestroy()
    }

    override fun onDonorAuthChanged() {
        val ctx = parentActivity ?: return
        rebuildUi(ctx)
    }

    override fun onResume() {
        super.onResume()
        parentActivity?.let { rebuildUi(it) }
    }

    private fun applyParticleSelection(context: Context, selfBadge: BadgeType?, style: Int) {
        if (selfBadge == null || !selfBadge.isSupporterOrHigher || !BalgramBadgeManager.canUseParticle(selfBadge, style)) {
            return
        }
        val appCtx = context.applicationContext
        previewParticleStyle = style
        val token = DonorAuthManager.getToken(appCtx)
        if (!DonorAuthManager.isLinked(appCtx) || token.isEmpty()) {
            DonorAuthManager.startLinking(context, afterLinked = {
                val activeCtx = parentActivity ?: appCtx
                applyParticleSelection(activeCtx, selfBadge, style)
            })
            return
        }
        if (particleSaving) return
        particleSaving = true
        val deviceId = DeviceSecureStorage.getOrCreateDeviceId(appCtx)
        BalgramBadgeManager.setOptimisticLocalParticle(style)
        rebuildUi(context)
        ioExecutor.execute {
            val payload = JSONObject()
                .put("particle", style)
                .put("device_id", deviceId)
            val resp = BalgramRelayConfig.post(
                "/api/donor/particle",
                payload,
                bearerToken = token,
                extraHeaders = mapOf("X-Device-Id" to deviceId)
            )
            AndroidUtilities.runOnUIThread {
                particleSaving = false
                val act = parentActivity ?: appCtx
                if (resp.ok) {
                    Toast.makeText(
                        act,
                        BalgramLocale.trFmt("Стиль частиц обновлён: %s", "Particle style updated: %s", BalgramBadgeManager.particleTitle(style)),
                        Toast.LENGTH_SHORT
                    ).show()
                } else {
                    if (resp.httpCode == 401) DonorAuthManager.unlink(appCtx)
                    Toast.makeText(
                        act,
                        BalgramLocale.trFmt("Ошибка сохранения: %s", "Save failed: %s", resp.error),
                        Toast.LENGTH_LONG
                    ).show()
                }
                parentActivity?.let { rebuildUi(it) }
            }
        }
    }

    override fun onRegistryUpdated() {
        val ctx = parentActivity ?: return
        rebuildUi(ctx)
    }

    override fun createView(context: Context): View {
        actionBar.setBackButtonImage(R.drawable.ic_ab_back)
        actionBar.setAllowOverlayTitle(true)
        actionBar.setTitle(BalgramLocale.tr("Значки balGram Pure", "balGram Pure Badges"))
        actionBar.setActionBarMenuOnItemClick(object : ActionBar.ActionBarMenuOnItemClick() {
            override fun onItemClick(id: Int) {
                if (id == -1) finishFragment()
            }
        })

        val (scroll, content) = BalgramSettingsUi.createScrollRoot(context, actionBar, bottomExtraDp = 32)
        rootScroll = scroll
        contentLayout = content
        fragmentView = scroll

        rebuildUi(context)
        return scroll
    }

    private fun resolvePreviewBadge(selfBadge: BadgeType?): BadgeType? {
        val savedKey = BalgramConfig.getBadgesPreviewKey()
        if (savedKey == "none") return null
        val fromPref = BadgeType.fromKey(savedKey)
        if (fromPref != null) return fromPref
        return selfBadge ?: BadgeType.GOLD
    }

    private fun rebuildUi(context: Context) {
        val container = contentLayout ?: return
        container.removeAllViews()
        actionBar.setTitle(BalgramLocale.tr("Значки balGram Pure", "balGram Pure Badges"))
        BalgramSettingsUi.refreshScaffold(rootScroll, actionBar)

        val accent = BalgramSettingsUi.accentColor()
        val textPrimary = BalgramSettingsUi.textPrimary()
        val textSecondary = BalgramSettingsUi.textSecondary()
        val isDark = BalgramSettingsUi.isDark()

        val selfUser = UserConfig.getInstance(currentAccount).currentUser
        val selfName = selfUser?.let { UserObject.getUserName(it)?.takeIf { n -> n.isNotBlank() } }
            ?: BalgramLocale.tr("Ваш профиль", "Your profile")
        val selfBadge = selfUser?.let { BalgramBadgeManager.getBadgeForUser(it.id) }
        val previewBadge = resolvePreviewBadge(selfBadge)

        // 1. Live preview next to own nickname
        container.addView(
            BalgramSettingsUi.createSectionHeader(
                context,
                BalgramLocale.tr("Предпросмотр возле ника", "Name preview"),
                topDp = 10f
            )
        )
        val previewCard = BalgramSettingsUi.createCard(context)

        val previewRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(
                AndroidUtilities.dp(16f),
                AndroidUtilities.dp(16f),
                AndroidUtilities.dp(16f),
                AndroidUtilities.dp(14f)
            )
        }
        val avatarView = BackupImageView(context).apply {
            setRoundRadius(AndroidUtilities.dp(24f))
            if (selfUser != null) {
                setForUserOrChat(selfUser, AvatarDrawable(selfUser))
            } else {
                setBackground(PureDrawableFactory.createCircle(accent))
            }
        }
        previewRow.addView(avatarView, LinearLayout.LayoutParams(AndroidUtilities.dp(48f), AndroidUtilities.dp(48f)).apply {
            rightMargin = AndroidUtilities.dp(14f)
        })

        val previewTextCol = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        val nameLine = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            clipChildren = false
            clipToPadding = false
        }
        nameLine.addView(TextView(context).apply {
            text = selfName
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 17f)
            typeface = AndroidUtilities.bold()
            setTextColor(textPrimary)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0f))

        if (previewBadge != null) {
            val badgeView = ImageView(context).apply {
                setImageDrawable(
                    BalgramBadgeDrawable.create(
                        previewBadge,
                        sizeDp = 20f,
                        context = context,
                        particleStyle = previewParticleStyle
                    )
                )
                scaleType = ImageView.ScaleType.CENTER_INSIDE
            }
            nameLine.addView(badgeView, LinearLayout.LayoutParams(AndroidUtilities.dp(28f), AndroidUtilities.dp(28f)).apply {
                leftMargin = AndroidUtilities.dp(5f)
            })
        }
        previewTextCol.addView(nameLine, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT))
        previewTextCol.addView(TextView(context).apply {
            text = when {
                previewBadge == null -> BalgramLocale.tr("Предпросмотр без значка", "Preview without badge")
                selfBadge == previewBadge -> BalgramLocale.trFmt(
                    "Ваш активный значок: %s",
                    "Your active badge: %s",
                    previewBadge.title
                )
                else -> BalgramLocale.trFmt("Пример: %s", "Preview: %s", previewBadge.title)
            }
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13f)
            setTextColor(previewBadge?.colorArgb ?: textSecondary)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = AndroidUtilities.dp(2f)
        })
        previewRow.addView(previewTextCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        previewCard.addView(previewRow)
        previewCard.addView(BalgramSettingsUi.createDivider(context, 16f))

        // Chips to preview each of the 6 badges next to user's name
        val chipsScroll = HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            clipToPadding = false
            setPadding(AndroidUtilities.dp(12f), AndroidUtilities.dp(10f), AndroidUtilities.dp(12f), AndroidUtilities.dp(12f))
        }
        val chipsRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        BadgeType.values().forEachIndexed { idx, badge ->
            val selected = previewBadge == badge
            chipsRow.addView(
                BalgramSettingsUi.createQuickChip(
                    context = context,
                    label = badge.title,
                    active = selected,
                    dotColor = badge.colorArgb,
                    activeAccent = badge.colorArgb
                ) {
                    BalgramConfig.setBadgesPreviewKey(badge.key)
                    rebuildUi(context)
                },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    if (idx > 0) leftMargin = AndroidUtilities.dp(8f)
                }
            )
        }
        chipsScroll.addView(chipsRow)
        previewCard.addView(chipsScroll)
        BalgramSettingsUi.addCardWithEdges(container, previewCard)

        // 2. Compact particle style selector (strictly hidden unless supporter or higher; only unlocked styles shown)
        if (selfBadge != null && selfBadge.isSupporterOrHigher) {
            container.addView(
                BalgramSettingsUi.createSectionHeader(
                    context,
                    BalgramLocale.tr("Стиль частиц значка", "Badge particle style")
                )
            )
            val particleCard = BalgramSettingsUi.createCard(context)
            val particleScroll = HorizontalScrollView(context).apply {
                isHorizontalScrollBarEnabled = false
                clipToPadding = false
                setPadding(AndroidUtilities.dp(12f), AndroidUtilities.dp(12f), AndroidUtilities.dp(12f), AndroidUtilities.dp(12f))
            }
            val particleRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val demoBadge = previewBadge ?: selfBadge
            val maxStyle = selfBadge.maxParticleStyle
            for (styleId in 0..maxStyle) {
                val selected = previewParticleStyle == styleId
                val tile = LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER_HORIZONTAL
                    background = PureDrawableFactory.createRoundedRect(
                        if (selected) PureThemePalette.withAlpha(demoBadge.colorArgb, if (isDark) 0x2E else 0x18)
                        else PureThemePalette.withAlpha(textPrimary, if (isDark) 0x10 else 0x06),
                        12f
                    )
                    setPadding(AndroidUtilities.dp(10f), AndroidUtilities.dp(9f), AndroidUtilities.dp(10f), AndroidUtilities.dp(8f))
                    minimumWidth = AndroidUtilities.dp(74f)
                    setOnClickListener { applyParticleSelection(context, selfBadge, styleId) }
                }
                val iconFrame = FrameLayout(context).apply {
                    clipChildren = false
                    clipToPadding = false
                    addView(ImageView(context).apply {
                        setImageDrawable(
                            BalgramBadgeDrawable.create(
                                demoBadge,
                                sizeDp = 24f,
                                context = context,
                                particleStyle = styleId
                            )
                        )
                        scaleType = ImageView.ScaleType.CENTER_INSIDE
                    }, FrameLayout.LayoutParams(AndroidUtilities.dp(34f), AndroidUtilities.dp(34f), Gravity.CENTER))
                }
                tile.addView(iconFrame, LinearLayout.LayoutParams(AndroidUtilities.dp(38f), AndroidUtilities.dp(38f)))
                tile.addView(TextView(context).apply {
                    text = BalgramBadgeManager.particleTitle(styleId)
                    setTextSize(TypedValue.COMPLEX_UNIT_DIP, 11.5f)
                    typeface = if (selected) AndroidUtilities.bold() else android.graphics.Typeface.DEFAULT
                    setTextColor(if (selected) demoBadge.colorArgb else textPrimary)
                    maxLines = 1
                    gravity = Gravity.CENTER
                }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    topMargin = AndroidUtilities.dp(4f)
                })
                particleRow.addView(tile, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    if (styleId > 0) leftMargin = AndroidUtilities.dp(8f)
                })
            }
            particleScroll.addView(particleRow)
            particleCard.addView(particleScroll)
            BalgramSettingsUi.addCardWithEdges(container, particleCard)
            if (!DonorAuthManager.isLinked(context)) {
                container.addView(
                    BalgramSettingsUi.createHintText(
                        context,
                        BalgramLocale.tr(
                            "При первом сохранении устройство привяжется через @${BalgramRelayConfig.SERVICE_BOT_USERNAME}.",
                            "On first save, your device will link via @${BalgramRelayConfig.SERVICE_BOT_USERNAME}."
                        ),
                        topDp = 4f,
                        bottomDp = 2f
                    )
                )
            }
        }

        // 3. Gallery of all 6 badges
        container.addView(BalgramSettingsUi.createSectionHeader(context, BalgramLocale.tr("Все значки", "All badges")))
        val galleryCard = BalgramSettingsUi.createCard(context)
        val badges = BadgeType.values()
        badges.forEachIndexed { idx, badge ->
            val row = createBadgeGalleryRow(
                context = context,
                badge = badge,
                isDark = isDark,
                showDivider = idx < badges.lastIndex
            ) {
                BalgramConfig.setBadgesPreviewKey(badge.key)
                BalgramBadgeManager.showBadgeInfoSheet(this, badge, null)
                rebuildUi(context)
            }
            galleryCard.addView(row)
        }
        BalgramSettingsUi.addCardWithEdges(container, galleryCard, bottomDp = 12f)
    }

    private fun createBadgeGalleryRow(
        context: Context,
        badge: BadgeType,
        isDark: Boolean,
        showDivider: Boolean,
        onClick: () -> Unit
    ): LinearLayout {
        val wrapper = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = BalgramSettingsUi.createRowRipple()
            isClickable = true
            isFocusable = true
            setOnClickListener { onClick() }
        }
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(
                AndroidUtilities.dp(16f),
                AndroidUtilities.dp(11f),
                AndroidUtilities.dp(16f),
                AndroidUtilities.dp(11f)
            )
            minimumHeight = AndroidUtilities.dp(58f)
        }
        val iconCircle = FrameLayout(context).apply {
            clipChildren = false
            clipToPadding = false
            addView(ImageView(context).apply {
                setImageDrawable(BalgramBadgeDrawable.create(badge, sizeDp = 34f, context = context))
                scaleType = ImageView.ScaleType.CENTER_INSIDE
            }, FrameLayout.LayoutParams(AndroidUtilities.dp(40f), AndroidUtilities.dp(40f), Gravity.CENTER))
        }
        row.addView(iconCircle, LinearLayout.LayoutParams(AndroidUtilities.dp(42f), AndroidUtilities.dp(42f)).apply {
            rightMargin = AndroidUtilities.dp(10f)
        })

        val col = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        col.addView(TextView(context).apply {
            text = badge.title
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, BalgramSettingsUi.ROW_TITLE_SP)
            setTextColor(BalgramSettingsUi.textPrimary())
        })
        val cond = if (badge.isDonation) {
            BalgramLocale.tr("Поддержка от \$5 (выбор из 3)", "Donation \$5+ (pick 1 of 3)")
        } else {
            badge.description
        }
        col.addView(TextView(context).apply {
            text = cond
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, BalgramSettingsUi.ROW_SUBTITLE_SP)
            setTextColor(BalgramSettingsUi.textSecondary())
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
        }, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = AndroidUtilities.dp(2f) })
        row.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        if (badge.isDonation) {
            row.addView(
                BalgramSettingsUi.createTag(
                    context,
                    BalgramLocale.tr("от \$5", "\$5+"),
                    PureThemePalette.withAlpha(badge.colorArgb, if (isDark) 0x2C else 0x1A),
                    badge.colorArgb
                ),
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    leftMargin = AndroidUtilities.dp(8f)
                }
            )
        }

        wrapper.addView(row, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT))
        if (showDivider) {
            wrapper.addView(BalgramSettingsUi.createDivider(context, 66f))
        }
        return wrapper
    }
}
