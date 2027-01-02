package com.balgram.pure.core

import android.content.Context
import com.balgram.pure.about.BalgramUpdateChecker
import com.balgram.pure.analytics.BalgramAnalyticsManager
import com.balgram.pure.badges.BalgramBadgeManager
import com.balgram.pure.data.ayu.AyuGhostManager
import com.balgram.pure.data.gid.GidScamBaseManager
import com.balgram.pure.relay.BalgramBanManager
import com.balgram.pure.seasonal.SeasonalThemeManager
import com.balgram.pure.ui.BalgramBanOverlayController

/**
 * Centralized single-line lifecycle hook targets invoked from upstream `org.telegram.*` activities.
 */
object BalgramLifecycleHooks {

    @JvmStatic
    fun onActivityResumed(context: Context, currentAccount: Int) {
        GidScamBaseManager.scheduleAutoUpdateOnLaunch()
        BalgramBadgeManager.scheduleAutoRefreshOnLaunch()
        BalgramAnalyticsManager.scheduleAndCheckDailyStats(context, BalgramAnalyticsManager.SOURCE_RESUME)
        BalgramUpdateChecker.checkOnLaunchIfNeeded(context)
        SeasonalThemeManager.onAppResumed()
        BalgramBanManager.checkCurrentAccountAsync(context, false)
        BalgramBanOverlayController.refresh()
        AyuGhostManager.onResume(currentAccount)
    }
}
