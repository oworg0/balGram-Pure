package com.balgram.pure.ui

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.balgram.pure.badges.BalgramBadgeManager
import com.balgram.pure.i18n.BalgramLocale
import com.balgram.pure.relay.BalgramRelayConfig
import com.balgram.pure.relay.DeviceSecureStorage
import com.balgram.pure.relay.DonorAuthManager
import com.balgram.pure.ui.common.BalgramSettingsUi
import com.balgram.pure.ui.theme.PureDrawableFactory
import com.balgram.pure.ui.theme.PureThemePalette
import org.json.JSONArray
import org.json.JSONObject
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.R
import org.telegram.ui.ActionBar.ActionBar
import org.telegram.ui.ActionBar.BaseFragment
import org.telegram.ui.Components.LayoutHelper
import java.util.concurrent.Executors

/**
 * Priority feature voting screen backed by balgram-relay:
 * - GET /api/votes (public results visible to everyone, no user_token required)
 * - POST /api/donor/polls/vote (voting & changing vote strictly for gold/diamond/emerald/developer)
 */
class FeatureVotingActivity : BaseFragment(), DonorAuthManager.Listener {

    private data class PollOption(
        val id: String,
        val label: String,
        val votes: Int
    )

    private data class PollItem(
        val id: String,
        val title: String,
        val description: String,
        val closed: Boolean,
        val myVoteId: String,
        val options: List<PollOption>
    ) {
        val totalVotes: Int get() = options.sumOf { it.votes }
    }

