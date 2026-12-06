import React, { useState, useEffect, useCallback, useRef } from 'react';
import {
  BrowserRouter as Router,
  Routes,
  Route,
  Link,
  Navigate,
  useNavigate,
  useLocation,
} from 'react-router-dom';
import Sidebar from './components/Sidebar';
import Logo from './components/Logo';
import ThemeToggle from './components/ThemeToggle';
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
  const navigate = useNavigate();
  const location = useLocation();
  const [folders, setFolders] = useState([]);
  const [tags, setTags] = useState([]);
  const [totalNotes, setTotalNotes] = useState(0);
  const [mobileMenuOpen, setMobileMenuOpen] = useState(false);
  const [topSearch, setTopSearch] = useState('');
  const [syncing, setSyncing] = useState(false);
  const [lastSyncedAt, setLastSyncedAt] = useState(null);
  const [syncRevision, setSyncRevision] = useState(0);
  const topSearchRef = useRef(null);
  const isMac = typeof navigator !== 'undefined' && /Mac|iPod|iPhone|iPad/.test(navigator.platform);

  useEffect(() => {
    const params = new URLSearchParams(location.search);
    setTopSearch(params.get('q') || '');
  }, [location.search, location.pathname]);

  const refreshWorkspace = useCallback(async (triggerPageRefresh = false) => {
    setSyncing(true);
    try {
      const data = await syncWorkspace(null);
      setFolders(data.folders || []);
      setTags(data.tags || []);
      setTotalNotes((data.notes || []).length);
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

  // Auto-sync when tab regains focus from another device or window
  useEffect(() => {
    const handleFocus = () => {
      refreshWorkspace(true);
    };
    window.addEventListener('focus', handleFocus);
    return () => window.removeEventListener('focus', handleFocus);
  }, [refreshWorkspace]);

  // Global Ctrl+K / ⌘K / / shortcut to focus topbar search
  useEffect(() => {
    const handleKeyDown = (e) => {
      const activeTag = document.activeElement?.tagName;
      const isEditing = activeTag === 'INPUT' || activeTag === 'TEXTAREA' || document.activeElement?.isContentEditable;
      if ((e.key === '/' || ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === 'k')) && !isEditing) {
        e.preventDefault();
        topSearchRef.current?.focus();
        topSearchRef.current?.select();
      }
    };

    window.addEventListener('keydown', handleKeyDown);
    return () => window.removeEventListener('keydown', handleKeyDown);
  }, []);

  const handleTopSearchSubmit = (e) => {
    e.preventDefault();
    if (topSearch.trim()) {
      navigate(`/notes?q=${encodeURIComponent(topSearch.trim())}`);
    } else {
      navigate('/notes');
    }
  };

  const handleClearTopSearch = () => {
    setTopSearch('');
    topSearchRef.current?.focus();
    if (location.pathname === '/notes') {
      navigate('/notes');
    }
  };

  const syncLabel = syncing
    ? 'Syncing...'
    : lastSyncedAt
      ? `Synced ${new Date(lastSyncedAt).toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' })}`
      : 'Sync';

  return (
    <div className="app-layout">
      <Sidebar
        user={user}
        folders={folders}
        tags={tags}
        totalNotes={totalNotes}
        isOpen={mobileMenuOpen}
        onClose={() => setMobileMenuOpen(false)}
        onLogout={onLogout}
      />

      <div className="main-content">
        <header className="topbar">
          <div className="topbar-left">
            <button
              type="button"
              className="mobile-menu-btn"
              onClick={() => setMobileMenuOpen((prev) => !prev)}
              aria-label="Toggle navigation menu"
              aria-expanded={mobileMenuOpen}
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
              <Logo size={26} showText={false} />
            </Link>
            <div className="topbar-title">
              Personal Knowledge Base
            </div>
          </div>

          <form className="topbar-search-form" onSubmit={handleTopSearchSubmit}>
            <svg
              className="topbar-search-icon"
              width="18"
              height="18"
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
              ref={topSearchRef}
              type="text"
              className="topbar-search-input"
              placeholder={`Search notes... (${isMac ? '⌘K' : 'Ctrl+K'})`}
              value={topSearch}
              onChange={(e) => setTopSearch(e.target.value)}
              onKeyDown={(e) => {
                if (e.key === 'Escape') {
                  handleClearTopSearch();
                }
              }}
              aria-label="Search notes"
            />
            {topSearch ? (
              <button
                type="button"
                className="topbar-search-clear-btn"
                onClick={handleClearTopSearch}
                title="Clear search (Esc)"
                aria-label="Clear search"
              >
                <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.5" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
                  <line x1="18" y1="6" x2="6" y2="18" />
                  <line x1="6" y1="6" x2="18" y2="18" />
                </svg>
              </button>
            ) : (
              <kbd className="topbar-search-kbd" title={`Press ${isMac ? '⌘K' : 'Ctrl+K'} or / to search`}>
                <span>{isMac ? '⌘' : 'Ctrl'}</span>
                <span>K</span>
              </kbd>
            )}
          </form>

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
            <Link to="/notes/new" className="btn btn-primary topbar-new-btn">
              <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.5" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
                <line x1="12" y1="5" x2="12" y2="19" />
                <line x1="5" y1="12" x2="19" y2="12" />
              </svg>
              <span>New note</span>
            </Link>
          </div>
        </header>

        <main className="content-area">
          <Routes>
            <Route path="/" element={<DashboardPage syncRevision={syncRevision} onDataChange={() => refreshWorkspace(false)} />} />
            <Route path="/notes" element={<NotesPage syncRevision={syncRevision} onDataChange={() => refreshWorkspace(false)} />} />
            <Route path="/notes/new" element={<NoteFormPage onDataChange={() => refreshWorkspace(false)} />} />
            <Route path="/notes/:id/edit" element={<NoteFormPage onDataChange={() => refreshWorkspace(false)} />} />
            <Route path="/notes/:id" element={<NoteDetailPage capabilities={capabilities} syncRevision={syncRevision} onDataChange={() => refreshWorkspace(false)} />} />
            <Route path="/folders" element={<FoldersPage onDataChange={() => refreshWorkspace(false)} />} />
            <Route path="*" element={<Navigate to="/" replace />} />
          </Routes>
        </main>
      </div>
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
    <Router>
      <AppRouter />
    </Router>
  );
}
