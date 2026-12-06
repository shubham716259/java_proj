package service;

import model.Note;
import model.Tag;

import java.util.*;

/**
 * Context-aware, deterministic, and explainable keyword & related-note recommendation engine.
 * Combines weighted signals from note title, tags, folder context, and plain-text content.
 * Does NOT claim AI usage; uses transparent rule-based frequency and overlap scoring.
 */
public class SuggestionService {

    private final HtmlSanitizerService sanitizer = new HtmlSanitizerService();

    private static final Set<String> STOP_WORDS = new HashSet<>(Arrays.asList(
            "a", "about", "above", "after", "again", "against", "all", "am", "an", "and",
            "any", "are", "aren", "as", "at", "be", "because", "been", "before", "being",
            "below", "between", "both", "but", "by", "can", "cannot", "could", "did", "do",
            "does", "doing", "don", "down", "during", "each", "few", "for", "from", "further",
            "had", "has", "have", "having", "he", "her", "here", "hers", "herself", "him",
            "himself", "his", "how", "i", "if", "in", "into", "is", "it", "its", "itself",
            "just", "me", "more", "most", "my", "myself", "no", "nor", "not", "now", "of",
            "off", "on", "once", "only", "or", "other", "ought", "our", "ours", "ourselves",
            "out", "over", "own", "same", "she", "should", "so", "some", "such", "than",
            "that", "the", "their", "theirs", "them", "themselves", "then", "there", "these",
            "they", "this", "those", "through", "to", "too", "under", "until", "up", "very",
            "was", "we", "were", "what", "when", "where", "which", "while", "who", "whom",
            "why", "with", "would", "you", "your", "yours", "yourself", "yourselves", "note",
            "notes", "using", "used", "also", "like", "make", "one", "two", "new", "get"
    ));

    /**
     * Explainable wrapper containing the related note and why it was suggested.
     */
    public static class RelatedNoteMatch {
        private final Note note;
        private final int score;
        private final List<String> reasons;

        public RelatedNoteMatch(Note note, int score, List<String> reasons) {
            this.note = note;
            this.score = score;
            this.reasons = reasons;
        }

        public Note getNote() {
            return note;
        }

        public int getScore() {
            return score;
        }

        public List<String> getReasons() {
            return reasons;
        }
    }

    /**
     * Legacy helper preserved for backward compatibility: extracts keywords from plain text.
     */
    public List<String> extractKeywords(String text) {
        if (text == null || text.trim().isEmpty()) {
            return Collections.emptyList();
        }
        Map<String, Integer> scores = new HashMap<>();
        addTokens(scores, text, 1);
        return topSortedKeys(scores, 6);
    }

    /**
     * Context-aware deterministic keyword extraction combining tags (+4), title (+3),
     * folder (+2), and plain-text body (+1).
     */
    public List<String> extractKeywords(Note note) {
        if (note == null) {
            return Collections.emptyList();
        }

        Map<String, Integer> scores = new HashMap<>();

        if (note.getTags() != null) {
            for (Tag tag : note.getTags()) {
                addTokens(scores, tag.getName(), 4);
            }
        }
        if (note.getTitle() != null) {
            addTokens(scores, note.getTitle(), 3);
        }
        if (note.getFolder() != null && note.getFolder().getName() != null) {
            addTokens(scores, note.getFolder().getName(), 2);
        }

        String plainBody = readableBody(note);
        addTokens(scores, plainBody, 1);

        return topSortedKeys(scores, 6);
    }

