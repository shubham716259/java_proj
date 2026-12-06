package service;

import java.io.IOException;
import java.io.InputStream;

/**
 * Pluggable persistent storage interface for note file attachments.
 */
public interface AttachmentStorage {

    String getProviderName();

    boolean isConfigured();

    void put(String storageKey, byte[] content, String contentType) throws IOException;

    InputStream open(String storageKey) throws IOException;

    void delete(String storageKey) throws IOException;
}
