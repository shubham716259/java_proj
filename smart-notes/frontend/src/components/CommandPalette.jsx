import React, { useState, useEffect, useMemo, useRef } from 'react';
import { useNavigate } from 'react-router-dom';
import { AnimatePresence, motion } from 'framer-motion';
import { overlayMotion, dialogMotion } from '../utils/motion';

/**
 * Centered Linear-inspired Command Palette modal triggered by Ctrl+K / Cmd+K or header search bar.
 */
export default function CommandPalette({
  isOpen,
  onClose,
  notes = [],
  folders = [],
  tags = [],
  onSync,
}) {
  const navigate = useNavigate();
  const [query, setQuery] = useState('');
  const [activeIndex, setActiveIndex] = useState(0);
  const inputRef = useRef(null);

  useEffect(() => {
    if (isOpen) {
      setQuery('');
      setActiveIndex(0);
      requestAnimationFrame(() => {
        inputRef.current?.focus();
      });
    }
  }, [isOpen]);

  const items = useMemo(() => {
    const q = query.trim().toLowerCase();
    const results = [];

    const matchedNotes = notes
      .filter((n) => {
        if (!q) return true;
        return (
          (n.title && n.title.toLowerCase().includes(q)) ||
          (n.content && n.content.toLowerCase().includes(q)) ||
          (n.folder?.name && n.folder.name.toLowerCase().includes(q)) ||
          (n.tags && n.tags.some((t) => t.name.toLowerCase().includes(q)))
        );
      })
      .slice(0, q ? 8 : 5);

    matchedNotes.forEach((n) => {
      results.push({
        id: `note-${n.id}`,
        group: q ? 'Matching Notes' : 'Recent Notes',
        title: n.title || 'Untitled Note',
        subtitle: n.folder?.name
          ? `${n.folder.name}${n.isPinned ? ' • Pinned' : ''}`
          : n.isPinned
            ? 'Pinned'
            : 'Note',
        badge: n.isPinned ? 'Pinned' : null,
        kind: 'note',
        action: () => navigate(`/notes/${n.id}`),
      });
    });

    const actions = [
      {
        id: 'act-new-note',
        group: 'Actions',
        title: 'Create new note',
        subtitle: 'Open the rich note editor',
        kind: 'action',
        keywords: 'new create write add note',
        action: () => navigate('/notes/new'),
      },
      {
        id: 'act-dashboard',
        group: 'Actions',
        title: 'Go to Dashboard',
        subtitle: 'Pinned and recently updated notes',
        kind: 'nav',
        keywords: 'home dashboard overview',
        action: () => navigate('/'),
      },
      {
        id: 'act-all-notes',
        group: 'Actions',
        title: 'Browse all notes',
        subtitle: 'Filter by folder, tag, or sort order',
        kind: 'nav',
        keywords: 'all notes list browse',
        action: () => navigate('/notes'),
      },
      {
        id: 'act-pinned',
        group: 'Actions',
        title: 'View pinned notes',
        subtitle: 'Jump to your pinned notes',
        kind: 'nav',
        keywords: 'pinned starred favorites',
        action: () => navigate('/notes?pinned=true'),
      },
      {
        id: 'act-folders',
        group: 'Actions',
        title: 'Manage folders & tags',
        subtitle: 'Create folders or browse tags',
        kind: 'nav',
        keywords: 'folders tags manage organize',
        action: () => navigate('/folders'),
      },
      {
        id: 'act-sync',
        group: 'Actions',
        title: 'Sync workspace now',
        subtitle: 'Pull latest notes, folders, and tags',
        kind: 'sync',
        keywords: 'sync refresh reload',
        action: () => {
          if (onSync) onSync();
        },
      },
    ];

    actions
      .filter((a) => !q || a.title.toLowerCase().includes(q) || a.keywords.includes(q))
      .forEach((a) => results.push(a));

    if (q) {
      folders
        .filter((f) => f.name.toLowerCase().includes(q))
        .slice(0, 4)
        .forEach((f) => {
          results.push({
            id: `folder-${f.id}`,
            group: 'Folders',
            title: f.name,
            subtitle: `${f.noteCount || 0} note(s)`,
            kind: 'folder',
            action: () => navigate(`/notes?folderId=${f.id}`),
          });
        });

      tags
        .filter((t) => t.name.toLowerCase().includes(q))
        .slice(0, 4)
        .forEach((t) => {
          results.push({
            id: `tag-${t.id}`,
            group: 'Tags',
            title: `#${t.name}`,
            subtitle: 'Filter notes with this tag',
            kind: 'tag',
            action: () => navigate(`/notes?tag=${t.id}`),
          });
        });

      results.push({
        id: 'act-full-search',
        group: 'Search',
        title: `Search all notes for "${query.trim()}"`,
        subtitle: 'Open full server search results',
        kind: 'search',
        action: () => navigate(`/notes?q=${encodeURIComponent(query.trim())}`),
      });
    }

    return results;
  }, [notes, folders, tags, query, navigate, onSync]);

  useEffect(() => {
    setActiveIndex(0);
  }, [query]);

  useEffect(() => {
    if (!isOpen) return;
    const handleKey = (e) => {
      if (e.key === 'Escape') {
        e.preventDefault();
        onClose();
      } else if (e.key === 'ArrowDown') {
        e.preventDefault();
        setActiveIndex((prev) => (items.length === 0 ? 0 : (prev + 1) % items.length));
      } else if (e.key === 'ArrowUp') {
        e.preventDefault();
        setActiveIndex((prev) => (items.length === 0 ? 0 : (prev - 1 + items.length) % items.length));
      } else if (e.key === 'Enter' && items.length > 0) {
        e.preventDefault();
        const chosen = items[activeIndex] || items[0];
        if (chosen) {
          chosen.action();
          onClose();
        }
      }
    };
    window.addEventListener('keydown', handleKey);
    return () => window.removeEventListener('keydown', handleKey);
  }, [isOpen, items, activeIndex, onClose]);

  const renderIcon = (kind) => {
    if (kind === 'folder') {
      return (
        <svg width="15" height="15" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
          <path d="M22 19a2 2 0 0 1-2 2H4a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h5l2 3h9a2 2 0 0 1 2 2z" />
        </svg>
      );
    }
    if (kind === 'tag') {
      return (
        <svg width="15" height="15" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
          <path d="M20.59 13.41l-7.17 7.17a2 2 0 0 1-2.83 0L2 12V2h10l8.59 8.59a2 2 0 0 1 0 2.82z" />
          <line x1="7" y1="7" x2="7.01" y2="7" />
        </svg>
      );
    }
    if (kind === 'action') {
      return (
        <svg width="15" height="15" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
          <line x1="12" y1="5" x2="12" y2="19" />
          <line x1="5" y1="12" x2="19" y2="12" />
        </svg>
      );
    }
    if (kind === 'search') {
      return (
        <svg width="15" height="15" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
          <circle cx="11" cy="11" r="8" />
          <line x1="21" y1="21" x2="16.65" y2="16.65" />
        </svg>
      );
    }
    return (
      <svg width="15" height="15" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
        <path d="M14 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8z" />
        <polyline points="14 2 14 8 20 8" />
      </svg>
    );
  };

  let lastGroup = null;

  return (
    <AnimatePresence>
      {isOpen && (
        <motion.div
          className="cmd-overlay"
          role="dialog"
          aria-modal="true"
          aria-label="Command palette"
          onMouseDown={(e) => {
            if (e.target === e.currentTarget) onClose();
          }}
          {...overlayMotion}
        >
          <motion.div className="cmd-dialog" {...dialogMotion}>
            <div className="cmd-input-row">
              <svg
                className="cmd-search-icon"
                width="16"
                height="16"
                viewBox="0 0 24 24"
                fill="none"
                stroke="currentColor"
                strokeWidth="2"
                strokeLinecap="round"
                strokeLinejoin="round"
                aria-hidden="true"
              >
                <circle cx="11" cy="11" r="8" />
                <line x1="21" y1="21" x2="16.65" y2="16.65" />
              </svg>
              <input
                ref={inputRef}
                type="text"
                className="cmd-input"
                placeholder="Search notes, folders, tags, or commands..."
                value={query}
                onChange={(e) => setQuery(e.target.value)}
                aria-label="Command palette search"
              />
              <kbd className="cmd-esc-hint">ESC</kbd>
            </div>

            <div className="cmd-list" role="listbox">
              {items.length === 0 ? (
                <div className="cmd-empty">No matching notes or commands found.</div>
              ) : (
                items.map((item, idx) => {
                  const showGroup = item.group !== lastGroup;
                  lastGroup = item.group;
                  return (
                    <React.Fragment key={item.id}>
                      {showGroup && <div className="cmd-group-label">{item.group}</div>}
                      <button
                        type="button"
                        role="option"
                        aria-selected={idx === activeIndex}
                        className={`cmd-item ${idx === activeIndex ? 'active' : ''}`}
                        onMouseEnter={() => setActiveIndex(idx)}
                        onClick={() => {
                          item.action();
                          onClose();
                        }}
                      >
                        <div className="cmd-item-left">
                          <span className="cmd-item-icon" aria-hidden="true">
                            {renderIcon(item.kind)}
                          </span>
                          <div className="cmd-item-text">
                            <span className="cmd-item-title">{item.title}</span>
                            {item.subtitle && <span className="cmd-item-sub">{item.subtitle}</span>}
                          </div>
                        </div>
                        {item.badge && <span className="cmd-item-badge">{item.badge}</span>}
                      </button>
                    </React.Fragment>
                  );
                })
              )}
            </div>

            <div className="cmd-footer">
              <div className="cmd-footer-hints">
                <span className="cmd-footer-hint"><kbd>↑↓</kbd> navigate</span>
                <span className="cmd-footer-hint"><kbd>↵</kbd> open</span>
                <span className="cmd-footer-hint"><kbd>Esc</kbd> close</span>
              </div>
              <span>{notes.length} note(s)</span>
            </div>
          </motion.div>
        </motion.div>
      )}
    </AnimatePresence>
  );
}
