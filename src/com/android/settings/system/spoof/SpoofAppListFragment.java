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

package com.android.settings.system.spoof;

import android.app.settings.SettingsEnums;
import android.content.ContentResolver;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.provider.Settings;
import android.security.trickystore.TrickyStoreTargets;

import androidx.appcompat.app.AlertDialog;
import androidx.preference.CheckBoxPreference;
import androidx.preference.EditTextPreference;
import androidx.preference.Preference;
import androidx.preference.PreferenceCategory;
import androidx.preference.PreferenceScreen;

import com.android.internal.util.custom.PixelDeviceRepository;
import com.android.settings.R;
import com.android.settings.SettingsPreferenceFragment;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Package picker for TrickyStore targets and Pixel-prop
 * targets. Each mode writes the setting format its service parses.
 */
public abstract class SpoofAppListFragment extends SettingsPreferenceFragment {

    enum Mode { TRICKY, PIXEL }

    private static final String[] EXCLUDED_SUFFIXES = {
            ".auto_generated", ".appsearch", ".backup", ".carrier",
            ".cellbroadcast", ".cts", ".federated", ".ims", ".overlay",
            ".qti", ".qualcomm", ".resources", ".systemui.clocks",
            ".systemui.plugin", ".theme", ".iconpack",
    };
    private static final String[] TRICKY_MODES = {"", "?", "!", "-"};

    protected abstract Mode mode();

    protected abstract int titleRes();

    private final List<Row> mRows = new ArrayList<>();
    private final Set<String> mSelection = new LinkedHashSet<>();
    private PreferenceCategory mApps;
    private boolean mShowSystem;
    private boolean mBulk;
    private String mQuery = "";
    private boolean mLoaded;
    private CheckBoxPreference mSelectAll;
    private Preference mBulkApply;

    static final class Row {
        final String pkg;
        final String label;
        final boolean system;
        boolean selected;
        String extra;

        Row(String pkg, String label, boolean system, boolean selected, String extra) {
            this.pkg = pkg;
            this.label = label;
            this.system = system;
            this.selected = selected;
            this.extra = extra == null ? "" : extra;
        }
    }

    @Override
    public int getMetricsCategory() {
        return SettingsEnums.SETTINGS_SYSTEM_CATEGORY;
    }

    @Override
    public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
        PreferenceScreen screen = getPreferenceManager().createPreferenceScreen(requireContext());
        setPreferenceScreen(screen);
        onBuildHeader(screen);

        androidx.preference.SwitchPreferenceCompat showSystem =
                new androidx.preference.SwitchPreferenceCompat(requireContext());
        showSystem.setKey("spoof_show_system");
        showSystem.setTitle(R.string.spoof_show_system);
        showSystem.setPersistent(false);
        showSystem.setOnPreferenceChangeListener((p, value) -> {
            mShowSystem = Boolean.TRUE.equals(value);
            fill();
            return true;
        });
        screen.addPreference(showSystem);

        EditTextPreference filter = new EditTextPreference(requireContext());
        filter.setKey("spoof_filter");
        filter.setTitle(R.string.spoof_filter);
        filter.setPersistent(false);
        filter.setOnPreferenceChangeListener((p, value) -> {
            mQuery = value == null ? "" : String.valueOf(value).trim();
            filter.setSummary(mQuery);
            fill();
            return true;
        });
        screen.addPreference(filter);

        androidx.preference.SwitchPreferenceCompat bulk =
                new androidx.preference.SwitchPreferenceCompat(requireContext());
        bulk.setKey("spoof_bulk_select");
        bulk.setTitle(R.string.spoof_bulk_select);
        bulk.setSummary(R.string.spoof_bulk_select_summary);
        bulk.setPersistent(false);
        bulk.setOnPreferenceChangeListener((p, value) -> {
            mBulk = Boolean.TRUE.equals(value);
            mSelection.clear();
            fill();
            return true;
        });
        screen.addPreference(bulk);

        mApps = new PreferenceCategory(requireContext());
        mApps.setKey("spoof_apps");
        mApps.setTitle(titleRes());
        screen.addPreference(mApps);

