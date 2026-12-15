import React, { useState, useEffect } from 'react';
import { Link } from 'react-router-dom';
import { motion } from 'framer-motion';
import { getFolders, getTags, createFolder, updateFolder, deleteFolder } from '../api';
import ConfirmDialog from '../components/ConfirmDialog';
import Toast from '../components/Toast';
import { chipListVariants, chipVariants, CARD_EASE } from '../utils/motion';

export default function FoldersPage({ onDataChange }) {
  const [folders, setFolders] = useState([]);
  const [tags, setTags] = useState([]);
  const [newFolderName, setNewFolderName] = useState('');
  const [creating, setCreating] = useState(false);
  const [editingId, setEditingId] = useState(null);
  const [editingName, setEditingName] = useState('');
  const [deleteTarget, setDeleteTarget] = useState(null);
  const [toastMessage, setToastMessage] = useState(null);
  const [toastType, setToastType] = useState('error');
  const [loading, setLoading] = useState(true);

  const loadDirectory = async () => {
    setLoading(true);
    try {
      const [folderData, tagData] = await Promise.all([getFolders(), getTags()]);
      setFolders(folderData || []);
      setTags(tagData || []);
    } catch (err) {
      showToast('Failed to load folders and tags: ' + err.message, 'error');
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    loadDirectory();
  }, []);

  const showToast = (msg, type = 'error') => {
    setToastMessage(msg);
    setToastType(type);
  };

  const handleCreate = async (e) => {
    e.preventDefault();
    const name = newFolderName.trim();
    if (!name) {
      showToast('Folder name cannot be empty.');
      return;
    }

    setCreating(true);
    try {
      await createFolder(name);
      setNewFolderName('');
      showToast('Folder created successfully.', 'success');
      loadDirectory();
      if (onDataChange) onDataChange();
    } catch (err) {
      showToast(err.message);
    } finally {
      setCreating(false);
    }
  };

  const startEditing = (folder) => {
    setEditingId(folder.id);
    setEditingName(folder.name);
  };

  const cancelEditing = () => {
    setEditingId(null);
    setEditingName('');
  };

  const handleRename = async (id) => {
    const name = editingName.trim();
    if (!name) {
      showToast('Folder name cannot be empty.');
      return;
    }

    try {
      await updateFolder(id, name);
      setEditingId(null);
      showToast('Folder renamed successfully.', 'success');
      loadDirectory();
      if (onDataChange) onDataChange();
    } catch (err) {
      showToast(err.message);
    }
  };

  const confirmDelete = async () => {
    if (!deleteTarget) return;
    try {
      await deleteFolder(deleteTarget.id);
      setDeleteTarget(null);
      showToast('Folder deleted. Its notes have been moved to unfiled.', 'success');
      loadDirectory();
      if (onDataChange) onDataChange();
    } catch (err) {
      showToast('Failed to delete folder: ' + err.message);
    }
  };

  return (
    <div>
      <div className="dashboard-hero">
        <div>
          <h1 className="page-title">Folders &amp; Tags</h1>
          <div className="page-desc" style={{ marginBottom: 0 }}>
            Organize notes into folders or browse across tags. Deleting a folder keeps its notes safe as unfiled.
          </div>
        </div>
        <Link to="/notes/new" className="btn btn-primary">
          <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.5" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
            <line x1="12" y1="5" x2="12" y2="19" />
            <line x1="5" y1="12" x2="19" y2="12" />
          </svg>
          <span>New Note</span>
        </Link>
      </div>

      <Toast
        message={toastMessage}
        type={toastType}
        onClose={() => setToastMessage(null)}
      />

      {/* Create Folder Form */}
      <div className="form-card" style={{ marginBottom: '28px', maxWidth: '640px', padding: '18px 20px' }}>
        <form onSubmit={handleCreate} style={{ display: 'flex', gap: '10px', alignItems: 'center', flexWrap: 'wrap' }}>
          <label className="sr-only" htmlFor="new-folder-name">New folder name</label>
          <input
            id="new-folder-name"
            type="text"
            className="form-input"
            style={{ flex: '1 1 220px' }}
            placeholder="Create a new folder..."
            maxLength={100}
            value={newFolderName}
            onChange={(e) => setNewFolderName(e.target.value)}
          />
          <button type="submit" className="btn btn-primary" disabled={creating} style={{ whiteSpace: 'nowrap' }}>
            {creating ? 'Creating...' : 'Create folder'}
          </button>
        </form>
      </div>

      {/* Folders Section */}
      <div className="section-header-row">
        <div className="suggestions-heading" style={{ display: 'flex', alignItems: 'center', gap: '6px', marginBottom: 0 }}>
          <span>Folders</span>
          {folders.length > 0 && <span className="count-badge">{folders.length}</span>}
        </div>
      </div>

      {loading ? (
        <div className="loading-state">
          <svg className="loading-spinner-icon" width="24" height="24" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
            <path d="M21 12a9 9 0 1 1-6.219-8.56" />
          </svg>
          <span>Loading folders and tags...</span>
        </div>
      ) : folders.length === 0 ? (
        <div className="empty-state" style={{ marginBottom: '32px' }}>
          <svg
            className="empty-state-icon"
            width="44"
            height="44"
            viewBox="0 0 24 24"
            fill="none"
            stroke="currentColor"
            strokeWidth="1.5"
            strokeLinecap="round"
            strokeLinejoin="round"
            aria-hidden="true"
          >
            <path d="M22 19a2 2 0 0 1-2 2H4a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h5l2 3h9a2 2 0 0 1 2 2z" />
          </svg>
          <p className="empty-state-text">No folders created yet. Create one above to group related notes.</p>
        </div>
      ) : (
        <div className="folders-grid">
          {folders.map((folder) => {
            const isEditing = editingId === folder.id;
            return (
              <div key={folder.id} className="folder-card">
                <div className="folder-card-top">
                  {isEditing ? (
                    <div style={{ display: 'flex', gap: '6px', flex: 1 }}>
                      <input
                        type="text"
                        className="form-input"
                        style={{ padding: '5px 10px', fontSize: '0.875rem' }}
                        value={editingName}
                        onChange={(e) => setEditingName(e.target.value)}
                        onKeyDown={(e) => {
                          if (e.key === 'Enter') handleRename(folder.id);
                          if (e.key === 'Escape') cancelEditing();
                        }}
                        aria-label="Rename folder"
                        autoFocus
                      />
                    </div>
                  ) : (
                    <Link to={`/notes?folderId=${folder.id}`} className="folder-card-title">
                      <svg width="17" height="17" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true" style={{ color: 'var(--accent)', flexShrink: 0 }}>
                        <path d="M22 19a2 2 0 0 1-2 2H4a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h5l2 3h9a2 2 0 0 1 2 2z" />
                      </svg>
                      <span>{folder.name}</span>
                    </Link>
                  )}

                  <span className="count-badge">{folder.noteCount || 0}</span>
                </div>

                <div className="folder-card-actions">
                  {isEditing ? (
                    <div style={{ display: 'flex', gap: '6px' }}>
                      <button
                        type="button"
                        className="btn btn-sm btn-primary"
                        onClick={() => handleRename(folder.id)}
                      >
                        Save
                      </button>
                      <button
                        type="button"
                        className="btn btn-sm"
                        onClick={cancelEditing}
                      >
                        Cancel
                      </button>
                    </div>
                  ) : (
                    <div style={{ display: 'flex', gap: '6px' }}>
                      <Link to={`/notes?folderId=${folder.id}`} className="btn btn-sm">
                        Open
                      </Link>
                      <button
                        type="button"
                        className="btn btn-sm"
                        onClick={() => startEditing(folder)}
                      >
                        Rename
                      </button>
                    </div>
                  )}

                  <button
                    type="button"
                    className="btn btn-sm btn-danger"
                    onClick={() => setDeleteTarget(folder)}
                  >
                    Delete
                  </button>
                </div>
              </div>
            );
          })}
        </div>
      )}

      {/* Tags Section */}
      <div id="tags" className="section-header-row" style={{ marginTop: '8px' }}>
        <div className="suggestions-heading" style={{ display: 'flex', alignItems: 'center', gap: '6px', marginBottom: 0 }}>
          <span>Tags</span>
          {tags.length > 0 && <span className="count-badge">{tags.length}</span>}
        </div>
      </div>

      <div className="tags-directory">
        {loading ? (
          <span className="sidebar-empty-hint">Loading tags...</span>
        ) : tags.length === 0 ? (
          <div style={{ fontSize: '0.875rem', color: 'var(--muted)' }}>
            No tags yet. Add comma-separated tags when creating or editing a note.
          </div>
        ) : (
          <motion.div
            className="tags-directory-list"
            variants={chipListVariants}
            initial="hidden"
            animate="visible"
          >
            {tags.map((tag) => (
              <motion.span
                key={tag.id}
                variants={chipVariants}
                whileHover={{ y: -2, scale: 1.03, transition: { duration: 0.14, ease: CARD_EASE } }}
                whileTap={{ scale: 0.97 }}
                style={{ display: 'inline-flex' }}
              >
                <Link
                  to={`/notes?tag=${tag.id}`}
                  className="tag-dir-pill"
                >
                  <span>#{tag.name}</span>
                </Link>
              </motion.span>
            ))}
          </motion.div>
        )}
      </div>

      <ConfirmDialog
        isOpen={Boolean(deleteTarget)}
        title="Delete Folder"
        message={`Are you sure you want to delete folder "${deleteTarget?.name}"? Notes inside this folder will remain safe and be moved to unfiled.`}
        onConfirm={confirmDelete}
        onCancel={() => setDeleteTarget(null)}
      />
    </div>
  );
}
