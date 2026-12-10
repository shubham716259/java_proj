package service;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/**
 * Pure JDK 17 S3-compatible object storage provider using AWS Signature V4.
 * Works with AWS S3, Cloudflare R2, Backblaze B2, Supabase Storage, or MinIO
 * using environment variables only (no SDK dependencies or hardcoded credentials).
 */
public class S3AttachmentStorage implements AttachmentStorage {

    private static final DateTimeFormatter AMZ_DATE_FMT =
            DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'").withZone(ZoneOffset.UTC);
    private static final DateTimeFormatter DATE_STAMP_FMT =
            DateTimeFormatter.ofPattern("yyyyMMdd").withZone(ZoneOffset.UTC);

    private final String endpoint;
    private final String region;
    private final String bucket;
    private final String accessKey;
    private final String secretKey;
    private final HttpClient httpClient;

    public S3AttachmentStorage(String endpoint, String region, String bucket,
                               String accessKey, String secretKey) {
        this.endpoint = normalizeEndpoint(endpoint);
        String cleanRegion = trimOrEmpty(region);
        this.region = !cleanRegion.isEmpty() ? cleanRegion : "us-east-1";
        this.bucket = trimOrEmpty(bucket);
        this.accessKey = trimOrEmpty(accessKey);
        this.secretKey = trimOrEmpty(secretKey);
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(15))
                .build();
    }

    @Override
    public String getProviderName() {
        return "s3";
    }

    @Override
    public boolean isConfigured() {
        return !isBlank(endpoint) && !isBlank(bucket) && !isBlank(accessKey) && !isBlank(secretKey);
    }

    @Override
    public void put(String storageKey, byte[] content, String contentType) throws IOException {
        if (!isConfigured()) {
            throw new IOException("S3 attachment storage is not configured.");
        }
        try {
            HttpRequest request = buildSignedRequest("PUT", storageKey, content, contentType);
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                String detail = summarizeS3Error(response.body());
                System.err.println("S3 PUT error HTTP " + response.statusCode() + " for key " + storageKey + ": " + response.body());
                throw new IOException("S3 upload failed (HTTP " + response.statusCode() + ")" + (detail.isEmpty() ? "" : ": " + detail));
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("S3 upload interrupted", e);
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException("S3 upload error: " + e.getMessage(), e);
        }
    }

    @Override
    public InputStream open(String storageKey) throws IOException {
        if (!isConfigured()) {
            throw new IOException("S3 attachment storage is not configured.");
        }
        try {
            HttpRequest request = buildSignedRequest("GET", storageKey, new byte[0], null);
            HttpResponse<InputStream> response = httpClient.send(request, HttpResponse.BodyHandlers.ofInputStream());
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                response.body().close();
                throw new IOException("S3 download failed with status " + response.statusCode());
            }
            return response.body();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("S3 download interrupted", e);
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException("S3 download error: " + e.getMessage(), e);
        }
    }

    @Override
    public void delete(String storageKey) throws IOException {
        if (!isConfigured()) return;
        try {
            HttpRequest request = buildSignedRequest("DELETE", storageKey, new byte[0], null);
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 204 && (response.statusCode() < 200 || response.statusCode() >= 300)
                    && response.statusCode() != 404) {
                String detail = summarizeS3Error(response.body());
                System.err.println("S3 DELETE error HTTP " + response.statusCode() + " for key " + storageKey + ": " + response.body());
                throw new IOException("S3 delete failed (HTTP " + response.statusCode() + ")" + (detail.isEmpty() ? "" : ": " + detail));
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("S3 delete interrupted", e);
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException("S3 delete error: " + e.getMessage(), e);
        }
    }

    private HttpRequest buildSignedRequest(String method, String storageKey, byte[] payload, String contentType) throws Exception {
        ZonedDateTime now = ZonedDateTime.now(ZoneOffset.UTC);
        String amzDate = AMZ_DATE_FMT.format(now);
        String dateStamp = DATE_STAMP_FMT.format(now);

        String objectPath = "/" + encodePathSegment(bucket) + "/" + encodeKeyPath(storageKey);
        URI targetUri = URI.create(endpoint + objectPath);
        String canonicalUri = (targetUri.getRawPath() != null && !targetUri.getRawPath().isEmpty())
                ? targetUri.getRawPath()
                : "/";
        String hostHeader = targetUri.getHost() + (targetUri.getPort() > 0 ? ":" + targetUri.getPort() : "");

        String payloadHash = sha256Hex(payload);

        StringBuilder canonicalHeaders = new StringBuilder();
        StringBuilder signedHeaders = new StringBuilder();
        if (contentType != null && !contentType.isEmpty()) {
            canonicalHeaders.append("content-type:").append(contentType).append("\n");
            signedHeaders.append("content-type;");
        }
        canonicalHeaders.append("host:").append(hostHeader).append("\n")
                .append("x-amz-content-sha256:").append(payloadHash).append("\n")
                .append("x-amz-date:").append(amzDate).append("\n");
        signedHeaders.append("host;x-amz-content-sha256;x-amz-date");

        String canonicalRequest = method + "\n"
                + canonicalUri + "\n"
                + "\n"
                + canonicalHeaders + "\n"
                + signedHeaders + "\n"
                + payloadHash;

        String credentialScope = dateStamp + "/" + region + "/s3/aws4_request";
        String stringToSign = "AWS4-HMAC-SHA256\n"
                + amzDate + "\n"
                + credentialScope + "\n"
                + sha256Hex(canonicalRequest.getBytes(StandardCharsets.UTF_8));

        byte[] signingKey = getSignatureKey(secretKey, dateStamp, region, "s3");
        String signature = bytesToHex(hmacSha256(signingKey, stringToSign));

        String authHeader = "AWS4-HMAC-SHA256 Credential=" + accessKey + "/" + credentialScope
                + ", SignedHeaders=" + signedHeaders
                + ", Signature=" + signature;

        HttpRequest.Builder builder = HttpRequest.newBuilder(targetUri)
                .timeout(Duration.ofSeconds(30))
                .header("x-amz-date", amzDate)
                .header("x-amz-content-sha256", payloadHash)
                .header("Authorization", authHeader);

        if (contentType != null && !contentType.isEmpty()) {
            builder.header("Content-Type", contentType);
        }

        switch (method) {
            case "PUT":
                builder.PUT(HttpRequest.BodyPublishers.ofByteArray(payload));
                break;
            case "DELETE":
                builder.DELETE();
                break;
            default:
                builder.GET();
                break;
        }
        return builder.build();
    }

    private static byte[] getSignatureKey(String key, String dateStamp, String regionName, String serviceName) throws Exception {
        byte[] kSecret = ("AWS4" + key).getBytes(StandardCharsets.UTF_8);
        byte[] kDate = hmacSha256(kSecret, dateStamp);
        byte[] kRegion = hmacSha256(kDate, regionName);
        byte[] kService = hmacSha256(kRegion, serviceName);
        return hmacSha256(kService, "aws4_request");
    }

    private static byte[] hmacSha256(byte[] key, String data) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(key, "HmacSHA256"));
        return mac.doFinal(data.getBytes(StandardCharsets.UTF_8));
    }

    private static String sha256Hex(byte[] data) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        return bytesToHex(md.digest(data));
    }

    private static String bytesToHex(byte[] bytes) {
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            sb.append(String.format(Locale.ROOT, "%02x", b & 0xff));
        }
        return sb.toString();
    }

    private static String normalizeEndpoint(String raw) {
        if (raw == null) return "";
        String trimmed = raw.trim();
        while (trimmed.endsWith("/")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        return trimmed;
    }

    private static String encodeKeyPath(String key) {
        String[] parts = key.split("/");
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < parts.length; i++) {
            if (i > 0) sb.append("/");
            sb.append(encodePathSegment(parts[i]));
        }
        return sb.toString();
    }

    private static String encodePathSegment(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8).replace("+", "%20");
    }

    private static String summarizeS3Error(String body) {
        if (body == null || body.trim().isEmpty()) return "";
        String code = extractXmlTag(body, "Code");
        String msg = extractXmlTag(body, "Message");
        if (!code.isEmpty() && !msg.isEmpty()) return code + " - " + msg;
        if (!msg.isEmpty()) return msg;
        if (!code.isEmpty()) return code;
        String trimmed = body.trim().replaceAll("\\s+", " ");
        return trimmed.length() > 160 ? trimmed.substring(0, 160) + "..." : trimmed;
    }

    private static String extractXmlTag(String xml, String tag) {
        String open = "<" + tag + ">";
        String close = "</" + tag + ">";
        int s = xml.indexOf(open);
        int e = xml.indexOf(close);
        if (s >= 0 && e > s + open.length()) {
            return xml.substring(s + open.length(), e).trim();
        }
        return "";
    }

    private static String trimOrEmpty(String s) {
        return s == null ? "" : s.trim();
    }

    private static boolean isBlank(String s) {
        return s == null || s.trim().isEmpty();
    }
}
