/*
 * Copyright (C) 2023 The LineageOS Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.android.settings.lineage.health;

import static com.android.internal.lineage.health.HealthInterface.MODE_AUTO;
import static com.android.internal.lineage.health.HealthInterface.MODE_LIMIT;
import static com.android.internal.lineage.health.HealthInterface.MODE_MANUAL;

import android.app.ActionBar;
import android.content.Context;
import android.os.Bundle;
import android.view.Menu;
import android.view.MenuInflater;
import android.view.MenuItem;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.DialogFragment;
import androidx.preference.Preference;
import androidx.preference.PreferenceManager;
import androidx.preference.PreferenceScreen;
import androidx.recyclerview.widget.RecyclerView;
import androidx.recyclerview.widget.SimpleItemAnimator;

import com.android.internal.lineage.health.HealthInterface;
import com.android.settings.R;
import com.android.settings.SettingsPreferenceFragment;
import com.android.settings.Utils;
import com.android.settings.lineage.CustomDialogPreference;
import com.android.settings.search.BaseSearchIndexProvider;
import com.android.settingslib.search.SearchIndexable;
import com.android.settingslib.widget.FooterPreference;
import com.android.settingslib.widget.IllustrationPreference;
import com.android.settingslib.widget.MainSwitchPreference;
import com.android.settingslib.widget.SelectorWithWidgetPreference;

import java.util.ArrayList;
import java.util.List;

/**
 * Charging optimization, in the Pixel layout: an illustration, a main switch, the Adaptive
 * Charging, custom schedule and charge limit options, the schedule times, the limit sliders
 * and a footer.
 */
