import React, { useRef, useState } from 'react';
import { uploadAttachment, deleteAttachment, getAttachmentUrl } from '../api';
import { formatFileSize, formatDateShort } from '../utils/htmlSanitizer';

/**
 * Displays and manages file attachments for a single user-owned note.
 */
export default function AttachmentsSection({
  noteId,
  attachments = [],
  capabilities = {},
  onAttachmentsChanged,
  onError,
}) {
  const fileInputRef = useRef(null);
  const [uploading, setUploading] = useState(false);
  const [deletingId, setDeletingId] = useState(null);
  const [localError, setLocalError] = useState(null);

  const storageEnabled = capabilities.attachmentStorageEnabled !== false;
  const maxBytes = capabilities.maxAttachmentBytes || 10 * 1024 * 1024;

  const handleFileSelect = async (e) => {
    const file = e.target.files?.[0];
    if (!file) return;
    setLocalError(null);

    if (file.size > maxBytes) {
      const msg = `File is too large (${formatFileSize(file.size)}). Maximum allowed is ${formatFileSize(maxBytes)}.`;
      setLocalError(msg);
      if (onError) onError(msg);
      e.target.value = '';
      return;
    }

    setUploading(true);
    try {
      await uploadAttachment(noteId, file);
      if (onAttachmentsChanged) onAttachmentsChanged();
    } catch (err) {
      const msg = err.message || 'Failed to upload attachment.';
      setLocalError(msg);
      if (onError) onError(msg);
    } finally {
      setUploading(false);
      e.target.value = '';
    }
  };

  const handleDelete = async (attachmentId) => {
    setDeletingId(attachmentId);
    setLocalError(null);
    try {
      await deleteAttachment(attachmentId);
      if (onAttachmentsChanged) onAttachmentsChanged();
    } catch (err) {
      const msg = err.message || 'Failed to delete attachment.';
      setLocalError(msg);
      if (onError) onError(msg);
    } finally {
      setDeletingId(null);
    }
  };

  return (
    <section className="attachments-section" aria-label="Attachments">
      <div className="attachments-header">
        <div>
          <div className="suggestions-heading" style={{ marginBottom: '2px' }}>
            Attachments {attachments.length > 0 ? `(${attachments.length})` : ''}
          </div>
          <div className="attachment-hint">
            PNG, JPG, WEBP, GIF, PDF, TXT, MD, CSV, JSON, DOC/DOCX &bull; Max {formatFileSize(maxBytes)}
          </div>
        </div>

        <div>
          <input
            ref={fileInputRef}
            type="file"
            className="sr-only"
            id="note-attachment-input"
            accept=".png,.jpg,.jpeg,.webp,.gif,.pdf,.txt,.md,.csv,.json,.doc,.docx"
            onChange={handleFileSelect}
            disabled={!storageEnabled || uploading}
          />
          <button
            type="button"
            className="btn btn-sm"
            onClick={() => fileInputRef.current?.click()}
            disabled={!storageEnabled || uploading}
          >
            <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
              <path d="m21.44 11.05-9.19 9.19a6 6 0 0 1-8.49-8.49l8.57-8.57A4 4 0 1 1 18 8.84l-8.59 8.57a2 2 0 0 1-2.83-2.83l8.49-8.48" />
            </svg>
            <span>{uploading ? 'Uploading...' : 'Attach file'}</span>
          </button>
        </div>
      </div>

      {!storageEnabled && (
        <div className="capability-notice">
          Persistent attachment storage is not configured on the server (set S3 env vars or a mounted persistent disk). Other note features remain available.
        </div>
      )}

      {localError && (
        <div className="alert alert-error" role="alert" style={{ marginBottom: '12px' }}>
          <span>{localError}</span>
          <button
            type="button"
            className="btn-text alert-close-btn"
            onClick={() => setLocalError(null)}
            aria-label="Dismiss attachment error"
          >
            &times;
          </button>
        </div>
      )}

      {attachments.length === 0 ? (
        <div className="attachment-empty">
          No files attached to this note yet.
        </div>
      ) : (
        <ul className="attachment-list">
          {attachments.map((att) => {
            const isImage = att.contentType && att.contentType.startsWith('image/');
            return (
              <li key={att.id} className="attachment-item">
                <div className="attachment-item-main">
                  {isImage ? (
                    <a href={getAttachmentUrl(att.id, true)} target="_blank" rel="noopener noreferrer" className="attachment-thumb-link">
                      <img
                        src={getAttachmentUrl(att.id, true)}
                        alt={att.originalFilename}
                        className="attachment-thumb"
                      />
                    </a>
                  ) : (
                    <span className="attachment-file-icon" aria-hidden="true">
                      <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
                        <path d="M14 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8z" />
                        <polyline points="14 2 14 8 20 8" />
                      </svg>
                    </span>
                  )}
                  <div className="attachment-meta">
                    <span className="attachment-name">{att.originalFilename}</span>
                    <span className="attachment-sub">
                      {formatFileSize(att.fileSize)} &bull; {formatDateShort(att.createdAt)}
                    </span>
                  </div>
                </div>
                <div className="attachment-actions">
                  <a
                    href={getAttachmentUrl(att.id, false)}
                    className="btn btn-sm"
                    download={att.originalFilename}
                  >
                    Download
                  </a>
                  <button
                    type="button"
                    className="btn btn-sm btn-danger"
                    onClick={() => handleDelete(att.id)}
                    disabled={deletingId === att.id}
                  >
                    {deletingId === att.id ? 'Removing...' : 'Remove'}
                  </button>
                </div>
              </li>
            );
          })}
        </ul>
      )}
    </section>
  );
}
