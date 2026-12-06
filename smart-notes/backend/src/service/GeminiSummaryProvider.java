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
 * Native Google Gemini REST API summary provider implementing SummaryProvider.
 * Supports note text plus attached images, PDFs, and plain-text/markdown/CSV files.
 * Sends API credentials strictly via the x-goog-api-key header.
 */
public class GeminiSummaryProvider implements SummaryProvider {

    private static final String DEFAULT_BASE_URL = "https://generativelanguage.googleapis.com/v1beta";
    private static final String DEFAULT_MODEL = "gemini-3.5-flash-lite";

    private static final Set<String> TEXT_MIME_TYPES = new HashSet<>(Arrays.asList(
            "text/plain", "text/markdown", "text/csv", "application/json"
    ));
    private static final Set<String> MULTIMODAL_MIME_TYPES = new HashSet<>(Arrays.asList(
            "image/png", "image/jpeg", "image/webp", "image/gif", "application/pdf"
    ));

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
    public SummaryResult summarize(String title, String plainContent, List<String> tags, List<AttachmentInput> attachments) {
        if (!isConfigured()) {
            return SummaryResult.notConfigured(getProviderName());
        }

        String trimmedBody = plainContent != null ? plainContent.trim() : "";
        List<AttachmentInput> safeAttachments = attachments != null ? attachments : Collections.emptyList();

        if (trimmedBody.length() > 15000) {
            trimmedBody = trimmedBody.substring(0, 15000);
        }

        StringBuilder attachmentTextSection = new StringBuilder();
        List<AttachmentInput> binaryParts = new ArrayList<>();

        for (AttachmentInput att : safeAttachments) {
            if (att == null || att.getData() == null || att.getData().length == 0) continue;
            String mime = att.getContentType() != null ? att.getContentType().toLowerCase(Locale.ROOT) : "";
            if (TEXT_MIME_TYPES.contains(mime)) {
                String decoded = new String(att.getData(), StandardCharsets.UTF_8).trim();
                if (!decoded.isEmpty()) {
                    if (decoded.length() > 8000) {
                        decoded = decoded.substring(0, 8000);
                    }
                    attachmentTextSection.append("\n--- Attached file: ")
                            .append(att.getFilename())
                            .append(" ---\n")
                            .append(decoded)
                            .append("\n");
                }
            } else if (MULTIMODAL_MIME_TYPES.contains(mime)) {
                binaryParts.add(att);
            }
        }

        if (trimmedBody.isEmpty() && attachmentTextSection.length() == 0 && binaryParts.isEmpty()) {
            return SummaryResult.error(getProviderName(),
                    "Cannot summarize an empty note without text or supported attachments (PNG, JPG, WEBP, GIF, PDF, TXT, MD, CSV).");
        }

        try {
            String tagContext = (tags != null && !tags.isEmpty()) ? String.join(", ", tags) : "none";
            StringBuilder promptSb = new StringBuilder();
            promptSb.append("Summarize the following study note and any attached formula sheets, images, or documents ")
                    .append("concisely in clear bullet points (use plain bullet symbol '-' or '•', no markdown '**' bold syntax). ")
                    .append("Extract key concepts, definitions, or formulas actually present in the note and attachments.\n\n")
                    .append("Title: ").append(title != null ? title : "").append("\n")
                    .append("Tags: ").append(tagContext).append("\n\n")
                    .append("Note Content:\n")
                    .append(trimmedBody.isEmpty() ? "(no written body; refer to attached files)" : trimmedBody);

            if (attachmentTextSection.length() > 0) {
                promptSb.append("\n\nAttached Text Documents:").append(attachmentTextSection);
            }
            if (!binaryParts.isEmpty()) {
                promptSb.append("\n\nAttached Images/PDFs included below:");
                for (AttachmentInput b : binaryParts) {
                    promptSb.append("\n- ").append(b.getFilename()).append(" (").append(b.getContentType()).append(")");
                }
            }

            JsonObject sysPart = new JsonObject();
            sysPart.addProperty("text",
                    "You are a concise study assistant. Summarize only what is present in the note and attached files without inventing facts.");
            JsonArray sysParts = new JsonArray();
            sysParts.add(sysPart);
            JsonObject sysInstruction = new JsonObject();
            sysInstruction.add("parts", sysParts);

            JsonArray userParts = new JsonArray();
            JsonObject textPart = new JsonObject();
            textPart.addProperty("text", promptSb.toString());
            userParts.add(textPart);

            for (AttachmentInput bin : binaryParts) {
                JsonObject inlineData = new JsonObject();
                inlineData.addProperty("mimeType", bin.getContentType());
                inlineData.addProperty("data", Base64.getEncoder().encodeToString(bin.getData()));

                JsonObject binPart = new JsonObject();
                binPart.add("inlineData", inlineData);
                userParts.add(binPart);
            }

            JsonObject userContent = new JsonObject();
            userContent.addProperty("role", "user");
            userContent.add("parts", userParts);

            JsonArray contents = new JsonArray();
            contents.add(userContent);

            JsonObject generationConfig = new JsonObject();
            generationConfig.addProperty("temperature", 0.3);
            generationConfig.addProperty("maxOutputTokens", 800);

            JsonObject payload = new JsonObject();
            payload.add("systemInstruction", sysInstruction);
            payload.add("contents", contents);
            payload.add("generationConfig", generationConfig);

            String endpoint = baseUrl + "/models/" + model + ":generateContent";

            HttpRequest request = HttpRequest.newBuilder(URI.create(endpoint))
                    .timeout(Duration.ofSeconds(40))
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
