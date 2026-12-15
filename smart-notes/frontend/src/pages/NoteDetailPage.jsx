import React, { useState, useEffect, useCallback, useRef } from 'react';
import { useParams, useNavigate, Link } from 'react-router-dom';
import { motion } from 'framer-motion';
import { getNoteById, togglePin, deleteNote, summarizeNote } from '../api';
import NoteCard from '../components/NoteCard';
import AttachmentsSection from '../components/AttachmentsSection';
import ConfirmDialog from '../components/ConfirmDialog';
import Toast from '../components/Toast';
import { formatDateTime, sanitizeHtmlForRender } from '../utils/htmlSanitizer';
import { noteListVariants, chipListVariants, chipVariants, CARD_EASE } from '../utils/motion';

export default function NoteDetailPage({ capabilities = {}, syncRevision = 0, onDataChange }) {
  const { id } = useParams();
  const navigate = useNavigate();

  const [note, setNote] = useState(null);
  const [keywords, setKeywords] = useState([]);
  const [relatedMatches, setRelatedMatches] = useState([]);
  const [loading, setLoading] = useState(true);
  const [summarizing, setSummarizing] = useState(false);
  const [summaryNotice, setSummaryNotice] = useState(null);
  const [toastMessage, setToastMessage] = useState(null);
  const [toastType, setToastType] = useState('error');
  const [showDeleteConfirm, setShowDeleteConfirm] = useState(false);
  const loadedIdRef = useRef(null);

  const showToast = (msg, type = 'error') => {
    setToastMessage(msg);
    setToastType(type);
  };

  const loadNoteDetail = useCallback(async (silent = false) => {
    if (!silent) {
      setLoading(true);
    }
    try {
      const data = await getNoteById(id);
      loadedIdRef.current = id;
      setNote(data.note);
      setKeywords(data.keywords || []);
      if (data.relatedMatches && data.relatedMatches.length > 0) {
        setRelatedMatches(data.relatedMatches);
      } else {
        setRelatedMatches((data.relatedNotes || []).map((n) => ({ note: n, reasons: [] })));
      }
    } catch (err) {
      showToast('Error loading note: ' + err.message, 'error');
    } finally {
      if (!silent) {
        setLoading(false);
      }
    }
  }, [id]);

  useEffect(() => {
    const isSameNote = loadedIdRef.current === id;
    loadNoteDetail(isSameNote);
  }, [id, loadNoteDetail, syncRevision]);

  const handleTogglePin = async () => {
    if (!note) return;
    try {
      const updated = await togglePin(note.id, note.version);
      setNote(updated);
      if (onDataChange) onDataChange();
    } catch (err) {
      showToast('Failed to toggle pin: ' + err.message, 'error');
      loadNoteDetail();
    }
  };

  const handleDelete = async () => {
    if (!note) return;
    try {
      await deleteNote(note.id);
      if (onDataChange) onDataChange();
      navigate('/notes');
    } catch (err) {
      showToast('Failed to delete note: ' + err.message, 'error');
    }
  };

  const handleSummarize = async () => {
    if (!note) return;
    setSummarizing(true);
    setSummaryNotice(null);
    try {
      const res = await summarizeNote(note.id);
      if (res.note) {
        setNote(res.note);
      } else if (res.summary) {
        setNote((prev) => ({ ...prev, aiSummary: res.summary }));
      }
      showToast('Summary generated and saved.', 'success');
    } catch (err) {
      setSummaryNotice(err.message || 'Could not generate summary right now.');
    } finally {
      setSummarizing(false);
    }
  };

  if (loading) {
    return (
      <div className="loading-state">
        <svg className="loading-spinner-icon" width="28" height="28" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
          <path d="M21 12a9 9 0 1 1-6.219-8.56" />
        </svg>
        <span>Loading note details...</span>
      </div>
    );
  }

  if (!note) {
    return (
      <div>
        <Toast message={toastMessage || 'Note not found.'} type="error" />
        <Link to="/notes" className="btn btn-sm">
          &larr; Back to notes
        </Link>
      </div>
    );
  }

  const updatedDate = formatDateTime(note.updatedAt);
  const isRichHtml = note.contentFormat === 'html' && note.contentHtml;
  const safeHtml = isRichHtml ? sanitizeHtmlForRender(note.contentHtml) : '';

  return (
    <div className="note-detail-shell">
      {/* Top action bar */}
      <div className="detail-action-bar">
        <Link to="/notes" className="btn btn-sm">
          &larr; Back to notes
        </Link>
        <div className="detail-action-group">
          <button
            type="button"
            className="btn btn-sm"
            onClick={handleSummarize}
            disabled={summarizing}
            aria-busy={summarizing}
            title={capabilities.aiSummaryEnabled ? 'Summarize note text and attached formula sheets/files' : 'AI provider status checked on server'}
          >
            {summarizing ? 'Summarizing...' : note.aiSummary ? 'Refresh summary' : 'Summarize'}
          </button>
          <button type="button" className="btn btn-sm" onClick={handleTogglePin}>
            {note.isPinned ? 'Unpin note' : 'Pin note'}
          </button>
          <Link to={`/notes/${note.id}/edit`} className="btn btn-sm">
            Edit
          </Link>
          <button
            type="button"
            className="btn btn-sm btn-danger"
            onClick={() => setShowDeleteConfirm(true)}
          >
            Delete
          </button>
        </div>
      </div>

      <Toast message={toastMessage} type={toastType} onClose={() => setToastMessage(null)} />

      {/* Main Note View Panel */}
      <article className="note-view-panel">
        <h1 className="note-view-title">{note.title}</h1>

        <div className="note-view-meta">
          {note.isPinned && (
            <span className="pin-badge">
              <svg width="11" height="11" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.5" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
                <line x1="12" y1="17" x2="12" y2="22" />
                <path d="M5 17h14v-1.76a2 2 0 0 0-1.11-1.79l-1.78-.9A2 2 0 0 1 15 10.76V6h1a1 1 0 0 0 0-2H8a1 1 0 0 0 0 2h1v4.76a2 2 0 0 1-1.11 1.79l-1.78.9A2 2 0 0 0 5 15.24Z" />
              </svg>
              Pinned
            </span>
          )}

          {note.folder && (
            <Link to={`/notes?folderId=${note.folder.id}`} className="folder-badge" style={{ textDecoration: 'none' }}>
              {note.folder.name}
            </Link>
          )}

          {note.tags && note.tags.length > 0 && (
            note.tags.map((t) => (
              <Link key={t.id} to={`/notes?tag=${t.id}`} className="tag-chip">
                #{t.name}
              </Link>
            ))
          )}

          <span className="note-view-version">
            Updated {updatedDate} &bull; v{note.version || 1}
          </span>
        </div>

        {/* Optional AI Summary Card */}
        {(summarizing || note.aiSummary || summaryNotice) && (
          <div className="ai-summary-card" aria-live="polite">
            <div className="ai-summary-header">
              <span className="ai-summary-badge">Summary</span>
              {!summarizing && note.aiSummaryUpdatedAt && (
                <span className="ai-summary-time">
                  Generated {formatDateTime(note.aiSummaryUpdatedAt)}
                </span>
              )}
            </div>
            {summarizing ? (
              <div className="ai-summary-loading" role="status">
                <svg className="loading-spinner-icon" width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
                  <path d="M21 12a9 9 0 1 1-6.219-8.56" />
                </svg>
                <div>
                  <strong>Creating your summary</strong>
                  <p>Analyzing the note and any attached files. This may take a moment.</p>
                </div>
              </div>
            ) : summaryNotice ? (
              <p className="ai-summary-notice" role="alert">{summaryNotice}</p>
            ) : (
              <div className="ai-summary-body">{note.aiSummary}</div>
            )}
          </div>
        )}

        {/* Note Content */}
        {isRichHtml ? (
          <div
            className="note-view-body note-rich-body"
            dangerouslySetInnerHTML={{ __html: safeHtml }}
          />
        ) : (
          <div className="note-view-body">
            {note.content}
          </div>
        )}

        {/* File Attachments */}
        <AttachmentsSection
          noteId={note.id}
          attachments={note.attachments || []}
          capabilities={capabilities}
          onAttachmentsChanged={() => {
            loadNoteDetail(true);
            if (onDataChange) onDataChange();
          }}
          onError={(msg) => showToast(msg, 'error')}
        />

        {/* Deterministic Context-Aware Suggestions */}
        <div className="suggestions-section">
          <div className="suggestions-heading">
            Context Keywords (from title, tags, folder &amp; text)
          </div>
          {keywords.length === 0 ? (
            <div style={{ fontSize: '0.85rem', color: 'var(--muted)' }}>
              No distinctive keywords extracted.
            </div>
          ) : (
            <motion.div
              key={`keywords-${id}`}
              variants={chipListVariants}
              initial="hidden"
              animate="visible"
              style={{ display: 'flex', gap: '8px', flexWrap: 'wrap', marginBottom: '24px' }}
            >
              {keywords.map((kw) => (
                <motion.span
                  key={kw}
                  variants={chipVariants}
                  whileHover={{ y: -2, scale: 1.03, transition: { duration: 0.14, ease: CARD_EASE } }}
                  whileTap={{ scale: 0.97 }}
                  style={{ display: 'inline-flex' }}
                >
                  <Link
                    to={`/notes?q=${encodeURIComponent(kw)}`}
                    className="tag-chip"
                  >
                    {kw}
                  </Link>
                </motion.span>
              ))}
            </motion.div>
          )}

          {relatedMatches.length > 0 && (
            <div>
              <div className="suggestions-heading" style={{ marginTop: '20px' }}>
                Related Notes
              </div>
              <motion.div
                key={`related-${id}`}
                className="note-list"
                variants={noteListVariants}
                initial="hidden"
                animate="visible"
              >
                {relatedMatches.map((match) => (
                  <div key={match.note.id} className="related-match-wrap">
                    <NoteCard note={match.note} />
                    {match.reasons && match.reasons.length > 0 && (
                      <div className="related-match-reasons">
                        Why suggested: {match.reasons.join(' • ')}
                      </div>
                    )}
                  </div>
                ))}
              </motion.div>
            </div>
          )}
        </div>
      </article>

      <ConfirmDialog
        isOpen={showDeleteConfirm}
        title="Delete Note"
        message={`Are you sure you want to delete "${note.title}" and its attachments? This cannot be undone.`}
        onConfirm={handleDelete}
        onCancel={() => setShowDeleteConfirm(false)}
      />
    </div>
  );
}
