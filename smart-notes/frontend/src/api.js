/**
 * Centralized API client using fetch().
 * Uses same-origin '/api' by default (when Java serves the React build or Vite proxy runs),
 * or VITE_API_BASE_URL when hosted separately.
 */

const CONFIGURED_ORIGIN = (import.meta.env.VITE_API_BASE_URL || '').trim().replace(/\/$/, '');
export const API_BASE = `${CONFIGURED_ORIGIN}/api`;

let csrfToken = '';
let unauthorizedListener = null;

export function setCsrfToken(token) {
  csrfToken = token || '';
}

export function onUnauthorized(listener) {
  unauthorizedListener = listener;
}

async function apiFetch(path, options = {}) {
  const method = (options.method || 'GET').toUpperCase();
  const headers = new Headers(options.headers || {});

  const isWrite = ['POST', 'PUT', 'PATCH', 'DELETE'].includes(method);
  if (isWrite && csrfToken) {
    headers.set('X-CSRF-Token', csrfToken);
  }

  const res = await fetch(`${API_BASE}${path}`, {
    ...options,
    method,
    headers,
    credentials: 'include',
    cache: 'no-store',
  });

  if (res.status === 401 && unauthorizedListener && !path.startsWith('/auth/login') && !path.startsWith('/auth/signup')) {
    unauthorizedListener();
  }

  return res;
}

async function handleResponse(res) {
  if (!res.ok) {
    let errorMsg = `Request failed (${res.status})`;
    let data = null;
    try {
      data = await res.json();
      if (data && data.error) errorMsg = data.error;
    } catch (e) {
      // Non-JSON response
    }
    const err = new Error(errorMsg);
    err.status = res.status;
    if (data) {
      err.code = data.code;
      err.latestNote = data.latestNote;
      err.configured = data.configured;
    }
    throw err;
  }
  if (res.status === 204) return null;
  return res.json();
}

// Capabilities / Health
export async function getCapabilities() {
  const res = await apiFetch('/capabilities');
  return handleResponse(res);
}

// Authentication API
export async function getCurrentUser() {
  const res = await apiFetch('/auth/me');
  const data = await handleResponse(res);
  if (data?.csrfToken) setCsrfToken(data.csrfToken);
  return data;
}

export async function login(username, password) {
  const res = await apiFetch('/auth/login', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ username, password }),
  });
  const data = await handleResponse(res);
  if (data?.csrfToken) setCsrfToken(data.csrfToken);
  return data;
}

export async function signup(username, password, confirmPassword) {
  const res = await apiFetch('/auth/signup', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ username, password, confirmPassword }),
  });
  const data = await handleResponse(res);
  if (data?.csrfToken) setCsrfToken(data.csrfToken);
  return data;
}

export async function logout() {
  try {
    const res = await apiFetch('/auth/logout', { method: 'POST' });
    await handleResponse(res);
  } finally {
    setCsrfToken('');
  }
}

// Sync API
export async function syncWorkspace(since = null) {
  const qs = since ? `?since=${encodeURIComponent(since)}` : '';
  const res = await apiFetch(`/sync${qs}`);
  return handleResponse(res);
}

// Notes API
export async function getNotes(params = {}) {
  const query = new URLSearchParams();
  if (params.q) query.set('q', params.q);
  if (params.folderId) query.set('folderId', params.folderId);
  if (params.tag) query.set('tag', params.tag);
  if (params.sort) query.set('sort', params.sort);
  if (params.order) query.set('order', params.order);

  const path = `/notes${query.toString() ? '?' + query.toString() : ''}`;
  const res = await apiFetch(path);
  return handleResponse(res);
}

export async function getRecentNotes() {
  const res = await apiFetch('/notes/recent');
  return handleResponse(res);
}

export async function getNoteById(id) {
  const res = await apiFetch(`/notes/${id}`);
  return handleResponse(res);
}

