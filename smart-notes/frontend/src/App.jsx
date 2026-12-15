import React, { useState, useEffect, useCallback, useRef } from 'react';
import { MotionConfig, AnimatePresence, motion } from 'framer-motion';
import {
  BrowserRouter as Router,
  Routes,
  Route,
  Link,
  Navigate,
  useLocation,
} from 'react-router-dom';
import Sidebar from './components/Sidebar';
import Logo from './components/Logo';
import ThemeToggle from './components/ThemeToggle';
import CommandPalette from './components/CommandPalette';
import { pageVariants, overlayMotion } from './utils/motion';
import AuthPage from './pages/AuthPage';
import DashboardPage from './pages/DashboardPage';
import NotesPage from './pages/NotesPage';
import NoteDetailPage from './pages/NoteDetailPage';
import NoteFormPage from './pages/NoteFormPage';
import FoldersPage from './pages/FoldersPage';
import {
  getCurrentUser,
  getCapabilities,
  logout,
  syncWorkspace,
  onUnauthorized,
} from './api';
import './App.css';

function AppShell({
  user,
  capabilities,
  onLogout,
}) {
  const location = useLocation();
  const [folders, setFolders] = useState([]);
  const [tags, setTags] = useState([]);
  const [workspaceNotes, setWorkspaceNotes] = useState([]);
  const [totalNotes, setTotalNotes] = useState(0);
  const [pinnedCount, setPinnedCount] = useState(0);
  const [mobileMenuOpen, setMobileMenuOpen] = useState(false);
  const [commandOpen, setCommandOpen] = useState(false);
  const [syncing, setSyncing] = useState(false);
  const [lastSyncedAt, setLastSyncedAt] = useState(null);
  const [syncRevision, setSyncRevision] = useState(0);
  const lastFocusSyncRef = useRef(0);
  const mainContentRef = useRef(null);
  const rafRef = useRef(null);
  const pendingPointerRef = useRef({ x: 0, y: 0 });
  const isMac = typeof navigator !== 'undefined' && /Mac|iPod|iPhone|iPad/.test(navigator.platform);

  const refreshWorkspace = useCallback(async (triggerPageRefresh = false) => {
    setSyncing(true);
    try {
      const data = await syncWorkspace(null);
      const syncedNotes = data.notes || [];
      setFolders(data.folders || []);
      setTags(data.tags || []);
      setWorkspaceNotes(syncedNotes);
      setTotalNotes(syncedNotes.length);
      setPinnedCount(syncedNotes.filter((n) => n.isPinned).length);
      setLastSyncedAt(data.serverTime || new Date().toISOString());
      if (triggerPageRefresh) {
        setSyncRevision((r) => r + 1);
      }
    } catch (err) {
      console.error('Error syncing workspace:', err);
    } finally {
      setSyncing(false);
    }
  }, []);

  useEffect(() => {
    refreshWorkspace(false);
  }, [refreshWorkspace]);

  // Auto-sync when tab regains focus from another device or window (throttled & skipped during file picker focus return)
  useEffect(() => {
    const handleFocus = () => {
      const now = Date.now();
      if (now - lastFocusSyncRef.current < 5000) return;
      lastFocusSyncRef.current = now;
      refreshWorkspace(true);
    };
    window.addEventListener('focus', handleFocus);
    return () => window.removeEventListener('focus', handleFocus);
  }, [refreshWorkspace]);

  // Global Ctrl+K / ⌘K (or / when not typing) opens centered Command Palette
  useEffect(() => {
    const handleKeyDown = (e) => {
      const isCmdK = (e.ctrlKey || e.metaKey) && e.key.toLowerCase() === 'k';
      const activeTag = document.activeElement?.tagName;
      const isEditing = activeTag === 'INPUT' || activeTag === 'TEXTAREA' || document.activeElement?.isContentEditable;
      if (isCmdK) {
        e.preventDefault();
        setCommandOpen((prev) => !prev);
      } else if (e.key === '/' && !isEditing) {
        e.preventDefault();
        setCommandOpen(true);
      }
    };

    window.addEventListener('keydown', handleKeyDown);
    return () => window.removeEventListener('keydown', handleKeyDown);
  }, []);

  // Close mobile sidebar drawer on Escape
  useEffect(() => {
    if (!mobileMenuOpen) return;
    const onEsc = (e) => {
      if (e.key === 'Escape') setMobileMenuOpen(false);
    };
    window.addEventListener('keydown', onEsc);
    return () => window.removeEventListener('keydown', onEsc);
  }, [mobileMenuOpen]);

  // Clean up any pending cursor-spotlight animation frame
  useEffect(() => {
    return () => {
      if (rafRef.current != null) {
        cancelAnimationFrame(rafRef.current);
      }
    };
  }, []);

  const handleWorkspaceMouseMove = useCallback((e) => {
    pendingPointerRef.current = { x: e.clientX, y: e.clientY };
    if (rafRef.current != null) return;

    rafRef.current = requestAnimationFrame(() => {
      rafRef.current = null;
      const el = mainContentRef.current;
      if (!el) return;
      const rect = el.getBoundingClientRect();
      const x = pendingPointerRef.current.x - rect.left;
      const y = pendingPointerRef.current.y - rect.top;
      el.style.setProperty('--mouse-x', `${x}px`);
      el.style.setProperty('--mouse-y', `${y}px`);
      el.classList.add('spotlight-active');
    });
  }, []);

  const handleWorkspaceMouseLeave = useCallback(() => {
    if (rafRef.current != null) {
      cancelAnimationFrame(rafRef.current);
      rafRef.current = null;
    }
    mainContentRef.current?.classList.remove('spotlight-active');
  }, []);

  const syncLabel = syncing
    ? 'Syncing...'
    : lastSyncedAt
      ? `Synced ${new Date(lastSyncedAt).toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' })}`
      : 'Sync';

  return (
    <div className="app-layout">
      <a className="skip-link" href="#main-content">Skip to main content</a>
      <AnimatePresence>
        {mobileMenuOpen && (
          <motion.div
            key="sidebar-backdrop"
            className="sidebar-backdrop"
            onClick={() => setMobileMenuOpen(false)}
            aria-hidden="true"
            {...overlayMotion}
          />
        )}
      </AnimatePresence>

      <Sidebar
        user={user}
        folders={folders}
        tags={tags}
        totalNotes={totalNotes}
        pinnedCount={pinnedCount}
        isOpen={mobileMenuOpen}
        onClose={() => setMobileMenuOpen(false)}
        onLogout={onLogout}
      />

      <div
        ref={mainContentRef}
        className="main-content"
        onMouseMove={handleWorkspaceMouseMove}
        onMouseLeave={handleWorkspaceMouseLeave}
      >
        <div className="workspace-bg-layer" aria-hidden="true">
          <div className="workspace-aurora-blob workspace-aurora-blob--indigo" />
          <div className="workspace-aurora-blob workspace-aurora-blob--violet" />
          <div className="workspace-dots-base" />
          <div className="workspace-dots-spotlight" />
        </div>

        <header className="topbar">
          <div className="topbar-left">
            <button
              type="button"
              className="mobile-menu-btn"
              onClick={() => setMobileMenuOpen((prev) => !prev)}
              aria-label="Toggle navigation menu"
              aria-expanded={mobileMenuOpen}
              aria-controls="workspace-navigation"
            >
              {mobileMenuOpen ? (
                <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
                  <line x1="18" y1="6" x2="6" y2="18" />
                  <line x1="6" y1="6" x2="18" y2="18" />
                </svg>
              ) : (
                <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
                  <line x1="3" y1="6" x2="21" y2="6" />
                  <line x1="3" y1="12" x2="21" y2="12" />
                  <line x1="3" y1="18" x2="21" y2="18" />
                </svg>
              )}
            </button>
            <Link to="/" className="topbar-brand-link" aria-label="Smart Notes Home">
              <Logo variant="navbar" showText={false} />
            </Link>
            <div className="topbar-title">
              My Knowledge Base
            </div>
          </div>

          <button
            type="button"
            className="command-bar-trigger"
            onClick={() => setCommandOpen(true)}
            aria-label={`Open command palette (${isMac ? 'Cmd+K' : 'Ctrl+K'})`}
            aria-haspopup="dialog"
          >
            <span className="command-bar-trigger-left">
              <svg
                className="command-bar-trigger-icon"
                width="15"
                height="15"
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
              <span className="command-bar-trigger-text">
                Search notes, folders, tags...
              </span>
            </span>
            <kbd className="topbar-search-kbd" title={`Press ${isMac ? '⌘K' : 'Ctrl+K'} or /`}>
              <span>{isMac ? '⌘' : 'Ctrl'}</span>
              <span>K</span>
            </kbd>
          </button>

          <div className="topbar-right">
            <button
              type="button"
              className="sync-status-btn"
              onClick={() => refreshWorkspace(true)}
              disabled={syncing}
              title="Sync notes across devices"
            >
              <svg
                className={syncing ? 'loading-spinner-icon' : ''}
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
                <path d="M21 12a9 9 0 0 0-9-9 9.75 9.75 0 0 0-6.74 2.74L3 8" />
                <path d="M3 3v5h5" />
                <path d="M3 12a9 9 0 0 0 9 9 9.75 9.75 0 0 0 6.74-2.74L21 16" />
                <path d="M16 16h5v5" />
              </svg>
              <span className="sync-status-label">{syncLabel}</span>
            </button>
            <ThemeToggle />
            <Link to="/notes/new" className="btn btn-ghost topbar-new-btn">
              <svg width="15" height="15" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
                <line x1="12" y1="5" x2="12" y2="19" />
                <line x1="5" y1="12" x2="19" y2="12" />
              </svg>
              <span>Quick Note</span>
            </Link>
          </div>
        </header>

        <main id="main-content" className="content-area" tabIndex="-1">
          <AnimatePresence mode="wait" initial={false}>
            <motion.div
              key={location.pathname}
              variants={pageVariants}
              initial="initial"
              animate="animate"
              exit="exit"
            >
              <Routes location={location}>
                <Route
                  path="/"
                  element={
                    <DashboardPage
                      syncRevision={syncRevision}
                      totalFolders={folders.length}
                      totalTags={tags.length}
                      onDataChange={() => refreshWorkspace(false)}
                    />
                  }
                />
                <Route path="/notes" element={<NotesPage syncRevision={syncRevision} onDataChange={() => refreshWorkspace(false)} />} />
                <Route path="/notes/new" element={<NoteFormPage onDataChange={() => refreshWorkspace(false)} />} />
                <Route path="/notes/:id/edit" element={<NoteFormPage onDataChange={() => refreshWorkspace(false)} />} />
                <Route path="/notes/:id" element={<NoteDetailPage capabilities={capabilities} syncRevision={syncRevision} onDataChange={() => refreshWorkspace(false)} />} />
                <Route path="/folders" element={<FoldersPage onDataChange={() => refreshWorkspace(false)} />} />
                <Route path="*" element={<Navigate to="/" replace />} />
              </Routes>
            </motion.div>
          </AnimatePresence>
        </main>
      </div>

      <CommandPalette
        isOpen={commandOpen}
        onClose={() => setCommandOpen(false)}
        notes={workspaceNotes}
        folders={folders}
        tags={tags}
        onSync={() => refreshWorkspace(true)}
      />
    </div>
  );
}