    private var rootScroll: ScrollView? = null
    private var contentLayout: LinearLayout? = null
    private val executor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "balgram-polls").apply { isDaemon = true }
    }

    private var loading = false
    private var votingPollId: String? = null
    private var errorText: String = ""
    private var polls: List<PollItem> = emptyList()

    override fun onFragmentCreate(): Boolean {
        DonorAuthManager.addListener(this)
        return super.onFragmentCreate()
    }

    override fun onFragmentDestroy() {
        DonorAuthManager.removeListener(this)
        executor.shutdownNow()
        super.onFragmentDestroy()
    }

    override fun onDonorAuthChanged() {
        loadPolls()
    }

    override fun createView(context: Context): View {
        actionBar.setBackButtonImage(R.drawable.ic_ab_back)
        actionBar.setAllowOverlayTitle(true)
        actionBar.setTitle(BalgramLocale.tr("Голосование за фичи", "Feature Voting"))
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
        loadPolls()
        return scroll
    }

    private fun loadPolls() {
        if (loading) return
        loading = true
        errorText = ""
        parentActivity?.let { rebuildUi(it) }
        val token = DonorAuthManager.getToken(parentActivity)
        val deviceId = parentActivity?.let { DeviceSecureStorage.getOrCreateDeviceId(it) }.orEmpty()
        val headers = if (deviceId.isNotEmpty()) mapOf("X-Device-Id" to deviceId) else emptyMap()
        executor.execute {
            val resp = BalgramRelayConfig.get(
                "/api/votes",
                bearerToken = token.ifEmpty { null },
                extraHeaders = headers
            )
            val parsed = if (resp.ok) parsePolls(resp.json, resp.body) else emptyList()
            AndroidUtilities.runOnUIThread {
                loading = false
                if (resp.ok) {
                    polls = parsed
                    errorText = ""
                } else {
                    errorText = resp.error
                }
                parentActivity?.let { rebuildUi(it) }
            }
        }
    }

    private fun castVote(poll: PollItem, option: PollOption) {
        val ctx = parentActivity ?: return
        if (poll.closed) return
        if (!BalgramBadgeManager.isCurrentUserDonorOrDev()) {
            Toast.makeText(
                ctx,
                BalgramLocale.tr(
                    "Голосование доступно для Золото, Алмаз, Изумруд и Разработчика",
                    "Voting is available for Gold, Diamond, Emerald, and Developer"
                ),
                Toast.LENGTH_LONG
            ).show()
            return
        }
        val token = DonorAuthManager.getToken(ctx)
        if (!DonorAuthManager.isLinked(ctx) || token.isEmpty()) {
            DonorAuthManager.startLinking(ctx, afterLinked = { castVote(poll, option) })
            return
        }
        if (votingPollId != null) return
        votingPollId = poll.id
        rebuildUi(ctx)
        val deviceId = DeviceSecureStorage.getOrCreateDeviceId(ctx)
        executor.execute {
            val payload = JSONObject().apply {
                put("poll_id", poll.id)
                put("option_id", option.id)
                put("device_id", deviceId)
            }
            val resp = BalgramRelayConfig.post(
                "/api/donor/polls/vote",
                payload,
                bearerToken = token,
                extraHeaders = mapOf("X-Device-Id" to deviceId)
            )
            AndroidUtilities.runOnUIThread {
                votingPollId = null
                val act = parentActivity ?: return@runOnUIThread
                if (resp.ok) {
                    Toast.makeText(
                        act,
                        BalgramLocale.tr("Ваш голос учтён", "Your vote has been counted"),
                        Toast.LENGTH_SHORT
                    ).show()
                    loadPolls()
                } else {
                    if (resp.httpCode == 401) {
                        DonorAuthManager.unlink(act)
                    }
                    Toast.makeText(
                        act,
                        BalgramLocale.trFmt("Ошибка голосования: %s", "Vote error: %s", resp.error),
                        Toast.LENGTH_LONG
                    ).show()
                    rebuildUi(act)
                }
            }
        }
    }

    private fun parsePolls(json: JSONObject?, rawBody: String): List<PollItem> {
        val arr: JSONArray = when {
            json?.optJSONArray("polls") != null -> json.optJSONArray("polls")!!
            rawBody.trimStart().startsWith("[") -> try { JSONArray(rawBody) } catch (_: Throwable) { JSONArray() }
            else -> JSONArray()
        }
        val out = ArrayList<PollItem>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val id = o.optString("id", "").ifBlank { continue }
            val optsArr = o.optJSONArray("options") ?: JSONArray()
            val opts = ArrayList<PollOption>()
            for (j in 0 until optsArr.length()) {
                val op = optsArr.optJSONObject(j) ?: continue
                opts.add(
                    PollOption(
                        id = op.optString("id", j.toString()),
                        label = op.optString("label", op.optString("text", "")),
                        votes = op.optInt("votes", 0).coerceAtLeast(0)
                    )
                )
            }
            out.add(
                PollItem(
                    id = id,
                    title = o.optString("title", ""),
                    description = o.optString("description", ""),
                    closed = o.optBoolean("closed", false) || o.optString("status") == "closed",
                    myVoteId = o.optString("my_vote", o.optString("user_vote", "")),
                    options = opts
                )
            )
        }
        return out
    }

    private fun rebuildUi(context: Context) {
        val container = contentLayout ?: return
        container.removeAllViews()
        actionBar.setTitle(BalgramLocale.tr("Голосование за фичи", "Feature Voting"))
        BalgramSettingsUi.refreshScaffold(rootScroll, actionBar)

        val accent = BalgramSettingsUi.accentColor()
        val textPrimary = BalgramSettingsUi.textPrimary()
        val textSecondary = BalgramSettingsUi.textSecondary()
        val isDark = BalgramSettingsUi.isDark()
        val canVote = BalgramBadgeManager.isCurrentUserDonorOrDev()
        val m = BalgramSettingsUi.sideMarginPx()

        // Intro status card
        val infoCard = BalgramSettingsUi.createCard(context).apply {
            setPadding(AndroidUtilities.dp(16f), AndroidUtilities.dp(14f), AndroidUtilities.dp(16f), AndroidUtilities.dp(14f))
        }
        infoCard.addView(TextView(context).apply {
            text = BalgramLocale.tr("Приоритетное голосование", "Priority Voting")
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 17f)
            typeface = AndroidUtilities.bold()
            setTextColor(textPrimary)
        })
        infoCard.addView(TextView(context).apply {
            text = if (canVote) {
                BalgramLocale.tr(
                    "Вы можете голосовать и менять голос в открытых опросах. Результаты видны всем.",
                    "You can vote and change your vote in open polls. Results are visible to everyone."
                )
            } else {
                BalgramLocale.tr(
                    "Актуальные результаты голосования за следующие функции balGram Pure.",
                    "Live voting results for upcoming balGram Pure features."
                )
            }
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13.5f)
            setTextColor(textSecondary)
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = AndroidUtilities.dp(4f)
        })
        BalgramSettingsUi.addCardWithEdges(container, infoCard, topDp = 8f, bottomDp = 6f)

        if (loading && polls.isEmpty()) {
            val loadCard = BalgramSettingsUi.createCard(context).apply {
                setPadding(AndroidUtilities.dp(16f), AndroidUtilities.dp(22f), AndroidUtilities.dp(16f), AndroidUtilities.dp(22f))
                gravity = Gravity.CENTER
            }
            loadCard.addView(TextView(context).apply {
                text = BalgramLocale.tr("Загрузка опросов…", "Loading polls…")
                setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14.5f)
                setTextColor(textSecondary)
                gravity = Gravity.CENTER
            })
            BalgramSettingsUi.addCardWithEdges(container, loadCard, topDp = 6f)
            return
        }

        if (errorText.isNotEmpty() && polls.isEmpty()) {
            val errCard = BalgramSettingsUi.createCard(context).apply {
                setPadding(AndroidUtilities.dp(16f), AndroidUtilities.dp(18f), AndroidUtilities.dp(16f), AndroidUtilities.dp(18f))
            }
            errCard.addView(TextView(context).apply {
                text = BalgramLocale.tr("Не удалось загрузить опросы", "Failed to load polls")
                setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15.5f)
                typeface = AndroidUtilities.bold()
                setTextColor(BalgramSettingsUi.dangerColor())
            })
            errCard.addView(TextView(context).apply {
                text = errorText
                setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13f)
                setTextColor(textSecondary)
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = AndroidUtilities.dp(4f)
            })
            errCard.addView(
                BalgramSettingsUi.createPrimaryButton(
                    context,
                    BalgramLocale.tr("Повторить", "Retry"),
                    accent,
                    BalgramSettingsUi.onAccentColor(accent)
                ) { loadPolls() },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    topMargin = AndroidUtilities.dp(12f)
                }
            )
            BalgramSettingsUi.addCardWithEdges(container, errCard, topDp = 6f)
            return
        }

        if (polls.isEmpty()) {
            val emptyCard = BalgramSettingsUi.createCard(context).apply {
                setPadding(AndroidUtilities.dp(18f), AndroidUtilities.dp(22f), AndroidUtilities.dp(18f), AndroidUtilities.dp(22f))
                gravity = Gravity.CENTER
            }
            emptyCard.addView(TextView(context).apply {
                text = BalgramLocale.tr("Активных опросов пока нет", "No active polls right now")
                setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15f)
                setTextColor(textSecondary)
                gravity = Gravity.CENTER
            })
            BalgramSettingsUi.addCardWithEdges(container, emptyCard, topDp = 6f)
            return
        }

        polls.forEach { poll ->
            val card = BalgramSettingsUi.createCard(context).apply {
                setPadding(AndroidUtilities.dp(16f), AndroidUtilities.dp(15f), AndroidUtilities.dp(16f), AndroidUtilities.dp(14f))
            }
            val headerRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            headerRow.addView(TextView(context).apply {
                text = poll.title
                setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16f)
                typeface = AndroidUtilities.bold()
                setTextColor(textPrimary)
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            if (poll.closed) {
                headerRow.addView(
                    BalgramSettingsUi.createTag(
                        context,
                        BalgramLocale.tr("Завершён", "Closed"),
                        PureThemePalette.withAlpha(textSecondary, 0x22),
                        textSecondary
                    )
                )
            } else if (poll.myVoteId.isNotEmpty()) {
                headerRow.addView(
                    BalgramSettingsUi.createTag(
                        context,
                        BalgramLocale.tr("Ваш голос учтён", "Vote counted"),
                        PureThemePalette.withAlpha(accent, if (isDark) 0x2C else 0x1A),
                        accent
                    )
                )
            }
            card.addView(headerRow)

            if (poll.description.isNotBlank()) {
                card.addView(TextView(context).apply {
                    text = poll.description
                    setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13f)
                    setTextColor(textSecondary)
                }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    topMargin = AndroidUtilities.dp(4f)
                })
            }

            val total = poll.totalVotes.coerceAtLeast(1)
            val optsWrap = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
            poll.options.forEach { opt ->
                val pct = ((opt.votes * 100f) / total).toInt().coerceIn(0, 100)
                val isSelected = poll.myVoteId == opt.id
                val trackColor = PureThemePalette.withAlpha(textPrimary, if (isDark) 0x14 else 0x0C)
                val fillColor = if (isSelected) accent else PureThemePalette.withAlpha(accent, if (isDark) 0x70 else 0x55)

                val interactive = canVote && !poll.closed
                val optBox = LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(AndroidUtilities.dp(12f), AndroidUtilities.dp(10f), AndroidUtilities.dp(12f), AndroidUtilities.dp(10f))
                    background = GradientDrawable().apply {
                        cornerRadius = AndroidUtilities.dp(11f).toFloat()
                        setColor(if (isSelected) PureThemePalette.withAlpha(accent, if (isDark) 0x24 else 0x12) else trackColor)
                    }
                    isClickable = interactive
                    isFocusable = interactive
                    if (interactive) {
                        setOnClickListener { castVote(poll, opt) }
                    }
                }

                val topLine = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                topLine.addView(TextView(context).apply {
                    text = (if (isSelected) "✓ " else "") + opt.label
                    setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14f)
                    typeface = if (isSelected) AndroidUtilities.bold() else android.graphics.Typeface.DEFAULT
                    setTextColor(textPrimary)
                }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                topLine.addView(TextView(context).apply {
                    text = "${opt.votes} · $pct%"
                    setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12.5f)
                    typeface = AndroidUtilities.bold()
                    setTextColor(if (isSelected) accent else textSecondary)
                }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    leftMargin = AndroidUtilities.dp(8f)
                })
                optBox.addView(topLine)

                // Progress bar
                val barTrack = FrameLayout(context).apply {
                    background = PureDrawableFactory.createRoundedRect(PureThemePalette.withAlpha(textPrimary, if (isDark) 0x18 else 0x12), 4f)
                }
                val barFill = View(context).apply {
                    background = PureDrawableFactory.createRoundedRect(fillColor, 4f)
                }
                barTrack.addView(barFill, FrameLayout.LayoutParams(0, LayoutHelper.MATCH_PARENT))
                barTrack.post {
                    val w = barTrack.width
                    if (w > 0) {
                        val lp = barFill.layoutParams
                        lp.width = ((w * pct) / 100f).toInt().coerceAtLeast(if (opt.votes > 0) AndroidUtilities.dp(6f) else 0)
                        barFill.layoutParams = lp
                    }
                }
                optBox.addView(barTrack, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, AndroidUtilities.dp(6f)).apply {
                    topMargin = AndroidUtilities.dp(7f)
                })

                optsWrap.addView(optBox, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    topMargin = AndroidUtilities.dp(8f)
                })
            }
            card.addView(optsWrap, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = AndroidUtilities.dp(4f)
            })

            card.addView(TextView(context).apply {
                text = BalgramLocale.trFmt("Всего голосов: %d", "Total votes: %d", poll.totalVotes)
                setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12f)
                setTextColor(textSecondary)
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = AndroidUtilities.dp(10f)
            })

            BalgramSettingsUi.addCardWithEdges(container, card, topDp = 6f, bottomDp = 4f)
        }

        container.addView(
            BalgramSettingsUi.createSecondaryButton(
                context,
                BalgramLocale.tr("Обновить опросы", "Refresh polls"),
                accent
            ) { loadPolls() },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                setMargins(m, AndroidUtilities.dp(10f), m, AndroidUtilities.dp(8f))
            }
        )
    }
}
