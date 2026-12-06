package service;

import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * Resolves attachment storage strictly from environment variables.
 * Prevents silent use of ephemeral container filesystems on cloud hosts like Render
 * unless a persistent volume (ATTACHMENT_STORAGE_DIR) or S3 storage is explicitly configured.
 */
public class AttachmentStorageFactory {

    public static AttachmentStorage createFromEnv() {
        String provider = System.getenv("ATTACHMENT_STORAGE_PROVIDER");
        String s3Endpoint = System.getenv("ATTACHMENT_S3_ENDPOINT");
        String s3Region = System.getenv("ATTACHMENT_S3_REGION");
        String s3Bucket = System.getenv("ATTACHMENT_S3_BUCKET");
        String s3AccessKey = System.getenv("ATTACHMENT_S3_ACCESS_KEY");
        String s3SecretKey = System.getenv("ATTACHMENT_S3_SECRET_KEY");

        if ("disabled".equalsIgnoreCase(provider)) {
            return new LocalAttachmentStorage(null, false);
        }

        if ("s3".equalsIgnoreCase(provider)
                || (!isBlank(s3Endpoint) && !isBlank(s3Bucket) && !isBlank(s3AccessKey) && !isBlank(s3SecretKey))) {
            return new S3AttachmentStorage(s3Endpoint, s3Region, s3Bucket, s3AccessKey, s3SecretKey);
        }

        String configuredDir = System.getenv("ATTACHMENT_STORAGE_DIR");
        boolean isCloudContainer = "true".equalsIgnoreCase(System.getenv("RENDER"))
                || "true".equalsIgnoreCase(System.getenv("CONTAINER_EPHEMERAL"));

        if (!isBlank(configuredDir)) {
            Path dir = Paths.get(configuredDir.trim());
            return new LocalAttachmentStorage(dir, true);
        }

        if (isCloudContainer) {
            System.out.println("Notice: Attachment storage disabled in cloud container until S3 env vars or persistent ATTACHMENT_STORAGE_DIR is configured.");
            return new LocalAttachmentStorage(null, false);
        }

        // Local workstation development default
        return new LocalAttachmentStorage(Paths.get("data", "attachments"), true);
    }

    private static boolean isBlank(String s) {
        return s == null || s.trim().isEmpty();
    }
}
