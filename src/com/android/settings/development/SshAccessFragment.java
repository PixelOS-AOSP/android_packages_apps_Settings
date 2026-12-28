/*
 * SPDX-FileCopyrightText: The PixelOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.settings.development;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.net.ConnectivityManager;
import android.net.LinkAddress;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.os.Bundle;
import android.os.FileObserver;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.preference.Preference;
import androidx.preference.PreferenceCategory;
import androidx.preference.TwoStatePreference;

import com.android.internal.logging.nano.MetricsProto.MetricsEvent;
import com.android.settings.R;
import com.android.settings.dashboard.DashboardFragment;
import com.android.settings.password.ChooseLockSettingsHelper;
import com.android.settings.search.BaseSearchIndexProvider;
import com.android.settingslib.development.DevelopmentSettingsEnabler;
import com.android.settingslib.search.SearchIndexable;
import com.android.settingslib.utils.ThreadUtils;

import java.io.IOException;
import java.net.Inet4Address;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** The page behind "SSH access" in Developer options. */
@SearchIndexable
public class SshAccessFragment extends DashboardFragment implements DeveloperOptionAwareMixin {

    private static final String TAG = "SshAccessFragment";

    private static final String KEY_SWITCH = "ssh_access_switch";
    private static final String KEY_ADDRESSES = "ssh_access_addresses";
    private static final String KEY_KEYS = "ssh_access_keys";
    private static final String KEY_ADD_KEY = "ssh_access_add_key";
    private static final String KEY_PASSWORD = "ssh_access_password";
    private static final String KEY_CHANGE_PASSWORD = "ssh_access_change_password";

    private static final int REQUEST_ADD_KEY = 1;
    private static final int REQUEST_SET_PASSWORD = 2;

    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private final Map<Network, NetworkCapabilities> mCapabilities = new TreeMap<>(
            (a, b) -> Long.compare(a.getNetworkHandle(), b.getNetworkHandle()));

    private TwoStatePreference mSwitch;
    private PreferenceCategory mAddresses;
    private PreferenceCategory mKeys;
    private Preference mAddKey;
    private TwoStatePreference mPassword;
    private Preference mChangePassword;

    private final ConnectivityManager.NetworkCallback mNetworkCallback =
            new ConnectivityManager.NetworkCallback() {
                @Override
                public void onCapabilitiesChanged(@NonNull Network network,
                        @NonNull NetworkCapabilities capabilities) {
                    mCapabilities.put(network, capabilities);
                    updateAddresses();
                }

                @Override
                public void onLinkPropertiesChanged(@NonNull Network network,
                        @NonNull LinkProperties properties) {
                    updateAddresses();
                }

                @Override
                public void onLost(@NonNull Network network) {
                    mCapabilities.remove(network);
                    updateAddresses();
                }
            };

    // Keys can also be added over SSH while the page is open.
    private final FileObserver mFileObserver = new FileObserver(SshAccess.DIRECTORY,
            FileObserver.CLOSE_WRITE | FileObserver.MOVED_TO | FileObserver.DELETE
                    | FileObserver.ATTRIB) {
        @Override
        public void onEvent(int event, @Nullable String path) {
            mHandler.post(SshAccessFragment.this::updateSavedState);
        }
    };

    @Override
    public void onCreate(Bundle icicle) {
        super.onCreate(icicle);

        if (!SshAccess.isAllowedForUser()) {
            finish();
            return;
        }

        mSwitch = findPreference(KEY_SWITCH);
        mSwitch.setOnPreferenceChangeListener((preference, value) -> {
            SshAccess.setEnabled(getContext(), (Boolean) value);
            mHandler.post(this::updateAddresses);
            return true;
        });
        mAddresses = findPreference(KEY_ADDRESSES);
        mKeys = findPreference(KEY_KEYS);
        mAddKey = findPreference(KEY_ADD_KEY);
        mAddKey.setOrder(Integer.MAX_VALUE - 1);
        mAddKey.setOnPreferenceClickListener(preference -> {
            confirmLockThen(REQUEST_ADD_KEY, R.string.ssh_access_add_key);
            return true;
        });
        mPassword = findPreference(KEY_PASSWORD);
        mPassword.setOnPreferenceChangeListener((preference, value) -> {
            if ((Boolean) value) {
                // Turns on once a password is saved.
                confirmLockThen(REQUEST_SET_PASSWORD, R.string.ssh_access_password_title);
            } else {
                save(SshAccess::clearPassword);
            }
            return false;
        });
        mChangePassword = findPreference(KEY_CHANGE_PASSWORD);
        mChangePassword.setOnPreferenceClickListener(preference -> {
            confirmLockThen(REQUEST_SET_PASSWORD, R.string.ssh_access_change_password);
            return true;
        });
    }

    @Override
    public void onResume() {
        super.onResume();

        if (mSwitch == null) {
            return;
        }
        mSwitch.setChecked(SshAccess.isEnabled());
        updateSavedState();
        updateAddresses();
        mFileObserver.startWatching();
        // Without the default capabilities, so that VPNs are included.
        getContext().getSystemService(ConnectivityManager.class).registerNetworkCallback(
                new NetworkRequest.Builder().clearCapabilities().build(), mNetworkCallback,
                mHandler);
    }

    @Override
    public void onPause() {
        super.onPause();

        if (mSwitch == null) {
            return;
        }
        mFileObserver.stopWatching();
        getContext().getSystemService(ConnectivityManager.class)
                .unregisterNetworkCallback(mNetworkCallback);
        mCapabilities.clear();
        mHandler.removeCallbacksAndMessages(null);
    }

