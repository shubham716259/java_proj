package service;

import java.util.Collections;
import java.util.List;

/**
 * Abstraction for AI-powered note summarization providers.
 * Allows plugging in external AI APIs via environment configuration
 * and supports optional attached images, PDFs, or text files.
 */
public interface SummaryProvider {

    class AttachmentInput {
        private final String filename;
        private final String contentType;
        private final byte[] data;

        public AttachmentInput(String filename, String contentType, byte[] data) {
            this.filename = filename;
            this.contentType = contentType;
            this.data = data;
        }

        public String getFilename() {
            return filename;
        }

        public String getContentType() {
            return contentType;
        }

        public byte[] getData() {
            return data;
        }
    }

    class SummaryResult {
        private final boolean success;
        private final boolean configured;
        private final String summary;
        private final String providerName;
        private final String errorMessage;

        public SummaryResult(boolean success, boolean configured, String summary, String providerName, String errorMessage) {
            this.success = success;
            this.configured = configured;
            this.summary = summary;
            this.providerName = providerName;
            this.errorMessage = errorMessage;
        }

        public static SummaryResult notConfigured(String providerName) {
            return new SummaryResult(false, false, null, providerName,
                    "AI summary service is not configured on the server. Set AI_SUMMARY_API_KEY to enable summaries.");
        }

        public static SummaryResult error(String providerName, String message) {
            return new SummaryResult(false, true, null, providerName, message);
        }

        public static SummaryResult ok(String providerName, String summary) {
            return new SummaryResult(true, true, summary, providerName, null);
        }

        public boolean isSuccess() {
            return success;
        }

        public boolean isConfigured() {
            return configured;
        }

        public String getSummary() {
            return summary;
        }

        public String getProviderName() {
            return providerName;
        }

        public String getErrorMessage() {
            return errorMessage;
        }
    }

    String getProviderName();

    boolean isConfigured();

    default SummaryResult summarize(String title, String plainContent, List<String> tags) {
        return summarize(title, plainContent, tags, Collections.emptyList());
    }

    SummaryResult summarize(String title, String plainContent, List<String> tags, List<AttachmentInput> attachments);
}
