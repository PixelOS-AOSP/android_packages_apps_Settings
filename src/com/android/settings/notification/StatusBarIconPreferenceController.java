/*
 * Copyright (C) 2026 The PixelOS Project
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

package com.android.settings.notification;

import android.content.Context;
import android.content.pm.PackageManager;
import android.content.res.Resources;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.ArraySet;
import android.util.Log;

import com.android.settings.Utils;
import com.android.settings.core.TogglePreferenceController;

/**
 * Shows or hides one status bar icon slot through the SystemUI icon hide list. The preference
 * key is {@code status_bar_icon_<slot>}.
 */
public class StatusBarIconPreferenceController extends TogglePreferenceController {

    private static final String TAG = "StatusBarIconPrefCtrl";

    private static final String KEY_PREFIX = "status_bar_icon_";

    // StatusBarIconController.ICON_HIDE_LIST in SystemUI.
    private static final String ICON_HIDE_LIST = "icon_blacklist";

    // SystemUI hides these slots while ICON_HIDE_LIST is unset.
    private static final String DEFAULT_HIDE_LIST = "config_statusBarIconsToExclude";

    private final String mSlot;

    public StatusBarIconPreferenceController(Context context, String preferenceKey) {
        super(context, preferenceKey);
        mSlot = preferenceKey.substring(KEY_PREFIX.length());
    }

    @Override
    public int getAvailabilityStatus() {
        return AVAILABLE;
    }

    @Override
    public boolean isChecked() {
        return !getHideList().contains(mSlot);
    }

    @Override
    public boolean setChecked(boolean isChecked) {
        ArraySet<String> hideList = getHideList();
        if (isChecked) {
            hideList.remove(mSlot);
        } else {
            hideList.add(mSlot);
        }
        return Settings.Secure.putString(mContext.getContentResolver(), ICON_HIDE_LIST,
                TextUtils.join(",", hideList));
    }

    @Override
    public int getSliceHighlightMenuRes() {
        return 0;
    }

    private ArraySet<String> getHideList() {
        String value = Settings.Secure.getString(mContext.getContentResolver(), ICON_HIDE_LIST);
        String[] slots = value != null ? value.split(",") : getDefaultHideList();
        ArraySet<String> hideList = new ArraySet<>();
        for (String slot : slots) {
            if (!TextUtils.isEmpty(slot)) {
                hideList.add(slot);
            }
        }
        return hideList;
    }

    private String[] getDefaultHideList() {
        Resources res;
        try {
            res = mContext.getPackageManager()
                    .getResourcesForApplication(Utils.SYSTEMUI_PACKAGE_NAME);
        } catch (PackageManager.NameNotFoundException e) {
            Log.e(TAG, "SystemUI is not installed", e);
            return new String[0];
        }
        int id = res.getIdentifier(DEFAULT_HIDE_LIST, "array", Utils.SYSTEMUI_PACKAGE_NAME);
        if (id == 0) {
            Log.e(TAG, "SystemUI has no " + DEFAULT_HIDE_LIST);
            return new String[0];
        }
        return res.getStringArray(id);
    }
}
