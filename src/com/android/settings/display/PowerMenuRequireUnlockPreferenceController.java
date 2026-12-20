/*
 * SPDX-FileCopyrightText: 2021 The Android Open Source Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.settings.display;

import android.content.Context;
import android.os.UserHandle;
import android.provider.Settings;

import androidx.preference.Preference;

import com.android.internal.widget.LockPatternUtils;
import com.android.settings.R;
import com.android.settings.core.TogglePreferenceController;
import com.android.settings.overlay.FeatureFactory;

/** Preference for requiring unlock to power off or restart from the lock screen. */
public class PowerMenuRequireUnlockPreferenceController extends TogglePreferenceController {

    private static final String SETTING_KEY = Settings.Secure.POWER_MENU_REQUIRE_UNLOCK;

    public PowerMenuRequireUnlockPreferenceController(Context context, String preferenceKey) {
        super(context, preferenceKey);
    }

    @Override
    public boolean isChecked() {
        return Settings.Secure.getInt(mContext.getContentResolver(), SETTING_KEY, 0) != 0;
    }

    @Override
    public boolean setChecked(boolean isChecked) {
        return Settings.Secure.putInt(
                mContext.getContentResolver(), SETTING_KEY, isChecked ? 1 : 0);
    }

    @Override
    public int getAvailabilityStatus() {
        return isSecure() ? AVAILABLE : DISABLED_DEPENDENT_SETTING;
    }

    @Override
    public void updateState(Preference preference) {
        super.updateState(preference);
        preference.setEnabled(getAvailabilityStatus() != DISABLED_DEPENDENT_SETTING);
        refreshSummary(preference);
    }

    @Override
    public int getSliceHighlightMenuRes() {
        return R.string.menu_key_display;
    }

    private boolean isSecure() {
        final LockPatternUtils utils =
                FeatureFactory.getFeatureFactory()
                        .getSecurityFeatureProvider()
                        .getLockPatternUtils(mContext);
        return utils.isSecure(UserHandle.myUserId());
    }
}
