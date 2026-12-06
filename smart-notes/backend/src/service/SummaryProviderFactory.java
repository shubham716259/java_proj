package service;

import java.util.Locale;

/**
 * Factory selecting and configuring the AI SummaryProvider solely from environment variables.
 * Supports Google Gemini natively (GeminiSummaryProvider) as well as any OpenAI-compatible
 * provider (OpenAiCompatibleSummaryProvider).
 */
public class SummaryProviderFactory {

    public static SummaryProvider createFromEnv() {
        String provider = System.getenv("AI_SUMMARY_PROVIDER");
        String apiKey = System.getenv("AI_SUMMARY_API_KEY");
        if (isBlank(apiKey)) {
            apiKey = System.getenv("GEMINI_API_KEY");
        }
        String apiUrl = System.getenv("AI_SUMMARY_API_URL");
        String model = System.getenv("AI_SUMMARY_MODEL");

        if (shouldUseGemini(provider, apiKey, apiUrl, model)) {
            return new GeminiSummaryProvider(apiKey, apiUrl, model);
        }

        return new OpenAiCompatibleSummaryProvider(apiKey, apiUrl, model);
    }

    private static boolean shouldUseGemini(String provider, String apiKey, String apiUrl, String model) {
        if ("gemini".equalsIgnoreCase(trimOrEmpty(provider))) {
            return true;
        }
        if ("openai".equalsIgnoreCase(trimOrEmpty(provider))) {
            return false;
        }
        if (!isBlank(System.getenv("GEMINI_API_KEY")) && isBlank(System.getenv("AI_SUMMARY_API_KEY"))) {
            return true;
        }
        String lowerUrl = trimOrEmpty(apiUrl).toLowerCase(Locale.ROOT);
        if (lowerUrl.contains("generativelanguage.googleapis.com")) {
            return true;
        }
        String lowerModel = trimOrEmpty(model).toLowerCase(Locale.ROOT);
        if (lowerModel.startsWith("gemini")) {
            return true;
        }
        String trimmedKey = trimOrEmpty(apiKey);
        return trimmedKey.startsWith("AIza") || trimmedKey.startsWith("AQ.");
    }

    private static boolean isBlank(String s) {
        return s == null || s.trim().isEmpty();
    }

    private static String trimOrEmpty(String s) {
        return s == null ? "" : s.trim();
    }
}
