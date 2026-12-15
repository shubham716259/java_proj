import React, { useEffect } from 'react';
import { AnimatePresence, motion } from 'framer-motion';
import { overlayMotion, dialogMotion } from '../utils/motion';

/**
 * Reusable modal dialog for delete confirmation with smooth Framer Motion transitions.
 */
export default function ConfirmDialog({ isOpen, title, message, onConfirm, onCancel, confirmText = 'Delete' }) {
  useEffect(() => {
    if (!isOpen) return undefined;
    const handleKey = (e) => {
      if (e.key === 'Escape' && onCancel) {
        onCancel();
      }
    };
    window.addEventListener('keydown', handleKey);
    return () => window.removeEventListener('keydown', handleKey);
  }, [isOpen, onCancel]);

  return (
    <AnimatePresence>
      {isOpen && (
        <motion.div
          className="modal-overlay"
          onClick={onCancel}
          {...overlayMotion}
        >
          <motion.div
            className="modal-dialog"
            role="dialog"
            aria-modal="true"
            aria-labelledby="confirm-dialog-title"
            onClick={(e) => e.stopPropagation()}
            {...dialogMotion}
          >
            <h3 id="confirm-dialog-title" className="modal-title">{title}</h3>
            <p className="modal-body">{message}</p>
            <div className="modal-actions">
              <button type="button" className="btn" onClick={onCancel}>
                Cancel
              </button>
              <button type="button" className="btn btn-danger" onClick={onConfirm}>
                {confirmText}
              </button>
            </div>
          </motion.div>
        </motion.div>
      )}
    </AnimatePresence>
  );
}
