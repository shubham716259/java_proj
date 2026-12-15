import React, { useState, useEffect, useRef } from 'react';
import { Link } from 'react-router-dom';
import { motion, AnimatePresence } from 'framer-motion';
import { formatDateShort } from '../utils/htmlSanitizer';
import { noteCardVariants, CARD_EASE, menuMotion } from '../utils/motion';

/**
 * Card component for displaying a note summary with icon, selection glow, and hover-revealed action menu.
 */
export default function NoteCard({
  note,
  isSelected = false,
  onSelect,
  onTogglePin,
  onDeleteClick,
}) {
  const [menuOpen, setMenuOpen] = useState(false);
  const menuRef = useRef(null);

  const snippet = note.content
    ? note.content.length > 150
      ? note.content.substring(0, 150) + '...'
      : note.content
    : '';

  const dateStr = formatDateShort(note.updatedAt);
  const attachmentCount = note.attachments ? note.attachments.length : 0;
  const visibleTags = note.tags ? note.tags.slice(0, 3) : [];
  const hiddenTagCount = note.tags && note.tags.length > 3 ? note.tags.length - 3 : 0;

  useEffect(() => {
    if (!menuOpen) return;

    const handleOutside = (e) => {
      if (menuRef.current && !menuRef.current.contains(e.target)) {
        setMenuOpen(false);
      }
    };

    const handleEscape = (e) => {
      if (e.key === 'Escape') {
        setMenuOpen(false);
      }
    };

    document.addEventListener('mousedown', handleOutside);
    window.addEventListener('keydown', handleEscape);
    return () => {
      document.removeEventListener('mousedown', handleOutside);
      window.removeEventListener('keydown', handleEscape);
    };
  }, [menuOpen]);

  return (
    <motion.article
      className={`note-card ${note.isPinned ? 'is-pinned' : ''} ${isSelected ? 'is-selected' : ''} ${menuOpen ? 'menu-open' : ''}`}
      variants={noteCardVariants}
      whileHover={menuOpen ? undefined : { y: -3, transition: { duration: 0.16, ease: CARD_EASE } }}
      whileTap={menuOpen ? undefined : { scale: 0.99, transition: { duration: 0.1, ease: CARD_EASE } }}
      onClick={() => {
        if (onSelect) onSelect(note.id);
      }}
      onFocus={() => {
        if (onSelect) onSelect(note.id);
      }}
    >
      <div className="note-card-top">
        <div className="note-card-title-wrap">
          <span className="note-card-icon" title={note.isPinned ? 'Pinned note' : 'Note'} aria-hidden="true">
            {note.isPinned ? (
              <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.3" strokeLinecap="round" strokeLinejoin="round">
                <line x1="12" y1="17" x2="12" y2="22" />
                <path d="M5 17h14v-1.76a2 2 0 0 0-1.11-1.79l-1.78-.9A2 2 0 0 1 15 10.76V6h1a1 1 0 0 0 0-2H8a1 1 0 0 0 0 2h1v4.76a2 2 0 0 1-1.11 1.79l-1.78.9A2 2 0 0 0 5 15.24Z" />
              </svg>
            ) : (
              <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
                <path d="M14 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8z" />
                <polyline points="14 2 14 8 20 8" />
                <line x1="16" y1="13" x2="8" y2="13" />
                <line x1="16" y1="17" x2="8" y2="17" />
              </svg>
            )}
          </span>
          <Link to={`/notes/${note.id}`} className="note-card-title">
            {note.title}
          </Link>
        </div>

        <div className="note-card-top-right">
          {note.isPinned && (
            <span className="pin-badge">Pinned</span>
          )}

          <div className="note-card-menu-wrap" ref={menuRef}>
            <button
              type="button"
              className="note-card-more-btn"
              aria-label={`Actions for ${note.title || 'note'}`}
              aria-haspopup="menu"
              aria-expanded={menuOpen}
              onClick={(e) => {
                e.preventDefault();
                e.stopPropagation();
                setMenuOpen((prev) => !prev);
              }}
            >
              <svg width="15" height="15" viewBox="0 0 24 24" fill="currentColor" aria-hidden="true">
                <circle cx="12" cy="5" r="1.75" />
                <circle cx="12" cy="12" r="1.75" />
                <circle cx="12" cy="19" r="1.75" />
              </svg>
            </button>

            <AnimatePresence>
              {menuOpen && (
                <motion.div
                  className="note-card-menu"
                  role="menu"
                  {...menuMotion}
                >
                  {onTogglePin && (
                    <button
                      type="button"
                      role="menuitem"
                      className="note-card-menu-item"
                      onClick={(e) => {
                        e.stopPropagation();
                        setMenuOpen(false);
                        onTogglePin(note.id, note.version);
                      }}
                    >
                      <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
                        <line x1="12" y1="17" x2="12" y2="22" />
                        <path d="M5 17h14v-1.76a2 2 0 0 0-1.11-1.79l-1.78-.9A2 2 0 0 1 15 10.76V6h1a1 1 0 0 0 0-2H8a1 1 0 0 0 0 2h1v4.76a2 2 0 0 1-1.11 1.79l-1.78.9A2 2 0 0 0 5 15.24Z" />
                      </svg>
                      <span>{note.isPinned ? 'Unpin' : 'Pin'}</span>
                    </button>
                  )}

                  <Link
                    to={`/notes/${note.id}/edit`}
                    role="menuitem"
                    className="note-card-menu-item"
                    onClick={(e) => {
                      e.stopPropagation();
                      setMenuOpen(false);
                    }}
                  >
                    <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
                      <path d="M12 20h9" />
                      <path d="M16.5 3.5a2.121 2.121 0 0 1 3 3L7 19l-4 1 1-4L16.5 3.5z" />
                    </svg>
                    <span>Edit</span>
                  </Link>

                  {onDeleteClick && (
                    <button
                      type="button"
                      role="menuitem"
                      className="note-card-menu-item danger"
                      onClick={(e) => {
                        e.stopPropagation();
                        setMenuOpen(false);
                        onDeleteClick(note);
                      }}
                    >
                      <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
                        <polyline points="3 6 5 6 21 6" />
                        <path d="M19 6v14a2 2 0 0 1-2 2H7a2 2 0 0 1-2-2V6m3 0V4a2 2 0 0 1 2-2h4a2 2 0 0 1 2 2v2" />
                      </svg>
                      <span>Delete</span>
                    </button>
                  )}
                </motion.div>
              )}
            </AnimatePresence>
          </div>
        </div>
      </div>

      <p className="note-card-snippet">{snippet || 'No preview available.'}</p>

      <div className="note-card-meta">
        {note.folder && (
          <span className="folder-badge">{note.folder.name}</span>
        )}

        {attachmentCount > 0 && (
          <span className="folder-badge" title={`${attachmentCount} attachment(s)`}>
            {attachmentCount} file{attachmentCount > 1 ? 's' : ''}
          </span>
        )}

        {visibleTags.length > 0 && (
          visibleTags.map((tag) => (
            <Link key={tag.id} to={`/notes?tag=${tag.id}`} className="tag-chip">
              #{tag.name}
            </Link>
          ))
        )}

        {hiddenTagCount > 0 && (
          <span className="folder-badge" title={`${hiddenTagCount} more tag(s)`}>
            +{hiddenTagCount}
          </span>
        )}

        <span className="note-card-date">{dateStr}</span>
      </div>
    </motion.article>
  );
}
