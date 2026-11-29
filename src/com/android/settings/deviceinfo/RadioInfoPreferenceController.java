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

package com.android.settings.deviceinfo;

import android.content.Context;
import android.content.pm.PackageManager;

import androidx.annotation.NonNull;

import com.android.settings.Utils;
import com.android.settings.core.BasePreferenceController;
import com.android.settings.network.telephony.MobileNetworkUtils;

/**
 * Preference controller for the Radio info entry in About device.
 */
public class RadioInfoPreferenceController extends BasePreferenceController {

    public RadioInfoPreferenceController(@NonNull Context context, @NonNull String preferenceKey) {
        super(context, preferenceKey);
    }

    @Override
    public int getAvailabilityStatus() {
        final PackageManager pm = mContext.getPackageManager();
        if (pm == null || !pm.hasSystemFeature(PackageManager.FEATURE_TELEPHONY)
                || (!Utils.isMobileDataCapable(mContext) && !Utils.isVoiceCapable(mContext))) {
            return UNSUPPORTED_ON_DEVICE;
        }
        if (MobileNetworkUtils.isMobileNetworkUserRestricted(mContext)) {
            return DISABLED_FOR_USER;
        }
        return AVAILABLE;
    }
}
