/*
 * SPDX-FileCopyrightText: The PixelOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.settings.development;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import com.android.internal.logging.nano.MetricsProto.MetricsEvent;
import com.android.settings.R;
import com.android.settings.core.SubSettingLauncher;

/**
 * Shows a notification while SSH access is on, like the one for USB debugging. The receiver brings
 * it back after a restart, also before the first unlock, and updates its language.
 */
public class SshAccessNotifier extends BroadcastReceiver {

    private static final String CHANNEL_ID = "ssh_access";
    private static final int NOTIFICATION_ID = R.string.ssh_access_notification_title;

    @Override
    public void onReceive(Context context, Intent intent) {
        update(context);
    }

    /** Shows or removes the notification to match the switch. */
    static void update(Context context) {
        if (!SshAccess.isAllowedForUser()) {
            return;
        }
        final NotificationManager notificationManager =
                context.getSystemService(NotificationManager.class);
        if (!SshAccess.isEnabled()) {
            notificationManager.cancel(NOTIFICATION_ID);
            return;
        }

        final NotificationChannel channel = new NotificationChannel(CHANNEL_ID,
                context.getString(R.string.ssh_access_title),
                NotificationManager.IMPORTANCE_DEFAULT);
        channel.setSound(null /* sound */, null /* audioAttributes */);
        notificationManager.createNotificationChannel(channel);

        final Intent intent = new SubSettingLauncher(context)
                .setDestination(SshAccessFragment.class.getName())
                .setTitleRes(R.string.ssh_access_title)
                .setSourceMetricsCategory(MetricsEvent.CUSTOM)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK)
                .toIntent();
        final CharSequence title = context.getText(R.string.ssh_access_notification_title);
        notificationManager.notify(NOTIFICATION_ID, new Notification.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_ssh_access)
                .setWhen(0)
                .setOngoing(true)
                .setTicker(title)
                .setColor(context.getColor(
                        com.android.internal.R.color.system_notification_accent_color))
                .setContentTitle(title)
                .setContentText(context.getText(R.string.ssh_access_notification_message))
                .setContentIntent(PendingIntent.getActivity(context, 0 /* requestCode */, intent,
                        PendingIntent.FLAG_IMMUTABLE))
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .build());
    }
}
