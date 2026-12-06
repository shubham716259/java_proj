package model;

import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Main entity representing a user-owned note.
 * Supports plain text or sanitized HTML rich-text content, attachments,
 * optional AI-generated summary, and optimistic concurrency versioning.
 */
public class Note {
    private int id;
    private transient int userId;
    private String title;
    private String content;
    private String contentFormat = "plain";
    private String contentHtml;
    private Folder folder;
    private Set<Tag> tags = new HashSet<>();
    private List<Attachment> attachments = new ArrayList<>();
    private String aiSummary;
    private Timestamp aiSummaryUpdatedAt;
    private boolean isPinned;
    private int version = 1;
    private Timestamp createdAt;
    private Timestamp updatedAt;

    public Note() {
    }

    public Note(int id, String title, String content, Folder folder, boolean isPinned,
                Timestamp createdAt, Timestamp updatedAt) {
        this.id = id;
        this.title = title;
        this.content = content;
        this.folder = folder;
        this.isPinned = isPinned;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    public int getId() {
        return id;
    }

    public void setId(int id) {
        this.id = id;
    }

    public int getUserId() {
        return userId;
    }

    public void setUserId(int userId) {
        this.userId = userId;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getContent() {
        return content;
    }

    public void setContent(String content) {
        this.content = content;
    }

    public String getContentFormat() {
        return contentFormat;
    }

    public void setContentFormat(String contentFormat) {
        this.contentFormat = (contentFormat != null && !contentFormat.isEmpty()) ? contentFormat : "plain";
    }

    public String getContentHtml() {
        return contentHtml;
    }

    public void setContentHtml(String contentHtml) {
        this.contentHtml = contentHtml;
    }

    public Folder getFolder() {
        return folder;
    }

    public void setFolder(Folder folder) {
        this.folder = folder;
    }

    public Set<Tag> getTags() {
        return tags;
    }

    public void setTags(Set<Tag> tags) {
        this.tags = (tags != null) ? tags : new HashSet<>();
    }

    public void addTag(Tag tag) {
        if (tag != null) {
            this.tags.add(tag);
        }
    }

    public List<Attachment> getAttachments() {
        return attachments;
    }

    public void setAttachments(List<Attachment> attachments) {
        this.attachments = (attachments != null) ? attachments : new ArrayList<>();
    }

    public String getAiSummary() {
        return aiSummary;
    }

    public void setAiSummary(String aiSummary) {
        this.aiSummary = aiSummary;
    }

    public Timestamp getAiSummaryUpdatedAt() {
        return aiSummaryUpdatedAt;
    }

    public void setAiSummaryUpdatedAt(Timestamp aiSummaryUpdatedAt) {
        this.aiSummaryUpdatedAt = aiSummaryUpdatedAt;
    }

    public boolean isPinned() {
        return isPinned;
    }

    public void setPinned(boolean pinned) {
        isPinned = pinned;
    }

    public int getVersion() {
        return version;
    }

    public void setVersion(int version) {
        this.version = version > 0 ? version : 1;
    }

    public Timestamp getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Timestamp createdAt) {
        this.createdAt = createdAt;
    }

    public Timestamp getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(Timestamp updatedAt) {
        this.updatedAt = updatedAt;
    }
}
