package com.balgram.pure.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.balgram.pure.config.BalgramConfig
import com.balgram.pure.i18n.BalgramLocale
import com.balgram.pure.icons.BalgramIconPackManager
import com.balgram.pure.icons.BalgramIconPackManager.BuiltInPack
import com.balgram.pure.icons.BalgramIconPackManager.CustomPackInfo
import com.balgram.pure.seasonal.SeasonalThemeManager
import com.balgram.pure.ui.common.BalgramSettingsUi
import com.balgram.pure.ui.theme.PureDrawableFactory
import com.balgram.pure.ui.theme.PureThemePalette
import com.balgram.pure.ui.theme.PureUiStyleHelper
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.R
import org.telegram.ui.ActionBar.ActionBar
import org.telegram.ui.ActionBar.AlertDialog
import org.telegram.ui.ActionBar.BaseFragment
import org.telegram.ui.ActionBar.Theme
import org.telegram.ui.Components.LayoutHelper
import org.telegram.ui.Components.RadioButton

/**
 * Settings screen "Наборы иконок" (Icon Packs):
 * - Live 10-icon preview card that redraws instantaneously on pack or seasonal sync changes
 * - All 7 built-in VectorDrawable packs + any imported custom .zip/.bicons packs
 *   (radio selection, 4-icon mini-preview per row, delete menu for custom packs)
 * - Seasonal synchronization switch (synced with SeasonalThemeManager)
 * - Custom pack import (.zip / .bicons) and template export (.zip via ACTION_CREATE_DOCUMENT)
 *
 * Clean segmented layout with no duplicate hero header card.
 */
class IconPacksSettingsActivity : BaseFragment() {

    private companion object {
        const val REQ_IMPORT_PACK = 9411
        const val REQ_EXPORT_TEMPLATE = 9412

        val PREVIEW_SLOTS = listOf(
            "settings" to ("Настройки" to "Settings"),
            "settings_chat" to ("Чаты" to "Chats"),
            "ghost" to ("Призрак" to "Ghost"),
            "search" to ("Поиск" to "Search"),
            "attach" to ("Вложения" to "Attach"),
            "profile" to ("Профиль" to "Profile"),
            "calls" to ("Звонки" to "Calls"),
            "saved" to ("Избранное" to "Saved"),
            "camera" to ("Камера" to "Camera"),
            "send" to ("Отправить" to "Send")
        )

        val ROW_MINI_SLOTS = listOf("settings", "search", "ghost", "send")
    }

    private var rootScroll: ScrollView? = null
    private var contentLayout: LinearLayout? = null
    private var activeToast: Toast? = null
    private var isBusy = false

    private val packChangeListener = BalgramIconPackManager.Listener {
        parentActivity?.let { ctx ->
            if (contentLayout != null) {
                rebuildUi(ctx)
            }
        }
    }

    override fun onFragmentCreate(): Boolean {
        BalgramIconPackManager.addListener(packChangeListener)
        return super.onFragmentCreate()
    }

    override fun onFragmentDestroy() {
        BalgramIconPackManager.removeListener(packChangeListener)
        activeToast?.cancel()
        super.onFragmentDestroy()
    }

    override fun onResume() {
        super.onResume()
        actionBar?.setTitle(BalgramLocale.tr("Наборы иконок", "Icon packs"))
        parentActivity?.let { rebuildUi(it) }
    }

    override fun createView(context: Context): View {
        BalgramIconPackManager.init(context)

        actionBar.setBackButtonImage(R.drawable.ic_ab_back)
        actionBar.setAllowOverlayTitle(true)
        actionBar.setTitle(BalgramLocale.tr("Наборы иконок", "Icon packs"))
        actionBar.setActionBarMenuOnItemClick(object : ActionBar.ActionBarMenuOnItemClick() {
            override fun onItemClick(id: Int) {
                if (id == -1) finishFragment()
            }
        })

        val (scroll, content) = BalgramSettingsUi.createScrollRoot(context, actionBar, bottomExtraDp = 28)
        rootScroll = scroll
        contentLayout = content
        fragmentView = scroll

        rebuildUi(context)
        return scroll
    }

