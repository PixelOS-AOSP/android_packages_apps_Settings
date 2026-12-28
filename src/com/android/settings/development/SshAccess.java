/*
 * SPDX-FileCopyrightText: The PixelOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.settings.development;

import android.content.Context;
import android.os.FileUtils;
import android.os.SystemProperties;
import android.os.UserHandle;
import android.system.ErrnoException;
import android.system.Os;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/**
 * The state that Settings shares with the OpenSSH server: the switch, the authorized keys and the
 * hash of the login password.
 */
final class SshAccess {

    static final int PORT = 2222;
    static final int MIN_PASSWORD_LENGTH = 8;
    static final File DIRECTORY = new File("/data/ssh/keys");

    private static final String PROPERTY_SSH_ENABLED = "persist.sys.ssh.enabled";
    private static final File KEYS_FILE = new File(DIRECTORY, "authorized_keys");
    private static final File PASSWORD_FILE = new File(DIRECTORY, "password");
    private static final int HASH_ITERATIONS = 600_000;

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

        private Key(String line, String name, @Nullable String fingerprint) {
            this.line = line;
            this.name = name;
            this.fingerprint = fingerprint;
        }
    }

    /** Only the owner can write to the server's files. */
    static boolean isAllowedForUser() {
        return UserHandle.myUserId() == UserHandle.USER_SYSTEM;
    }

    static boolean isEnabled() {
        return SystemProperties.getBoolean(PROPERTY_SSH_ENABLED, false);
    }

    static void setEnabled(Context context, boolean enabled) {
        SystemProperties.set(PROPERTY_SSH_ENABLED, enabled ? "1" : "0");
        SshAccessNotifier.update(context);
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
            while (fields.hasRemaining()) {
                final int length = fields.remaining() < Integer.BYTES ? -1 : fields.getInt();
                if (length < 0 || length > fields.remaining()) {
                    return null;
                }
                fields.position(fields.position() + length);
            }
            final String name = parts.length < 3 ? "" : parts[2].replaceAll("\\p{Cntrl}", " ");
            final byte[] digest = MessageDigest.getInstance("SHA-256").digest(blob);
            return new Key((parts[0] + " " + parts[1] + " " + name).strip(), name.strip(),
                    "SHA256:" + Base64.getEncoder().withoutPadding().encodeToString(digest));
        } catch (IllegalArgumentException | GeneralSecurityException e) {
            return null;
        }
    }

    /** Returns every line that sshd would try, including those with options. */
    @NonNull
    static List<Key> readKeys() throws IOException {
        final List<Key> keys = new ArrayList<>();
        for (String line : readLines()) {
            if (line.isBlank() || line.stripLeading().startsWith("#")) {
                continue;
            }
            final Key key = parsePublicKey(line);
            keys.add(new Key(line, key == null ? "" : key.name,
                    key == null ? null : key.fingerprint));
        }
        return keys;
    }

    /** Adds the keys that aren't in the file yet. */
    static void addKeys(List<Key> newKeys) throws IOException {
        final Set<String> known = new HashSet<>();
        for (Key key : readKeys()) {
            known.add(key.fingerprint);
        }
        final List<String> lines = readLines();
        for (Key key : newKeys) {
            if (known.add(key.fingerprint)) {
                lines.add(key.line);
            }
        }
        writeLines(lines);
    }

    static void removeKey(String line) throws IOException {
        final List<String> lines = readLines();
        lines.removeIf(line::equals);
        writeLines(lines);
    }

    static boolean hasPassword() {
        return PASSWORD_FILE.exists();
    }

    /** Saves a salted hash of the password. Slow on purpose, so not for the main thread. */
    static void setPassword(String password) throws IOException {
        final byte[] random = new byte[16];
        new SecureRandom().nextBytes(random);
        // sshd uses the text of the salt as it is in the file.
        final String salt = HexFormat.of().formatHex(random);
        final PBEKeySpec spec = new PBEKeySpec(password.toCharArray(),
                salt.getBytes(StandardCharsets.US_ASCII), HASH_ITERATIONS, 256 /* bits */);
        try {
            final byte[] hash = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                    .generateSecret(spec).getEncoded();
            write(PASSWORD_FILE, "pbkdf2-sha256 " + HASH_ITERATIONS + " " + salt + " "
                    + HexFormat.of().formatHex(hash) + "\n", 0640);
        } catch (GeneralSecurityException e) {
            throw new IOException(e);
        } finally {
            spec.clearPassword();
        }
    }

    static void clearPassword() throws IOException {
        Files.deleteIfExists(PASSWORD_FILE.toPath());
    }

    private static List<String> readLines() throws IOException {
        if (!KEYS_FILE.exists()) {
            return new ArrayList<>();
        }
        return new ArrayList<>(Files.readAllLines(KEYS_FILE.toPath()));
    }

    private static void writeLines(List<String> lines) throws IOException {
        // sshd reads this one as the user who logs in, so it is readable for all.
        write(KEYS_FILE, lines.isEmpty() ? "" : String.join("\n", lines) + "\n", 0644);
    }

    /** Replaces a file in one step, so sshd never sees half of it. */
    private static void write(File file, String text, int mode) throws IOException {
        final File temp = new File(DIRECTORY, file.getName() + ".new");
        try {
            try (FileOutputStream out = new FileOutputStream(temp)) {
                Os.fchmod(out.getFD(), mode);
                out.write(text.getBytes(StandardCharsets.UTF_8));
                if (!FileUtils.sync(out)) {
                    throw new IOException("Can't sync " + temp);
                }
            }
            Os.rename(temp.getPath(), file.getPath());
        } catch (ErrnoException e) {
            throw new IOException(e);
        } finally {
            temp.delete();
        }
    }
}
