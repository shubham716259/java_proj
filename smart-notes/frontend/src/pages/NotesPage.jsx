import React, { useState, useEffect, useCallback, useMemo } from 'react';
import { useSearchParams, Link } from 'react-router-dom';
import { motion } from 'framer-motion';
import { getNotes, togglePin, deleteNote, getFolders, getTags } from '../api';
import SearchBar from '../components/SearchBar';
import NoteList from '../components/NoteList';
import ConfirmDialog from '../components/ConfirmDialog';
import Toast from '../components/Toast';
import { chipListVariants, chipVariants, CARD_EASE } from '../utils/motion';

export default function NotesPage({ syncRevision = 0, onDataChange }) {
  const [searchParams, setSearchParams] = useSearchParams();

  const q = searchParams.get('q') || '';
  const folderId = searchParams.get('folderId') || '';
  const tag = searchParams.get('tag') || '';
  const pinnedOnly = searchParams.get('pinned') === 'true';
  const sort = searchParams.get('sort') || 'date';
  const order = searchParams.get('order') || 'desc';

  const [notes, setNotes] = useState([]);
  const [relatedSearches, setRelatedSearches] = useState([]);
  const [folders, setFolders] = useState([]);
  const [tags, setTags] = useState([]);
  const [selectedNoteId, setSelectedNoteId] = useState(null);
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

  useEffect(() => {
    getFolders().then(setFolders).catch(console.error);
    getTags().then(setTags).catch(console.error);
  }, [syncRevision]);

  const loadNotes = useCallback(async () => {
    setLoading(true);
    try {
      const res = await getNotes({ q, folderId, tag, sort, order });
      setNotes(res.notes || []);
      setRelatedSearches(res.relatedSearches || []);
    } catch (err) {
      showToast('Unable to load your notes. Refresh the page to try again. Details: ' + err.message, 'error');
    } finally {
      setLoading(false);
    }
  }, [q, folderId, tag, sort, order]);

  useEffect(() => {
    loadNotes();
  }, [loadNotes, syncRevision]);

  const visibleNotes = useMemo(() => {
    return pinnedOnly ? notes.filter((n) => n.isPinned) : notes;
  }, [notes, pinnedOnly]);

  const updateParam = (key, value) => {
    const next = new URLSearchParams(searchParams);
    if (value) {
      next.set(key, value);
    } else {
      next.delete(key);
    }
    setSearchParams(next);
  };

  const handleSearchChange = (term) => {
    updateParam('q', term.trim());
  };

  const handleClearFilters = () => {
    setSearchParams(new URLSearchParams());
  };

  const handleTogglePin = async (id, version) => {
    try {
      await togglePin(id, version);
      await loadNotes();
      if (onDataChange) onDataChange();
    } catch (err) {
      showToast('Error toggling pin: ' + err.message, 'error');
      await loadNotes();
    }
  };

  const confirmDelete = async () => {
    if (!deleteTarget) return;
    try {
      await deleteNote(deleteTarget.id);
      setDeleteTarget(null);
      showToast('Note deleted successfully.', 'success');
      await loadNotes();
      if (onDataChange) onDataChange();
    } catch (err) {
      showToast('Failed to delete note: ' + err.message, 'error');
    }
  };

  const selectedFolder = folders.find((f) => String(f.id) === String(folderId));
  const selectedTag = tags.find((t) => String(t.id) === String(tag));
  const hasActiveFilters = Boolean(q || folderId || tag || pinnedOnly || sort !== 'date' || order !== 'desc');
  const pageHeading = pinnedOnly ? 'Pinned notes' : selectedFolder ? selectedFolder.name : selectedTag ? `#${selectedTag.name}` : 'All notes';

  return (
    <div>
      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'baseline', marginBottom: '20px', flexWrap: 'wrap', gap: '16px' }}>
        <div>
          <h1 className="page-title">{pageHeading}</h1>
          <div className="page-desc" style={{ marginBottom: 0 }}>
            {visibleNotes.length} {visibleNotes.length === 1 ? 'note' : 'notes'} found
          </div>
        </div>
        <Link to="/notes/new" className="btn btn-ghost">
          <svg width="15" height="15" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
            <line x1="12" y1="5" x2="12" y2="19" />
            <line x1="5" y1="12" x2="19" y2="12" />
          </svg>
          <span>Quick Note</span>
        </Link>
      </div>

      <Toast message={toastMessage} type={toastType} onClose={() => setToastMessage(null)} />

      {/* Filter & Sort Bar */}
      <div className="filter-bar">
        <SearchBar value={q} onChange={handleSearchChange} placeholder="Search title, body, tags, or folder..." />

        <button
          type="button"
          className={`filter-toggle-pill ${pinnedOnly ? 'active' : ''}`}
          aria-pressed={pinnedOnly}
          onClick={() => updateParam('pinned', pinnedOnly ? '' : 'true')}
        >
          <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
            <line x1="12" y1="17" x2="12" y2="22" />
            <path d="M5 17h14v-1.76a2 2 0 0 0-1.11-1.79l-1.78-.9A2 2 0 0 1 15 10.76V6h1a1 1 0 0 0 0-2H8a1 1 0 0 0 0 2h1v4.76a2 2 0 0 1-1.11 1.79l-1.78.9A2 2 0 0 0 5 15.24Z" />
          </svg>
          <span>Pinned only</span>
        </button>

        <select
          value={folderId}
          onChange={(e) => updateParam('folderId', e.target.value)}
          aria-label="Filter by folder"
        >
          <option value="">All Folders</option>
          {folders.map((f) => (
            <option key={f.id} value={f.id}>
              {f.name}
            </option>
          ))}
        </select>

        <select
          value={tag}
          onChange={(e) => updateParam('tag', e.target.value)}
          aria-label="Filter by tag"
        >
          <option value="">All Tags</option>
          {tags.map((t) => (
            <option key={t.id} value={t.id}>
              #{t.name}
            </option>
          ))}
        </select>

        <select
          value={`${sort}_${order}`}
          onChange={(e) => {
            const [s, o] = e.target.value.split('_');
            const next = new URLSearchParams(searchParams);
            next.set('sort', s);
            next.set('order', o);
            setSearchParams(next);
          }}
          aria-label="Sort notes"
        >
          <option value="date_desc">Newest first</option>
          <option value="date_asc">Oldest first</option>
          <option value="title_asc">Title (A-Z)</option>
          <option value="title_desc">Title (Z-A)</option>
        </select>

        <div className="view-toggle-group" role="group" aria-label="View layout">
          <button
            type="button"
            className={`view-toggle-btn ${viewMode === 'grid' ? 'active' : ''}`}
            aria-label="Grid view"
            aria-pressed={viewMode === 'grid'}
            title="Grid view"
            onClick={() => {
              setViewMode('grid');
              try { localStorage.setItem('sn_view_mode', 'grid'); } catch {}
            }}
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
            onClick={() => {
              setViewMode('list');
              try { localStorage.setItem('sn_view_mode', 'list'); } catch {}
            }}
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

        {hasActiveFilters && (
          <button
            type="button"
            className="btn btn-sm btn-text"
            onClick={handleClearFilters}
          >
            Clear filters
          </button>
        )}
      </div>

      {/* Dismissible active filter banner */}
      {(q || folderId || tag || pinnedOnly) && (
        <div className="active-filter-banner" role="region" aria-label="Active filters">
          <div className="active-filter-banner-chips">
            {pinnedOnly && (
              <button type="button" className="filter-chip-btn" onClick={() => updateParam('pinned', '')}>
                <span>Filtered by Pinned</span>
                <span aria-hidden="true">&times;</span>
              </button>
            )}
            {selectedFolder && (
              <button type="button" className="filter-chip-btn" onClick={() => updateParam('folderId', '')}>
                <span>Filtered by folder &ldquo;{selectedFolder.name}&rdquo;</span>
                <span aria-hidden="true">&times;</span>
              </button>
            )}
            {selectedTag && (
              <button type="button" className="filter-chip-btn" onClick={() => updateParam('tag', '')}>
                <span>Filtered by #{selectedTag.name}</span>
                <span aria-hidden="true">&times;</span>
              </button>
            )}
            {q && (
              <button type="button" className="filter-chip-btn" onClick={() => updateParam('q', '')}>
                <span>Filtered by &ldquo;{q}&rdquo;</span>
                <span aria-hidden="true">&times;</span>
              </button>
            )}
          </div>
          <button type="button" className="active-filter-clear" onClick={handleClearFilters}>
            Clear all
          </button>
        </div>
      )}

      {q && relatedSearches && relatedSearches.length > 0 && (
        <motion.div
          key={`related-terms-${q}`}
          variants={chipListVariants}
          initial="hidden"
          animate="visible"
          style={{ display: 'flex', alignItems: 'center', gap: '8px', flexWrap: 'wrap', marginBottom: '20px' }}
        >
          <span style={{ fontSize: '0.78rem', fontWeight: 600, color: 'var(--muted)', textTransform: 'uppercase', letterSpacing: '0.04em' }}>
            Related searches:
          </span>
          {relatedSearches.map((term) => (
            <motion.button
              key={term}
              type="button"
              className="tag-chip"
              variants={chipVariants}
              whileHover={{ y: -2, scale: 1.03, transition: { duration: 0.14, ease: CARD_EASE } }}
              whileTap={{ scale: 0.97 }}
              onClick={() => updateParam('q', term)}
            >
              {term}
            </motion.button>
          ))}
        </motion.div>
      )}

      <NoteList
        notes={visibleNotes}
        loading={loading}
        motionKey={`notes-${q}-${folderId}-${tag}-${pinnedOnly}-${sort}-${order}-${viewMode}`}
        viewMode={viewMode}
        selectedNoteId={selectedNoteId}
        onSelectNote={setSelectedNoteId}
        emptyMessage={
          hasActiveFilters
            ? 'Nothing matches your current filters or search.'
            : 'No notes yet. Click "New Note" to start writing.'
        }
        showCreateAction={!hasActiveFilters}
        onTogglePin={handleTogglePin}
        onDeleteClick={(note) => setDeleteTarget(note)}
      />

      <ConfirmDialog
        isOpen={Boolean(deleteTarget)}
        title="Delete Note"
        message={`Are you sure you want to delete "${deleteTarget?.title}"?`}
        onConfirm={confirmDelete}
        onCancel={() => setDeleteTarget(null)}
      />
    </div>
  );
}
