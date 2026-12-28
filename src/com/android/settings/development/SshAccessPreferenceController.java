/*
 * SPDX-FileCopyrightText: The PixelOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.settings.development;

import android.content.Context;

import androidx.preference.Preference;
import androidx.preference.PreferenceScreen;

import com.android.settings.core.PreferenceControllerMixin;
import com.android.settingslib.PrimarySwitchPreference;
import com.android.settingslib.development.DeveloperOptionsPreferenceController;

/**
 * Turns the OpenSSH server on and off. init runs the server while the property is set. It is off
 * by default, and keeps its state over a restart.
 */
public class SshAccessPreferenceController extends DeveloperOptionsPreferenceController
        implements Preference.OnPreferenceChangeListener, PreferenceControllerMixin {

    private static final String PREF_KEY = "enable_ssh_access";

    public SshAccessPreferenceController(Context context) {
        super(context);
    }

    @Override
    public String getPreferenceKey() {
        return PREF_KEY;
    }

    @Override
    public void displayPreference(PreferenceScreen screen) {
        super.displayPreference(screen);

        if (!SshAccess.isAllowedForUser()) {
            mPreference.setEnabled(false);
        }
    }

    @Override
    public boolean onPreferenceChange(Preference preference, Object newValue) {
        SshAccess.setEnabled(mContext, (Boolean) newValue);
        return true;
    }

    @Override
    public void updateState(Preference preference) {
        ((PrimarySwitchPreference) preference).setChecked(SshAccess.isEnabled());
    }

    @Override
    protected void onDeveloperOptionsSwitchDisabled() {
        super.onDeveloperOptionsSwitchDisabled();

        if (SshAccess.isEnabled()) {
            SshAccess.setEnabled(mContext, false);
        }
        ((PrimarySwitchPreference) mPreference).setChecked(false);
    }

    @Override
    protected void onDeveloperOptionsSwitchEnabled() {
        if (SshAccess.isAllowedForUser()) {
            mPreference.setEnabled(true);
        }
    }
}
