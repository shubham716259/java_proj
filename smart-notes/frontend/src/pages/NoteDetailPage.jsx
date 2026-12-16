import React, { useState, useEffect, useCallback, useRef } from 'react';
import { useParams, useNavigate, Link } from 'react-router-dom';
import { AnimatePresence, motion } from 'framer-motion';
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
  const [summaryPhase, setSummaryPhase] = useState('idle'); // 'idle' | 'analyzing' | 'summarizing' | 'streaming'
  const [streamedSummary, setStreamedSummary] = useState('');
  const [summaryNotice, setSummaryNotice] = useState(null);
  const [copiedSummary, setCopiedSummary] = useState(false);
  const [toastMessage, setToastMessage] = useState(null);
  const [toastType, setToastType] = useState('error');
  const [showDeleteConfirm, setShowDeleteConfirm] = useState(false);
  const loadedIdRef = useRef(null);
  const summaryAbortRef = useRef(null);
  const phaseTimerRef = useRef(null);
  const streamTimerRef = useRef(null);
  const copyResetTimerRef = useRef(null);
  const summaryRunIdRef = useRef(0);

  const cancelSummaryWork = useCallback(() => {
    summaryRunIdRef.current += 1;
    if (phaseTimerRef.current) {
      window.clearTimeout(phaseTimerRef.current);
      phaseTimerRef.current = null;
    }
    if (streamTimerRef.current) {
      window.clearInterval(streamTimerRef.current);
      streamTimerRef.current = null;
    }
    if (summaryAbortRef.current) {
      summaryAbortRef.current.abort();
      summaryAbortRef.current = null;
    }
  }, []);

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
    if (!isSameNote) {
      cancelSummaryWork();
      setSummaryPhase('idle');
      setStreamedSummary('');
      setSummaryNotice(null);
      setCopiedSummary(false);
    }
    loadNoteDetail(isSameNote);
  }, [id, loadNoteDetail, syncRevision, cancelSummaryWork]);

  useEffect(() => {
    return () => {
      cancelSummaryWork();
      if (copyResetTimerRef.current) {
        window.clearTimeout(copyResetTimerRef.current);
      }
    };
  }, [cancelSummaryWork]);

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
    if (!note || summaryPhase !== 'idle') return;
    cancelSummaryWork();
    const runId = ++summaryRunIdRef.current;
    const controller = new AbortController();
    summaryAbortRef.current = controller;

    setSummaryNotice(null);
    setCopiedSummary(false);
    setStreamedSummary('');
    setSummaryPhase('analyzing');

    phaseTimerRef.current = window.setTimeout(() => {
      if (summaryRunIdRef.current !== runId) return;
      setSummaryPhase((curr) => (curr === 'analyzing' ? 'summarizing' : curr));
    }, 450);

    try {
      const res = await summarizeNote(note.id, {
        signal: controller.signal,
        onChunk: (partial) => {
          if (summaryRunIdRef.current !== runId) return;
          if (phaseTimerRef.current) {
            window.clearTimeout(phaseTimerRef.current);
            phaseTimerRef.current = null;
          }
          setSummaryPhase('streaming');
          setStreamedSummary(partial);
        },
      });

      if (phaseTimerRef.current) {
        window.clearTimeout(phaseTimerRef.current);
        phaseTimerRef.current = null;
      }
      if (summaryRunIdRef.current !== runId) return;

      const finalText = (res?.summary || res?.note?.aiSummary || '').trim();
      const nextNoteMeta = res?.note || null;

      if (!finalText) {
        if (nextNoteMeta) setNote(nextNoteMeta);
        setSummaryPhase('idle');
        return;
      }

      const prefersReducedMotion =
        typeof window !== 'undefined' &&
        window.matchMedia &&
        window.matchMedia('(prefers-reduced-motion: reduce)').matches;

      if (res?.streamed || prefersReducedMotion) {
        setNote((prev) => nextNoteMeta || (prev ? { ...prev, aiSummary: finalText } : prev));
        setStreamedSummary('');
        setSummaryPhase('idle');
        showToast('Summary generated and saved.', 'success');
        return;
      }

      // Smoothly transition through "Summarizing..." and stream tokens word-by-word
      setSummaryPhase('summarizing');
      await new Promise((resolve) => {
        phaseTimerRef.current = window.setTimeout(resolve, 180);
      });
      if (summaryRunIdRef.current !== runId) return;

      const tokens = finalText.match(/\S+\s*/g) || [finalText];
      const stepSize = Math.max(1, Math.ceil(tokens.length / 85));
      let index = 0;

      setSummaryPhase('streaming');
      setStreamedSummary('');

      streamTimerRef.current = window.setInterval(() => {
        if (summaryRunIdRef.current !== runId) {
          window.clearInterval(streamTimerRef.current);
          streamTimerRef.current = null;
          return;
        }
        index = Math.min(tokens.length, index + stepSize);
        setStreamedSummary(tokens.slice(0, index).join(''));

        if (index >= tokens.length) {
          window.clearInterval(streamTimerRef.current);
          streamTimerRef.current = null;
          setNote((prev) => nextNoteMeta || (prev ? { ...prev, aiSummary: finalText } : prev));
          setStreamedSummary('');
          setSummaryPhase('idle');
          showToast('Summary generated and saved.', 'success');
        }
      }, 24);
    } catch (err) {
      if (err?.name === 'AbortError' || summaryRunIdRef.current !== runId) return;
      if (phaseTimerRef.current) {
        window.clearTimeout(phaseTimerRef.current);
        phaseTimerRef.current = null;
      }
      setStreamedSummary('');
      setSummaryPhase('idle');
      setSummaryNotice(err.message || 'Could not generate summary right now.');
    } finally {
      if (summaryAbortRef.current === controller) {
        summaryAbortRef.current = null;
      }
    }
  };

  const handleCopySummary = async () => {
    const textToCopy = (streamedSummary || note?.aiSummary || '').trim();
    if (!textToCopy) return;
    try {
      if (navigator.clipboard && navigator.clipboard.writeText) {
        await navigator.clipboard.writeText(textToCopy);
      } else {
        const textarea = document.createElement('textarea');
        textarea.value = textToCopy;
        textarea.setAttribute('readonly', '');
        textarea.style.position = 'fixed';
        textarea.style.opacity = '0';
        document.body.appendChild(textarea);
        textarea.select();
        document.execCommand('copy');
        document.body.removeChild(textarea);
      }
      setCopiedSummary(true);
      if (copyResetTimerRef.current) window.clearTimeout(copyResetTimerRef.current);
      copyResetTimerRef.current = window.setTimeout(() => setCopiedSummary(false), 2000);
    } catch {
      showToast('Could not copy summary to clipboard.', 'error');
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
  const isBusy = summaryPhase !== 'idle';
  const isThinking = summaryPhase === 'analyzing' || summaryPhase === 'summarizing';
  const isStreaming = summaryPhase === 'streaming';
  const displayedSummary = isStreaming ? streamedSummary : (note.aiSummary || '');
  const showSummaryCard = isBusy || Boolean(note.aiSummary) || Boolean(summaryNotice);
  const summarizeButtonLabel =
    summaryPhase === 'analyzing'
      ? 'Analyzing note...'
      : isBusy
        ? 'Summarizing...'
        : 'Summarize';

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
            className={`btn btn-sm btn-summarize ${isBusy ? 'is-busy' : ''}`}
            onClick={handleSummarize}
            disabled={isBusy}
            aria-busy={isBusy}
            title={capabilities.aiSummaryEnabled ? 'Summarize note text and attached formula sheets/files' : 'AI provider status checked on server'}
          >
            <svg
              className={`summarize-sparkle-icon ${isBusy ? 'is-spinning' : ''}`}
              width="14"
              height="14"
              viewBox="0 0 24 24"
              fill="none"
              stroke="currentColor"
              strokeWidth="2"
              strokeLinecap="round"
              strokeLinejoin="round"
              aria-hidden="true"
            >
              <path d="M12 3l1.9 5.1L19 10l-5.1 1.9L12 17l-1.9-5.1L5 10l5.1-1.9L12 3z" />
              <path d="M19 15l.8 2.2L22 18l-2.2.8L19 21l-.8-2.2L16 18l2.2-.8L19 15z" />
            </svg>
            <span>{summarizeButtonLabel}</span>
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

        {/* Animated AI Summary Container */}
        <AnimatePresence initial={false}>
          {showSummaryCard && (
            <motion.section
              key="ai-summary-card"
              className={`ai-summary-card ${isBusy ? 'is-generating' : ''}`}
              aria-live="polite"
              aria-label="AI Summary"
              initial={{ opacity: 0, y: -6, scale: 0.99 }}
              animate={{ opacity: 1, y: 0, scale: 1 }}
              exit={{ opacity: 0, y: -4, scale: 0.99 }}
              transition={{ duration: 0.22, ease: CARD_EASE }}
            >
              <div className="ai-summary-header">
                <div className="ai-summary-title-group">
                  <span className="ai-summary-badge">
                    <svg
                      className={`ai-summary-badge-icon ${isBusy ? 'is-spinning' : ''}`}
                      width="11"
                      height="11"
                      viewBox="0 0 24 24"
                      fill="currentColor"
                      aria-hidden="true"
                    >
                      <path d="M12 2l2.1 5.9L20 10l-5.9 2.1L12 18l-2.1-5.9L4 10l5.9-2.1L12 2z" />
                    </svg>
                    AI Summary
                  </span>
                  {!isBusy && !summaryNotice && note.aiSummaryUpdatedAt && (
                    <span className="ai-summary-time">
                      Generated {formatDateTime(note.aiSummaryUpdatedAt)}
                    </span>
                  )}
                  {isBusy && (
                    <span className="ai-summary-status-label">
                      {summaryPhase === 'analyzing'
                        ? 'Analyzing note & attachments...'
                        : summaryPhase === 'summarizing'
                          ? 'Synthesizing summary...'
                          : 'Streaming response...'}
                    </span>
                  )}
                </div>

                {!isBusy && !summaryNotice && displayedSummary && (
                  <button
                    type="button"
                    className={`ai-summary-copy-btn ${copiedSummary ? 'is-copied' : ''}`}
                    onClick={handleCopySummary}
                    aria-label={copiedSummary ? 'Summary copied' : 'Copy AI summary'}
                  >
                    {copiedSummary ? (
                      <>
                        <svg width="13" height="13" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
                          <polyline points="20 6 9 17 4 12" />
                        </svg>
                        <span>Copied</span>
                      </>
                    ) : (
                      <>
                        <svg width="13" height="13" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
                          <rect x="9" y="9" width="13" height="13" rx="2" ry="2" />
                          <path d="M5 15H4a2 2 0 0 1-2-2V4a2 2 0 0 1 2-2h9a2 2 0 0 1 2 2v1" />
                        </svg>
                        <span>Copy</span>
                      </>
                    )}
                  </button>
                )}
              </div>

              {isThinking ? (
                <div className="ai-summary-skeleton" role="status" aria-label="Generating AI summary">
                  <div className="ai-summary-skeleton-line ai-summary-skeleton-line--1" />
                  <div className="ai-summary-skeleton-line ai-summary-skeleton-line--2" />
                  <div className="ai-summary-skeleton-line ai-summary-skeleton-line--3" />
                </div>
              ) : summaryNotice ? (
                <p className="ai-summary-notice" role="alert">{summaryNotice}</p>
              ) : (
                <div className="ai-summary-body">
                  <span>{displayedSummary}</span>
                  {isStreaming && (
                    <span className="ai-summary-cursor" aria-hidden="true">▍</span>
                  )}
                </div>
              )}
            </motion.section>
          )}
        </AnimatePresence>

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
