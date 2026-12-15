import React, { useState, useEffect } from 'react';
import { Link } from 'react-router-dom';
import { motion, AnimatePresence } from 'framer-motion';
import Logo from '../components/Logo';
import ThemeToggle from '../components/ThemeToggle';
import Toast from '../components/Toast';
import { login, signup } from '../api';
import { CARD_EASE } from '../utils/motion';

const REMEMBER_PREF_KEY = 'sn_remember_me';

export default function AuthPage({ mode = 'login', onAuthSuccess }) {
  const isSignup = mode === 'signup';
  const [username, setUsername] = useState('');
  const [password, setPassword] = useState('');
  const [confirmPassword, setConfirmPassword] = useState('');
  const [showPassword, setShowPassword] = useState(false);
  const [showConfirmPassword, setShowConfirmPassword] = useState(false);
  const [rememberMe, setRememberMe] = useState(() => {
    try {
      return localStorage.getItem(REMEMBER_PREF_KEY) === 'true';
    } catch {
      return false;
    }
  });
  const [showForgotHelp, setShowForgotHelp] = useState(false);
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState(null);
  const [fieldErrors, setFieldErrors] = useState({});

  useEffect(() => {
    setError(null);
    setFieldErrors({});
    setShowPassword(false);
    setShowConfirmPassword(false);
    setShowForgotHelp(false);
  }, [mode]);

  const clearFieldError = (field) => {
    setFieldErrors((prev) => {
      if (!prev[field]) return prev;
      const next = { ...prev };
      delete next[field];
      return next;
    });
  };

  const validateFields = () => {
    const errs = {};
    const cleanUser = username.trim();

    if (!cleanUser) {
      errs.username = 'Username is required.';
    } else if (isSignup) {
      if (cleanUser.length < 3 || cleanUser.length > 30) {
        errs.username = 'Username must be between 3 and 30 characters.';
      } else if (!/^[a-zA-Z0-9_]+$/.test(cleanUser)) {
        errs.username = 'Only letters, numbers, and underscores are allowed.';
      }
    }

    if (!password) {
      errs.password = 'Password is required.';
    } else if (isSignup && password.length < 8) {
      errs.password = 'Password must be at least 8 characters long.';
    }

    if (isSignup) {
      if (!confirmPassword) {
        errs.confirmPassword = 'Please confirm your password.';
      } else if (password !== confirmPassword) {
        errs.confirmPassword = 'Passwords do not match.';
      }
    }

    return errs;
  };

  const handleSubmit = async (e) => {
    e.preventDefault();
    if (submitting) return;
    setError(null);

    const validation = validateFields();
    if (Object.keys(validation).length > 0) {
      setFieldErrors(validation);
      return;
    }
    setFieldErrors({});

    const cleanUser = username.trim();
    setSubmitting(true);
    try {
      const data = isSignup
        ? await signup(cleanUser, password, confirmPassword)
        : await login(cleanUser, password);

      if (!isSignup) {
        try {
          if (rememberMe) {
            localStorage.setItem(REMEMBER_PREF_KEY, 'true');
          } else {
            localStorage.removeItem(REMEMBER_PREF_KEY);
          }
          localStorage.removeItem('sn_remember_username');
        } catch {
          // Ignore storage errors
        }
      }

      if (onAuthSuccess) onAuthSuccess(data.user);
    } catch (err) {
      setError(err.message || 'Authentication failed. Please try again.');
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <div className="auth-shell">
      <div className="auth-ambient-bg" aria-hidden="true" />
      <div className="auth-dot-grid" aria-hidden="true" />

      <div className="auth-theme-corner">
        <ThemeToggle />
      </div>

      <motion.div
        className="auth-container"
        initial={{ opacity: 0, y: 10 }}
        animate={{ opacity: 1, y: 0 }}
        transition={{ duration: 0.22, ease: CARD_EASE }}
      >
        <div className="auth-brand">
          <Logo variant="hero" />
        </div>

        <div className="auth-card">
          <h1 className="auth-title">{isSignup ? 'Create account' : 'Sign in'}</h1>
          <p className="auth-desc">
            {isSignup
              ? 'Create a private notebook synced across your devices.'
              : 'Sign in to access your private notes, folders, and attachments.'}
          </p>

          <Toast message={error} type="error" onClose={() => setError(null)} />

          <form onSubmit={handleSubmit} noValidate>
            <div className="form-group">
              <label className="form-label" htmlFor="auth-username">
                Username
              </label>
              <input
                id="auth-username"
                type="text"
                className={`form-input auth-input ${fieldErrors.username ? 'is-invalid' : ''}`}
                value={username}
                onChange={(e) => {
                  setUsername(e.target.value);
                  clearFieldError('username');
                }}
                placeholder="Enter username"
                autoComplete="username"
                maxLength={30}
                aria-invalid={Boolean(fieldErrors.username)}
                aria-describedby={fieldErrors.username ? 'auth-username-error' : undefined}
                autoFocus
              />
              {fieldErrors.username && (
                <div id="auth-username-error" className="auth-field-error" role="alert">
                  {fieldErrors.username}
                </div>
              )}
            </div>

            <div className="form-group">
              <div className="auth-label-row">
                <label className="form-label" htmlFor="auth-password" style={{ marginBottom: 0 }}>
                  Password
                </label>
                {!isSignup && (
                  <button
                    type="button"
                    className="auth-forgot-link"
                    onClick={() => setShowForgotHelp((prev) => !prev)}
                  >
                    Forgot password?
                  </button>
                )}
              </div>

              <div className="auth-password-wrap">
                <input
                  id="auth-password"
                  type={showPassword ? 'text' : 'password'}
                  className={`form-input auth-input auth-password-input ${fieldErrors.password ? 'is-invalid' : ''}`}
                  value={password}
                  onChange={(e) => {
                    setPassword(e.target.value);
                    clearFieldError('password');
                  }}
                  placeholder={isSignup ? 'At least 8 characters' : 'Enter your password'}
                  autoComplete={isSignup ? 'new-password' : 'current-password'}
                  aria-invalid={Boolean(fieldErrors.password)}
                  aria-describedby={fieldErrors.password ? 'auth-password-error' : undefined}
                />
                <button
                  type="button"
                  className="auth-eye-btn"
                  onClick={() => setShowPassword((prev) => !prev)}
                  aria-label={showPassword ? 'Hide password' : 'Show password'}
                  aria-pressed={showPassword}
                  title={showPassword ? 'Hide password' : 'Show password'}
                >
                  {showPassword ? (
                    <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
                      <path d="M17.94 17.94A10.07 10.07 0 0 1 12 20c-7 0-11-8-11-8a18.45 18.45 0 0 1 5.06-5.94" />
                      <path d="M9.9 4.24A9.12 9.12 0 0 1 12 4c7 0 11 8 11 8a18.5 18.5 0 0 1-2.16 3.19" />
                      <path d="M14.12 14.12a3 3 0 1 1-4.24-4.24" />
                      <line x1="1" y1="1" x2="23" y2="23" />
                    </svg>
                  ) : (
                    <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
                      <path d="M1 12s4-8 11-8 11 8 11 8-4 8-11 8-11-8-11-8z" />
                      <circle cx="12" cy="12" r="3" />
                    </svg>
                  )}
                </button>
              </div>

              {fieldErrors.password && (
                <div id="auth-password-error" className="auth-field-error" role="alert">
                  {fieldErrors.password}
                </div>
              )}

              <AnimatePresence>
                {!isSignup && showForgotHelp && (
                  <motion.div
                    className="auth-forgot-note"
                    initial={{ opacity: 0, y: -4 }}
                    animate={{ opacity: 1, y: 0 }}
                    exit={{ opacity: 0, y: -4 }}
                    transition={{ duration: 0.14, ease: CARD_EASE }}
                  >
                    Self-service password reset isn&apos;t enabled for username accounts yet. Try your remembered password or{' '}
                    <Link to="/signup">create a new account</Link>.
                  </motion.div>
                )}
              </AnimatePresence>
            </div>

            {isSignup && (
              <div className="form-group">
                <label className="form-label" htmlFor="auth-confirm-password">
                  Confirm password
                </label>
                <div className="auth-password-wrap">
                  <input
                    id="auth-confirm-password"
                    type={showConfirmPassword ? 'text' : 'password'}
                    className={`form-input auth-input auth-password-input ${fieldErrors.confirmPassword ? 'is-invalid' : ''}`}
                    value={confirmPassword}
                    onChange={(e) => {
                      setConfirmPassword(e.target.value);
                      clearFieldError('confirmPassword');
                    }}
                    placeholder="Re-enter your password"
                    autoComplete="new-password"
                    aria-invalid={Boolean(fieldErrors.confirmPassword)}
                    aria-describedby={fieldErrors.confirmPassword ? 'auth-confirm-error' : undefined}
                  />
                  <button
                    type="button"
                    className="auth-eye-btn"
                    onClick={() => setShowConfirmPassword((prev) => !prev)}
                    aria-label={showConfirmPassword ? 'Hide confirm password' : 'Show confirm password'}
                    aria-pressed={showConfirmPassword}
                    title={showConfirmPassword ? 'Hide confirm password' : 'Show confirm password'}
                  >
                    {showConfirmPassword ? (
                      <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
                        <path d="M17.94 17.94A10.07 10.07 0 0 1 12 20c-7 0-11-8-11-8a18.45 18.45 0 0 1 5.06-5.94" />
                        <path d="M9.9 4.24A9.12 9.12 0 0 1 12 4c7 0 11 8 11 8a18.5 18.5 0 0 1-2.16 3.19" />
                        <path d="M14.12 14.12a3 3 0 1 1-4.24-4.24" />
                        <line x1="1" y1="1" x2="23" y2="23" />
                      </svg>
                    ) : (
                      <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
                        <path d="M1 12s4-8 11-8 11 8 11 8-4 8-11 8-11-8-11-8z" />
                        <circle cx="12" cy="12" r="3" />
                      </svg>
                    )}
                  </button>
                </div>
                {fieldErrors.confirmPassword && (
                  <div id="auth-confirm-error" className="auth-field-error" role="alert">
                    {fieldErrors.confirmPassword}
                  </div>
                )}
              </div>
            )}

            {!isSignup && (
              <div className="auth-remember-row">
                <label className="auth-remember-label" htmlFor="auth-remember">
                  <input
                    id="auth-remember"
                    type="checkbox"
                    className="auth-remember-checkbox"
                    checked={rememberMe}
                    onChange={(e) => setRememberMe(e.target.checked)}
                  />
                  <span>Remember me</span>
                </label>
              </div>
            )}

            <button type="submit" className="btn btn-primary auth-submit" disabled={submitting}>
              {submitting ? (
                <>
                  <svg
                    className="loading-spinner-icon auth-btn-spinner"
                    width="15"
                    height="15"
                    viewBox="0 0 24 24"
                    fill="none"
                    stroke="currentColor"
                    strokeWidth="2.4"
                    strokeLinecap="round"
                    strokeLinejoin="round"
                    aria-hidden="true"
                  >
                    <path d="M21 12a9 9 0 1 1-6.219-8.56" />
                  </svg>
                  <span>{isSignup ? 'Creating account...' : 'Signing in...'}</span>
                </>
              ) : (
                isSignup ? 'Create account' : 'Sign in'
              )}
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
      </motion.div>
    </div>
  );
}
