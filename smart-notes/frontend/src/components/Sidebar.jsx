import React, { useState, useEffect, useRef } from 'react';
import { NavLink, Link, useLocation, useNavigate } from 'react-router-dom';
import { motion, AnimatePresence } from 'framer-motion';
import Logo from './Logo';
import { SIDEBAR_SPRING, DRAWER_SPRING, CARD_EASE } from '../utils/motion';

const TAG_ICON_COLORS = [
  '#6366F1',
  '#0EA5E9',
  '#10B981',
  '#F59E0B',
  '#EC4899',
  '#8B5CF6',
];

function getTagIconColor(tag) {
  const key = (tag?.name || String(tag?.id || '')).toLowerCase();
  let sum = 0;
  for (let i = 0; i < key.length; i++) {
    sum += key.charCodeAt(i);
  }
  return TAG_ICON_COLORS[sum % TAG_ICON_COLORS.length];
}

/**
 * Workspace sidebar inspired by Notion & Obsidian: quick capture CTA, primary views
 * (Dashboard, All Notes, Pinned, Folders & Tags), and user session footer.
 */
export default function Sidebar({
  user,
  folders = [],
  tags = [],
  totalNotes = 0,
  pinnedCount = 0,
  isOpen = false,
  onClose,
  onLogout,
}) {
  const location = useLocation();
  const navigate = useNavigate();
  const [foldersExpanded, setFoldersExpanded] = useState(true);
  const [tagsExpanded, setTagsExpanded] = useState(true);
  const [addingTag, setAddingTag] = useState(false);
  const [newTagName, setNewTagName] = useState('');
  const addTagInputRef = useRef(null);
  const addTagBtnRef = useRef(null);
  const [isMobile, setIsMobile] = useState(() =>
    typeof window !== 'undefined' ? window.matchMedia('(max-width: 768px)').matches : false
  );

  useEffect(() => {
    if (typeof window === 'undefined') return undefined;
    const mq = window.matchMedia('(max-width: 768px)');
    const onChange = (e) => setIsMobile(e.matches);
    mq.addEventListener('change', onChange);
    return () => mq.removeEventListener('change', onChange);
  }, []);

  const searchParams = new URLSearchParams(location.search);
  const activeFolderId = searchParams.get('folderId');
  const activeTagId = searchParams.get('tag');
  const activePinned = searchParams.get('pinned') === 'true';

  const isDashboardActive = location.pathname === '/';
  const isPinnedActive = location.pathname === '/notes' && activePinned && !activeFolderId && !activeTagId;
  const isAllNotesActive = location.pathname === '/notes' && !activePinned && !activeFolderId && !activeTagId;
  const isFoldersNavActive = location.pathname === '/folders';

  const handleNavClick = () => {
    if (onClose) onClose();
  };

  useEffect(() => {
    if (addingTag) {
      requestAnimationFrame(() => addTagInputRef.current?.focus());
    }
  }, [addingTag]);

  const handleAddTagSubmit = (e) => {
    e.preventDefault();
    const cleaned = newTagName.trim().replace(/^#+/, '').trim();
    if (!cleaned) return;

    const existing = tags.find((t) => t.name.toLowerCase() === cleaned.toLowerCase());
    setNewTagName('');
    setAddingTag(false);
    handleNavClick();
    if (existing) {
      navigate(`/notes?tag=${existing.id}`);
    } else {
      navigate(`/notes/new?tag=${encodeURIComponent(cleaned)}`);
    }
  };

  const handleCancelAddTag = () => {
    setNewTagName('');
    setAddingTag(false);
    requestAnimationFrame(() => addTagBtnRef.current?.focus());
  };

  const renderActiveIndicator = (isActive) =>
    isActive ? (
      <>
        <motion.span
          layoutId="sidebarActivePill"
          className="sidebar-active-pill"
          transition={SIDEBAR_SPRING}
          aria-hidden="true"
        />
        <motion.span
          layoutId="sidebarActiveBar"
          className="sidebar-active-bar"
          transition={SIDEBAR_SPRING}
          aria-hidden="true"
        />
      </>
    ) : null;

  const initial = user?.username ? user.username.charAt(0).toUpperCase() : 'U';

  return (
    <motion.aside
      className={`sidebar ${isOpen ? 'mobile-open' : ''}`}
      aria-label="Workspace navigation"
      aria-hidden={isMobile && !isOpen ? true : undefined}
      initial={false}
      animate={isMobile ? { x: isOpen ? 0 : '-100%', opacity: isOpen ? 1 : 0 } : { x: 0, opacity: 1 }}
      transition={DRAWER_SPRING}
    >
      <Link to="/" className="brand" onClick={handleNavClick}>
        <div className="logo-container">
          <Logo size={36} showText={false} />
          <div className="brand-text-wrap">
            <span className="logo-text">Smart Notes</span>
            <span className="brand-sub">Knowledge Workspace</span>
          </div>
        </div>
      </Link>

      <Link
        to="/notes/new"
        onClick={handleNavClick}
        className="sidebar-quick-create"
      >
        <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.4" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
          <line x1="12" y1="5" x2="12" y2="19" />
          <line x1="5" y1="12" x2="19" y2="12" />
        </svg>
        <span>New Note</span>
      </Link>

      <ul className="nav-list">
        <li>
          <NavLink
            to="/"
            end
            onClick={handleNavClick}
            className={`nav-item ${isDashboardActive ? 'active' : ''}`}
          >
            {renderActiveIndicator(isDashboardActive)}
            <div className="nav-item-content">
              <svg width="17" height="17" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true" className="nav-item-icon">
                <rect x="3" y="3" width="7" height="9" rx="1" />
                <rect x="14" y="3" width="7" height="5" rx="1" />
                <rect x="14" y="12" width="7" height="9" rx="1" />
                <rect x="3" y="16" width="7" height="5" rx="1" />
              </svg>
              <span>Dashboard</span>
            </div>
          </NavLink>
        </li>
        <li>
          <NavLink
            to="/notes"
            end
            onClick={handleNavClick}
            className={`nav-item ${isAllNotesActive ? 'active' : ''}`}
          >
            {renderActiveIndicator(isAllNotesActive)}
            <div className="nav-item-content">
              <svg width="17" height="17" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true" className="nav-item-icon">
                <path d="M14 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8z" />
                <polyline points="14 2 14 8 20 8" />
                <line x1="16" y1="13" x2="8" y2="13" />
                <line x1="16" y1="17" x2="8" y2="17" />
                <line x1="10" y1="9" x2="8" y2="9" />
              </svg>
              <span>All notes</span>
            </div>
            {totalNotes > 0 && <span className="count-badge">{totalNotes}</span>}
          </NavLink>
        </li>
        <li>
          <Link
            to="/notes?pinned=true"
            onClick={handleNavClick}
            className={`nav-item ${isPinnedActive ? 'active' : ''}`}
          >
            {renderActiveIndicator(isPinnedActive)}
            <div className="nav-item-content">
              <svg width="17" height="17" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true" className="nav-item-icon">
                <line x1="12" y1="17" x2="12" y2="22" />
                <path d="M5 17h14v-1.76a2 2 0 0 0-1.11-1.79l-1.78-.9A2 2 0 0 1 15 10.76V6h1a1 1 0 0 0 0-2H8a1 1 0 0 0 0 2h1v4.76a2 2 0 0 1-1.11 1.79l-1.78.9A2 2 0 0 0 5 15.24Z" />
              </svg>
              <span>Pinned</span>
            </div>
            {pinnedCount > 0 && <span className="count-badge">{pinnedCount}</span>}
          </Link>
        </li>
        <li>
          <NavLink
            to="/folders"
            onClick={handleNavClick}
            className={`nav-item ${isFoldersNavActive ? 'active' : ''}`}
          >
            {renderActiveIndicator(isFoldersNavActive)}
            <div className="nav-item-content">
              <svg width="17" height="17" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true" className="nav-item-icon">
                <path d="M22 19a2 2 0 0 1-2 2H4a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h5l2 3h9a2 2 0 0 1 2 2z" />
              </svg>
              <span>Folders &amp; tags</span>
            </div>
            {folders.length > 0 && <span className="count-badge">{folders.length}</span>}
          </NavLink>
        </li>
      </ul>

      {/* Expandable Folders List */}
      <div className="sidebar-heading-row">
        <button
          type="button"
          className="sidebar-section-btn"
          aria-expanded={foldersExpanded}
          onClick={() => setFoldersExpanded((prev) => !prev)}
        >
          <svg
            className={`sidebar-chevron ${foldersExpanded ? 'expanded' : ''}`}
            width="12"
            height="12"
            viewBox="0 0 24 24"
            fill="none"
            stroke="currentColor"
            strokeWidth="2.5"
            strokeLinecap="round"
            strokeLinejoin="round"
            aria-hidden="true"
          >
            <polyline points="9 18 15 12 9 6" />
          </svg>
          <span>Folders</span>
        </button>
        <Link to="/folders" onClick={handleNavClick} className="sidebar-heading-link">
          Manage
        </Link>
      </div>
      <AnimatePresence initial={false}>
        {foldersExpanded && (
          <motion.ul
            key="sidebar-folders-list"
            className="nav-list"
            initial={{ opacity: 0, height: 0 }}
            animate={{ opacity: 1, height: 'auto' }}
            exit={{ opacity: 0, height: 0 }}
            transition={{ duration: 0.16, ease: CARD_EASE }}
            style={{ overflow: 'hidden' }}
          >
            {folders.length === 0 ? (
              <li className="sidebar-empty-hint">No folders yet</li>
            ) : (
              folders.map((folder) => {
                const isFolderActive = location.pathname === '/notes' && activeFolderId === String(folder.id);
                return (
                  <li key={folder.id}>
                    <Link
                      to={`/notes?folderId=${folder.id}`}
                      onClick={handleNavClick}
                      className={`nav-item ${isFolderActive ? 'active' : ''}`}
                    >
                      {renderActiveIndicator(isFolderActive)}
                      <div className="nav-item-content">
                        <svg width="15" height="15" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true" className="nav-item-icon" style={{ opacity: 0.75 }}>
                          <path d="M22 19a2 2 0 0 1-2 2H4a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h5l2 3h9a2 2 0 0 1 2 2z" />
                        </svg>
                        <span>{folder.name}</span>
                      </div>
                      {folder.noteCount > 0 && <span className="count-badge">{folder.noteCount}</span>}
                    </Link>
                  </li>
                );
              })
            )}
          </motion.ul>
        )}
      </AnimatePresence>

      {/* Expandable Vertical Tags List */}
      <div className="sidebar-heading-row">
        <button
          type="button"
          className="sidebar-section-btn"
          aria-expanded={tagsExpanded}
          aria-label="Toggle Tags section"
          onClick={() => setTagsExpanded((prev) => !prev)}
        >
          <svg
            className={`sidebar-chevron ${tagsExpanded ? 'expanded' : ''}`}
            width="12"
            height="12"
            viewBox="0 0 24 24"
            fill="none"
            stroke="currentColor"
            strokeWidth="2.5"
            strokeLinecap="round"
            strokeLinejoin="round"
            aria-hidden="true"
          >
            <polyline points="9 18 15 12 9 6" />
          </svg>
          <span>Tags</span>
        </button>
      </div>
      <AnimatePresence initial={false}>
        {tagsExpanded && (
          <motion.div
            key="sidebar-tags-list"
            className="sidebar-tags-wrap"
            initial={{ opacity: 0, height: 0 }}
            animate={{ opacity: 1, height: 'auto' }}
            exit={{ opacity: 0, height: 0 }}
            transition={{ duration: 0.16, ease: CARD_EASE }}
            style={{ overflow: 'hidden' }}
          >
            {tags.length === 0 ? (
              <span className="sidebar-empty-hint">No tags yet</span>
            ) : (
              <ul className="sidebar-tag-list">
                {tags.map((tag) => {
                  const isTagActive = location.pathname === '/notes' && activeTagId === String(tag.id);
                  const iconColor = getTagIconColor(tag);
                  return (
                    <li key={tag.id}>
                      <Link
                        to={`/notes?tag=${tag.id}`}
                        onClick={handleNavClick}
                        className={`sidebar-tag-item ${isTagActive ? 'active' : ''}`}
                      >
                        {renderActiveIndicator(isTagActive)}
                        <span className="sidebar-tag-left">
                          <span className="sidebar-tag-icon" style={{ color: iconColor }} aria-hidden="true">
                            <svg width="13" height="13" viewBox="0 0 24 24" fill="currentColor" stroke="currentColor" strokeWidth="1.5" strokeLinecap="round" strokeLinejoin="round">
                              <path d="M20.59 13.41l-7.17 7.17a2 2 0 0 1-2.83 0L2 12V2h10l8.59 8.59a2 2 0 0 1 0 2.82z" fillOpacity="0.22" />
                              <circle cx="7" cy="7" r="1.4" fill="currentColor" stroke="none" />
                            </svg>
                          </span>
                          <span className="sidebar-tag-name">{tag.name}</span>
                        </span>
                      </Link>
                    </li>
                  );
                })}
              </ul>
            )}

            {addingTag ? (
              <form className="sidebar-add-tag-form" onSubmit={handleAddTagSubmit}>
                <input
                  ref={addTagInputRef}
                  type="text"
                  className="sidebar-add-tag-input"
                  placeholder="Tag name..."
                  maxLength={50}
                  value={newTagName}
                  onChange={(e) => setNewTagName(e.target.value)}
                  onKeyDown={(e) => {
                    if (e.key === 'Escape') {
                      e.preventDefault();
                      handleCancelAddTag();
                    }
                  }}
                  aria-label="New tag name"
                />
                <button type="submit" className="sidebar-add-tag-submit">
                  Add
                </button>
                <button
                  type="button"
                  className="sidebar-add-tag-cancel"
                  onClick={handleCancelAddTag}
                  aria-label="Cancel adding tag"
                  title="Cancel (Esc)"
                >
                  <svg width="12" height="12" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.4" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
                    <line x1="18" y1="6" x2="6" y2="18" />
                    <line x1="6" y1="6" x2="18" y2="18" />
                  </svg>
                </button>
              </form>
            ) : (
              <button
                ref={addTagBtnRef}
                type="button"
                className="sidebar-add-tag-btn"
                onClick={() => setAddingTag(true)}
              >
                <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
                  <line x1="12" y1="5" x2="12" y2="19" />
                  <line x1="5" y1="12" x2="19" y2="12" />
                </svg>
                <span>Add Tag</span>
              </button>
            )}
          </motion.div>
        )}
      </AnimatePresence>

      {/* Signed-in Account Footer */}
      {user && (
        <div className="sidebar-user">
          <div className="user-meta">
            <span className="user-avatar" aria-hidden="true">{initial}</span>
            <span className="user-name" title={user.username}>{user.username}</span>
          </div>
          <button
            type="button"
            className="logout-link-btn"
            onClick={() => {
              handleNavClick();
              if (onLogout) onLogout();
            }}
          >
            Sign out
          </button>
        </div>
      )}
    </motion.aside>
  );
}