function AppRouter() {
  const [user, setUser] = useState(null);
  const [authLoading, setAuthLoading] = useState(true);
  const [capabilities, setCapabilities] = useState({
    aiSummaryEnabled: false,
    attachmentStorageEnabled: true,
    maxAttachmentBytes: 10 * 1024 * 1024,
  });

  useEffect(() => {
    onUnauthorized(() => {
      setUser(null);
    });

    Promise.allSettled([getCurrentUser(), getCapabilities()])
      .then(([meRes, capRes]) => {
        if (meRes.status === 'fulfilled' && meRes.value?.user) {
          setUser(meRes.value.user);
        } else {
          setUser(null);
        }
        if (capRes.status === 'fulfilled' && capRes.value) {
          setCapabilities(capRes.value);
        }
      })
      .finally(() => setAuthLoading(false));
  }, []);

  const handleLogout = async () => {
    await logout();
    setUser(null);
  };

  if (authLoading) {
    return (
      <div className="loading-state" style={{ minHeight: '100vh' }}>
        <svg className="loading-spinner-icon" width="28" height="28" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
          <path d="M21 12a9 9 0 1 1-6.219-8.56" />
        </svg>
        <span>Loading Smart Notes...</span>
      </div>
    );
  }

  return (
    <Routes>
      <Route
        path="/login"
        element={user ? <Navigate to="/" replace /> : <AuthPage mode="login" onAuthSuccess={setUser} />}
      />
      <Route
        path="/signup"
        element={user ? <Navigate to="/" replace /> : <AuthPage mode="signup" onAuthSuccess={setUser} />}
      />
      <Route
        path="/*"
        element={
          user ? (
            <AppShell user={user} capabilities={capabilities} onLogout={handleLogout} />
          ) : (
            <Navigate to="/login" replace />
          )
        }
      />
    </Routes>
  );
}

export default function App() {
  return (
    <MotionConfig reducedMotion="user">
      <Router>
        <AppRouter />
      </Router>
    </MotionConfig>
  );
}