    private fun showToast(context: Context, message: String, duration: Int = Toast.LENGTH_SHORT) {
        activeToast?.cancel()
        activeToast = Toast.makeText(context, message, duration).also { it.show() }
    }

    private fun rebuildUi(context: Context) {
        val container = contentLayout ?: return
        container.removeAllViews()
        actionBar?.setBackButtonImage(R.drawable.ic_ab_back)
        actionBar?.setTitle(BalgramLocale.tr("Наборы иконок", "Icon packs"))
        BalgramSettingsUi.refreshScaffold(rootScroll, actionBar)
        PureUiStyleHelper.applyActionBarStyle(actionBar)

        val accent = BalgramSettingsUi.accentColor()
        val activeId = BalgramIconPackManager.getActivePackId()
        val customPacks = BalgramIconPackManager.getCustomPacks()
        val seasonalSyncTheme = BalgramIconPackManager.getActiveSeasonalSyncTheme()

        // 1. Live preview card (10 real icons in a crisp 2x5 grid)
        val previewCard = createLivePreviewCard(context, activeId, seasonalSyncTheme, accent)
        BalgramSettingsUi.addCardWithEdges(container, previewCard, topDp = 8f, bottomDp = 2f)

        // 2. Built-in packs (7)
        container.addView(
            BalgramSettingsUi.createSectionHeader(
                context,
                BalgramLocale.tr("Встроенные наборы", "Built-in packs"),
                topDp = 14f
            )
        )
        val builtInCard = BalgramSettingsUi.createCard(context)
        BuiltInPack.entries.forEachIndexed { idx, pack ->
            builtInCard.addView(
                createPackRow(
                    context = context,
                    packId = pack.id,
                    title = pack.title,
                    subtitle = pack.subtitle,
                    selected = activeId == pack.id,
                    accent = accent,
                    showDivider = idx < BuiltInPack.entries.lastIndex,
                    onDelete = null
                ) {
                    if (BalgramIconPackManager.getActivePackId() != pack.id) {
                        BalgramIconPackManager.setActivePack(context, pack.id)
                        showToast(
                            context,
                            BalgramLocale.trFmt("Набор «%s» применён", "Pack “%s” applied", pack.title)
                        )
                    }
                }
            )
        }
        BalgramSettingsUi.addCardWithEdges(container, builtInCard)

        // 3. Imported custom packs (hidden when empty for Zero-Clutter UI)
        if (customPacks.isNotEmpty()) {
            container.addView(
                BalgramSettingsUi.createSectionHeader(
                    context,
                    BalgramLocale.tr("Загруженные наборы", "Custom packs"),
                    topDp = 16f
                )
            )
            val customCard = BalgramSettingsUi.createCard(context)
            customPacks.forEachIndexed { idx, pack ->
                val subParts = ArrayList<String>(3)
                if (pack.author.isNotBlank()) subParts.add(pack.author)
                subParts.add("v${pack.version}")
                subParts.add(BalgramLocale.trFmt("%d ик.", "%d icons", pack.iconCount))
                if (!pack.tintable) {
                    subParts.add(BalgramLocale.tr("цветной", "color"))
                }
                customCard.addView(
                    createPackRow(
                        context = context,
                        packId = pack.id,
                        title = pack.name,
                        subtitle = subParts.joinToString(" • "),
                        selected = activeId == pack.id,
                        accent = accent,
                        showDivider = idx < customPacks.lastIndex,
                        onDelete = { confirmDeletePack(context, pack) }
                    ) {
                        if (BalgramIconPackManager.getActivePackId() != pack.id) {
                            BalgramIconPackManager.setActivePack(context, pack.id)
                            showToast(
                                context,
                                BalgramLocale.trFmt("Набор «%s» применён", "Pack “%s” applied", pack.name)
                            )
                        }
                    }
                )
            }
            BalgramSettingsUi.addCardWithEdges(container, customCard)
        }

        // 4. Seasonal synchronization block
        container.addView(
            BalgramSettingsUi.createSectionHeader(
                context,
                BalgramLocale.tr("Сезонная синхронизация", "Seasonal sync"),
                topDp = 16f
            )
        )
        val seasonalCard = BalgramSettingsUi.createCard(context)
        val currentSeasonalLabel = when {
            !BalgramConfig.isSeasonalDecorationsEnabled() -> BalgramLocale.tr(
                "Сезонные украшения выключены во внешнем виде",
                "Seasonal decorations are turned off in Appearance"
            )
            seasonalSyncTheme != SeasonalThemeManager.SeasonalTheme.NONE -> BalgramLocale.trFmt(
                "Сейчас активна тема: %s",
                "Active theme: %s",
                seasonalSyncTheme.displayTitle
            )
            else -> BalgramLocale.tr(
                "Автоматически менять иконки под текущее сезонное оформление",
                "Automatically switch icons to match active seasonal theme"
            )
        }
        seasonalCard.addView(
            BalgramSettingsUi.createSwitchRow(
                context = context,
                title = BalgramLocale.tr("Сезонные иконки", "Seasonal icons"),
                subtitle = currentSeasonalLabel,
                checked = BalgramConfig.isSeasonalIconsSyncEnabled(),
                showDivider = false
            ) { enabled ->
                BalgramConfig.setSeasonalIconsSyncEnabled(enabled)
                BalgramIconPackManager.refreshState(clearCaches = true, notifyUi = true)
                BalgramIconPackManager.applySoftUiReload(context)
                rebuildUi(context)
            }
        )
        BalgramSettingsUi.addCardWithEdges(container, seasonalCard)

        // 5. Custom pack import / template export
        container.addView(
            BalgramSettingsUi.createSectionHeader(
                context,
                BalgramLocale.tr("Свой набор", "Custom pack"),
                topDp = 16f
            )
        )
        val customActionsCard = BalgramSettingsUi.createCard(context)
        customActionsCard.addView(
            BalgramSettingsUi.createNavRow(
                context = context,
                title = BalgramLocale.tr("Загрузить пак (.zip / .bicons)", "Import pack (.zip / .bicons)"),
                subtitle = BalgramLocale.tr(
                    "Импорт архива с manifest.json и PNG/WebP иконками",
                    "Import archive with manifest.json and PNG/WebP icons"
                ),
                iconRes = R.drawable.msg_download,
                iconTint = accent,
                showDivider = true
            ) { launchImportPicker() }
        )
        customActionsCard.addView(
            BalgramSettingsUi.createNavRow(
                context = context,
                title = BalgramLocale.tr("Скачать шаблон пака (.zip)", "Export pack template (.zip)"),
                subtitle = BalgramLocale.tr(
                    "Готовый архив с таблицей всех ${BalgramIconPackManager.getCoveredSlotCount()} слотов и PNG 96×96",
                    "Ready archive with all ${BalgramIconPackManager.getCoveredSlotCount()} slots and 96×96 PNGs"
                ),
                iconRes = R.drawable.msg_shareout,
                iconTint = accent,
                showDivider = false
            ) { launchTemplateExport() }
        )
        BalgramSettingsUi.addCardWithEdges(container, customActionsCard)

        // Footnote showing global slot coverage
        val note = TextView(context).apply {
            text = BalgramLocale.trFmt(
                "Глобально покрыто %d слотов (%d ресурсов Telegram). Незаполненные слоты берут стандартную иконку.",
                "%d canonical slots (%d Telegram resources) covered globally. Uncovered slots fall back cleanly.",
                BalgramIconPackManager.getCoveredSlotCount(),
                BalgramIconPackManager.getCoveredResourceIdCount()
            )
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12.2f)
            setTextColor(BalgramSettingsUi.textSecondary())
            setPadding(
                BalgramSettingsUi.sideMarginPx() + AndroidUtilities.dp(16f),
                AndroidUtilities.dp(10f),
                BalgramSettingsUi.sideMarginPx() + AndroidUtilities.dp(16f),
                AndroidUtilities.dp(4f)
            )
            setLineSpacing(AndroidUtilities.dpf2(2f), 1f)
        }
        container.addView(note)
    }

    private fun createLivePreviewCard(
        context: Context,
        activeId: String,
        seasonalTheme: SeasonalThemeManager.SeasonalTheme,
        accent: Int
    ): LinearLayout {
        val isDark = BalgramSettingsUi.isDark()
        val card = BalgramSettingsUi.createSurfaceCard(context, 14f, 12f)

        val headerRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val activeTitle = BuiltInPack.fromId(activeId)?.title
            ?: BalgramIconPackManager.getCustomPacks().firstOrNull { it.id == activeId }?.name
            ?: BuiltInPack.TELEGRAM.title
        headerRow.addView(TextView(context).apply {
            text = BalgramLocale.trFmt("Предпросмотр: %s", "Preview: %s", activeTitle)
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13.5f)
            typeface = AndroidUtilities.bold()
            setTextColor(BalgramSettingsUi.textPrimary())
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        if (seasonalTheme != SeasonalThemeManager.SeasonalTheme.NONE) {
            val pill = BalgramSettingsUi.createTag(
                context = context,
                text = seasonalTheme.displayTitle,
                bgColor = PureThemePalette.withAlpha(accent, if (isDark) 0x2E else 0x18),
                textColor = accent
            )
            headerRow.addView(pill, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { leftMargin = AndroidUtilities.dp(8f) })
        }
        card.addView(headerRow, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0f, 0f, 0f, 10f))

        val pillBgColor = PureThemePalette.withAlpha(accent, if (isDark) 0x20 else 0x12)
        val tintFilter = PorterDuffColorFilter(accent, PorterDuff.Mode.SRC_IN)
        val rows = PREVIEW_SLOTS.chunked(5)
        rows.forEachIndexed { rowIdx, items ->
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                weightSum = 5f
            }
            items.forEach { (slotName, labels) ->
                val cell = LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER_HORIZONTAL
                    setPadding(AndroidUtilities.dp(2f), AndroidUtilities.dp(4f), AndroidUtilities.dp(2f), AndroidUtilities.dp(4f))
                }
                val iconWrap = FrameLayout(context).apply {
                    background = PureDrawableFactory.createRoundedRect(pillBgColor, 12f)
                }
                val iv = ImageView(context).apply {
                    scaleType = ImageView.ScaleType.CENTER_INSIDE
                    val d = BalgramIconPackManager.loadSlotPreviewDrawable(
                        context = context,
                        packId = activeId,
                        slotName = slotName,
                        includeSeasonal = true
                    )
                    if (d != null) {
                        d.colorFilter = tintFilter
                        setImageDrawable(d)
                    }
                }
                iconWrap.addView(iv, FrameLayout.LayoutParams(AndroidUtilities.dp(22f), AndroidUtilities.dp(22f), Gravity.CENTER))
                cell.addView(iconWrap, LinearLayout.LayoutParams(AndroidUtilities.dp(40f), AndroidUtilities.dp(40f)))

                val label = TextView(context).apply {
                    text = BalgramLocale.tr(labels.first, labels.second)
                    setTextSize(TypedValue.COMPLEX_UNIT_DIP, 10.2f)
                    setTextColor(BalgramSettingsUi.textSecondary())
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                    gravity = Gravity.CENTER
                }
                cell.addView(label, LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = AndroidUtilities.dp(4f) })

                row.addView(cell, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            }
            card.addView(row, LayoutHelper.createLinear(
                LayoutHelper.MATCH_PARENT,
                LayoutHelper.WRAP_CONTENT,
                0f,
                if (rowIdx > 0) 6f else 0f,
                0f,
                0f
            ))
        }
        return card
    }

    private fun createPackRow(
        context: Context,
        packId: String,
        title: String,
        subtitle: String,
        selected: Boolean,
        accent: Int,
        showDivider: Boolean,
        onDelete: (() -> Unit)?,
        onClick: () -> Unit
    ): LinearLayout {
        val isDark = BalgramSettingsUi.isDark()
        val wrapper = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = BalgramSettingsUi.createRowRipple()
            isClickable = true
            isFocusable = true
            setOnClickListener {
                it.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                onClick()
            }
        }
        BalgramSettingsUi.markSegmentRow(wrapper)
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(
                AndroidUtilities.dp(14f),
                AndroidUtilities.dp(10f),
                AndroidUtilities.dp(12f),
                AndroidUtilities.dp(10f)
            )
            minimumHeight = AndroidUtilities.dp(60f)
        }

        val radio = RadioButton(context).apply {
            setSize(AndroidUtilities.dp(19f))
            setColor(Theme.getColor(Theme.key_radioBackground), accent)
            setChecked(selected, false)
            isClickable = false
            isFocusable = false
        }
        row.addView(radio, LinearLayout.LayoutParams(AndroidUtilities.dp(22f), AndroidUtilities.dp(22f)).apply {
            rightMargin = AndroidUtilities.dp(12f)
        })

        val textCol = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }
        textCol.addView(TextView(context).apply {
            text = title
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15.2f)
            typeface = if (selected) AndroidUtilities.bold() else null
            setTextColor(BalgramSettingsUi.textPrimary())
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        })
        textCol.addView(TextView(context).apply {
            text = subtitle
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12.0f)
            setTextColor(BalgramSettingsUi.textSecondary())
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = AndroidUtilities.dp(1f) })
        row.addView(textCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        // Mini-preview strip of 4 icons
        val miniBg = PureThemePalette.withAlpha(
            if (selected) accent else BalgramSettingsUi.textPrimary(),
            if (selected) (if (isDark) 0x26 else 0x14) else (if (isDark) 0x12 else 0x0A)
        )
        val miniStrip = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = PureDrawableFactory.createRoundedRect(miniBg, 9f)
            setPadding(AndroidUtilities.dp(5f), AndroidUtilities.dp(5f), AndroidUtilities.dp(5f), AndroidUtilities.dp(5f))
        }
        val miniColor = if (selected) accent else BalgramSettingsUi.textSecondary()
        val miniFilter = PorterDuffColorFilter(miniColor, PorterDuff.Mode.SRC_IN)
        ROW_MINI_SLOTS.forEachIndexed { i, slotName ->
            val iv = ImageView(context).apply {
                scaleType = ImageView.ScaleType.CENTER_INSIDE
                val d = BalgramIconPackManager.loadSlotPreviewDrawable(
                    context = context,
                    packId = packId,
                    slotName = slotName,
                    includeSeasonal = false
                )
                if (d != null) {
                    d.colorFilter = miniFilter
                    setImageDrawable(d)
                }
            }
            miniStrip.addView(iv, LinearLayout.LayoutParams(AndroidUtilities.dp(16f), AndroidUtilities.dp(16f)).apply {
                if (i > 0) leftMargin = AndroidUtilities.dp(4f)
            })
        }
        row.addView(miniStrip, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { leftMargin = AndroidUtilities.dp(8f) })

        if (onDelete != null) {
            val delBtn = FrameLayout(context).apply {
                background = PureDrawableFactory.createCircle(
                    PureThemePalette.withAlpha(BalgramSettingsUi.dangerColor(), if (isDark) 0x24 else 0x14)
                )
                isClickable = true
                isFocusable = true
                setOnClickListener { onDelete() }
            }
            val delIv = ImageView(context).apply {
                setImageResource(R.drawable.msg_delete)
                scaleType = ImageView.ScaleType.CENTER_INSIDE
                setColorFilter(BalgramSettingsUi.dangerColor())
            }
            delBtn.addView(delIv, FrameLayout.LayoutParams(AndroidUtilities.dp(16f), AndroidUtilities.dp(16f), Gravity.CENTER))
            row.addView(delBtn, LinearLayout.LayoutParams(AndroidUtilities.dp(30f), AndroidUtilities.dp(30f)).apply {
                leftMargin = AndroidUtilities.dp(8f)
            })
        }

        wrapper.addView(row, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT))
        if (showDivider) {
            wrapper.addView(BalgramSettingsUi.createDivider(context, 48f))
        }
        return wrapper
    }

    private fun confirmDeletePack(context: Context, pack: CustomPackInfo) {
        AlertDialog.Builder(context, resourceProvider)
            .setTitle(BalgramLocale.tr("Удалить набор?", "Delete pack?"))
            .setMessage(
                BalgramLocale.trFmt(
                    "Набор «%s» будет удалён с устройства.",
                    "Pack “%s” will be removed from this device.",
                    pack.name
                )
            )
            .setNegativeButton(BalgramLocale.tr("Отмена", "Cancel"), null)
            .setPositiveButton(BalgramLocale.tr("Удалить", "Delete")) { _, _ ->
                if (BalgramIconPackManager.deleteCustomPack(context, pack.id)) {
                    showToast(
                        context,
                        BalgramLocale.trFmt("Набор «%s» удалён", "Pack “%s” deleted", pack.name)
                    )
                    rebuildUi(context)
                }
            }
            .show()
    }

    private fun launchImportPicker() {
        val ctx = parentActivity ?: return
        if (isBusy) return
        try {
            val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "*/*"
                putExtra(
                    Intent.EXTRA_MIME_TYPES,
                    arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream", "*/*")
                )
            }
            startActivityForResult(intent, REQ_IMPORT_PACK)
        } catch (_: Throwable) {
            showToast(ctx, BalgramLocale.tr("Не удалось открыть проводник файлов", "Failed to open file picker"))
        }
    }

    private fun launchTemplateExport() {
        val ctx = parentActivity ?: return
        if (isBusy) return
        try {
            val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "application/zip"
                putExtra(Intent.EXTRA_TITLE, BalgramIconPackManager.TEMPLATE_FILENAME)
            }
            startActivityForResult(intent, REQ_EXPORT_TEMPLATE)
        } catch (_: Throwable) {
            showToast(ctx, BalgramLocale.tr("Не удалось открыть выбор сохранения", "Failed to open save dialog"))
        }
    }

    override fun onActivityResultFragment(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResultFragment(requestCode, resultCode, data)
        if (resultCode != Activity.RESULT_OK) return
        val uri = data?.data ?: return
        val ctx = parentActivity ?: return

        when (requestCode) {
            REQ_IMPORT_PACK -> {
                isBusy = true
                showToast(ctx, BalgramLocale.tr("Импорт набора иконок…", "Importing icon pack…"))
                BalgramIconPackManager.importPackAsync(ctx, uri) { res ->
                    isBusy = false
                    if (res.ok && res.pack != null) {
                        showToast(
                            ctx,
                            BalgramLocale.trFmt(
                                "Импортирован «%s» (%d ик.)",
                                "Imported “%s” (%d icons)",
                                res.pack.name,
                                res.pack.iconCount
                            ),
                            Toast.LENGTH_LONG
                        )
                        rebuildUi(ctx)
                    } else {
                        showToast(
                            ctx,
                            res.error.ifBlank { BalgramLocale.tr("Ошибка импорта", "Import error") },
                            Toast.LENGTH_LONG
                        )
                    }
                }
            }
            REQ_EXPORT_TEMPLATE -> {
                isBusy = true
                showToast(ctx, BalgramLocale.tr("Создание шаблона .zip…", "Generating template .zip…"))
                BalgramIconPackManager.exportTemplateAsync(ctx, uri) { ok, err ->
                    isBusy = false
                    if (ok) {
                        showToast(
                            ctx,
                            BalgramLocale.tr("Шаблон сохранён", "Template exported"),
                            Toast.LENGTH_LONG
                        )
                    } else {
                        showToast(
                            ctx,
                            err.ifBlank { BalgramLocale.tr("Ошибка экспорта", "Export error") },
                            Toast.LENGTH_LONG
                        )
                    }
                }
            }
        }
    }
}