export async function createNote(noteData) {
  const res = await apiFetch('/notes', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(noteData),
  });
  return handleResponse(res);
}

export async function updateNote(id, noteData) {
  const res = await apiFetch(`/notes/${id}`, {
    method: 'PUT',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(noteData),
  });
  return handleResponse(res);
}

export async function deleteNote(id) {
  const res = await apiFetch(`/notes/${id}`, {
    method: 'DELETE',
  });
  return handleResponse(res);
}

export async function togglePin(id, expectedVersion = null) {
  const res = await apiFetch(`/notes/${id}/pin`, {
    method: 'PATCH',
    headers: { 'Content-Type': 'application/json' },
    body: expectedVersion != null ? JSON.stringify({ expectedVersion }) : undefined,
  });
  return handleResponse(res);
}

export async function summarizeNote(id, { signal, onChunk } = {}) {
  const res = await apiFetch(`/notes/${id}/summarize`, {
    method: 'POST',
    signal,
  });

  if (!res.ok) {
    return handleResponse(res);
  }

  const contentType = (res.headers.get('content-type') || '').toLowerCase();
  const isJson = contentType.includes('application/json');

  if (!isJson && res.body && typeof res.body.getReader === 'function') {
    const reader = res.body.getReader();
    const decoder = new TextDecoder('utf-8');
    let accumulated = '';
    let sseBuffer = '';
    const isSse = contentType.includes('text/event-stream');

    while (true) {
      const { value, done } = await reader.read();
      if (done) break;
      const decoded = decoder.decode(value, { stream: true });

      if (isSse) {
        sseBuffer += decoded;
        const lines = sseBuffer.split(/\r?\n/);
        sseBuffer = lines.pop() ?? '';
        for (const line of lines) {
          if (!line.startsWith('data:')) continue;
          const payload = line.slice(5).trimStart();
          if (!payload || payload === '[DONE]') continue;
          try {
            const parsed = JSON.parse(payload);
            const delta = parsed.delta ?? parsed.token ?? parsed.text ?? parsed.summary ?? '';
            if (delta) {
              accumulated += delta;
              if (onChunk) onChunk(accumulated);
            }
          } catch {
            accumulated += payload;
            if (onChunk) onChunk(accumulated);
          }
        }
      } else {
        accumulated += decoded;
        if (onChunk) onChunk(accumulated);
      }
    }

    const flush = decoder.decode();
    if (flush && !isSse) {
      accumulated += flush;
      if (onChunk) onChunk(accumulated);
    }

    return { summary: accumulated.trim(), streamed: true };
  }

  const data = await res.json();
  return { ...data, streamed: false };
}

// Attachments API
export async function uploadAttachment(noteId, file) {
  const formData = new FormData();
  formData.append('file', file);
  const res = await apiFetch(`/notes/${noteId}/attachments`, {
    method: 'POST',
    body: formData,
  });
  return handleResponse(res);
}

export async function deleteAttachment(attachmentId) {
  const res = await apiFetch(`/attachments/${attachmentId}`, {
    method: 'DELETE',
  });
  return handleResponse(res);
}

export function getAttachmentUrl(attachmentId, inline = false) {
  return `${API_BASE}/attachments/${attachmentId}${inline ? '?inline=1' : ''}`;
}

// Folders API
export async function getFolders() {
  const res = await apiFetch('/folders');
  return handleResponse(res);
}

export async function createFolder(name) {
  const res = await apiFetch('/folders', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ name }),
  });
  return handleResponse(res);
}

export async function updateFolder(id, name) {
  const res = await apiFetch(`/folders/${id}`, {
    method: 'PUT',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ name }),
  });
  return handleResponse(res);
}

export async function deleteFolder(id) {
  const res = await apiFetch(`/folders/${id}`, {
    method: 'DELETE',
  });
  return handleResponse(res);
}

// Tags API
export async function getTags() {
  const res = await apiFetch('/tags');
  return handleResponse(res);
}
