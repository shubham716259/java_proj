import React, { useState, useEffect } from 'react';
import { useParams, useNavigate, useSearchParams, Link } from 'react-router-dom';
import { getNoteById, createNote, updateNote, getFolders } from '../api';
import RichTextEditor from '../components/RichTextEditor';
import Toast from '../components/Toast';
import { formatDateTime, htmlToPlainText, plainTextToHtml } from '../utils/htmlSanitizer';

export default function NoteFormPage({ onDataChange }) {
  const { id } = useParams();
  const navigate = useNavigate();
  const [searchParams] = useSearchParams();
  const isEdit = Boolean(id);
  const initialTagParam = !isEdit ? (searchParams.get('tag') || '') : '';

  const [title, setTitle] = useState('');
  const [content, setContent] = useState('');
  const [contentFormat, setContentFormat] = useState('html');
  const [contentHtml, setContentHtml] = useState('');
  const [folderId, setFolderId] = useState('');
  const [tagsInput, setTagsInput] = useState(initialTagParam);
  const [isPinned, setIsPinned] = useState(false);
  const [expectedVersion, setExpectedVersion] = useState(1);

  const [folders, setFolders] = useState([]);
  const [loading, setLoading] = useState(isEdit);
  const [saving, setSaving] = useState(false);
  const [toastMessage, setToastMessage] = useState(null);
  const [conflictNote, setConflictNote] = useState(null);

  useEffect(() => {
    if (!isEdit) {
      const nextTag = searchParams.get('tag') || '';
      if (nextTag) {
        setTagsInput(nextTag);
      }
    }
  }, [isEdit, searchParams]);

  useEffect(() => {
    getFolders()
      .then(setFolders)
      .catch((err) => console.error('Error fetching folders:', err));
  }, []);

  const populateFromNote = (note) => {
    setTitle(note.title || '');
    const fmt = note.contentFormat === 'html' ? 'html' : 'plain';
    setContentFormat(fmt);
    setContent(note.content || '');
    setContentHtml(
      fmt === 'html'
        ? (note.contentHtml || plainTextToHtml(note.content || ''))
        : plainTextToHtml(note.content || '')
    );
    setFolderId(note.folder ? String(note.folder.id) : '');
    setIsPinned(Boolean(note.isPinned));
    setExpectedVersion(note.version || 1);
    setTagsInput(note.tags && note.tags.length > 0 ? note.tags.map((t) => t.name).join(', ') : '');
  };

  useEffect(() => {
    if (isEdit) {
      setLoading(true);
      getNoteById(id)
        .then((data) => populateFromNote(data.note))
        .catch((err) => {
          setToastMessage('Failed to load note for editing: ' + err.message);
        })
        .finally(() => {
          setLoading(false);
        });
    }
  }, [id, isEdit]);

  const handleFormatChange = (nextFormat) => {
    if (nextFormat === contentFormat) return;
    if (nextFormat === 'html') {
      setContentHtml(plainTextToHtml(content));
    } else {
      setContent(htmlToPlainText(contentHtml));
    }
    setContentFormat(nextFormat);
  };

  const buildPayload = (overrideVersion = null) => {
    const cleanTitle = title.trim();
    const tagsArray = tagsInput
      .split(/[,;]+/)
      .map((t) => t.trim())
      .filter((t) => t.length > 0);

    const payload = {
      title: cleanTitle,
      contentFormat,
      content: contentFormat === 'html' ? htmlToPlainText(contentHtml) : content.trim(),
      contentHtml: contentFormat === 'html' ? contentHtml : null,
      folderId: folderId ? parseInt(folderId, 10) : null,
      tags: tagsArray,
      isPinned,
    };
    if (isEdit) {
      payload.expectedVersion = overrideVersion != null ? overrideVersion : expectedVersion;
    }
    return payload;
  };

  const submitWithVersion = async (overrideVersion = null) => {
    const cleanTitle = title.trim();
    if (!cleanTitle) {
      setToastMessage('Note title is required.');
      return;
    }
    if (cleanTitle.length > 255) {
      setToastMessage('Note title cannot exceed 255 characters.');
      return;
    }

    const payload = buildPayload(overrideVersion);
    setSaving(true);
    setToastMessage(null);

    try {
      if (isEdit) {
        await updateNote(id, payload);
        setConflictNote(null);
        if (onDataChange) onDataChange();
        navigate(`/notes/${id}`);
      } else {
        const created = await createNote(payload);
        if (onDataChange) onDataChange();
        navigate(`/notes/${created.id}`);
      }
    } catch (err) {
      if (err.status === 409 && err.latestNote) {
        setConflictNote(err.latestNote);
        setToastMessage(err.message);
      } else {
        setToastMessage(err.message || 'Error saving note.');
      }
      setSaving(false);
    }
  };

  const handleSubmit = (e) => {
    e.preventDefault();
    submitWithVersion(null);
  };

  if (loading) {
    return (
      <div className="loading-state">
        <svg className="loading-spinner-icon" width="28" height="28" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
          <path d="M21 12a9 9 0 1 1-6.219-8.56" />
        </svg>
        <span>Loading editor...</span>
      </div>
    );
  }

  return (
    <div className="editor-shell">
      <div className="editor-topbar">
        <div style={{ display: 'flex', alignItems: 'center', gap: '10px' }}>
          <Link to={isEdit ? `/notes/${id}` : '/notes'} className="btn btn-sm">
            &larr; {isEdit ? 'Back to note' : 'Back to notes'}
          </Link>
          <span style={{ fontSize: '0.82rem', color: 'var(--muted)', fontWeight: 500 }}>
            {isEdit ? `Editing note • v${expectedVersion}` : 'New note'}
          </span>
        </div>

        <div className="editor-topbar-actions">
          <button
            type="button"
            className="btn btn-primary btn-sm"
            disabled={saving}
            onClick={() => submitWithVersion(null)}
          >
            {saving ? 'Saving...' : isEdit ? 'Update note' : 'Save note'}
          </button>
        </div>
      </div>

      <div className="editor-card">
        <Toast message={toastMessage} type="error" onClose={() => setToastMessage(null)} />

        {conflictNote && (
          <div className="conflict-panel" role="alert">
            <div className="conflict-title">Sync conflict detected</div>
            <p className="conflict-desc">
              Another device or tab saved <strong>v{conflictNote.version}</strong> at {formatDateTime(conflictNote.updatedAt)}.
              Your unsaved changes are still in the editor below.
            </p>
            <div className="conflict-preview">
              <div><strong>Server title:</strong> {conflictNote.title}</div>
              <div><strong>Server content preview:</strong> {(conflictNote.content || '').substring(0, 180) || '(empty)'}</div>
            </div>
            <div className="conflict-actions">
              <button
                type="button"
                className="btn btn-sm"
                onClick={() => {
                  populateFromNote(conflictNote);
                  setConflictNote(null);
                  setToastMessage(null);
                }}
              >
                Load server version
              </button>
              <button
                type="button"
                className="btn btn-sm btn-primary"
                onClick={() => submitWithVersion(conflictNote.version)}
                disabled={saving}
              >
                Overwrite with my changes
              </button>
            </div>
          </div>
        )}

        <form onSubmit={handleSubmit}>
          <label className="sr-only" htmlFor="title">Note title</label>
          <input
            type="text"
            id="title"
            className="editor-title-input"
            required
            maxLength={255}
            placeholder="Untitled note..."
            spellCheck={true}
            value={title}
            onChange={(e) => setTitle(e.target.value)}
            autoFocus
          />

          <div className="editor-meta-strip">
            <div className="editor-meta-field">
              <label className="editor-meta-label" htmlFor="folderId">
                Folder
              </label>
              <select
                id="folderId"
                className="editor-meta-input"
                value={folderId}
                onChange={(e) => setFolderId(e.target.value)}
              >
                <option value="">None (Unfiled)</option>
                {folders.map((f) => (
                  <option key={f.id} value={f.id}>
                    {f.name}
                  </option>
                ))}
              </select>
            </div>

            <div className="editor-meta-field">
              <label className="editor-meta-label" htmlFor="tags">
                Tags
              </label>
              <input
                type="text"
                id="tags"
                className="editor-meta-input"
                placeholder="java, architecture, study"
                value={tagsInput}
                onChange={(e) => setTagsInput(e.target.value)}
              />
            </div>

            <div className="editor-meta-field">
              <span className="editor-meta-label">Pin</span>
              <button
                type="button"
                className={`pin-toggle-pill ${isPinned ? 'active' : ''}`}
                aria-pressed={isPinned}
                onClick={() => setIsPinned((prev) => !prev)}
              >
                <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
                  <line x1="12" y1="17" x2="12" y2="22" />
                  <path d="M5 17h14v-1.76a2 2 0 0 0-1.11-1.79l-1.78-.9A2 2 0 0 1 15 10.76V6h1a1 1 0 0 0 0-2H8a1 1 0 0 0 0 2h1v4.76a2 2 0 0 1-1.11 1.79l-1.78.9A2 2 0 0 0 5 15.24Z" />
                </svg>
                <span>{isPinned ? 'Pinned' : 'Pin note'}</span>
              </button>
            </div>
          </div>

          <div className="form-group">
            <label className="sr-only" htmlFor="content">Content</label>
            <RichTextEditor
              contentFormat={contentFormat}
              plainContent={content}
              htmlContent={contentHtml}
              onFormatChange={handleFormatChange}
              onPlainChange={setContent}
              onHtmlChange={setContentHtml}
            />
          </div>

          {!isEdit && (
            <div className="form-help" style={{ marginBottom: '12px' }}>
              Save the note first to attach images, PDFs, or study documents from its detail view.
            </div>
          )}

          <div style={{ display: 'flex', gap: '10px', marginTop: '20px', flexWrap: 'wrap' }}>
            <button type="submit" className="btn btn-primary" disabled={saving}>
              {saving ? 'Saving...' : isEdit ? 'Update note' : 'Save note'}
            </button>
            <Link to={isEdit ? `/notes/${id}` : '/notes'} className="btn">
              Cancel
            </Link>
          </div>
        </form>
      </div>
    </div>
  );
}
