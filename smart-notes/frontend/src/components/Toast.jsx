import React from 'react';
import { AnimatePresence, motion } from 'framer-motion';
import { toastMotion } from '../utils/motion';

/**
 * Toast / Error message notification banner with restrained Framer Motion enter/exit.
 */
export default function Toast({ message, type = 'error', onClose }) {
  return (
    <AnimatePresence>
      {message && (
        <motion.div
          key={`${type}-${message}`}
          className={`alert ${type === 'error' ? 'alert-error' : 'alert-success'}`}
          role={type === 'error' ? 'alert' : 'status'}
          {...toastMotion}
        >
          <span>{message}</span>
          {onClose && (
            <button
              type="button"
              onClick={onClose}
              className="btn-text alert-close-btn"
              aria-label="Dismiss alert"
            >
              <svg
                width="14"
                height="14"
                viewBox="0 0 24 24"
                fill="none"
                stroke="currentColor"
                strokeWidth="2.5"
                strokeLinecap="round"
                strokeLinejoin="round"
                aria-hidden="true"
              >
                <line x1="18" y1="6" x2="6" y2="18" />
                <line x1="6" y1="6" x2="18" y2="18" />
              </svg>
            </button>
          )}
        </motion.div>
      )}
    </AnimatePresence>
  );
}
