/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 SkyBlock Simplified GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.core.config;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Keeps a config file recoverable when the PC dies mid-write (2026-12-01: a crash left
 * {@code config.json} as garbage, the load fell back to defaults and the next save erased it).
 *
 * <ul>
 *   <li><b>Atomic writes</b>: the new text goes to a {@code .tmp} sibling, is flushed to disk, then
 *       moved over the target in one step. A crash leaves either the old file or the new one.</li>
 *   <li><b>Two alternating backups</b> ({@code .bak1}, {@code .bak2}): every few minutes the older
 *       slot gets a copy of the current file, and only if that file parses. A crash during a backup
 *       can damage at most that one slot; the other one and the main file are untouched.</li>
 *   <li><b>Never alongside a save</b>: the caller runs backups on the same single IO thread as the
 *       config writes and only when no save happened recently - see {@link #due}.</li>
 * </ul>
 */
public final class ConfigBackups {

    /** How often a backup is taken. */
    static final long INTERVAL_MS = 5 * 60_000L;

    /** A backup waits until the config has been left alone this long, so it never lands mid-burst. */
    static final long QUIET_MS = 15_000L;

    private ConfigBackups() {
    }

    /** Whether a backup should be started now. */
    static boolean due(long now, long lastBackup, long lastSave) {
        return now - lastBackup >= INTERVAL_MS && now - lastSave >= QUIET_MS;
    }

    static Path slot(Path main, int n) {
        return main.resolveSibling(main.getFileName() + ".bak" + n);
    }

    /** Writes via a flushed temp file and an atomic rename. */
    static void writeAtomic(Path path, String text) throws IOException {
        Files.createDirectories(path.getParent());
        Path tmp = path.resolveSibling(path.getFileName() + ".tmp");
        try (FileChannel ch = FileChannel.open(tmp, StandardOpenOption.CREATE,
                StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE)) {
            ByteBuffer buf = ByteBuffer.wrap(text.getBytes(StandardCharsets.UTF_8));
            while (buf.hasRemaining()) {
                ch.write(buf);
            }
            ch.force(true);
        }
        try {
            Files.move(tmp, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(tmp, path, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    /** True when the text is a JSON object - the least a config file must be. */
    static boolean isValid(String text) {
        try {
            return JsonParser.parseString(text) instanceof JsonObject;
        } catch (RuntimeException e) {
            return false;
        }
    }

    /**
     * Copies {@code main} into the older backup slot, if {@code main} is valid.
     *
     * @return the slot written, or null when nothing was written
     */
    static Path backupNow(Path main) throws IOException {
        if (!Files.exists(main)) {
            return null;
        }
        String text = Files.readString(main, StandardCharsets.UTF_8);
        if (!isValid(text)) {
            return null; // never overwrite a good backup with a broken file
        }
        Path a = slot(main, 1);
        Path b = slot(main, 2);
        Path target;
        if (!Files.exists(a)) {
            target = a;
        } else if (!Files.exists(b)) {
            target = b;
        } else {
            target = Files.getLastModifiedTime(a).compareTo(Files.getLastModifiedTime(b)) <= 0 ? a : b;
        }
        writeAtomic(target, text);
        return target;
    }

    /** Existing backup slots, newest first. */
    static List<Path> backupsNewestFirst(Path main) {
        List<Path> out = new ArrayList<>();
        for (int n = 1; n <= 2; n++) {
            Path p = slot(main, n);
            if (Files.exists(p)) {
                out.add(p);
            }
        }
        out.sort(Comparator.comparing((Path p) -> {
            try {
                return Files.getLastModifiedTime(p).toMillis();
            } catch (IOException e) {
                return 0L;
            }
        }).reversed());
        return out;
    }

    /** Moves an unreadable file aside so nothing overwrites it; returns where it went. */
    static Path quarantine(Path main, long now) throws IOException {
        Path dest = main.resolveSibling(main.getFileName() + ".corrupt-" + now);
        Files.move(main, dest, StandardCopyOption.REPLACE_EXISTING);
        return dest;
    }
}
