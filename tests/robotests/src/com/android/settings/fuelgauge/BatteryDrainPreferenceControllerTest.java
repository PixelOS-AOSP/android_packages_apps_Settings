/*
 * SPDX-FileCopyrightText: PixelOS
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.settings.fuelgauge;

import static com.google.common.truth.Truth.assertThat;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

@RunWith(RobolectricTestRunner.class)
public class BatteryDrainPreferenceControllerTest {
    private static final long MINUTE_MS = 60_000;

    @Test
    public void getAverageMa_returnsCurrent() {
        assertThat(BatteryDrainPreferenceController.getAverageMa(62, 80 * MINUTE_MS))
                .isWithin(0.01).of(46.5);
    }

    @Test
    public void getAverageMa_notEnoughData_returnsZero() {
        assertThat(BatteryDrainPreferenceController.getAverageMa(5, 9 * MINUTE_MS))
                .isZero();
        assertThat(BatteryDrainPreferenceController.getAverageMa(0, 60 * MINUTE_MS)).isZero();
    }

    @Test
    public void getDeepSleepFraction_staysInRange() {
        assertThat(BatteryDrainPreferenceController.getDeepSleepFraction(6, 60))
                .isWithin(0.001).of(0.9);
        assertThat(BatteryDrainPreferenceController.getDeepSleepFraction(61, 60)).isZero();
    }
}
