/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.settings.lineage.health;

import android.content.Context;
import android.util.AttributeSet;
import android.view.View;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.preference.PreferenceViewHolder;

import com.android.internal.lineage.health.HealthInterface;
import com.android.settings.R;
import com.android.settingslib.widget.SliderPreference;

import com.google.android.material.slider.LabelFormatter;
import com.google.android.material.slider.Slider;

import java.util.function.IntConsumer;

public class ChargingLimitPreference extends SliderPreference
        implements Slider.OnSliderTouchListener, Slider.OnChangeListener {

    private static final String TAG = ChargingLimitPreference.class.getSimpleName();

    private Slider mSlider;
    private TextView mChargingLimitValue;
    private boolean mTrackingTouch;
    @Nullable
    private IntConsumer mOnLimitChangedListener;
    @StringRes
    private int mValueSummaryRes = R.string.charging_control_limit_summary;

    private final HealthInterface mHealthInterface;

    public ChargingLimitPreference(final Context context, final AttributeSet attrs) {
        super(context, attrs);
        mHealthInterface = HealthInterface.getInstance(context);
        // Registered once here. Adding listeners in onBindViewHolder() added one more on each
        // rebind.
        setExtraTouchListener(this);
        setExtraChangeListener(this);
    }

    /** Called with the slider value while it moves, and with the saved value. */
    public void setOnLimitChangedListener(@Nullable final IntConsumer listener) {
        mOnLimitChangedListener = listener;
    }

    public void setValueSummary(@StringRes final int resId) {
        mValueSummaryRes = resId;
    }

    @Override
    public void onBindViewHolder(final PreferenceViewHolder holder) {
        super.onBindViewHolder(holder);

        mChargingLimitValue = (TextView) holder.findViewById(android.R.id.summary);
        mChargingLimitValue.setVisibility(View.VISIBLE);

        mSlider = (Slider) holder.findViewById(com.android.settingslib.widget.preference.slider.R.id.slider);
        mSlider.setLabelBehavior(LabelFormatter.LABEL_FLOATING);
        mSlider.setStepSize(1);
        mSlider.setTickVisible(false);
        mSlider.setValueFrom(70);
        mSlider.setValueTo(100);

        int currLimit = getSetting();
        mSlider.setValue(currLimit);
        updateValue(currLimit);
    }

    @Override
    public void onStartTrackingTouch(@NonNull final Slider slider) {
        mTrackingTouch = true;
    }

    @Override
    public void onStopTrackingTouch(@NonNull final Slider slider) {
        mTrackingTouch = false;
        saveLimit((int) slider.getValue());
    }

    @Override
    public void onValueChange(@NonNull final Slider slider, final float value,
            final boolean fromUser) {
        if (!fromUser) {
            return;
        }
        final int limit = (int) value;
        if (mTrackingTouch) {
            updateValue(limit);
            if (mOnLimitChangedListener != null) {
                mOnLimitChangedListener.accept(limit);
            }
        } else {
            // Keyboard and accessibility actions change the value without a touch.
            saveLimit(limit);
        }
    }

    private void saveLimit(final int limit) {
        setSetting(limit);
        updateValue(limit);
        if (mOnLimitChangedListener != null) {
            mOnLimitChangedListener.accept(limit);
        }
    }

    public void setValue(final int value) {
        if (mSlider != null) {
            mSlider.setValue(value);
        }
        updateValue(value);
    }

    protected int getSetting() {
        return mHealthInterface.getLimit();
    }

    protected void setSetting(final int chargingLimit) {
        mHealthInterface.setLimit(chargingLimit);
    }

    private void updateValue(final int value) {
        if (value > 0 && mChargingLimitValue != null) {
            mChargingLimitValue.setText(
                    getContext().getString(mValueSummaryRes, value));
        }
    }
}
