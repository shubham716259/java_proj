/**
 * Shared Framer Motion presets tuned for crisp, GPU-friendly Smart Notes UI motion.
 * Respects <MotionConfig reducedMotion="user"> at the app root.
 */

export const SIDEBAR_SPRING = {
  type: 'spring',
  stiffness: 420,
  damping: 32,
  mass: 0.8,
};

export const CARD_EASE = [0.22, 1, 0.36, 1];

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
