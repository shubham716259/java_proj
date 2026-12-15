import React from 'react';

/**
 * Unified Smart Notes brand logo component.
 * Variants:
 *  - "hero": centered lockup (48x48 dark-glass mark, xl wordmark, PERSONAL KNOWLEDGE BASE sub-label)
 *  - "navbar": compact horizontal lockup (32x32 dark-glass mark, base wordmark, no sub-label)
 */
export default function Logo({ variant = 'navbar', showText = true }) {
  const isHero = variant === 'hero';

  return (
    <div className={`brand-logo ${isHero ? 'brand-logo--hero' : 'brand-logo--navbar'}`}>
      <span
        className={`brand-mark-glass ${isHero ? 'brand-mark-glass--hero' : 'brand-mark-glass--navbar'}`}
        aria-hidden="true"
      >
        <svg
          xmlns="http://www.w3.org/2000/svg"
          viewBox="0 0 24 24"
          className="brand-mark-svg"
          fill="none"
        >
          {/* Folded-corner note outline */}
          <path
            d="M6.5 3.75h7.25L18.25 8.25v10.5a1.5 1.5 0 0 1-1.5 1.5H6.5a1.5 1.5 0 0 1-1.5-1.5V5.25a1.5 1.5 0 0 1 1.5-1.5Z"
            stroke="var(--logo-note-stroke)"
            strokeWidth="1.65"
            strokeLinecap="round"
            strokeLinejoin="round"
          />
          <path
            d="M13.5 3.75v4.5h4.5"
            stroke="var(--logo-note-stroke)"
            strokeWidth="1.65"
            strokeLinecap="round"
            strokeLinejoin="round"
          />
          {/* Subtle 4-point smart spark inside the page */}
          <path
            d="M11.6 10.6l.82 2.28 2.28.82-2.28.82-.82 2.28-.82-2.28-2.28-.82 2.28-.82Z"
            fill="var(--logo-spark-fill)"
          />
        </svg>
      </span>

      {showText && (
        <div className="brand-wordmark-wrap">
          <span className="brand-wordmark">
            <span className="brand-wordmark-primary">Smart</span>
            <span className="brand-wordmark-accent">Notes</span>
          </span>
          {isHero && (
            <span className="brand-sublabel">Personal Knowledge Base</span>
          )}
        </div>
      )}
    </div>
  );
}
