package service;

import model.Note;
import model.Tag;

import java.sql.Timestamp;
import java.util.*;

/**
 * Service for in-memory keyword search, relevance scoring, and sorting.
 * Handles both plain-text notes and rich HTML notes cleanly.
 */
public class SearchService {

    private final HtmlSanitizerService sanitizer = new HtmlSanitizerService();

    public static class SearchResult {
        private final Note note;
        private final int score;

        public SearchResult(Note note, int score) {
            this.note = note;
            this.score = score;
        }

        public Note getNote() {
            return note;
        }

        public int getScore() {
            return score;
        }
    }

    public List<Note> searchAndFilter(List<Note> notes, String query, int folderId, int tagId,
                                      String sortBy, String order) {
        List<Note> filtered = new ArrayList<>();

        for (Note n : notes) {
            if (folderId > 0) {
                if (n.getFolder() == null || n.getFolder().getId() != folderId) {
                    continue;
                }
            }
            if (tagId > 0) {
                boolean hasTag = false;
                if (n.getTags() != null) {
                    for (Tag t : n.getTags()) {
                        if (t.getId() == tagId) {
                            hasTag = true;
                            break;
                        }
                    }
                }
                if (!hasTag) {
                    continue;
                }
            }
            filtered.add(n);
        }

        if (query != null && !query.trim().isEmpty()) {
            String lowerQuery = query.trim().toLowerCase(Locale.ROOT);
            String[] terms = lowerQuery.split("\\s+");
            List<SearchResult> scored = new ArrayList<>();

            for (Note n : filtered) {
                int score = calculateScore(n, terms);
                if (score > 0) {
                    scored.add(new SearchResult(n, score));
                }
            }

            scored.sort((a, b) -> {
                if (a.getNote().isPinned() != b.getNote().isPinned()) {
                    return b.getNote().isPinned() ? 1 : -1;
                }
                if (a.getScore() != b.getScore()) {
                    return Integer.compare(b.getScore(), a.getScore());
                }
                if (a.getNote().getUpdatedAt() != null && b.getNote().getUpdatedAt() != null) {
                    return b.getNote().getUpdatedAt().compareTo(a.getNote().getUpdatedAt());
                }
                return Integer.compare(b.getNote().getId(), a.getNote().getId());
            });

            List<Note> result = new ArrayList<>();
            for (SearchResult sr : scored) {
                result.add(sr.getNote());
            }
            return result;
        }

        sortNotes(filtered, sortBy, order);
        return filtered;
    }

    private int calculateScore(Note note, String[] terms) {
        String title = note.getTitle() != null ? note.getTitle().toLowerCase(Locale.ROOT) : "";
        String content = readableText(note).toLowerCase(Locale.ROOT);
        StringBuilder tagJoined = new StringBuilder();
        if (note.getTags() != null) {
            for (Tag t : note.getTags()) {
                if (t.getName() != null) {
                    tagJoined.append(' ').append(t.getName().toLowerCase(Locale.ROOT));
                }
            }
        }
        String tagsText = tagJoined.toString();
        String folderText = (note.getFolder() != null && note.getFolder().getName() != null)
                ? note.getFolder().getName().toLowerCase(Locale.ROOT) : "";

        int totalScore = 0;
        for (String term : terms) {
            if (term.isEmpty()) continue;
            totalScore += countOccurrences(title, term) * 3;
            totalScore += countOccurrences(tagsText, term) * 2;
            totalScore += countOccurrences(folderText, term) * 2;
            totalScore += countOccurrences(content, term);
        }
        return totalScore;
    }

    private String readableText(Note note) {
        if (note.getContent() != null && !note.getContent().isEmpty()) {
            return note.getContent();
        }
        if ("html".equalsIgnoreCase(note.getContentFormat()) && note.getContentHtml() != null) {
            return sanitizer.stripHtmlToText(note.getContentHtml());
        }
        return "";
    }

    private int countOccurrences(String text, String term) {
        if (text.isEmpty() || term.isEmpty()) return 0;
        int count = 0;
        int idx = 0;
        while ((idx = text.indexOf(term, idx)) != -1) {
            count++;
            idx += term.length();
        }
        return count;
    }

    public void sortNotes(List<Note> notes, String sortBy, String order) {
        boolean isAsc = "asc".equalsIgnoreCase(order);
        boolean byTitle = "title".equalsIgnoreCase(sortBy);

        notes.sort((a, b) -> {
            if (a.isPinned() != b.isPinned()) {
                return b.isPinned() ? 1 : -1;
            }
            if (byTitle) {
                String t1 = a.getTitle() != null ? a.getTitle() : "";
                String t2 = b.getTitle() != null ? b.getTitle() : "";
                int cmp = String.CASE_INSENSITIVE_ORDER.compare(t1, t2);
                return isAsc ? cmp : -cmp;
            }
            Timestamp d1 = a.getUpdatedAt();
            Timestamp d2 = b.getUpdatedAt();
            if (d1 == null && d2 == null) return Integer.compare(b.getId(), a.getId());
            if (d1 == null) return 1;
            if (d2 == null) return -1;
            int cmp = d1.compareTo(d2);
            return isAsc ? cmp : -cmp;
        });
    }

    public List<String> getRelatedSearches(List<Note> results, String originalQuery) {
        if (results == null || results.isEmpty()) return Collections.emptyList();

        Set<String> queryWords = new HashSet<>();
        if (originalQuery != null) {
            for (String w : originalQuery.toLowerCase(Locale.ROOT).split("\\s+")) {
                queryWords.add(w.trim());
            }
        }

        Map<String, Integer> freq = new HashMap<>();
        SuggestionService sugg = new SuggestionService();
        for (Note n : results) {
            List<String> keywords = sugg.extractKeywords(n);
            for (String kw : keywords) {
                if (!queryWords.contains(kw)) {
                    freq.put(kw, freq.getOrDefault(kw, 0) + 1);
                }
            }
        }

        List<Map.Entry<String, Integer>> list = new ArrayList<>(freq.entrySet());
        list.sort((a, b) -> {
            int cmp = Integer.compare(b.getValue(), a.getValue());
            return cmp != 0 ? cmp : a.getKey().compareTo(b.getKey());
        });

        List<String> related = new ArrayList<>();
        for (int i = 0; i < Math.min(5, list.size()); i++) {
            related.add(list.get(i).getKey());
        }
        return related;
    }
}
