/*
 * SPDX-FileCopyrightText: PixelOS
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.settings.fuelgauge;

import android.content.Context;
import android.os.BatteryStatsManager;
import android.os.BatterySummaryStats;
import android.text.format.DateUtils;
import android.util.Log;

import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.preference.Preference;
import androidx.preference.PreferenceScreen;

import com.android.settings.R;
import com.android.settings.Utils;
import com.android.settings.core.BasePreferenceController;
import com.android.settingslib.core.lifecycle.LifecycleObserver;
import com.android.settingslib.core.lifecycle.events.OnStart;
import com.android.settingslib.utils.StringUtil;
import com.android.settingslib.utils.ThreadUtils;

import java.text.NumberFormat;

/**
 * Shows how fast the battery drains with the screen on and off.
 *
 * Only reads totals that battery stats keeps anyway, once each time the page is opened.
 */
public class BatteryDrainPreferenceController extends BasePreferenceController
        implements LifecycleObserver, OnStart {
    private static final String TAG = "BatteryDrainPrefCtrl";

    private static final String KEY_ACTIVE_DRAIN = "battery_active_drain";
    private static final String KEY_IDLE_DRAIN = "battery_idle_drain";
    private static final String KEY_DEEP_SLEEP = "battery_deep_sleep";

    /** Shorter periods give rates that are mostly noise. */
    private static final long MIN_DURATION_MS = 10 * DateUtils.MINUTE_IN_MILLIS;

    @Nullable private Preference mCategory;
    @Nullable private Preference mActiveDrain;
    @Nullable private Preference mIdleDrain;
    @Nullable private Preference mDeepSleep;

    public BatteryDrainPreferenceController(Context context, String key) {
        super(context, key);
    }

    @Override
    public int getAvailabilityStatus() {
        return Utils.isBatteryPresent(mContext) ? AVAILABLE : UNSUPPORTED_ON_DEVICE;
    }

    @Override
    public void displayPreference(PreferenceScreen screen) {
        super.displayPreference(screen);
        mCategory = screen.findPreference(getPreferenceKey());
        mActiveDrain = screen.findPreference(KEY_ACTIVE_DRAIN);
        mIdleDrain = screen.findPreference(KEY_IDLE_DRAIN);
        mDeepSleep = screen.findPreference(KEY_DEEP_SLEEP);
    }

    @Override
    public void onStart() {
        if (!isAvailable()) {
            return;
        }
        ThreadUtils.postOnBackgroundThread(() -> {
            try {
                final BatterySummaryStats stats = mContext.getSystemService(
                        BatteryStatsManager.class).getBatterySummaryStats();
                ThreadUtils.postOnMainThread(() -> update(stats));
            } catch (RuntimeException e) {
                Log.w(TAG, "Failed to get the battery drain", e);
            }
        });
    }

    private void update(BatterySummaryStats stats) {
        if (mCategory == null || mActiveDrain == null || mIdleDrain == null
                || mDeepSleep == null) {
            return;
        }
        mCategory.setTitle(mContext.getString(R.string.battery_drain_since,
                DateUtils.formatDateTime(mContext, stats.startTimeMs,
                        DateUtils.FORMAT_SHOW_TIME | DateUtils.FORMAT_SHOW_WEEKDAY
                                | DateUtils.FORMAT_ABBREV_WEEKDAY)));
        final double capacityMah = stats.learnedBatteryCapacityUah > 0
                ? stats.learnedBatteryCapacityUah / 1000.0 : stats.estimatedBatteryCapacityMah;
        mActiveDrain.setSummary(
                getDrainText(stats.screenOnDischargeMah, stats.screenOnTimeMs, capacityMah));
        mIdleDrain.setSummary(
                getDrainText(stats.screenOffDischargeMah, stats.screenOffTimeMs, capacityMah));
        mDeepSleep.setSummary(stats.screenOffTimeMs < MIN_DURATION_MS
                ? mContext.getString(R.string.battery_drain_no_data)
                : mContext.getString(R.string.battery_deep_sleep_summary,
                        NumberFormat.getPercentInstance().format(getDeepSleepFraction(
                                stats.screenOffAwakeTimeMs, stats.screenOffTimeMs))));
    }

    private CharSequence getDrainText(long usedMah, long durationMs, double capacityMah) {
        final double averageMa = getAverageMa(usedMah, durationMs);
        if (averageMa <= 0 || capacityMah <= 0) {
            return mContext.getString(R.string.battery_drain_no_data);
        }
        final NumberFormat percent = NumberFormat.getPercentInstance();
        percent.setMaximumFractionDigits(1);
        return mContext.getString(R.string.battery_drain_summary,
                percent.format(averageMa / capacityMah), Math.round(averageMa), usedMah,
                StringUtil.formatElapsedTime(mContext, durationMs, false, false));
    }

    /** Returns the average current in mA, or 0 if there isn't enough data for it. */
    @VisibleForTesting
    static double getAverageMa(long usedMah, long durationMs) {
        if (durationMs < MIN_DURATION_MS || usedMah <= 0) {
            return 0;
        }
        return (double) usedMah * DateUtils.HOUR_IN_MILLIS / durationMs;
    }

    @VisibleForTesting
    static double getDeepSleepFraction(long awakeMs, long screenOffMs) {
        return Math.max(0, 1 - (double) awakeMs / screenOffMs);
    }
}
