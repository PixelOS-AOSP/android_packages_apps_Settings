/*
 * Copyright (C) 2022 The PixelExperience Project
 * Copyright (C) 2023 The lineage Foundation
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

import static com.android.internal.lineage.health.HealthInterface.MODE_LIMIT;
import static com.android.internal.lineage.health.HealthInterface.MODE_MANUAL;

import android.content.Context;
import android.os.IBinder;
import android.os.ServiceManager;

import com.android.internal.lineage.health.HealthInterface;
import com.android.settings.core.BasePreferenceController;
import com.android.settings.R;
import com.android.settings.Utils;

public class ChargingControlPreferenceController extends BasePreferenceController {

    public static final String KEY = "charging_control";

    private Context mContext;

    public ChargingControlPreferenceController(Context context, String key) {
        super(context, key);

        mContext = context;
    }

    public ChargingControlPreferenceController(Context context) {
        this(context, KEY);

        mContext = context;
    }

    private boolean isNegated(String key) {
        return key != null && key.startsWith("!");
    }

    @Override
    public int getAvailabilityStatus() {
        String rService =  "lineagehealth";
        boolean negated = isNegated(rService);
        if (negated) {
           rService = rService.substring(1);
        }
        IBinder value = ServiceManager.getService(rService);
        boolean available = value != null;
        if (available == negated) {
            return UNSUPPORTED_ON_DEVICE;
        }
        return AVAILABLE;
    }

    @Override
    public CharSequence getSummary() {
        final HealthInterface healthInterface = HealthInterface.getInstance(mContext);
        if (!healthInterface.getEnabled()) {
            return mContext.getText(R.string.switch_off_text);
        }
        final int mode = healthInterface.getMode();
        if (mode == MODE_MANUAL) {
            return mContext.getText(R.string.charging_control_mode_custom_title);
        }
        if (mode == MODE_LIMIT && healthInterface.allowFineGrainedSettings()) {
            return mContext.getString(R.string.charging_optimization_mode_limit_title,
                    Utils.formatPercentage(healthInterface.getLimit()));
        }
        return mContext.getText(R.string.charging_optimization_mode_adaptive_title);
    }

}
