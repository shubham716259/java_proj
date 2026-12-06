import React, { useState, useEffect } from 'react';
import { useParams, useNavigate, Link } from 'react-router-dom';
import { getNoteById, createNote, updateNote, getFolders } from '../api';
import RichTextEditor from '../components/RichTextEditor';
import Toast from '../components/Toast';
import { formatDateTime, htmlToPlainText, plainTextToHtml } from '../utils/htmlSanitizer';

export default function NoteFormPage({ onDataChange }) {
  const { id } = useParams();
  const navigate = useNavigate();
  const isEdit = Boolean(id);

  const [title, setTitle] = useState('');
  const [content, setContent] = useState('');
  const [contentFormat, setContentFormat] = useState('html');
  const [contentHtml, setContentHtml] = useState('');
  const [folderId, setFolderId] = useState('');
  const [tagsInput, setTagsInput] = useState('');
  const [isPinned, setIsPinned] = useState(false);
  const [expectedVersion, setExpectedVersion] = useState(1);

  const [folders, setFolders] = useState([]);
  const [loading, setLoading] = useState(isEdit);
  const [saving, setSaving] = useState(false);
  const [toastMessage, setToastMessage] = useState(null);
  const [conflictNote, setConflictNote] = useState(null);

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
        <span>Loading note form...</span>
      </div>
    );
  }

  return (
    <div>
      <div className="form-card">
        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'baseline', marginBottom: '20px', flexWrap: 'wrap', gap: '12px' }}>
          <h1 className="page-title" style={{ fontSize: '1.375rem' }}>
            {isEdit ? `Edit note (v${expectedVersion})` : 'New note'}
          </h1>
          <Link to={isEdit ? `/notes/${id}` : '/notes'} className="btn btn-sm">
            Cancel
          </Link>
        </div>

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
          <div className="form-group">
            <label className="form-label" htmlFor="title">
              Title <span style={{ color: 'var(--danger)' }}>*</span>
            </label>
            <input
              type="text"
              id="title"
              className="form-input"
              required
              maxLength={255}
              placeholder="e.g. Core Java Multithreading Concepts"
              value={title}
              onChange={(e) => setTitle(e.target.value)}
              autoFocus
            />
          </div>

          <div className="form-group">
            <label className="form-label" htmlFor="folderId">
              Folder
            </label>
            <select
              id="folderId"
              className="form-input"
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

          <div className="form-group">
            <label className="form-label" htmlFor="tags">
              Tags
            </label>
            <input
              type="text"
              id="tags"
              className="form-input"
              placeholder="e.g. java, concurrency, threads"
              value={tagsInput}
              onChange={(e) => setTagsInput(e.target.value)}
            />
            <div className="form-help">Separate tags with commas. Context keywords and suggestions update automatically.</div>
          </div>

          <div className="form-group">
            <label className="form-label" htmlFor="content">
              Content
            </label>
            <RichTextEditor
              contentFormat={contentFormat}
              plainContent={content}
              htmlContent={contentHtml}
              onFormatChange={handleFormatChange}
              onPlainChange={setContent}
              onHtmlChange={setContentHtml}
            />
          </div>

          <div className="form-group">
            <label style={{ display: 'flex', alignItems: 'center', gap: '8px', cursor: 'pointer', fontSize: '0.875rem' }}>
              <input
                type="checkbox"
                checked={isPinned}
                onChange={(e) => setIsPinned(e.target.checked)}
              />
              <span>Pin this note to the top of lists and dashboard</span>
            </label>
          </div>

          {!isEdit && (
            <div className="form-help" style={{ marginBottom: '12px' }}>
              Save the note first to attach files from its detail view.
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
