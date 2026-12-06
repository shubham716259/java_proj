package service;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Server-side HTML allowlist sanitizer and plain-text extractor.
 * Never trusts client-side sanitization alone.
 */
public class HtmlSanitizerService {

    private static final Set<String> ALLOWED_TAGS = new HashSet<>(Arrays.asList(
            "p", "br", "strong", "b", "em", "i", "u", "s",
            "h1", "h2", "h3", "ul", "ol", "li", "blockquote", "pre", "code", "hr", "a"
    ));

    private static final Set<String> VOID_TAGS = new HashSet<>(Arrays.asList("br", "hr"));

    private static final Set<String> DROP_CONTENT_TAGS = new HashSet<>(Arrays.asList(
            "script", "style", "iframe", "object", "embed", "svg", "math", "noscript", "form", "textarea"
    ));

    private static final Pattern HREF_PATTERN = Pattern.compile(
            "(?i)\\bhref\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)'|([^\\s\"'=<>`]+))"
    );

    /**
     * Sanitizes rich HTML using a strict tag/attribute allowlist and stack-based tag balancing.
     */
    public String sanitize(String rawHtml) {
        if (rawHtml == null || rawHtml.trim().isEmpty()) {
            return "";
        }

        StringBuilder out = new StringBuilder();
        Deque<String> openStack = new ArrayDeque<>();
        int len = rawHtml.length();
        int i = 0;
        String droppingUntilEndTag = null;

        while (i < len) {
            int lt = rawHtml.indexOf('<', i);
            if (lt < 0) {
                if (droppingUntilEndTag == null) {
                    out.append(escapeText(rawHtml.substring(i)));
                }
                break;
            }

            if (lt > i && droppingUntilEndTag == null) {
                out.append(escapeText(rawHtml.substring(i, lt)));
            }

            int gt = findTagEnd(rawHtml, lt + 1);
            if (gt < 0) {
                if (droppingUntilEndTag == null) {
                    out.append(escapeText(rawHtml.substring(lt)));
                }
                break;
            }

            String token = rawHtml.substring(lt + 1, gt).trim();
            i = gt + 1;

            if (token.isEmpty() || token.startsWith("!") || token.startsWith("?")) {
                continue;
            }

            boolean isClosing = token.startsWith("/");
            String body = isClosing ? token.substring(1).trim() : token;
            if (!isClosing && body.endsWith("/")) {
                body = body.substring(0, body.length() - 1).trim();
            }

            int spaceIdx = -1;
            for (int k = 0; k < body.length(); k++) {
                if (Character.isWhitespace(body.charAt(k))) {
                    spaceIdx = k;
                    break;
                }
            }
            String tagName = (spaceIdx > 0 ? body.substring(0, spaceIdx) : body).toLowerCase(Locale.ROOT);
            String rawAttrs = (spaceIdx > 0 && !isClosing) ? body.substring(spaceIdx + 1) : "";

            if (droppingUntilEndTag != null) {
                if (isClosing && tagName.equals(droppingUntilEndTag)) {
                    droppingUntilEndTag = null;
                }
                continue;
            }

            if (!isClosing && DROP_CONTENT_TAGS.contains(tagName)) {
                droppingUntilEndTag = tagName;
                continue;
            }

            if (!ALLOWED_TAGS.contains(tagName)) {
                continue;
            }

            if (VOID_TAGS.contains(tagName)) {
                if (!isClosing) {
                    out.append('<').append(tagName).append('>');
                }
                continue;
            }

            if (isClosing) {
                if (openStack.contains(tagName)) {
                    while (!openStack.isEmpty()) {
                        String top = openStack.pop();
                        out.append("</").append(top).append('>');
                        if (top.equals(tagName)) {
                            break;
                        }
                    }
                }
            } else {
                if ("a".equals(tagName)) {
                    String safeHref = extractSafeHref(rawAttrs);
                    if (safeHref != null) {
                        out.append("<a href=\"").append(escapeAttr(safeHref))
                           .append("\" target=\"_blank\" rel=\"noopener noreferrer\">");
                        openStack.push("a");
                    }
                } else {
                    out.append('<').append(tagName).append('>');
                    openStack.push(tagName);
                }
            }
        }

        while (!openStack.isEmpty()) {
            out.append("</").append(openStack.pop()).append('>');
        }

        return out.toString().trim();
    }

    /**
     * Converts sanitized/raw HTML into clean readable plain text for search, snippets, and keywords.
     */
    public String stripHtmlToText(String html) {
        if (html == null || html.isEmpty()) {
            return "";
        }
        String text = html
                .replaceAll("(?is)<(script|style)[^>]*>.*?</\\1>", " ")
                .replaceAll("(?i)<br\\s*/?>", "\n")
                .replaceAll("(?i)</(p|div|li|h1|h2|h3|blockquote|pre|tr)>", "\n")
                .replaceAll("<[^>]+>", " ");
        text = unescapeEntities(text);
        return text.replaceAll("[ \\t\\x0B\\f\\r]+", " ")
                   .replaceAll("\\n{3,}", "\n\n")
                   .trim();
    }

    private int findTagEnd(String s, int start) {
        char quote = 0;
        for (int idx = start; idx < s.length(); idx++) {
            char c = s.charAt(idx);
            if (quote != 0) {
                if (c == quote) quote = 0;
            } else {
                if (c == '"' || c == '\'') {
                    quote = c;
                } else if (c == '>') {
                    return idx;
                }
            }
        }
        return -1;
    }

    private String extractSafeHref(String rawAttrs) {
        if (rawAttrs == null || rawAttrs.isEmpty()) return null;
        Matcher m = HREF_PATTERN.matcher(rawAttrs);
        if (!m.find()) return null;

        String rawUrl = m.group(1) != null ? m.group(1)
                : (m.group(2) != null ? m.group(2) : m.group(3));
        if (rawUrl == null) return null;

        String decoded = unescapeEntities(rawUrl).replaceAll("[\\u0000-\\u001F\\s]+", "").trim();
        String lower = decoded.toLowerCase(Locale.ROOT);
        if (lower.startsWith("http://") || lower.startsWith("https://") || lower.startsWith("mailto:")) {
            return decoded;
        }
        return null;
    }

    private String escapeText(String s) {
        return s.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;");
    }

    private String escapeAttr(String s) {
        return s.replace("&", "&amp;")
                .replace("\"", "&quot;")
                .replace("<", "&lt;")
                .replace(">", "&gt;");
    }

    private String unescapeEntities(String s) {
        return s.replace("&nbsp;", " ")
                .replace("&amp;", "&")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&quot;", "\"")
                .replace("&#39;", "'")
                .replace("&#x27;", "'");
    }
}
