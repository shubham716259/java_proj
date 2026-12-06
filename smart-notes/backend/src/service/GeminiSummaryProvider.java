package service;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;

/**
 * Native Google Gemini REST API summary provider implementing SummaryProvider.
 * Sends API credentials in the x-goog-api-key header (never in URLs or React code).
 */
public class GeminiSummaryProvider implements SummaryProvider {

    private static final String DEFAULT_BASE_URL = "https://generativelanguage.googleapis.com/v1beta";
    private static final String DEFAULT_MODEL = "gemini-3.5-flash-lite";

    private final String apiKey;
    private final String baseUrl;
    private final String model;
    private final HttpClient httpClient;

    public GeminiSummaryProvider(String apiKey, String apiUrl, String model) {
        this.apiKey = apiKey != null ? apiKey.trim() : "";
        this.baseUrl = resolveBaseUrl(apiUrl);
        this.model = normalizeModel(model);
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .build();
    }

    @Override
    public String getProviderName() {
        return "gemini (" + model + ")";
    }

    @Override
    public boolean isConfigured() {
        return !apiKey.isEmpty();
    }

    @Override
    public SummaryResult summarize(String title, String plainContent, List<String> tags) {
        if (!isConfigured()) {
            return SummaryResult.notConfigured(getProviderName());
        }

        String trimmedBody = plainContent != null ? plainContent.trim() : "";
        if (trimmedBody.isEmpty()) {
            return SummaryResult.error(getProviderName(), "Cannot summarize an empty note.");
        }

        if (trimmedBody.length() > 15000) {
            trimmedBody = trimmedBody.substring(0, 15000);
        }

        try {
            String tagContext = (tags != null && !tags.isEmpty()) ? String.join(", ", tags) : "none";
            String userPrompt = "Summarize the following study/knowledge note concisely in 3-5 clear bullet points " +
                    "highlighting key concepts and takeaways.\n\n" +
                    "Title: " + (title != null ? title : "") + "\n" +
                    "Tags: " + tagContext + "\n\n" +
                    "Content:\n" + trimmedBody;

            JsonObject sysPart = new JsonObject();
            sysPart.addProperty("text", "You are a concise study assistant. Summarize only what is present in the note without inventing facts.");
            JsonArray sysParts = new JsonArray();
            sysParts.add(sysPart);
            JsonObject sysInstruction = new JsonObject();
            sysInstruction.add("parts", sysParts);

            JsonObject userPart = new JsonObject();
            userPart.addProperty("text", userPrompt);
            JsonArray userParts = new JsonArray();
            userParts.add(userPart);
            JsonObject userContent = new JsonObject();
            userContent.addProperty("role", "user");
            userContent.add("parts", userParts);

            JsonArray contents = new JsonArray();
            contents.add(userContent);

            JsonObject generationConfig = new JsonObject();
            generationConfig.addProperty("temperature", 0.3);
            generationConfig.addProperty("maxOutputTokens", 700);

            JsonObject payload = new JsonObject();
            payload.add("systemInstruction", sysInstruction);
            payload.add("contents", contents);
            payload.add("generationConfig", generationConfig);

            String endpoint = baseUrl + "/models/" + model + ":generateContent";

            HttpRequest request = HttpRequest.newBuilder(URI.create(endpoint))
                    .timeout(Duration.ofSeconds(25))
                    .header("Content-Type", "application/json")
                    .header("x-goog-api-key", apiKey)
                    .POST(HttpRequest.BodyPublishers.ofString(payload.toString(), StandardCharsets.UTF_8))
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                String detail = "";
                try {
                    JsonObject errJson = JsonParser.parseString(response.body()).getAsJsonObject();
                    if (errJson.has("error") && errJson.get("error").isJsonObject()) {
                        JsonObject errObj = errJson.getAsJsonObject("error");
                        if (errObj.has("message") && !errObj.get("message").isJsonNull()) {
                            detail = " (" + errObj.get("message").getAsString() + ")";
                        }
                    }
                } catch (Exception ignored) {
                }
                return SummaryResult.error(getProviderName(),
                        "Gemini API returned HTTP " + response.statusCode() + detail);
            }

            JsonObject json = JsonParser.parseString(response.body()).getAsJsonObject();
            JsonArray candidates = json.getAsJsonArray("candidates");
            if (candidates == null || candidates.isEmpty()) {
                return SummaryResult.error(getProviderName(), "Gemini API returned no summary candidates.");
            }

            JsonObject candidate = candidates.get(0).getAsJsonObject();
            JsonObject content = candidate.has("content") ? candidate.getAsJsonObject("content") : null;
            JsonArray parts = (content != null && content.has("parts")) ? content.getAsJsonArray("parts") : null;
            if (parts == null || parts.isEmpty()) {
                return SummaryResult.error(getProviderName(), "Gemini API returned an empty summary.");
            }

            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < parts.size(); i++) {
                JsonObject p = parts.get(i).getAsJsonObject();
                if (p.has("text") && !p.get("text").isJsonNull()) {
                    sb.append(p.get("text").getAsString());
                }
            }
            String summaryText = sb.toString().trim();
            if (summaryText.isEmpty()) {
                return SummaryResult.error(getProviderName(), "Gemini API returned an empty summary.");
            }

            return SummaryResult.ok(getProviderName(), summaryText);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return SummaryResult.error(getProviderName(), "Gemini summary request was interrupted.");
        } catch (Exception e) {
            return SummaryResult.error(getProviderName(), "Could not reach Gemini API. Please try again later.");
        }
    }

    private String resolveBaseUrl(String rawUrl) {
        if (rawUrl == null || rawUrl.trim().isEmpty()) {
            return DEFAULT_BASE_URL;
        }
        String trimmed = rawUrl.trim();
        if (trimmed.contains("generativelanguage.googleapis.com")) {
            int idx = trimmed.indexOf("/v1");
            if (idx > 0) {
                int nextSlash = trimmed.indexOf('/', idx + 1);
                return nextSlash > 0 ? trimmed.substring(0, nextSlash) : trimmed;
            }
        }
        return DEFAULT_BASE_URL;
    }

    private String normalizeModel(String rawModel) {
        if (rawModel == null || rawModel.trim().isEmpty()) {
            return DEFAULT_MODEL;
        }
        String m = rawModel.trim();
        if (m.startsWith("models/")) {
            m = m.substring("models/".length());
        }
        return m.isEmpty() ? DEFAULT_MODEL : m;
    }
}
