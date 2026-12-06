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
import java.util.*;

/**
 * OpenAI-compatible Chat Completions summary provider.
 * Reads credentials strictly from environment variables (AI_SUMMARY_API_KEY,
 * AI_SUMMARY_API_URL, AI_SUMMARY_MODEL). Never fabricates a summary when
 * unconfigured or unreachable.
 */
public class OpenAiCompatibleSummaryProvider implements SummaryProvider {

    private static final Set<String> TEXT_MIME_TYPES = new HashSet<>(Arrays.asList(
            "text/plain", "text/markdown", "text/csv", "application/json"
    ));

    private final String apiKey;
    private final String apiUrl;
    private final String model;
    private final HttpClient httpClient;

    public OpenAiCompatibleSummaryProvider(String apiKey, String apiUrl, String model) {
        this.apiKey = apiKey != null ? apiKey.trim() : "";
        this.apiUrl = (apiUrl != null && !apiUrl.trim().isEmpty())
                ? apiUrl.trim()
                : "https://api.openai.com/v1/chat/completions";
        this.model = (model != null && !model.trim().isEmpty())
                ? model.trim()
                : "gpt-4o-mini";
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .build();
    }

    @Override
    public String getProviderName() {
        return "openai-compatible (" + model + ")";
    }

    @Override
    public boolean isConfigured() {
        return !apiKey.isEmpty();
    }

    @Override
    public SummaryResult summarize(String title, String plainContent, List<String> tags, List<AttachmentInput> attachments) {
        if (!isConfigured()) {
            return SummaryResult.notConfigured(getProviderName());
        }

        String trimmedBody = plainContent != null ? plainContent.trim() : "";
        if (trimmedBody.length() > 12000) {
            trimmedBody = trimmedBody.substring(0, 12000);
        }

        StringBuilder attachmentText = new StringBuilder();
        if (attachments != null) {
            for (AttachmentInput att : attachments) {
                if (att == null || att.getData() == null || att.getData().length == 0) continue;
                String mime = att.getContentType() != null ? att.getContentType().toLowerCase(Locale.ROOT) : "";
                if (TEXT_MIME_TYPES.contains(mime)) {
                    String decoded = new String(att.getData(), StandardCharsets.UTF_8).trim();
                    if (!decoded.isEmpty()) {
                        if (decoded.length() > 6000) decoded = decoded.substring(0, 6000);
                        attachmentText.append("\n--- Attached file: ")
                                .append(att.getFilename()).append(" ---\n")
                                .append(decoded).append("\n");
                    }
                }
            }
        }

        if (trimmedBody.isEmpty() && attachmentText.length() == 0) {
            return SummaryResult.error(getProviderName(), "Cannot summarize an empty note.");
        }

        try {
            String tagContext = (tags != null && !tags.isEmpty()) ? String.join(", ", tags) : "none";
            String userPrompt = "Summarize the following study/knowledge note concisely in clear bullet points " +
                    "highlighting key concepts and takeaways.\n\n" +
                    "Title: " + (title != null ? title : "") + "\n" +
                    "Tags: " + tagContext + "\n\n" +
                    "Content:\n" + trimmedBody +
                    (attachmentText.length() > 0 ? "\n\nAttached Text Documents:" + attachmentText : "");

            JsonObject sysMsg = new JsonObject();
            sysMsg.addProperty("role", "system");
            sysMsg.addProperty("content", "You are a concise study assistant. Summarize only what is in the note without inventing facts.");

            JsonObject usrMsg = new JsonObject();
            usrMsg.addProperty("role", "user");
            usrMsg.addProperty("content", userPrompt);

            JsonArray messages = new JsonArray();
            messages.add(sysMsg);
            messages.add(usrMsg);

            JsonObject payload = new JsonObject();
            payload.addProperty("model", model);
            payload.add("messages", messages);
            payload.addProperty("temperature", 0.3);
            payload.addProperty("max_tokens", 700);

            HttpRequest request = HttpRequest.newBuilder(URI.create(apiUrl))
                    .timeout(Duration.ofSeconds(25))
                    .header("Content-Type", "application/json")
                    .header("Authorization", "Bearer " + apiKey)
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
                        "AI summary provider returned HTTP " + response.statusCode() + detail);
            }

            JsonObject json = JsonParser.parseString(response.body()).getAsJsonObject();
            JsonArray choices = json.getAsJsonArray("choices");
            if (choices == null || choices.isEmpty()) {
                return SummaryResult.error(getProviderName(), "AI summary provider returned no summary text.");
            }
            JsonObject msg = choices.get(0).getAsJsonObject().getAsJsonObject("message");
            String summaryText = (msg != null && msg.has("content") && !msg.get("content").isJsonNull())
                    ? msg.get("content").getAsString().trim() : "";
            if (summaryText.isEmpty()) {
                return SummaryResult.error(getProviderName(), "AI summary provider returned an empty summary.");
            }

            return SummaryResult.ok(getProviderName(), summaryText);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return SummaryResult.error(getProviderName(), "AI summary request was interrupted.");
        } catch (Exception e) {
            return SummaryResult.error(getProviderName(), "Could not reach AI summary provider. Please try again later.");
        }
    }
}
