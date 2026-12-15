import React, { useEffect, useRef } from 'react';

/**
 * Accessible rich text editor with semantic toolbar and plain-text fallback toggle.
 * Server-side HtmlSanitizerService enforces the authoritative HTML allowlist on save.
 */
export default function RichTextEditor({
  contentFormat = 'plain',
  plainContent = '',
  htmlContent = '',
  onFormatChange,
  onPlainChange,
  onHtmlChange,
}) {
  const editorRef = useRef(null);
  const lastLoadedHtml = useRef(null);

  useEffect(() => {
    if (contentFormat === 'html' && editorRef.current) {
      if (lastLoadedHtml.current !== htmlContent && document.activeElement !== editorRef.current) {
        editorRef.current.innerHTML = htmlContent || '';
        lastLoadedHtml.current = htmlContent;
      }
    }
  }, [contentFormat, htmlContent]);

  const exec = (command, value = null) => {
    if (!editorRef.current) return;
    editorRef.current.focus();
    document.execCommand(command, false, value);
    const updatedHtml = editorRef.current.innerHTML;
    lastLoadedHtml.current = updatedHtml;
    onHtmlChange(updatedHtml);
  };

  const handleLink = () => {
    const url = window.prompt('Enter URL (must start with https://, http://, or mailto:):', 'https://');
    if (!url) return;
    const trimmed = url.trim();
    const lower = trimmed.toLowerCase();
    if (!lower.startsWith('https://') && !lower.startsWith('http://') && !lower.startsWith('mailto:')) {
      window.alert('Only https://, http://, or mailto: links are allowed.');
      return;
    }
    exec('createLink', trimmed);
  };

  const handleInput = () => {
    if (!editorRef.current) return;
    const updatedHtml = editorRef.current.innerHTML;
    lastLoadedHtml.current = updatedHtml;
    onHtmlChange(updatedHtml);
  };

  return (
    <div className="rich-editor-shell">
      <div className="rich-editor-header">
        {contentFormat === 'html' ? (
          <div className="rich-toolbar" role="toolbar" aria-label="Formatting toolbar">
            <button type="button" className="rich-tool-btn" onClick={() => exec('formatBlock', '<h2>')} title="Heading 2">
              H2
            </button>
            <button type="button" className="rich-tool-btn" onClick={() => exec('formatBlock', '<h3>')} title="Heading 3">
              H3
            </button>
            <button type="button" className="rich-tool-btn" onClick={() => exec('formatBlock', '<p>')} title="Paragraph">
              P
            </button>
            <span className="rich-toolbar-sep" aria-hidden="true" />
            <button type="button" className="rich-tool-btn" onClick={() => exec('bold')} title="Bold (Ctrl+B)">
              <strong>B</strong>
            </button>
            <button type="button" className="rich-tool-btn" onClick={() => exec('italic')} title="Italic (Ctrl+I)">
              <em>I</em>
            </button>
            <button type="button" className="rich-tool-btn" onClick={() => exec('underline')} title="Underline (Ctrl+U)">
              <u>U</u>
            </button>
            <span className="rich-toolbar-sep" aria-hidden="true" />
            <button type="button" className="rich-tool-btn" onClick={() => exec('insertUnorderedList')} title="Bullet list">
              &bull; List
            </button>
            <button type="button" className="rich-tool-btn" onClick={() => exec('insertOrderedList')} title="Numbered list">
              1. List
            </button>
            <button type="button" className="rich-tool-btn" onClick={() => exec('formatBlock', '<blockquote>')} title="Quote">
              Quote
            </button>
            <button type="button" className="rich-tool-btn" onClick={() => exec('formatBlock', '<pre>')} title="Code block">
              Code
            </button>
            <button type="button" className="rich-tool-btn" onClick={handleLink} title="Insert link">
              Link
            </button>
            <button type="button" className="rich-tool-btn" onClick={() => exec('removeFormat')} title="Clear formatting">
              Clear
            </button>
          </div>
        ) : (
          <div className="rich-plain-badge">Plain text mode</div>
        )}

        <div className="editor-mode-toggle" role="group" aria-label="Editor format mode">
          <button
            type="button"
            className={`mode-pill-btn ${contentFormat === 'html' ? 'active' : ''}`}
            onClick={() => onFormatChange('html')}
          >
            Rich text
          </button>
          <button
            type="button"
            className={`mode-pill-btn ${contentFormat === 'plain' ? 'active' : ''}`}
            onClick={() => onFormatChange('plain')}
          >
            Plain text
          </button>
        </div>
      </div>

      {contentFormat === 'html' ? (
        <div
          ref={editorRef}
          id="content"
          className="rich-editor-surface"
          contentEditable
          spellCheck={true}
          role="textbox"
          aria-multiline="true"
          aria-label="Note content"
          data-placeholder="Write your formatted study notes here..."
          onInput={handleInput}
          suppressContentEditableWarning
        />
      ) : (
        <textarea
          id="content"
          className="form-input rich-plain-textarea"
          placeholder="Write your study notes and explanations here..."
          spellCheck={true}
          value={plainContent}
          onChange={(e) => onPlainChange(e.target.value)}
        />
      )}
    </div>
  );
}
