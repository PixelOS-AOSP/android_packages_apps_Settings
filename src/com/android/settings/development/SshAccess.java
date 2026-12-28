/*
 * SPDX-FileCopyrightText: The PixelOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.settings.development;

import android.content.Context;
import android.os.RemoteException;
import android.os.ServiceManager;
import android.os.UserHandle;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.android.internal.custom.ISshAccessService;

import java.math.BigInteger;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Set;

/**
 * The settings of the OpenSSH server: the switch, the authorized keys and root login. The system
 * server keeps them, and only lets Settings change them.
 */
final class SshAccess {

    static final int PORT = 2222;

    private static final String SERVICE_NAME = "ssh_access";

    /** The same as RequiredRSASize in sshd_config. */
    private static final int MIN_RSA_BITS = 2048;

    /** The start of the network interfaces that sshd takes connections from, as in sshd.c. */
    private static final List<String> INTERFACES = List.of("wlan", "swlan", "ap_br_", "eth", "tun");

    private static final Set<String> KEY_TYPES = Set.of(
            "ssh-ed25519",
            "ssh-rsa",
            "ecdsa-sha2-nistp256",
            "ecdsa-sha2-nistp384",
            "ecdsa-sha2-nistp521",
            "sk-ssh-ed25519@openssh.com",
            "sk-ecdsa-sha2-nistp256@openssh.com",
            "sk-ecdsa-sha2-nistp384@openssh.com",
            "ssh-mldsa44-ed25519",
            "ssh-mldsa87-p384");

    private SshAccess() {}

    /** One line of the authorized keys file. */
    static final class Key {
        /** The whole line, as sshd reads it. */
        final String line;
        /** The comment at the end of the line, usually user@computer. Can be empty. */
        final String name;
        /** The SHA256 fingerprint, or null for a line with options that Settings can't read. */
        @Nullable final String fingerprint;
        /** Whether sshd refuses the key, because it is an RSA key that is too short. */
        final boolean tooShort;

        private Key(String line, String name, @Nullable String fingerprint, boolean tooShort) {
            this.line = line;
            this.name = name;
            this.fingerprint = fingerprint;
            this.tooShort = tooShort;
        }
    }

    /** Only the owner can write to the server's files. */
    static boolean isAllowedForUser() {
        return UserHandle.myUserId() == UserHandle.USER_SYSTEM;
    }

    static boolean isEnabled() {
        try {
            return getService().isEnabled();
        } catch (RemoteException e) {
            throw e.rethrowFromSystemServer();
        }
    }

    static void setEnabled(Context context, boolean enabled) {
        try {
            getService().setEnabled(enabled);
        } catch (RemoteException e) {
            throw e.rethrowFromSystemServer();
        }
        SshAccessNotifier.update(context);
    }

    static boolean isRootLoginAllowed() {
        try {
            return getService().isRootLoginAllowed();
        } catch (RemoteException e) {
            throw e.rethrowFromSystemServer();
        }
    }

    /** Turning it off ends all open sessions. */
    static void setRootLoginAllowed(boolean allowed) {
        try {
            getService().setRootLoginAllowed(allowed);
        } catch (RemoteException e) {
            throw e.rethrowFromSystemServer();
        }
    }

    /** Whether sshd takes connections from this network interface. */
    static boolean isReachableOver(@Nullable String interfaceName) {
        return interfaceName != null && INTERFACES.stream().anyMatch(interfaceName::startsWith);
    }

    /**
     * Reads the public keys in pasted text, one per line. A single key that was wrapped over
     * several lines works too.
     *
     * @return the keys, or an empty list if any part of the text is not a public key
     */
    @NonNull
    static List<Key> parsePastedKeys(String text) {
        final List<Key> keys = new ArrayList<>();
        for (String line : text.strip().split("\\R")) {
            if (line.isBlank()) {
                continue;
            }
            final Key key = parsePublicKey(line);
            if (key == null) {
                final Key wrapped = parsePublicKey(text.strip().replaceAll("\\R", ""));
                return wrapped == null ? List.of() : List.of(wrapped);
            }
            keys.add(key);
        }
        return keys;
    }

    @Nullable
    private static Key parsePublicKey(String text) {
        final String[] parts = text.strip().split("\\s+", 3);
        if (parts.length < 2 || !KEY_TYPES.contains(parts[0])) {
            return null;
        }
        try {
            final byte[] blob = Base64.getDecoder().decode(parts[1]);
            // The key data starts with the length and the name of the same type.
            final byte[] type = parts[0].getBytes(StandardCharsets.US_ASCII);
            final int typeEnd = Integer.BYTES + type.length;
            if (blob.length <= typeEnd + Integer.BYTES
                    || ByteBuffer.wrap(blob).getInt() != type.length
                    || !Arrays.equals(blob, Integer.BYTES, typeEnd, type, 0, type.length)) {
                return null;
            }
            // Every other field has a length too. They end where the data ends, or it was cut off.
            final ByteBuffer fields = ByteBuffer.wrap(blob);
            fields.position(typeEnd);
            byte[] last = {};
            while (fields.hasRemaining()) {
                final int length = fields.remaining() < Integer.BYTES ? -1 : fields.getInt();
                if (length < 0 || length > fields.remaining()) {
                    return null;
                }
                last = new byte[length];
                fields.get(last);
            }
            // The last field of an RSA key is the modulus.
            final boolean tooShort = parts[0].equals("ssh-rsa")
                    && new BigInteger(1, last).bitLength() < MIN_RSA_BITS;
            final String name = parts.length < 3 ? "" : parts[2].replaceAll("\\p{Cntrl}", " ");
            final byte[] digest = MessageDigest.getInstance("SHA-256").digest(blob);
            return new Key((parts[0] + " " + parts[1] + " " + name).strip(), name.strip(),
                    "SHA256:" + Base64.getEncoder().withoutPadding().encodeToString(digest),
                    tooShort);
        } catch (IllegalArgumentException | GeneralSecurityException e) {
            return null;
        }
    }

    /** Returns every line that sshd would try, including those with options. */
    @NonNull
    static List<Key> readKeys() {
        final List<String> lines;
        try {
            lines = getService().getKeys();
        } catch (RemoteException e) {
            throw e.rethrowFromSystemServer();
        }
        final List<Key> keys = new ArrayList<>();
        for (String line : lines) {
            final Key key = parsePublicKey(line);
            keys.add(new Key(line, key == null ? "" : key.name,
                    key == null ? null : key.fingerprint, key != null && key.tooShort));
        }
        return keys;
    }

    /** Adds the keys that aren't saved yet. */
    static void addKeys(List<Key> keys) {
        final List<String> lines = new ArrayList<>();
        for (Key key : keys) {
            lines.add(key.line);
        }
        try {
            getService().addKeys(lines);
        } catch (RemoteException e) {
            throw e.rethrowFromSystemServer();
        }
    }

    /** Removes a key and ends all open sessions. */
    static void removeKey(String line) {
        try {
            getService().removeKey(line);
        } catch (RemoteException e) {
            throw e.rethrowFromSystemServer();
        }
    }

    private static ISshAccessService getService() {
        return ISshAccessService.Stub.asInterface(ServiceManager.getService(SERVICE_NAME));
    }
}
