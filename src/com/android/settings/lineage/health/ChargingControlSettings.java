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
import androidx.preference.Preference;
import androidx.preference.PreferenceManager;
import androidx.preference.PreferenceScreen;
import androidx.recyclerview.widget.RecyclerView;
import androidx.recyclerview.widget.SimpleItemAnimator;

import com.android.internal.lineage.health.HealthInterface;
import com.android.settings.R;
import com.android.settings.SettingsPreferenceFragment;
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
 * Charging and charge limit options, a limit slider and a footer. Scheduled charging
 * is retained until the user selects a replacement mode.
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
    private static final String CHARGING_CONTROL_MODE_LIMIT_PREF = "charging_control_mode_limit";
    private static final String CHARGING_CONTROL_LIMIT_PREF = "charging_control_charging_limit";
    private static final String CHARGING_CONTROL_FOOTER_PREF = "charging_control_footer";

    private IllustrationPreference mIllustrationPref;
    private MainSwitchPreference mChargingControlEnabledPref;
    private Preference mModesPref;
    private SelectorWithWidgetPreference mAdaptivePref;
    private SelectorWithWidgetPreference mLimitModePref;
    private ChargingLimitPreference mChargingControlLimitPref;
    private FooterPreference mFooterPref;

    private HealthInterface mHealthInterface;
    private boolean mLimitSupported;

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

        final PreferenceScreen prefSet = getPreferenceScreen();
        mIllustrationPref = prefSet.findPreference(CHARGING_CONTROL_ILLUSTRATION_PREF);
        mIllustrationPref.setContentDescription(
                R.string.charging_optimization_illustration_description);
        mChargingControlEnabledPref = prefSet.findPreference(CHARGING_CONTROL_ENABLED_PREF);
        mChargingControlEnabledPref.setOnPreferenceChangeListener(this);
        mModesPref = prefSet.findPreference(CHARGING_CONTROL_MODES_PREF);
        mAdaptivePref = prefSet.findPreference(CHARGING_CONTROL_MODE_ADAPTIVE_PREF);
        mAdaptivePref.setOnClickListener(this);
        mLimitModePref = prefSet.findPreference(CHARGING_CONTROL_MODE_LIMIT_PREF);
        mLimitModePref.setOnClickListener(this);
        mChargingControlLimitPref = prefSet.findPreference(CHARGING_CONTROL_LIMIT_PREF);
        mChargingControlLimitPref.setOnLimitChangedListener(this::updateLimitText);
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

    private void refreshUi() {
        final boolean enabled = mHealthInterface.getEnabled();
        final int mode = mHealthInterface.getMode();
        final boolean limitMode = mLimitSupported && mode == MODE_LIMIT;

        mChargingControlEnabledPref.setChecked(enabled);
        mModesPref.setVisible(enabled);
        mAdaptivePref.setChecked(mode == MODE_AUTO);
        mLimitModePref.setVisible(mLimitSupported);
        mLimitModePref.setChecked(limitMode);
        mChargingControlLimitPref.setVisible(limitMode);
        mChargingControlLimitPref.setValue(mHealthInterface.getLimit());
        updateLimitText(mHealthInterface.getLimit());

        final int footer;
        final int animation;
        if (!enabled) {
            footer = R.string.charging_optimization_footer_off;
            animation = R.raw.charging_optimization_off;
        } else if (limitMode) {
            footer = R.string.charging_optimization_footer_limit;
            animation = R.raw.charging_optimization_charge_limit;
        } else {
            footer = mode == MODE_MANUAL ? R.string.charging_optimization_footer_manual
                    : R.string.charging_optimization_footer_adaptive;
            animation = R.raw.charging_optimization_adaptive;
        }
        mFooterPref.setTitle(footer);
        // Setting the same animation again restarts it.
        if (mIllustrationPref.getLottieAnimationResId() != animation) {
            mIllustrationPref.setLottieAnimationResId(animation);
        }
    }

    private void updateLimitText(final int limit) {
        mLimitModePref.setTitle(getString(R.string.charging_optimization_mode_limit_title, limit));
        mLimitModePref.setSummary(
                getString(R.string.charging_optimization_mode_limit_summary, limit));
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
        mHealthInterface.setMode(preference == mLimitModePref ? MODE_LIMIT : MODE_AUTO);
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
                result.add(CHARGING_CONTROL_MODE_LIMIT_PREF);
                result.add(CHARGING_CONTROL_LIMIT_PREF);
            } else if (!HealthInterface.getInstance(context).allowFineGrainedSettings()) {
                result.add(CHARGING_CONTROL_MODE_LIMIT_PREF);
                result.add(CHARGING_CONTROL_LIMIT_PREF);
            }
            return result;
        }
    };
}
