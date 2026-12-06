package service;

/**
 * Factory creating the configured AI SummaryProvider solely from environment variables.
 */
public class SummaryProviderFactory {

    public static SummaryProvider createFromEnv() {
        String apiKey = System.getenv("AI_SUMMARY_API_KEY");
        String apiUrl = System.getenv("AI_SUMMARY_API_URL");
        String model = System.getenv("AI_SUMMARY_MODEL");
        return new OpenAiCompatibleSummaryProvider(apiKey, apiUrl, model);
    }
}
