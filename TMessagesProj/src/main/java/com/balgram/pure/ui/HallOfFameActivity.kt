package com.balgram.pure.ui

import android.content.Context
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.balgram.pure.badges.BalgramBadgeDrawable
import com.balgram.pure.badges.BalgramBadgeManager
import com.balgram.pure.badges.BalgramBadgeManager.BadgeEntry
import com.balgram.pure.badges.BalgramBadgeManager.BadgeType
import com.balgram.pure.i18n.BalgramLocale
import com.balgram.pure.ui.common.BalgramSettingsUi
import com.balgram.pure.ui.theme.PureDrawableFactory
import com.balgram.pure.ui.theme.PureThemePalette
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.R
import org.telegram.ui.ActionBar.ActionBar
import org.telegram.ui.ActionBar.BaseFragment
import org.telegram.ui.Components.LayoutHelper

/**
 * Hall of Fame screen displaying all users with `hof = true` from badges.json v2.
 * DEVELOPER, GOLD, DIAMOND, and EMERALD appear at the top in highlighted role-colored cards
 * with accent left stripes and live animated particle badges.
 * SUPPORTER entries appear in a neat compact list below.
 */
class HallOfFameActivity : BaseFragment(), BalgramBadgeManager.Listener {

    private var rootScroll: ScrollView? = null
    private var contentLayout: LinearLayout? = null

    override fun onFragmentCreate(): Boolean {
        BalgramBadgeManager.addListener(this)
        return super.onFragmentCreate()
    }

    override fun onFragmentDestroy() {
        BalgramBadgeManager.removeListener(this)
        super.onFragmentDestroy()
    }

    override fun onResume() {
        super.onResume()
        parentActivity?.let { rebuildUi(it) }
    }

    override fun onRegistryUpdated() {
        val ctx = parentActivity ?: return
        rebuildUi(ctx)
    }

    override fun createView(context: Context): View {
        actionBar.setBackButtonImage(R.drawable.ic_ab_back)
        actionBar.setAllowOverlayTitle(true)
        actionBar.setTitle(BalgramLocale.tr("Список славы", "Hall of Fame"))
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

    private fun rebuildUi(context: Context) {
        val container = contentLayout ?: return
        container.removeAllViews()
        actionBar.setTitle(BalgramLocale.tr("Список славы", "Hall of Fame"))
        BalgramSettingsUi.refreshScaffold(rootScroll, actionBar)

        val accent = BalgramSettingsUi.accentColor()
        val textPrimary = BalgramSettingsUi.textPrimary()
        val textSecondary = BalgramSettingsUi.textSecondary()
        val isDark = BalgramSettingsUi.isDark()
        val m = BalgramSettingsUi.sideMarginPx()

        val entries = BalgramBadgeManager.getHallOfFameEntries()
        val featured = entries.filter {
            it.type == BadgeType.DEVELOPER ||
                it.type == BadgeType.GOLD ||
                it.type == BadgeType.DIAMOND ||
                it.type == BadgeType.EMERALD
        }
        val supporters = entries.filter { it.type == BadgeType.SUPPORTER }

        // Hero intro card
        val hero = BalgramSettingsUi.createCard(context).apply {
            setPadding(AndroidUtilities.dp(18f), AndroidUtilities.dp(16f), AndroidUtilities.dp(18f), AndroidUtilities.dp(16f))
        }
        hero.addView(TextView(context).apply {
            text = BalgramLocale.tr("Список славы balGram Pure", "balGram Pure Hall of Fame")
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 18f)
            typeface = AndroidUtilities.bold()
            setTextColor(textPrimary)
        })
        hero.addView(TextView(context).apply {
            text = BalgramLocale.tr(
                "Люди, которые поддерживают развитие проекта и помогают делать его лучше.",
                "People who support the project and help keep it growing."
            )
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13.5f)
            setTextColor(textSecondary)
            setLineSpacing(AndroidUtilities.dpf2(2f), 1.0f)
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = AndroidUtilities.dp(4f)
        })
        BalgramSettingsUi.addCardWithEdges(container, hero, topDp = 8f, bottomDp = 4f)

