/*
 * SPDX-FileCopyrightText: The PixelOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.settings.development;

import android.app.Dialog;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.widget.Button;

import androidx.appcompat.app.AlertDialog;

import com.android.internal.logging.nano.MetricsProto.MetricsEvent;
import com.android.settings.R;
import com.android.settings.core.instrumentation.InstrumentedDialogFragment;

import com.google.android.material.textfield.TextInputLayout;

import java.util.List;

/** The dialogs of {@link SshAccessFragment}. */
public class SshAccessDialogFragment extends InstrumentedDialogFragment {

    private static final String TAG = "SshAccessDialog";

    private static final String ARG_MODE = "mode";
    private static final String ARG_TITLE = "title";
    private static final String ARG_LINE = "line";

    private static final int MODE_ADD_KEY = 0;
    private static final int MODE_REMOVE_KEY = 1;
    private static final int MODE_SET_PASSWORD = 2;

    static void showAddKey(SshAccessFragment host) {
        show(host, MODE_ADD_KEY, new Bundle());
    }

    static void showRemoveKey(SshAccessFragment host, CharSequence title, String line) {
        final Bundle args = new Bundle();
        args.putCharSequence(ARG_TITLE, title);
        args.putString(ARG_LINE, line);
        show(host, MODE_REMOVE_KEY, args);
    }

    static void showSetPassword(SshAccessFragment host) {
        show(host, MODE_SET_PASSWORD, new Bundle());
    }

    private static void show(SshAccessFragment host, int mode, Bundle args) {
        if (host.getChildFragmentManager().findFragmentByTag(TAG) != null) {
            return;
        }
        args.putInt(ARG_MODE, mode);
        final SshAccessDialogFragment dialog = new SshAccessDialogFragment();
        dialog.setArguments(args);
        dialog.show(host.getChildFragmentManager(), TAG);
    }

    @Override
    public int getMetricsCategory() {
        return MetricsEvent.CUSTOM;
    }

    @Override
    public Dialog onCreateDialog(Bundle savedInstanceState) {
        final AlertDialog.Builder builder = new AlertDialog.Builder(getActivity())
                .setNegativeButton(R.string.cancel, null /* listener */);
        switch (getArguments().getInt(ARG_MODE)) {
            case MODE_ADD_KEY:
                return builder.setTitle(R.string.ssh_access_add_key)
                        .setView(R.layout.ssh_access_key_dialog)
                        .setPositiveButton(R.string.add, null /* set in onStart */)
                        .create();
            case MODE_SET_PASSWORD:
                return builder.setTitle(R.string.ssh_access_set_password)
                        .setView(R.layout.ssh_access_password_dialog)
                        .setPositiveButton(R.string.okay, null /* set in onStart */)
                        .create();
            default:
                return builder.setTitle(R.string.ssh_access_remove_key)
                        .setMessage(getString(R.string.ssh_access_remove_key_message,
                                getArguments().getCharSequence(ARG_TITLE)))
                        .setPositiveButton(R.string.remove, (dialog, which) ->
                                getPage().removeKey(getArguments().getString(ARG_LINE)))
                        .create();
        }
    }

    @Override
    public void onStart() {
        super.onStart();

        // Set here, so that the dialog stays open when the text isn't valid.
        final Button positive =
                ((AlertDialog) getDialog()).getButton(AlertDialog.BUTTON_POSITIVE);
        switch (getArguments().getInt(ARG_MODE)) {
            case MODE_ADD_KEY: {
                final TextInputLayout key = getDialog().findViewById(R.id.ssh_key_layout);
                positive.setOnClickListener(view -> onAddKeyClicked(key));
                onTextChanged(() -> {
                    key.setError(null);
                    positive.setEnabled(!getText(key).isBlank());
                }, key);
                break;
            }
            case MODE_SET_PASSWORD: {
                final TextInputLayout password =
                        getDialog().findViewById(R.id.ssh_password_layout);
                final TextInputLayout confirm =
                        getDialog().findViewById(R.id.ssh_password_confirm_layout);
                password.setHelperText(getString(R.string.ssh_access_password_too_short,
                        SshAccess.MIN_PASSWORD_LENGTH));
                positive.setOnClickListener(view -> onSetPasswordClicked(password, confirm));
                onTextChanged(() -> {
                    confirm.setError(null);
                    positive.setEnabled(
                            getText(password).length() >= SshAccess.MIN_PASSWORD_LENGTH
                                    && !getText(confirm).isEmpty());
                }, password, confirm);
                break;
            }
        }
    }

    private void onAddKeyClicked(TextInputLayout field) {
        final List<SshAccess.Key> keys = SshAccess.parsePastedKeys(getText(field));
        if (keys.isEmpty()) {
            field.setError(getText(R.string.ssh_access_key_invalid));
            return;
        }
        getPage().addKeys(keys);
        dismiss();
    }

    private void onSetPasswordClicked(TextInputLayout field, TextInputLayout confirmField) {
        final String password = getText(field);
        if (!password.equals(getText(confirmField))) {
            confirmField.setError(getText(R.string.ssh_access_password_mismatch));
            return;
        }
        getPage().setPassword(password);
        dismiss();
    }

    private static String getText(TextInputLayout field) {
        return field.getEditText().getText().toString();
    }

    /** Runs the action now and after every change to one of the fields. */
    private static void onTextChanged(Runnable action, TextInputLayout... fields) {
        for (TextInputLayout field : fields) {
            field.getEditText().addTextChangedListener(new TextWatcher() {
                @Override
                public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

                @Override
                public void onTextChanged(CharSequence s, int start, int before, int count) {}

                @Override
                public void afterTextChanged(Editable s) {
                    action.run();
                }
            });
        }
        action.run();
    }

    private SshAccessFragment getPage() {
        return (SshAccessFragment) requireParentFragment();
    }
}