    /**
     * Deterministic context-aware related-note recommendations excluding the current note.
     */
    public List<RelatedNoteMatch> getRelatedNoteMatches(Note currentNote, List<Note> userNotes, List<String> keywords) {
        if (currentNote == null || userNotes == null || userNotes.isEmpty()) {
            return Collections.emptyList();
        }

        Set<String> kwSet = new HashSet<>();
        if (keywords != null) {
            for (String k : keywords) {
                kwSet.add(k.toLowerCase(Locale.ROOT));
            }
        }

        Set<String> currentTagNames = new HashSet<>();
        if (currentNote.getTags() != null) {
            for (Tag t : currentNote.getTags()) {
                if (t.getName() != null) {
                    currentTagNames.add(t.getName().toLowerCase(Locale.ROOT));
                }
            }
        }
        Integer currentFolderId = currentNote.getFolder() != null ? currentNote.getFolder().getId() : null;

        List<RelatedNoteMatch> matches = new ArrayList<>();

        for (Note candidate : userNotes) {
            if (candidate.getId() == currentNote.getId()) {
                continue; // Always exclude current note
            }

            int score = 0;
            List<String> reasons = new ArrayList<>();

            // 1. Shared tags (+5 each)
            List<String> sharedTags = new ArrayList<>();
            if (!currentTagNames.isEmpty() && candidate.getTags() != null) {
                for (Tag t : candidate.getTags()) {
                    if (t.getName() != null && currentTagNames.contains(t.getName().toLowerCase(Locale.ROOT))) {
                        sharedTags.add("#" + t.getName());
                        score += 5;
                    }
                }
            }
            if (!sharedTags.isEmpty()) {
                Collections.sort(sharedTags);
                reasons.add("Shared tag: " + String.join(", ", sharedTags));
            }

            // 2. Same folder context (+3)
            if (currentFolderId != null && candidate.getFolder() != null
                    && candidate.getFolder().getId() == currentFolderId) {
                score += 3;
                reasons.add("Same folder (" + candidate.getFolder().getName() + ")");
            }

            // 3. Keyword overlap in title (+3) and body (+1)
            Set<String> candTitleWords = tokenizeSet(candidate.getTitle());
            Set<String> candBodyWords = tokenizeSet(readableBody(candidate));
            List<String> matchedKws = new ArrayList<>();

            for (String kw : kwSet) {
                boolean inTitle = candTitleWords.contains(kw);
                boolean inBody = candBodyWords.contains(kw);
                if (inTitle || inBody) {
                    score += inTitle ? 3 : 1;
                    matchedKws.add(kw);
                }
            }
            if (!matchedKws.isEmpty()) {
                Collections.sort(matchedKws);
                reasons.add("Matching keywords: " + String.join(", ", matchedKws.subList(0, Math.min(3, matchedKws.size()))));
            }

            if (score > 0) {
                matches.add(new RelatedNoteMatch(candidate, score, reasons));
            }
        }

        matches.sort((a, b) -> {
            int scoreCmp = Integer.compare(b.getScore(), a.getScore());
            if (scoreCmp != 0) return scoreCmp;
            if (a.getNote().getUpdatedAt() != null && b.getNote().getUpdatedAt() != null) {
                int dateCmp = b.getNote().getUpdatedAt().compareTo(a.getNote().getUpdatedAt());
                if (dateCmp != 0) return dateCmp;
            }
            return Integer.compare(b.getNote().getId(), a.getNote().getId());
        });

        return matches.subList(0, Math.min(4, matches.size()));
    }

    public List<Note> getRelatedNotes(Note currentNote, List<Note> allNotes, List<String> keywords) {
        List<RelatedNoteMatch> matches = getRelatedNoteMatches(currentNote, allNotes, keywords);
        List<Note> related = new ArrayList<>();
        for (RelatedNoteMatch m : matches) {
            related.add(m.getNote());
        }
        return related;
    }

    private String readableBody(Note note) {
        if (note.getContent() != null && !note.getContent().isEmpty()) {
            return note.getContent();
        }
        if ("html".equalsIgnoreCase(note.getContentFormat()) && note.getContentHtml() != null) {
            return sanitizer.stripHtmlToText(note.getContentHtml());
        }
        return "";
    }

    private void addTokens(Map<String, Integer> scores, String rawText, int weight) {
        if (rawText == null || rawText.trim().isEmpty()) return;
        String cleaned = rawText.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9\\s]", " ");
        String[] words = cleaned.split("\\s+");
        for (String w : words) {
            String trimmed = w.trim();
            if (trimmed.length() > 2 && !STOP_WORDS.contains(trimmed) && !trimmed.matches("^\\d+$")) {
                scores.put(trimmed, scores.getOrDefault(trimmed, 0) + weight);
            }
        }
    }

    private Set<String> tokenizeSet(String rawText) {
        Set<String> set = new HashSet<>();
        if (rawText == null || rawText.trim().isEmpty()) return set;
        String cleaned = rawText.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9\\s]", " ");
        for (String w : cleaned.split("\\s+")) {
            String trimmed = w.trim();
            if (trimmed.length() > 2 && !STOP_WORDS.contains(trimmed)) {
                set.add(trimmed);
            }
        }
        return set;
    }

    private List<String> topSortedKeys(Map<String, Integer> scores, int limit) {
        List<Map.Entry<String, Integer>> entries = new ArrayList<>(scores.entrySet());
        entries.sort((a, b) -> {
            int cmp = Integer.compare(b.getValue(), a.getValue());
            return cmp != 0 ? cmp : a.getKey().compareTo(b.getKey());
        });
        List<String> result = new ArrayList<>();
        for (int i = 0; i < Math.min(limit, entries.size()); i++) {
            result.add(entries.get(i).getKey());
        }
        return result;
    }
}