@SearchIndexable
public class ChargingControlSettings extends SettingsPreferenceFragment implements
        Preference.OnPreferenceChangeListener, SelectorWithWidgetPreference.OnClickListener {
    private static final String TAG = ChargingControlSettings.class.getSimpleName();

    private static final String CHARGING_CONTROL_PREF = "charging_control";
    private static final String CHARGING_CONTROL_ILLUSTRATION_PREF =
            "charging_control_illustration";
    private static final String CHARGING_CONTROL_ENABLED_PREF = "charging_control_enabled";
    private static final String CHARGING_CONTROL_MODES_PREF = "charging_control_modes";
    private static final String CHARGING_CONTROL_MODE_ADAPTIVE_PREF =
            "charging_control_mode_adaptive";
    private static final String CHARGING_CONTROL_MODE_CUSTOM_PREF = "charging_control_mode_custom";
    private static final String CHARGING_CONTROL_START_TIME_PREF = "charging_control_start_time";
    private static final String CHARGING_CONTROL_TARGET_TIME_PREF = "charging_control_target_time";
    private static final String CHARGING_CONTROL_MODE_LIMIT_PREF = "charging_control_mode_limit";
    private static final String CHARGING_CONTROL_LIMIT_PREF = "charging_control_charging_limit";
    private static final String CHARGING_CONTROL_SCHEDULE_LIMIT_CATEGORY_PREF =
            "charging_control_schedule_limit_category";
    private static final String CHARGING_CONTROL_SCHEDULE_LIMIT_PREF =
            "charging_control_schedule_limit";
    private static final String CHARGING_CONTROL_FOOTER_PREF = "charging_control_footer";

    private IllustrationPreference mIllustrationPref;
    private MainSwitchPreference mChargingControlEnabledPref;
    private Preference mModesPref;
    private SelectorWithWidgetPreference mAdaptivePref;
    private SelectorWithWidgetPreference mCustomModePref;
    private StartTimePreference mStartTimePref;
    private TargetTimePreference mTargetTimePref;
    private SelectorWithWidgetPreference mLimitModePref;
    private ChargingLimitPreference mChargingControlLimitPref;
    private Preference mScheduleLimitCategoryPref;
    private ChargingLimitPreference mScheduleLimitPref;
    private FooterPreference mFooterPref;

    private HealthInterface mHealthInterface;
    private boolean mLimitSupported;
    private boolean mScheduleLimitSupported;

    private static final int MENU_RESET = Menu.FIRST;
    private static final long ITEM_ADD_DURATION_MS = 200L;
    private static final long ITEM_REMOVE_DURATION_MS = 150L;
    private static final long ITEM_MOVE_DURATION_MS = 250L;

    @Override
    public void onCreatePreferences(final Bundle savedInstanceState, final String rootKey) {
        super.onCreatePreferences(savedInstanceState, rootKey);

        setAnimationAllowed(true);
        getPreferenceManager().setPreferenceComparisonCallback(
                new PreferenceManager.SimplePreferenceComparisonCallback());

        addPreferencesFromResource(R.xml.charging_control_settings);

        mHealthInterface = HealthInterface.getInstance(requireContext());
        mLimitSupported = mHealthInterface.allowFineGrainedSettings();
        mScheduleLimitSupported = mHealthInterface.isScheduleLimitSupported();

        final PreferenceScreen prefSet = getPreferenceScreen();
        mIllustrationPref = prefSet.findPreference(CHARGING_CONTROL_ILLUSTRATION_PREF);
        mIllustrationPref.setContentDescription(
                R.string.charging_optimization_illustration_description);
        mChargingControlEnabledPref = prefSet.findPreference(CHARGING_CONTROL_ENABLED_PREF);
        mChargingControlEnabledPref.setOnPreferenceChangeListener(this);
        mModesPref = prefSet.findPreference(CHARGING_CONTROL_MODES_PREF);
        mAdaptivePref = prefSet.findPreference(CHARGING_CONTROL_MODE_ADAPTIVE_PREF);
        mAdaptivePref.setOnClickListener(this);
        mCustomModePref = prefSet.findPreference(CHARGING_CONTROL_MODE_CUSTOM_PREF);
        mCustomModePref.setOnClickListener(this);
        mStartTimePref = prefSet.findPreference(CHARGING_CONTROL_START_TIME_PREF);
        mTargetTimePref = prefSet.findPreference(CHARGING_CONTROL_TARGET_TIME_PREF);
        mLimitModePref = prefSet.findPreference(CHARGING_CONTROL_MODE_LIMIT_PREF);
        mLimitModePref.setOnClickListener(this);
        mChargingControlLimitPref = prefSet.findPreference(CHARGING_CONTROL_LIMIT_PREF);
        mChargingControlLimitPref.setOnLimitChangedListener(this::updateLimitText);
        mScheduleLimitCategoryPref =
                prefSet.findPreference(CHARGING_CONTROL_SCHEDULE_LIMIT_CATEGORY_PREF);
        mScheduleLimitPref = prefSet.findPreference(CHARGING_CONTROL_SCHEDULE_LIMIT_PREF);
        mScheduleLimitPref.setValueSummary(R.string.charging_control_schedule_limit_summary);
        mScheduleLimitPref.setOnLimitChangedListener(this::onScheduleLimitChanged);
        mFooterPref = prefSet.findPreference(CHARGING_CONTROL_FOOTER_PREF);

        if (!mLimitSupported && mHealthInterface.getMode() == MODE_LIMIT) {
            mHealthInterface.setMode(MODE_AUTO);
        }

        setHasOptionsMenu(true);
        refreshUi();
    }

    @Override
    public void onViewCreated(@NonNull final View view, @Nullable final Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        final RecyclerView listView = getListView();
        if (listView != null
                && listView.getItemAnimator() instanceof SimpleItemAnimator animator) {
            animator.setSupportsChangeAnimations(false);
            animator.setAddDuration(ITEM_ADD_DURATION_MS);
            animator.setRemoveDuration(ITEM_REMOVE_DURATION_MS);
            animator.setMoveDuration(ITEM_MOVE_DURATION_MS);
        }
    }

    @Override
    public void onActivityCreated(final Bundle savedInstanceState) {
        super.onActivityCreated(savedInstanceState);

        final ActionBar actionBar = getActivity() != null ? getActivity().getActionBar() : null;
        if (actionBar != null) {
            actionBar.setTitle(R.string.charging_control_title);
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        refreshUi();
    }

    @Override
    public int getMetricsCategory() {
        return -1;
    }

    @Override
    public void onDisplayPreferenceDialog(final Preference preference) {
        if (!(preference instanceof CustomDialogPreference)) {
            super.onDisplayPreferenceDialog(preference);
            return;
        }
        final DialogFragment f = CustomDialogPreference.CustomPreferenceDialogFragment
                .newInstance(preference.getKey());
        f.setTargetFragment(this, 0);
        f.show(getFragmentManager(), "dialog_preference");
        onDialogShowing();
    }

    private void refreshUi() {
        final boolean enabled = mHealthInterface.getEnabled();
        final int mode = mHealthInterface.getMode();
        final boolean manualMode = mode == MODE_MANUAL;
        final boolean limitMode = mLimitSupported && mode == MODE_LIMIT;
        final boolean scheduleMode = mode == MODE_AUTO || manualMode;
        final int limit = mHealthInterface.getLimit();

        mChargingControlEnabledPref.setChecked(enabled);
        mModesPref.setVisible(enabled);
        mAdaptivePref.setChecked(mode == MODE_AUTO);
        mCustomModePref.setChecked(manualMode);
        mStartTimePref.setVisible(manualMode);
        mStartTimePref.setValue(mStartTimePref.getTimeSetting());
        mTargetTimePref.setVisible(manualMode);
        mTargetTimePref.setValue(mTargetTimePref.getTimeSetting());
        mLimitModePref.setVisible(mLimitSupported);
        mLimitModePref.setChecked(limitMode);
        mChargingControlLimitPref.setVisible(limitMode);
        mChargingControlLimitPref.setValue(limit);
        mScheduleLimitCategoryPref.setVisible(enabled && scheduleMode && mScheduleLimitSupported);
        mScheduleLimitPref.setValue(limit);
        updateLimitText(limit);

        final CharSequence footer;
        final int animation;
        if (!enabled) {
            footer = getText(R.string.charging_optimization_footer_off);
            animation = R.raw.charging_optimization_off;
        } else if (limitMode) {
            footer = getText(R.string.charging_optimization_footer_limit);
            animation = R.raw.charging_optimization_charge_limit;
        } else {
            footer = mScheduleLimitSupported ? getScheduleFooter(limit)
                    : getText(manualMode ? R.string.charging_optimization_footer_manual
                            : R.string.charging_optimization_footer_adaptive);
            animation = R.raw.charging_optimization_adaptive;
        }
        mFooterPref.setTitle(footer);
        // Setting the same animation again restarts it.
        if (mIllustrationPref.getLottieAnimationResId() != animation) {
            mIllustrationPref.setLottieAnimationResId(animation);
        }
    }

    private void updateLimitText(final int limit) {
        final String percentage = Utils.formatPercentage(limit);
        mLimitModePref.setTitle(
                getString(R.string.charging_optimization_mode_limit_title, percentage));
        mLimitModePref.setSummary(
                getString(R.string.charging_optimization_mode_limit_summary, percentage));
    }

    private void onScheduleLimitChanged(final int limit) {
        updateLimitText(limit);
        mFooterPref.setTitle(getScheduleFooter(limit));
    }

    private CharSequence getScheduleFooter(final int limit) {
        return getString(mCustomModePref.isChecked()
                ? R.string.charging_optimization_footer_manual_limit
                : R.string.charging_optimization_footer_adaptive_limit, limit);
    }

    @Override
    public void onCreateOptionsMenu(final Menu menu, final MenuInflater inflater) {
        menu.add(0, MENU_RESET, 0, R.string.reset)
                .setIcon(R.drawable.ic_settings_backup_restore)
                .setAlphabeticShortcut('r')
                .setShowAsActionFlags(
                        MenuItem.SHOW_AS_ACTION_ALWAYS | MenuItem.SHOW_AS_ACTION_WITH_TEXT);
    }

    @Override
    public boolean onOptionsItemSelected(final MenuItem item) {
        if (item.getItemId() == MENU_RESET) {
            mHealthInterface.reset();
            refreshUi();
            return true;
        }
        return false;
    }

    @Override
    public boolean onPreferenceChange(final Preference preference, final Object objValue) {
        if (preference == mChargingControlEnabledPref) {
            final boolean updated = mHealthInterface.setEnabled((Boolean) objValue);
            refreshUi();
            return updated;
        }
        return true;
    }

    @Override
    public void onRadioButtonClicked(final SelectorWithWidgetPreference preference) {
        final int mode;
        if (preference == mLimitModePref) {
            mode = MODE_LIMIT;
        } else if (preference == mCustomModePref) {
            mode = MODE_MANUAL;
        } else {
            mode = MODE_AUTO;
        }
        mHealthInterface.setMode(mode);
        refreshUi();
    }

    public static final BaseSearchIndexProvider SEARCH_INDEX_DATA_PROVIDER =
            new BaseSearchIndexProvider() {
        @Override
        public List<String> getNonIndexableKeys(Context context) {
            final List<String> result = new ArrayList<String>();
            if (!HealthInterface.isChargingControlSupported(context)) {
                result.add(CHARGING_CONTROL_PREF);
                result.add(CHARGING_CONTROL_ENABLED_PREF);
                result.add(CHARGING_CONTROL_MODE_ADAPTIVE_PREF);
                result.add(CHARGING_CONTROL_MODE_CUSTOM_PREF);
                result.add(CHARGING_CONTROL_START_TIME_PREF);
                result.add(CHARGING_CONTROL_TARGET_TIME_PREF);
                result.add(CHARGING_CONTROL_MODE_LIMIT_PREF);
                result.add(CHARGING_CONTROL_LIMIT_PREF);
                result.add(CHARGING_CONTROL_SCHEDULE_LIMIT_PREF);
            } else {
                final HealthInterface healthInterface = HealthInterface.getInstance(context);
                if (!healthInterface.allowFineGrainedSettings()) {
                    result.add(CHARGING_CONTROL_MODE_LIMIT_PREF);
                    result.add(CHARGING_CONTROL_LIMIT_PREF);
                }
                if (!healthInterface.isScheduleLimitSupported()) {
                    result.add(CHARGING_CONTROL_SCHEDULE_LIMIT_PREF);
                }
            }
            return result;
        }
    };
}
