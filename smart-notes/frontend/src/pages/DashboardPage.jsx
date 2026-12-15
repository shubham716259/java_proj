import React, { useState, useEffect, useCallback } from 'react';
import { Link } from 'react-router-dom';
import { motion } from 'framer-motion';
import { getNotes, getNoteById, togglePin, deleteNote } from '../api';
import NoteList from '../components/NoteList';
import ConfirmDialog from '../components/ConfirmDialog';
import Toast from '../components/Toast';
import { formatDateShort } from '../utils/htmlSanitizer';
import { noteListVariants, noteCardVariants, CARD_EASE } from '../utils/motion';

export default function DashboardPage({
  syncRevision = 0,
  totalFolders = 0,
  totalTags = 0,
  onDataChange,
}) {
  const [totalNotes, setTotalNotes] = useState(0);
  const [pinnedNotes, setPinnedNotes] = useState([]);
  const [recentNotes, setRecentNotes] = useState([]);
  const [suggestedMatches, setSuggestedMatches] = useState([]);
  const [suggestedBasedOn, setSuggestedBasedOn] = useState(null);
  const [selectedNoteId, setSelectedNoteId] = useState(null);
  const [sortOption, setSortOption] = useState('date_desc');
  const [viewMode, setViewMode] = useState(() => {
    try {
      return localStorage.getItem('sn_view_mode') || 'grid';
    } catch {
      return 'grid';
    }
  });
  const [loading, setLoading] = useState(true);
  const [toastMessage, setToastMessage] = useState(null);
  const [toastType, setToastType] = useState('error');
  const [deleteTarget, setDeleteTarget] = useState(null);

  const showToast = (msg, type = 'error') => {
    setToastMessage(msg);
    setToastType(type);
  };

  const handleViewModeChange = (mode) => {
    setViewMode(mode);
    try {
      localStorage.setItem('sn_view_mode', mode);
    } catch {
      // Ignore storage errors
    }
  };

  const loadDashboardData = useCallback(async () => {
    setLoading(true);
    const [sort, order] = sortOption.split('_');
    try {
      const [allRes, sortedRes] = await Promise.all([
        getNotes(),
        getNotes({ sort, order }),
      ]);
      const all = allRes.notes || [];
      const sorted = sortedRes.notes || [];

      const pinned = all.filter((n) => n.isPinned);
      const pinnedIds = new Set(pinned.map((n) => n.id));
      const otherSorted = sorted.filter((n) => !pinnedIds.has(n.id));

      setTotalNotes(all.length);
      setPinnedNotes(pinned);
      setRecentNotes(otherSorted.slice(0, 10));

      const defaultAnchor = sorted[0] || all[0] || null;
      setSelectedNoteId((prev) => {
        if (prev && all.some((n) => n.id === prev)) return prev;
        return defaultAnchor ? defaultAnchor.id : null;
      });
    } catch (err) {
      showToast('Failed to load dashboard: ' + err.message, 'error');
    } finally {
      setLoading(false);
    }
  }, [sortOption]);

  useEffect(() => {
    loadDashboardData();
  }, [loadDashboardData, syncRevision]);

  // Fetch real contextual suggestions for the selected (or most recent) note
  useEffect(() => {
    if (!selectedNoteId) {
      setSuggestedMatches([]);
      setSuggestedBasedOn(null);
      return;
    }

    let cancelled = false;
    getNoteById(selectedNoteId)
      .then((data) => {
        if (cancelled) return;
        setSuggestedBasedOn(data.note || null);
        if (data.relatedMatches && data.relatedMatches.length > 0) {
          setSuggestedMatches(data.relatedMatches.slice(0, 3));
        } else {
          setSuggestedMatches(
            (data.relatedNotes || []).slice(0, 3).map((n) => ({ note: n, reasons: [] }))
          );
        }
      })
      .catch(() => {
        if (!cancelled) {
          setSuggestedMatches([]);
        }
      });

    return () => {
      cancelled = true;
    };
  }, [selectedNoteId, syncRevision]);

  const handleTogglePin = async (id, version) => {
    try {
      await togglePin(id, version);
      loadDashboardData();
      if (onDataChange) onDataChange();
    } catch (err) {
      showToast('Error toggling pin: ' + err.message, 'error');
      loadDashboardData();
    }
  };

  const confirmDelete = async () => {
    if (!deleteTarget) return;
    try {
      await deleteNote(deleteTarget.id);
      if (selectedNoteId === deleteTarget.id) {
        setSelectedNoteId(null);
      }
      setDeleteTarget(null);
      showToast('Note deleted successfully.', 'success');
      loadDashboardData();
      if (onDataChange) onDataChange();
    } catch (err) {
      showToast('Failed to delete note: ' + err.message, 'error');
    }
  };

  return (
    <div>
      <div className="dashboard-hero">
        <div>
          <h1 className="page-title">My Knowledge Base</h1>
          <div className="page-desc" style={{ marginBottom: 0 }}>
            Pinned references, recent notes, and contextual suggestions across your workspace
          </div>
        </div>
        <div className="dashboard-hero-actions">
          <Link to="/notes" className="btn">
            Browse all notes
          </Link>
          <Link to="/notes/new" className="btn btn-ghost">
            <svg width="15" height="15" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
              <line x1="12" y1="5" x2="12" y2="19" />
              <line x1="5" y1="12" x2="19" y2="12" />
            </svg>
            <span>Quick Note</span>
          </Link>
        </div>
      </div>

      {/* Workspace Summary Strip */}
      <div className="dashboard-stats" aria-label="Workspace overview">
        <Link to="/notes" className="stat-card">
          <div>
            <div className="stat-label">All notes</div>
            <div className="stat-value">{totalNotes}</div>
          </div>
          <span className="stat-icon stat-icon--indigo" aria-hidden="true">
            <svg width="17" height="17" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
              <path d="M14 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8z" />
              <polyline points="14 2 14 8 20 8" />
            </svg>
          </span>
        </Link>

        <Link to="/notes?pinned=true" className="stat-card">
          <div>
            <div className="stat-label">Pinned</div>
            <div className="stat-value">{pinnedNotes.length}</div>
          </div>
          <span className="stat-icon stat-icon--amber" aria-hidden="true">
            <svg width="17" height="17" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
              <line x1="12" y1="17" x2="12" y2="22" />
              <path d="M5 17h14v-1.76a2 2 0 0 0-1.11-1.79l-1.78-.9A2 2 0 0 1 15 10.76V6h1a1 1 0 0 0 0-2H8a1 1 0 0 0 0 2h1v4.76a2 2 0 0 1-1.11 1.79l-1.78.9A2 2 0 0 0 5 15.24Z" />
            </svg>
          </span>
        </Link>

        <Link to="/folders" className="stat-card">
          <div>
            <div className="stat-label">Folders</div>
            <div className="stat-value">{totalFolders}</div>
          </div>
          <span className="stat-icon stat-icon--cyan" aria-hidden="true">
            <svg width="17" height="17" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
              <path d="M22 19a2 2 0 0 1-2 2H4a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h5l2 3h9a2 2 0 0 1 2 2z" />
            </svg>
          </span>
        </Link>

        <Link to="/folders#tags" className="stat-card">
          <div>
            <div className="stat-label">Tags</div>
            <div className="stat-value">{totalTags}</div>
          </div>
          <span className="stat-icon stat-icon--emerald" aria-hidden="true">
            <svg width="17" height="17" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
              <path d="M20.59 13.41l-7.17 7.17a2 2 0 0 1-2.83 0L2 12V2h10l8.59 8.59a2 2 0 0 1 0 2.82z" />
              <line x1="7" y1="7" x2="7.01" y2="7" />
            </svg>
          </span>
        </Link>
      </div>

      <Toast message={toastMessage} type={toastType} onClose={() => setToastMessage(null)} />

      {/* Pinned Notes Section */}
      <div style={{ marginBottom: '36px' }}>
        <div className="section-header-row">
          <div className="suggestions-heading" style={{ color: 'var(--accent)', display: 'flex', alignItems: 'center', gap: '6px', marginBottom: 0 }}>
            <span>Pinned Notes</span>
            {pinnedNotes.length > 0 && <span className="count-badge">{pinnedNotes.length}</span>}
          </div>
          {pinnedNotes.length > 0 && (
            <Link to="/notes?pinned=true" className="section-link">
              View pinned &rarr;
            </Link>
          )}
        </div>

        <NoteList
          notes={pinnedNotes}
          loading={loading}
          motionKey="dashboard-pinned"
          viewMode={viewMode}
          selectedNoteId={selectedNoteId}
          onSelectNote={setSelectedNoteId}
          emptyMessage="No pinned notes yet. Pin important notes to keep them within reach."
          onTogglePin={handleTogglePin}
          onDeleteClick={(note) => setDeleteTarget(note)}
        />
      </div>

      {/* Recent / Other Notes Section with Sort & Grid/List View Controls */}
      <div style={{ marginBottom: '36px' }}>
        <div className="section-header-row" style={{ flexWrap: 'wrap' }}>
          <div className="suggestions-heading" style={{ display: 'flex', alignItems: 'center', gap: '6px', marginBottom: 0 }}>
            <span>{pinnedNotes.length > 0 ? 'Other Notes' : 'Recent Notes'}</span>
            {recentNotes.length > 0 && <span className="count-badge">{recentNotes.length}</span>}
          </div>

          <div className="section-controls">
            <select
              className="sort-select-sm"
              value={sortOption}
              onChange={(e) => setSortOption(e.target.value)}
              aria-label="Sort notes"
            >
              <option value="date_desc">Newest first</option>
              <option value="date_asc">Oldest first</option>
              <option value="title_asc">Title (A–Z)</option>
              <option value="title_desc">Title (Z–A)</option>
            </select>

            <div className="view-toggle-group" role="group" aria-label="View layout">
              <button
                type="button"
                className={`view-toggle-btn ${viewMode === 'grid' ? 'active' : ''}`}
                aria-label="Grid view"
                aria-pressed={viewMode === 'grid'}
                title="Grid view"
                onClick={() => handleViewModeChange('grid')}
              >
                <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
                  <rect x="3" y="3" width="7" height="7" rx="1" />
                  <rect x="14" y="3" width="7" height="7" rx="1" />
                  <rect x="14" y="14" width="7" height="7" rx="1" />
                  <rect x="3" y="14" width="7" height="7" rx="1" />
                </svg>
              </button>
              <button
                type="button"
                className={`view-toggle-btn ${viewMode === 'list' ? 'active' : ''}`}
                aria-label="List view"
                aria-pressed={viewMode === 'list'}
                title="List view"
                onClick={() => handleViewModeChange('list')}
              >
                <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
                  <line x1="8" y1="6" x2="21" y2="6" />
                  <line x1="8" y1="12" x2="21" y2="12" />
                  <line x1="8" y1="18" x2="21" y2="18" />
                  <line x1="3" y1="6" x2="3.01" y2="6" />
                  <line x1="3" y1="12" x2="3.01" y2="12" />
                  <line x1="3" y1="18" x2="3.01" y2="18" />
                </svg>
              </button>
            </div>

            <Link to="/notes" className="section-link" style={{ marginLeft: '4px' }}>
              View all &rarr;
            </Link>
          </div>
        </div>

        {!loading && pinnedNotes.length > 0 && recentNotes.length === 0 ? (
          <div className="compact-empty-note">
            <span>All your notes are pinned above.</span>
            <Link to="/notes/new" className="btn btn-sm btn-ghost">
              + Quick Note
            </Link>
          </div>
        ) : (
          <NoteList
            notes={recentNotes}
            loading={loading}
            motionKey={`dashboard-recent-${sortOption}-${viewMode}`}
            viewMode={viewMode}
            selectedNoteId={selectedNoteId}
            onSelectNote={setSelectedNoteId}
            emptyMessage="Nothing here yet. Click 'Quick Note' to start capturing ideas."
            showCreateAction={true}
            onTogglePin={handleTogglePin}
            onDeleteClick={(note) => setDeleteTarget(note)}
          />
        )}
      </div>

      {/* Suggested for you Section */}
      <div>
        <div className="section-header-row">
          <div className="suggestions-heading" style={{ display: 'flex', alignItems: 'center', gap: '6px', marginBottom: 0 }}>
            <span>Suggested for you</span>
            {suggestedBasedOn && (
              <span style={{ textTransform: 'none', letterSpacing: 0, fontWeight: 500, fontSize: '0.78rem', color: 'var(--muted)' }}>
                &bull; related to &ldquo;{suggestedBasedOn.title}&rdquo;
              </span>
            )}
          </div>
        </div>

        {loading ? (
          <div className="loading-state">Loading suggestions...</div>
        ) : suggestedMatches.length === 0 ? (
          <div className="empty-state" style={{ padding: '24px 20px' }}>
            <p className="empty-state-text">
              {totalNotes < 2
                ? 'Create at least 2 notes with shared tags, folders, or topics to see related note suggestions here.'
                : 'Select any note above to explore related notes, or add matching tags/folders to connect notes.'}
            </p>
          </div>
        ) : (
          <motion.div
            key={`suggested-${selectedNoteId}`}
            className="suggested-grid"
            variants={noteListVariants}
            initial="hidden"
            animate="visible"
          >
            {suggestedMatches.map((match) => {
              const related = match.note;
              const reasonText = match.reasons && match.reasons.length > 0
                ? match.reasons[0]
                : related.folder?.name
                  ? `Folder: ${related.folder.name}`
                  : 'Related topic';
              return (
                <motion.div
                  key={related.id}
                  variants={noteCardVariants}
                  whileHover={{ y: -3, transition: { duration: 0.16, ease: CARD_EASE } }}
                  whileTap={{ scale: 0.99 }}
                >
                  <Link to={`/notes/${related.id}`} className="suggested-card">
                    <div className="suggested-card-head">
                      <span className="suggested-card-title">{related.title}</span>
                      <span className="note-card-date">{formatDateShort(related.updatedAt)}</span>
                    </div>
                    <p className="suggested-card-excerpt">
                      {related.content || 'Open note to view details.'}
                    </p>
                    <span className="suggested-reason-pill">{reasonText}</span>
                  </Link>
                </motion.div>
              );
            })}
          </motion.div>
        )}
      </div>

      <ConfirmDialog
        isOpen={Boolean(deleteTarget)}
        title="Delete Note"
        message={`Are you sure you want to delete "${deleteTarget?.title}"? This cannot be undone.`}
        onConfirm={confirmDelete}
        onCancel={() => setDeleteTarget(null)}
      />
    </div>
  );
}