    /** Asks for the screen lock first: whoever is added here can log in from another computer. */
    private void confirmLockThen(int request, int titleId) {
        final boolean asked = new ChooseLockSettingsHelper.Builder(getActivity(), this)
                .setRequestCode(request)
                .setTitle(getText(titleId))
                .show();
        if (!asked) {
            showDialogFor(request);
        }
    }

    @Override
    public void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);

        if (resultCode == Activity.RESULT_OK) {
            showDialogFor(requestCode);
        }
    }

    private void showDialogFor(int request) {
        if (request == REQUEST_ADD_KEY) {
            SshAccessDialogFragment.showAddKey(this);
        } else if (request == REQUEST_SET_PASSWORD) {
            SshAccessDialogFragment.showSetPassword(this);
        }
    }

    void addKeys(List<SshAccess.Key> keys) {
        save(() -> SshAccess.addKeys(keys));
    }

    void removeKey(String line) {
        save(() -> SshAccess.removeKey(line));
    }

    void setPassword(String password) {
        mPassword.setEnabled(false);
        mChangePassword.setEnabled(false);
        save(() -> SshAccess.setPassword(password));
    }

    private interface SaveAction {
        void run() throws IOException;
    }

    private void save(SaveAction action) {
        final Context context = getContext().getApplicationContext();
        ThreadUtils.postOnBackgroundThread(() -> {
            try {
                action.run();
            } catch (IOException e) {
                Log.e(TAG, "Can't save", e);
                ThreadUtils.postOnMainThread(() -> Toast.makeText(context,
                        R.string.ssh_access_save_failed, Toast.LENGTH_LONG).show());
            }
            ThreadUtils.postOnMainThread(this::updateSavedState);
        });
    }

    private void updateSavedState() {
        if (!isAdded()) {
            return;
        }
        final boolean hasPassword = SshAccess.hasPassword();
        mPassword.setEnabled(true);
        mPassword.setChecked(hasPassword);
        mChangePassword.setEnabled(true);
        mChangePassword.setVisible(hasPassword);

        mKeys.removeAll();
        try {
            for (SshAccess.Key key : SshAccess.readKeys()) {
                final Preference preference = new Preference(getPrefContext());
                preference.setPersistent(false);
                if (key.fingerprint == null) {
                    preference.setTitle(R.string.ssh_access_other_entry);
                    preference.setSummary(key.line);
                } else {
                    preference.setTitle(key.name.isEmpty()
                            ? getText(R.string.ssh_access_unnamed_key) : key.name);
                    preference.setSummary(key.fingerprint);
                }
                final CharSequence title = preference.getTitle();
                preference.setOnPreferenceClickListener(clicked -> {
                    SshAccessDialogFragment.showRemoveKey(this, title, key.line);
                    return true;
                });
                mKeys.addPreference(preference);
            }
        } catch (IOException e) {
            Log.e(TAG, "Can't read the keys", e);
            final Preference preference = new Preference(getPrefContext());
            preference.setTitle(R.string.ssh_access_read_failed);
            preference.setSelectable(false);
            mKeys.addPreference(preference);
        }
        mKeys.addPreference(mAddKey);
    }

    private void updateAddresses() {
        if (!isAdded()) {
            return;
        }
        final ConnectivityManager connectivityManager =
                getContext().getSystemService(ConnectivityManager.class);
        mAddresses.removeAll();
        mAddresses.setVisible(mSwitch.isChecked());
        for (Map.Entry<Network, NetworkCapabilities> entry : mCapabilities.entrySet()) {
            final int titleId = getNetworkTitle(entry.getValue());
            final LinkProperties properties =
                    connectivityManager.getLinkProperties(entry.getKey());
            if (titleId == 0 || properties == null) {
                continue;
            }
            for (LinkAddress address : properties.getLinkAddresses()) {
                if (address.getAddress() instanceof Inet4Address) {
                    final Preference preference = new Preference(getPrefContext());
                    preference.setPersistent(false);
                    preference.setTitle(titleId);
                    preference.setSummary("ssh -p " + SshAccess.PORT + " shell@"
                            + address.getAddress().getHostAddress());
                    preference.setCopyingEnabled(true);
                    mAddresses.addPreference(preference);
                }
            }
        }
        if (mAddresses.getPreferenceCount() == 0) {
            final Preference preference = new Preference(getPrefContext());
            preference.setTitle(R.string.ssh_access_no_network);
            preference.setSelectable(false);
            mAddresses.addPreference(preference);
        }
    }

    private static int getNetworkTitle(NetworkCapabilities capabilities) {
        // A VPN also has the transport it runs over, so it comes first.
        if (capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) {
            return R.string.vpn_settings_title;
        }
        if (capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
            return R.string.wifi_settings;
        }
        if (capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) {
            return R.string.ethernet;
        }
        return 0;
    }

    @Override
    public int getMetricsCategory() {
        return MetricsEvent.CUSTOM;
    }

    @Override
    protected int getPreferenceScreenResId() {
        return R.xml.ssh_access_settings;
    }

    @Override
    protected String getLogTag() {
        return TAG;
    }

    public static final BaseSearchIndexProvider SEARCH_INDEX_DATA_PROVIDER =
            new BaseSearchIndexProvider(R.xml.ssh_access_settings) {
                @Override
                protected boolean isPageSearchEnabled(Context context) {
                    return DevelopmentSettingsEnabler.isDevelopmentSettingsEnabled(context)
                            && SshAccess.isAllowedForUser();
                }
            };
}