        if (featured.isEmpty() && supporters.isEmpty()) {
            val emptyCard = BalgramSettingsUi.createCard(context).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding(AndroidUtilities.dp(20f), AndroidUtilities.dp(24f), AndroidUtilities.dp(20f), AndroidUtilities.dp(24f))
            }
            emptyCard.addView(TextView(context).apply {
                text = BalgramLocale.tr("Список пока пуст", "The list is empty for now")
                setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16f)
                typeface = AndroidUtilities.bold()
                setTextColor(textPrimary)
                gravity = Gravity.CENTER
            })
            emptyCard.addView(TextView(context).apply {
                text = BalgramLocale.tr(
                    "Нажмите «Обновить», чтобы загрузить актуальный список участников.",
                    "Tap Refresh to load the latest list of supporters."
                )
                setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13.5f)
                setTextColor(textSecondary)
                gravity = Gravity.CENTER
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = AndroidUtilities.dp(6f)
            })
            emptyCard.addView(
                BalgramSettingsUi.createPrimaryButton(
                    context,
                    BalgramLocale.tr("Обновить", "Refresh"),
                    accent,
                    BalgramSettingsUi.onAccentColor(accent),
                    loading = BalgramBadgeManager.isRefreshing()
                ) {
                    BalgramBadgeManager.refreshRemoteRegistryAsync {
                        parentActivity?.let { ctx ->
                            Toast.makeText(ctx, BalgramBadgeManager.getSyncPercentLabel(), Toast.LENGTH_SHORT).show()
                            rebuildUi(ctx)
                        }
                    }
                },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    topMargin = AndroidUtilities.dp(14f)
                }
            )
            BalgramSettingsUi.addCardWithEdges(container, emptyCard, topDp = 10f)
            return
        }

        if (featured.isNotEmpty()) {
            container.addView(
                BalgramSettingsUi.createSectionHeader(
                    context,
                    BalgramLocale.tr("Почётные участники", "Featured supporters"),
                    topDp = 14f
                )
            )
            featured.forEach { entry ->
                val card = createFeaturedMemberCard(context, entry, isDark, textPrimary, textSecondary)
                container.addView(card, LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    setMargins(m, 0, m, AndroidUtilities.dp(9f))
                })
            }
        }

        if (supporters.isNotEmpty()) {
            container.addView(
                BalgramSettingsUi.createSectionHeader(
                    context,
                    BalgramLocale.trFmt("Поддержавшие проект · %d", "Supporters · %d", supporters.size),
                    topDp = 12f
                )
            )
            val supCard = BalgramSettingsUi.createCard(context)
            supporters.forEachIndexed { idx, entry ->
                supCard.addView(createSupporterRow(context, entry, idx < supporters.lastIndex, textPrimary, textSecondary))
            }
            BalgramSettingsUi.addCardWithEdges(container, supCard, bottomDp = 10f)
        }
    }

    private fun createFeaturedMemberCard(
        context: Context,
        entry: BadgeEntry,
        isDark: Boolean,
        textPrimary: Int,
        textSecondary: Int
    ): View {
        val roleColor = entry.type.colorArgb
        val cardRadius = BalgramSettingsUi.cardRadiusDp()
        val tintedBg = PureThemePalette.withAlpha(roleColor, if (isDark) 0x20 else 0x12)
        val displayName = entry.hofName.ifBlank { entry.type.title }

        val card = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = PureDrawableFactory.createRoundedRect(tintedBg, cardRadius)
            clipToOutline = true
            setOnClickListener {
                BalgramBadgeManager.showBadgeInfoSheet(this@HallOfFameActivity, entry.type, displayName, entry.particle)
            }
        }

        // Role accent left stripe
        card.addView(View(context).apply {
            setBackgroundColor(roleColor)
        }, LinearLayout.LayoutParams(AndroidUtilities.dp(4.5f), ViewGroup.LayoutParams.MATCH_PARENT))

        val body = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(AndroidUtilities.dp(13f), AndroidUtilities.dp(13f), AndroidUtilities.dp(14f), AndroidUtilities.dp(13f))
            clipChildren = false
            clipToPadding = false
        }

        val badgeFrame = FrameLayout(context).apply {
            clipChildren = false
            clipToPadding = false
            background = PureDrawableFactory.createCircle(PureThemePalette.withAlpha(roleColor, if (isDark) 0x2A else 0x18))
            addView(ImageView(context).apply {
                setImageDrawable(
                    BalgramBadgeDrawable.create(
                        entry.type,
                        sizeDp = 30f,
                        context = context,
                        particleStyle = entry.particle
                    )
                )
                scaleType = ImageView.ScaleType.CENTER_INSIDE
            }, FrameLayout.LayoutParams(AndroidUtilities.dp(38f), AndroidUtilities.dp(38f), Gravity.CENTER))
        }
        body.addView(badgeFrame, LinearLayout.LayoutParams(AndroidUtilities.dp(46f), AndroidUtilities.dp(46f)).apply {
            rightMargin = AndroidUtilities.dp(12f)
        })

        val col = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        col.addView(TextView(context).apply {
            text = displayName
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16f)
            typeface = AndroidUtilities.bold()
            setTextColor(textPrimary)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        })
        val sub = buildString {
            append(entry.type.title)
            if (entry.since.isNotBlank()) {
                append(" · ")
                append(BalgramLocale.trFmt("с %s", "since %s", entry.since))
            }
        }
        col.addView(TextView(context).apply {
            text = sub
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13f)
            setTextColor(roleColor)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = AndroidUtilities.dp(2f)
        })
        body.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        card.addView(body, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        return card
    }

    private fun createSupporterRow(
        context: Context,
        entry: BadgeEntry,
        showDivider: Boolean,
        textPrimary: Int,
        textSecondary: Int
    ): LinearLayout {
        val displayName = entry.hofName.ifBlank { BalgramLocale.tr("Поддержавший", "Supporter") }
        val wrapper = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = BalgramSettingsUi.createRowRipple()
            isClickable = true
            isFocusable = true
            setOnClickListener {
                BalgramBadgeManager.showBadgeInfoSheet(this@HallOfFameActivity, entry.type, displayName, entry.particle)
            }
        }
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(AndroidUtilities.dp(15f), AndroidUtilities.dp(10f), AndroidUtilities.dp(16f), AndroidUtilities.dp(10f))
            clipChildren = false
            clipToPadding = false
        }
        row.addView(ImageView(context).apply {
            setImageDrawable(
                BalgramBadgeDrawable.create(
                    entry.type,
                    sizeDp = 24f,
                    context = context,
                    particleStyle = entry.particle
                )
            )
            scaleType = ImageView.ScaleType.CENTER_INSIDE
        }, LinearLayout.LayoutParams(AndroidUtilities.dp(32f), AndroidUtilities.dp(32f)).apply {
            rightMargin = AndroidUtilities.dp(11f)
        })

        row.addView(TextView(context).apply {
            text = displayName
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15f)
            setTextColor(textPrimary)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        if (entry.since.isNotBlank()) {
            row.addView(TextView(context).apply {
                text = entry.since
                setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12.5f)
                setTextColor(textSecondary)
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                leftMargin = AndroidUtilities.dp(8f)
            })
        }
        wrapper.addView(row, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT))
        if (showDivider) {
            wrapper.addView(BalgramSettingsUi.createDivider(context, 58f))
        }
        return wrapper
    }
}
