// Small helpers shared by the kiosk, counter and display pages.

export async function api(method, path, body) {
  const response = await fetch(path, {
    method,
    headers: body ? { 'Content-Type': 'application/json' } : {},
    body: body ? JSON.stringify(body) : undefined,
  });
  if (response.status === 204) return null;
  const data = await response.json().catch(() => null);
  if (!response.ok) {
    throw new Error(data?.detail || data?.title || `HTTP ${response.status}`);
  }
  return data;
}

/**
 * Opens the live SSE stream. `handlers` maps event names (SNAPSHOT, TICKET_CALLED, ...)
 * to callbacks; `onStatus` receives true/false as the connection goes up or down.
 * EventSource reconnects on its own.
 */
export function live(handlers, onStatus = () => {}) {
  const source = new EventSource('/api/display/stream');
  source.onopen = () => onStatus(true);
  source.onerror = () => onStatus(false);
  for (const [name, handler] of Object.entries(handlers)) {
    source.addEventListener(name, (e) => handler(JSON.parse(e.data)));
  }
  return source;
}

export function el(tag, attrs = {}, ...children) {
  const node = document.createElement(tag);
  for (const [k, v] of Object.entries(attrs)) {
    if (k === 'class') node.className = v;
    else if (k.startsWith('on')) node.addEventListener(k.slice(2), v);
    else node.setAttribute(k, v);
  }
  for (const child of children) node.append(child);
  return node;
}

export function time(iso) {
  return iso ? new Date(iso).toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' }) : '';
}
