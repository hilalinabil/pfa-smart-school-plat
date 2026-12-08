package com.pfaPrjt.services.document.service.impl;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Clock;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.UUID;
import java.util.regex.Pattern;

import org.springframework.stereotype.Component;

import com.pfaPrjt.services.document.config.DocumentProperties;
import com.pfaPrjt.services.document.service.DocumentStorage;

/**
 * Files on the local filesystem under {@code documents.storage.path}. Keys look like
 * {@code 2026/12/<uuid>}: never derived from the user's filename, so no path tricks are possible.
 * A file is written under a temporary name and moved into place, so readers (the Ingestion
 * Worker) never see a partial file.
 */
@Component
public class LocalFileStorage implements DocumentStorage {

    private static final Pattern KEY = Pattern.compile("^\\d{4}/\\d{2}/[0-9a-f-]{36}$");
    private static final DateTimeFormatter FOLDER = DateTimeFormatter.ofPattern("yyyy/MM").withZone(ZoneOffset.UTC);

    private final Path root;
    private final Clock clock;

    public LocalFileStorage(DocumentProperties properties, Clock clock) throws IOException {
        this.root = Path.of(properties.storage().path()).toAbsolutePath().normalize();
        this.clock = clock;
        Files.createDirectories(root);
    }

    @Override
    public String store(InputStream content, String filename, String contentType) {
        String key = FOLDER.format(clock.instant()) + "/" + UUID.randomUUID();
        Path target = resolve(key);
        Path temporary = target.resolveSibling(target.getFileName() + ".part");
        try {
            Files.createDirectories(target.getParent());
            Files.copy(content, temporary);
            Files.move(temporary, target, StandardCopyOption.ATOMIC_MOVE);
            return key;
        } catch (IOException e) {
            deleteQuietly(temporary);
            throw new UncheckedIOException("Could not store file", e);
        }
    }

    @Override
    public InputStream load(String storageKey) {
        try {
            return Files.newInputStream(resolve(storageKey));
        } catch (IOException e) {
            throw new UncheckedIOException("Could not read file " + storageKey, e);
        }
    }

    @Override
    public void delete(String storageKey) {
        try {
            Files.deleteIfExists(resolve(storageKey));
        } catch (IOException e) {
            throw new UncheckedIOException("Could not delete file " + storageKey, e);
        }
    }

    private Path resolve(String storageKey) {
        if (storageKey == null || !KEY.matcher(storageKey).matches()) {
            throw new IllegalArgumentException("Invalid storage key");
        }
        return root.resolve(storageKey);
    }

    private static void deleteQuietly(Path path) {
        try {
            Files.deleteIfExists(path);
        } catch (IOException ignored) {
            // best effort: a leftover .part file is harmless
        }
    }
}
