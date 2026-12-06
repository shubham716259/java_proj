/**
 * Defense-in-depth HTML sanitizer, plain-text/HTML converters, and formatting helpers.
 * Server-side allowlist sanitization in HtmlSanitizerService remains authoritative.
 */

const ALLOWED_TAGS = new Set([
  'p', 'br', 'strong', 'b', 'em', 'i', 'u', 's',
  'h1', 'h2', 'h3', 'ul', 'ol', 'li', 'blockquote', 'pre', 'code', 'hr', 'a', 'div'
]);

const DROP_TAGS = new Set(['script', 'style', 'iframe', 'object', 'embed', 'svg', 'math', 'form']);

export function sanitizeHtmlForRender(rawHtml) {
  if (!rawHtml || typeof rawHtml !== 'string') return '';
  if (typeof DOMParser === 'undefined') return '';

  const parser = new DOMParser();
  const doc = parser.parseFromString(rawHtml, 'text/html');

  function cleanNode(node) {
    if (node.nodeType === Node.TEXT_NODE) {
      return document.createTextNode(node.textContent || '');
    }
    if (node.nodeType !== Node.ELEMENT_NODE) {
      return null;
    }

    const tag = node.tagName.toLowerCase();
    if (DROP_TAGS.has(tag)) {
      return null;
    }

    const fragment = document.createDocumentFragment();
    if (!ALLOWED_TAGS.has(tag)) {
      node.childNodes.forEach((child) => {
        const cleaned = cleanNode(child);
        if (cleaned) fragment.appendChild(cleaned);
      });
      return fragment;
    }

    const outEl = document.createElement(tag === 'div' ? 'p' : tag);
    if (tag === 'a') {
      const href = (node.getAttribute('href') || '').trim();
      const lower = href.toLowerCase();
      if (lower.startsWith('http://') || lower.startsWith('https://') || lower.startsWith('mailto:')) {
        outEl.setAttribute('href', href);
        outEl.setAttribute('target', '_blank');
        outEl.setAttribute('rel', 'noopener noreferrer');
      }
    }

    node.childNodes.forEach((child) => {
      const cleaned = cleanNode(child);
      if (cleaned) outEl.appendChild(cleaned);
    });
    return outEl;
  }

  const wrapper = document.createElement('div');
  doc.body.childNodes.forEach((child) => {
    const cleaned = cleanNode(child);
    if (cleaned) wrapper.appendChild(cleaned);
  });
  return wrapper.innerHTML;
}

export function plainTextToHtml(text) {
  if (!text) return '<p></p>';
  const escaped = text
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;');
  const paragraphs = escaped.split(/\n{2,}/);
  return paragraphs
    .map((p) => `<p>${p.replace(/\n/g, '<br>')}</p>`)
    .join('');
}

export function htmlToPlainText(html) {
  if (!html || typeof DOMParser === 'undefined') return '';
  const doc = new DOMParser().parseFromString(html, 'text/html');
  return (doc.body.innerText || doc.body.textContent || '').trim();
}

export function formatDateShort(isoOrTimestamp) {
  if (!isoOrTimestamp) return '';
  const d = new Date(isoOrTimestamp);
  if (Number.isNaN(d.getTime())) {
    return String(isoOrTimestamp).substring(0, 10);
  }
  return d.toLocaleDateString(undefined, { month: 'short', day: 'numeric', year: 'numeric' });
}

export function formatDateTime(isoOrTimestamp) {
  if (!isoOrTimestamp) return '';
  const d = new Date(isoOrTimestamp);
  if (Number.isNaN(d.getTime())) {
    return String(isoOrTimestamp).replace('T', ' ').substring(0, 16);
  }
  return d.toLocaleString(undefined, {
    month: 'short',
    day: 'numeric',
    year: 'numeric',
    hour: 'numeric',
    minute: '2-digit',
  });
}

export function formatFileSize(bytes) {
  if (bytes == null || Number.isNaN(bytes)) return '';
  if (bytes < 1024) return `${bytes} B`;
  if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(1)} KB`;
  return `${(bytes / (1024 * 1024)).toFixed(2)} MB`;
}
