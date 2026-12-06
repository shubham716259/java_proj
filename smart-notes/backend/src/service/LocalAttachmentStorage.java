package service;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.*;

/**
 * Disk-backed attachment storage intended for local development or mounted persistent volumes
 * (configured via ATTACHMENT_STORAGE_DIR). Never trusts unvalidated path segments.
 */
public class LocalAttachmentStorage implements AttachmentStorage {

    private final Path rootDir;
    private final boolean configured;

    public LocalAttachmentStorage(Path rootDir, boolean configured) {
        this.rootDir = rootDir != null ? rootDir.toAbsolutePath().normalize() : null;
        this.configured = configured && this.rootDir != null;
    }

    @Override
    public String getProviderName() {
        return "local";
    }

    @Override
    public boolean isConfigured() {
        return configured;
    }

    @Override
    public void put(String storageKey, byte[] content, String contentType) throws IOException {
        if (!configured) {
            throw new IOException("Attachment storage is not configured for persistent storage.");
        }
        Path target = resolveSafePath(storageKey);
        Files.createDirectories(target.getParent());
        Files.write(target, content, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);
    }

    @Override
    public InputStream open(String storageKey) throws IOException {
        if (!configured) {
            throw new IOException("Attachment storage is not configured.");
        }
        Path target = resolveSafePath(storageKey);
        if (!Files.exists(target) || !Files.isRegularFile(target)) {
            throw new NoSuchFileException("Attachment file missing in storage.");
        }
        return Files.newInputStream(target);
    }

    @Override
    public void delete(String storageKey) throws IOException {
        if (!configured) return;
        Path target = resolveSafePath(storageKey);
        Files.deleteIfExists(target);
    }

    private Path resolveSafePath(String storageKey) throws IOException {
        if (storageKey == null || storageKey.trim().isEmpty() || storageKey.contains("..")) {
            throw new IOException("Invalid attachment storage key.");
        }
        Path resolved = rootDir.resolve(storageKey).normalize();
        if (!resolved.startsWith(rootDir)) {
            throw new IOException("Path traversal detected in storage key.");
        }
        return resolved;
    }
}
