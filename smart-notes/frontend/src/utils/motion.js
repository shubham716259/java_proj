/**
 * Shared Framer Motion presets tuned for crisp, GPU-friendly Smart Notes UI motion.
 * Respects <MotionConfig reducedMotion="user"> at the app root.
 */

export const CARD_EASE = [0.22, 1, 0.36, 1];

export const SIDEBAR_SPRING = {
  type: 'spring',
  stiffness: 420,
  damping: 32,
  mass: 0.8,
};

export const DRAWER_SPRING = {
  type: 'spring',
  stiffness: 380,
  damping: 34,
  mass: 0.85,
};

export const pageVariants = {
  initial: { opacity: 0, y: 6 },
  animate: {
    opacity: 1,
    y: 0,
    transition: { duration: 0.16, ease: CARD_EASE },
  },
  exit: {
    opacity: 0,
    y: -4,
    transition: { duration: 0.11, ease: CARD_EASE },
  },
};

export const noteListVariants = {
  hidden: {},
  visible: {
    transition: {
      staggerChildren: 0.045,
    },
  },
};

export const noteCardVariants = {
  hidden: {
    opacity: 0,
    y: 10,
  },
  visible: {
    opacity: 1,
    y: 0,
    transition: {
      duration: 0.2,
      ease: CARD_EASE,
    },
  },
};

export const chipListVariants = {
  hidden: {},
  visible: {
    transition: {
      staggerChildren: 0.025,
    },
  },
};

export const chipVariants = {
  hidden: {
    opacity: 0,
    y: 4,
    scale: 0.96,
  },
  visible: {
    opacity: 1,
    y: 0,
    scale: 1,
    transition: {
      duration: 0.15,
      ease: CARD_EASE,
    },
  },
};

export const menuMotion = {
  initial: { opacity: 0, scale: 0.95, y: -4 },
  animate: { opacity: 1, scale: 1, y: 0 },
  exit: { opacity: 0, scale: 0.95, y: -4 },
  transition: { duration: 0.13, ease: CARD_EASE },
};

export const overlayMotion = {
  initial: { opacity: 0 },
  animate: { opacity: 1 },
  exit: { opacity: 0 },
  transition: { duration: 0.15 },
};

export const dialogMotion = {
  initial: { opacity: 0, scale: 0.96, y: 8 },
  animate: { opacity: 1, scale: 1, y: 0 },
  exit: { opacity: 0, scale: 0.97, y: 4 },
  transition: { duration: 0.16, ease: CARD_EASE },
};

export const toastMotion = {
  initial: { opacity: 0, y: -4 },
  animate: { opacity: 1, y: 0 },
  exit: { opacity: 0, y: -4 },
  transition: { duration: 0.14, ease: CARD_EASE },
};