        Preference reset = new Preference(requireContext());
        reset.setKey("spoof_targets_reset");
        reset.setTitle(R.string.spoof_targets_reset);
        reset.setPersistent(false);
        reset.setOnPreferenceClickListener(p -> {
            confirmResetTargets();
            return true;
        });
        screen.addPreference(reset);
    }

    protected void onBuildHeader(PreferenceScreen screen) {}

    protected void onRefresh() {}

    @Override
    public void onResume() {
        super.onResume();
        if (getActivity() != null) getActivity().setTitle(titleRes());
        onRefresh();
        if (!mLoaded) load();
    }

    private void load() {
        mLoaded = true;
        ContentResolver cr = requireContext().getContentResolver();
        seedIfUnset(cr);
        Set<String> hidden = Collections.emptySet();
        PackageManager pm = requireContext().getPackageManager();
        new Thread(() -> {
            List<Row> rows = query(pm, cr, hidden);
            android.app.Activity activity = getActivity();
            if (activity == null) return;
            activity.runOnUiThread(() -> {
                mRows.clear();
                mRows.addAll(rows);
                fill();
            });
        }, "spoof-apps").start();
    }

    private void reload() {
        mLoaded = false;
        load();
    }

    private void seedIfUnset(ContentResolver cr) {
        if (mode() == Mode.TRICKY) {
            if (SpoofStore.getString(cr, Settings.Secure.SPOOF_TRICKYSTORE_TARGET) == null) {
                SpoofStore.putString(cr, Settings.Secure.SPOOF_TRICKYSTORE_TARGET,
                        TrickyStoreTargets.DEFAULT_TARGET_LIST);
            }
        }
    }

    private List<Row> query(PackageManager pm, ContentResolver cr, Set<String> hidden) {
        Set<String> selected = new HashSet<>();
        Map<String, String> extras = Collections.emptyMap();
        switch (mode()) {
            case TRICKY:
                extras = SpoofStore.readTargetMap(
                        SpoofStore.getString(cr, Settings.Secure.SPOOF_TRICKYSTORE_TARGET));
                selected.addAll(extras.keySet());
                break;
            case PIXEL:
                List<String> stored = SpoofStore.readCsv(
                        SpoofStore.getString(cr, SpoofStore.PP_TARGETS));
                if (stored.isEmpty()) {
                    selected.addAll(PixelDeviceRepository.DEFAULT_PP_TARGETS);
                } else {
                    selected.addAll(stored);
                }
                break;
            default:
                break;
        }
        List<ApplicationInfo> installed = pm.getInstalledApplications(0);
        List<Row> rows = new ArrayList<>();
        for (ApplicationInfo info : installed) {
            if (info.packageName == null) continue;
            boolean isSystem = (info.flags & ApplicationInfo.FLAG_SYSTEM) != 0;
            boolean isSelected = selected.contains(info.packageName);
            if (mode() == Mode.TRICKY
                    && TrickyStoreTargets.XPOSED_PACKAGES.contains(info.packageName)) {
                continue;
            }
            if (hidden.contains(info.packageName) && !isSelected) continue;
            if (isSystem && !isSelected && excludedSuffix(info.packageName)) continue;
            String label;
            try {
                label = pm.getApplicationLabel(info).toString();
            } catch (RuntimeException e) {
                label = info.packageName;
            }
            rows.add(new Row(info.packageName, label, isSystem, isSelected,
                    extras.getOrDefault(info.packageName, "")));
        }
        rows.sort((a, b) -> {
            if (a.selected != b.selected) return a.selected ? -1 : 1;
            return a.label.compareToIgnoreCase(b.label);
        });
        return rows;
    }

    private static boolean excludedSuffix(String pkg) {
        for (String suffix : EXCLUDED_SUFFIXES) {
            if (pkg.contains(suffix)) return true;
        }
        return false;
    }

    private String currentQuery() {
        return mQuery.toLowerCase(Locale.US);
    }

    private boolean rowShown(Row row, String query) {
        if (!row.selected && row.system && !mShowSystem) return false;
        if (query.isEmpty()) return true;
        return row.label.toLowerCase(Locale.US).contains(query)
                || row.pkg.toLowerCase(Locale.US).contains(query);
    }

    private void fill() {
        if (mApps == null) return;
        mApps.removeAll();
        mSelectAll = null;
        mBulkApply = null;
        String query = currentQuery();
        if (mBulk) {
            Set<String> shown = new HashSet<>();
            for (Row row : mRows) {
                if (rowShown(row, query)) shown.add(row.pkg);
            }
            mSelection.retainAll(shown);
            addBulkPreferences();
        }
        boolean any = false;
        for (Row row : mRows) {
            if (!rowShown(row, query)) continue;
            any = true;
            mApps.addPreference(rowPreference(row));
        }
        if (!any) {
            Preference empty = new Preference(requireContext());
            empty.setTitle(R.string.spoof_no_apps);
            empty.setSelectable(false);
            empty.setPersistent(false);
            mApps.addPreference(empty);
        }
        updateBulkPreferences(query);
    }

    private void addBulkPreferences() {
        mSelectAll = new CheckBoxPreference(requireContext());
        mSelectAll.setKey("spoof_bulk_select_all");
        mSelectAll.setTitle(R.string.spoof_bulk_select_all);
        mSelectAll.setPersistent(false);
        mSelectAll.setOnPreferenceChangeListener((p, value) -> {
            String query = currentQuery();
            boolean check = Boolean.TRUE.equals(value);
            for (Row row : mRows) {
                if (!rowShown(row, query)) continue;
                if (check) mSelection.add(row.pkg);
                else mSelection.remove(row.pkg);
            }
            fill();
            return true;
        });
        mApps.addPreference(mSelectAll);

        mBulkApply = new Preference(requireContext());
        mBulkApply.setKey("spoof_bulk_apply");
        mBulkApply.setPersistent(false);
        mBulkApply.setOnPreferenceClickListener(p -> {
            showBulkModeDialog();
            return true;
        });
        mApps.addPreference(mBulkApply);
    }

    private void updateBulkPreferences(String query) {
        if (!mBulk) return;
        int shown = 0;
        int selected = 0;
        for (Row row : mRows) {
            if (!rowShown(row, query)) continue;
            shown++;
            if (mSelection.contains(row.pkg)) selected++;
        }
        if (mSelectAll != null) {
            mSelectAll.setChecked(shown > 0 && selected == shown);
        }
        if (mBulkApply != null) {
            mBulkApply.setTitle(getString(mode() == Mode.TRICKY
                    ? R.string.spoof_bulk_apply_tricky
                    : R.string.spoof_bulk_apply_pixel, mSelection.size()));
            mBulkApply.setEnabled(!mSelection.isEmpty());
        }
    }

    private String bulkSummary(Row row) {
        if (mode() == Mode.PIXEL) {
            return getString(row.selected ? R.string.pp_mode_on : R.string.ts_mode_off);
        }
        return summaryFor(row);
    }

    private Preference rowPreference(Row row) {
        if (mBulk) {
            CheckBoxPreference pref = new CheckBoxPreference(requireContext());
            pref.setKey("pkg:" + row.pkg);
            pref.setTitle(row.label);
            pref.setSummary(bulkSummary(row));
            pref.setPersistent(false);
            pref.setChecked(mSelection.contains(row.pkg));
            pref.setOnPreferenceChangeListener((p, value) -> {
                if (Boolean.TRUE.equals(value)) mSelection.add(row.pkg);
                else mSelection.remove(row.pkg);
                updateBulkPreferences(currentQuery());
                return true;
            });
            return pref;
        }
        if (mode() == Mode.PIXEL) {
            CheckBoxPreference pref = new CheckBoxPreference(requireContext());
            pref.setKey("pkg:" + row.pkg);
            pref.setTitle(row.label);
            pref.setSummary(row.pkg);
            pref.setPersistent(false);
            pref.setChecked(row.selected);
            pref.setOnPreferenceChangeListener((p, value) -> {
                row.selected = Boolean.TRUE.equals(value);
                save();
                SpoofStore.stopPackages(requireContext(), row.pkg);
                return true;
            });
            return pref;
        }
        Preference pref = new Preference(requireContext());
        pref.setKey("pkg:" + row.pkg);
        pref.setTitle(row.label);
        pref.setSummary(summaryFor(row));
        pref.setPersistent(false);
        pref.setOnPreferenceClickListener(p -> {
            showModeDialog(row, pref);
            return true;
        });
        return pref;
    }

    private String summaryFor(Row row) {
        if (!row.selected) return getString(R.string.ts_mode_off);
        if ("?".equals(row.extra)) return getString(R.string.ts_mode_leaf);
        if ("!".equals(row.extra)) return getString(R.string.ts_mode_cert);
        if ("-".equals(row.extra)) return getString(R.string.ts_mode_skip);
        return getString(R.string.ts_mode_auto);
    }

    private void showModeDialog(Row row, Preference pref) {
        String[] labels = {
                getString(R.string.ts_mode_off),
                getString(R.string.ts_mode_auto),
                getString(R.string.ts_mode_leaf),
                getString(R.string.ts_mode_cert),
                getString(R.string.ts_mode_skip),
        };
        int checked = 0;
        if (row.selected) {
            for (int i = 0; i < TRICKY_MODES.length; i++) {
                if (TRICKY_MODES[i].equals(row.extra)) checked = i + 1;
            }
        }
        new AlertDialog.Builder(requireContext())
                .setTitle(R.string.ts_choose_mode)
                .setSingleChoiceItems(labels, checked, (d, which) -> {
                    if (which == 0) {
                        row.selected = false;
                        row.extra = "";
                    } else {
                        row.selected = true;
                        row.extra = TRICKY_MODES[which - 1];
                    }
                    pref.setSummary(summaryFor(row));
                    save();
                    SpoofStore.stopPackages(requireContext(), row.pkg);
                    d.dismiss();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void showBulkModeDialog() {
        if (mSelection.isEmpty()) return;
        if (mode() == Mode.PIXEL) {
            String[] labels = {
                    getString(R.string.ts_mode_off),
                    getString(R.string.pp_mode_on),
            };
            new AlertDialog.Builder(requireContext())
                    .setTitle(R.string.ts_choose_mode)
                    .setSingleChoiceItems(labels, -1, (d, which) -> {
                        applyBulkPixel(which == 1);
                        d.dismiss();
                    })
                    .setNegativeButton(android.R.string.cancel, null)
                    .show();
            return;
        }
        String[] labels = {
                getString(R.string.ts_mode_off),
                getString(R.string.ts_mode_auto),
                getString(R.string.ts_mode_leaf),
                getString(R.string.ts_mode_cert),
                getString(R.string.ts_mode_skip),
        };
        new AlertDialog.Builder(requireContext())
                .setTitle(R.string.ts_choose_mode)
                .setSingleChoiceItems(labels, -1, (d, which) -> {
                    applyBulkTricky(which);
                    d.dismiss();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void applyBulkTricky(int which) {
        List<String> changed = new ArrayList<>();
        for (Row row : mRows) {
            if (!mSelection.contains(row.pkg)) continue;
            boolean selected = which != 0;
            String extra = selected ? TRICKY_MODES[which - 1] : "";
            if (row.selected == selected && row.extra.equals(extra)) continue;
            row.selected = selected;
            row.extra = extra;
            changed.add(row.pkg);
        }
        if (changed.isEmpty()) return;
        save();
        SpoofStore.stopPackages(requireContext(), changed.toArray(new String[0]));
        fill();
    }

    private void applyBulkPixel(boolean targeted) {
        List<String> changed = new ArrayList<>();
        for (Row row : mRows) {
            if (!mSelection.contains(row.pkg) || row.selected == targeted) continue;
            row.selected = targeted;
            changed.add(row.pkg);
        }
        if (changed.isEmpty()) return;
        save();
        SpoofStore.stopPackages(requireContext(), changed.toArray(new String[0]));
        fill();
    }

    private void confirmResetTargets() {
        new AlertDialog.Builder(requireContext())
                .setTitle(R.string.spoof_targets_reset_title)
                .setMessage(R.string.spoof_targets_reset_message)
                .setPositiveButton(R.string.spoofing_reset_defaults_confirm,
                        (d, w) -> resetTargets())
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void resetTargets() {
        ContentResolver cr = requireContext().getContentResolver();
        List<String> changed = new ArrayList<>();
        if (mode() == Mode.TRICKY) {
            Map<String, String> before = SpoofStore.readTargetMap(
                    SpoofStore.getString(cr, Settings.Secure.SPOOF_TRICKYSTORE_TARGET));
            Map<String, String> after = SpoofStore.readTargetMap(
                    TrickyStoreTargets.DEFAULT_TARGET_LIST);
            Set<String> packages = new HashSet<>(before.keySet());
            packages.addAll(after.keySet());
            for (String pkg : packages) {
                if (!Objects.equals(before.get(pkg), after.get(pkg))) changed.add(pkg);
            }
            SpoofStore.putString(cr, Settings.Secure.SPOOF_TRICKYSTORE_TARGET,
                    TrickyStoreTargets.DEFAULT_TARGET_LIST);
        } else {
            List<String> beforeList = SpoofStore.readCsv(
                    SpoofStore.getString(cr, SpoofStore.PP_TARGETS));
            if (beforeList.isEmpty()) {
                beforeList = new ArrayList<>(PixelDeviceRepository.DEFAULT_PP_TARGETS);
            }
            Set<String> before = new HashSet<>(beforeList);
            Set<String> after = new HashSet<>(PixelDeviceRepository.DEFAULT_PP_TARGETS);
            Set<String> packages = new HashSet<>(before);
            packages.addAll(after);
            for (String pkg : packages) {
                if (before.contains(pkg) != after.contains(pkg)) changed.add(pkg);
            }
            SpoofStore.putString(cr, SpoofStore.PP_TARGETS, "");
        }
        mSelection.clear();
        if (!changed.isEmpty()) {
            SpoofStore.stopPackages(requireContext(), changed.toArray(new String[0]));
        }
        reload();
    }

    private void save() {
        ContentResolver cr = requireContext().getContentResolver();
        Set<String> visible = new HashSet<>();
        for (Row row : mRows) visible.add(row.pkg);
        switch (mode()) {
            case TRICKY: {
                Map<String, String> out = new LinkedHashMap<>();
                for (Map.Entry<String, String> entry : SpoofStore.readTargetMap(
                        SpoofStore.getString(cr, Settings.Secure.SPOOF_TRICKYSTORE_TARGET))
                        .entrySet()) {
                    if (!visible.contains(entry.getKey())) {
                        out.put(entry.getKey(), entry.getValue());
                    }
                }
                for (Row row : mRows) {
                    if (row.selected) out.put(row.pkg, row.extra);
                }
                SpoofStore.putString(cr, Settings.Secure.SPOOF_TRICKYSTORE_TARGET,
                        SpoofStore.writeTargetMap(out));
                break;
            }
            case PIXEL: {
                String key = SpoofStore.PP_TARGETS;
                List<String> stored = SpoofStore.readCsv(SpoofStore.getString(cr, key));
                // An empty Pixel-prop list means the runtime default set. A save has
                // to keep the defaults that are not installed, or the first edit
                // replaces that set with only the packages on screen.
                if (mode() == Mode.PIXEL && stored.isEmpty()) {
                    stored = new ArrayList<>(PixelDeviceRepository.DEFAULT_PP_TARGETS);
                }
                List<String> out = new ArrayList<>();
                Set<String> seen = new HashSet<>();
                for (String pkg : stored) {
                    if (!visible.contains(pkg) && seen.add(pkg)) out.add(pkg);
                }
                for (Row row : mRows) {
                    if (row.selected && seen.add(row.pkg)) out.add(row.pkg);
                }
                SpoofStore.putString(cr, key, SpoofStore.writeCsv(out));
                break;
            }
            default:
                break;
        }
    }
}
