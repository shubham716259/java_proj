import React, { useState } from 'react';
import { Link } from 'react-router-dom';
import Logo from '../components/Logo';
import ThemeToggle from '../components/ThemeToggle';
import Toast from '../components/Toast';
import { login, signup } from '../api';

export default function AuthPage({ mode = 'login', onAuthSuccess }) {
  const isSignup = mode === 'signup';
  const [username, setUsername] = useState('');
  const [password, setPassword] = useState('');
  const [confirmPassword, setConfirmPassword] = useState('');
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState(null);

  const handleSubmit = async (e) => {
    e.preventDefault();
    setError(null);

    const cleanUser = username.trim();
    if (!cleanUser || !password) {
      setError('Please enter both username and password.');
      return;
    }

    if (isSignup) {
      if (cleanUser.length < 3 || cleanUser.length > 30) {
        setError('Username must be between 3 and 30 characters.');
        return;
      }
      if (!/^[a-zA-Z0-9_]+$/.test(cleanUser)) {
        setError('Username may only contain letters, numbers, and underscores.');
        return;
      }
      if (password.length < 8) {
        setError('Password must be at least 8 characters long.');
        return;
      }
      if (password !== confirmPassword) {
        setError('Passwords do not match.');
        return;
      }
    }

    setSubmitting(true);
    try {
      const data = isSignup
        ? await signup(cleanUser, password, confirmPassword)
        : await login(cleanUser, password);
      if (onAuthSuccess) onAuthSuccess(data.user);
    } catch (err) {
      setError(err.message || 'Authentication failed. Please try again.');
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <div className="auth-shell">
      <div className="auth-theme-corner">
        <ThemeToggle />
      </div>

      <div className="auth-container">
        <div className="auth-brand">
          <Logo size={40} showText={true} />
          <div className="brand-sub" style={{ marginTop: '4px' }}>
            Personal Knowledge Base
          </div>
        </div>

        <div className="auth-card">
          <h1 className="auth-title">{isSignup ? 'Create account' : 'Sign in'}</h1>
          <p className="auth-desc">
            {isSignup
              ? 'Create a private notebook synced across your devices.'
              : 'Sign in to access your private notes, folders, and attachments.'}
          </p>

          <Toast message={error} type="error" onClose={() => setError(null)} />

          <form onSubmit={handleSubmit}>
            <div className="form-group">
              <label className="form-label" htmlFor="auth-username">
                Username
              </label>
              <input
                id="auth-username"
                type="text"
                className="form-input"
                value={username}
                onChange={(e) => setUsername(e.target.value)}
                placeholder="e.g. alex_notes"
                autoComplete="username"
                maxLength={30}
                required
                autoFocus
              />
            </div>

            <div className="form-group">
              <label className="form-label" htmlFor="auth-password">
                Password
              </label>
              <input
                id="auth-password"
                type="password"
                className="form-input"
                value={password}
                onChange={(e) => setPassword(e.target.value)}
                placeholder={isSignup ? 'At least 8 characters' : 'Enter your password'}
                autoComplete={isSignup ? 'new-password' : 'current-password'}
                minLength={isSignup ? 8 : 1}
                required
              />
            </div>

            {isSignup && (
              <div className="form-group">
                <label className="form-label" htmlFor="auth-confirm-password">
                  Confirm password
                </label>
                <input
                  id="auth-confirm-password"
                  type="password"
                  className="form-input"
                  value={confirmPassword}
                  onChange={(e) => setConfirmPassword(e.target.value)}
                  placeholder="Re-enter your password"
                  autoComplete="new-password"
                  minLength={8}
                  required
                />
              </div>
            )}

            <button type="submit" className="btn btn-primary auth-submit" disabled={submitting}>
              {submitting ? 'Please wait...' : isSignup ? 'Create account' : 'Sign in'}
            </button>
          </form>

          <p className="auth-switch">
            {isSignup ? (
              <>
                Already have an account? <Link to="/login">Sign in</Link>
              </>
            ) : (
              <>
                New to Smart Notes? <Link to="/signup">Create account</Link>
              </>
            )}
          </p>
        </div>
      </div>
    </div>
  );
}
