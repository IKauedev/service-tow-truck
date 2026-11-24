// Shared helpers for every screen. Screens are in Portuguese; the API is in English
// and returns stable error codes, translated here.

export const params = new URLSearchParams(location.search);

// ------------------------------------------------------------------ API

export class ApiError extends Error {
  constructor(message, status, code) {
    super(message);
    this.status = status;
    this.code = code;
  }
}

const MESSAGES = {
  LOCATION_NOT_FOUND: () => 'Unidade não encontrada.',
  QUEUE_NOT_FOUND: (a) => `Fila ${a.queue ?? ''} não encontrada.`,
  TICKET_NOT_FOUND: () => 'Senha não encontrada. Ela pode ter expirado.',
  COUNTER_NOT_FOUND: () => 'Guichê não encontrado.',
  USER_NOT_FOUND: () => 'Usuário não encontrado.',
  INVALID_TRANSITION: (a) => `A senha ${a.ticket ?? ''} não permite esta ação agora.`,
  TICKET_NOT_WAITING: (a) => `A senha ${a.ticket ?? ''} não está mais aguardando.`,
  COUNTER_BUSY: () => 'O guichê está processando outra ação. Tente de novo.',
  COUNTER_SERVING: (a) => `O guichê ainda está atendendo a senha ${a.ticket ?? ''}. Finalize ou transfira antes.`,
  COUNTER_IDLE: () => 'Não há senha em atendimento neste guichê.',
  COUNTER_PAUSED: () => 'O guichê está pausado. Retome para chamar senhas.',
  COUNTER_HAS_TRANSFERS: () => 'Há senhas transferidas aguardando este guichê.',
  LOCATION_IN_USE: () => 'A unidade ainda tem guichês ou senhas aguardando.',
  QUEUE_IN_USE: (a) => `A fila ${a.queue ?? ''} ainda tem senhas aguardando ou guichês que a atendem.`,
  LAST_ADMIN: () => 'É preciso manter pelo menos um administrador.',
  INVALID_TRANSFER: () => 'Escolha uma fila ou outro guichê para a transferência.',
  INVALID_REQUEST: () => 'Dados inválidos. Confira os campos.',
  INVALID_CREDENTIALS: () => 'Usuário ou senha incorretos.',
};

function translate(problem, status) {
  const make = MESSAGES[problem?.code];
  if (make) return make(problem.args || {});
  if (status === 401) return 'Sua sessão expirou. Entre novamente.';
  if (status === 403) return 'Você não tem permissão para esta ação.';
  if (status === 404) return 'Não encontrado.';
  return 'Algo deu errado. Tente novamente.';
}

export function cookie(name) {
  const match = document.cookie.split('; ').find((c) => c.startsWith(name + '='));
  return match ? decodeURIComponent(match.slice(name.length + 1)) : null;
}

export async function api(method, path, body) {
  const headers = {};
  if (body !== undefined) headers['Content-Type'] = 'application/json';
  if (method !== 'GET') {
    if (!cookie('XSRF-TOKEN')) await fetch('/api/auth/me');
    headers['X-XSRF-TOKEN'] = cookie('XSRF-TOKEN') || '';
  }
  let response;
  try {
    response = await fetch(path, { method, headers, body: body === undefined ? undefined : JSON.stringify(body) });
  } catch {
    throw new ApiError('Sem conexão com o servidor.', 0, 'NETWORK');
  }
  if (response.status === 204) return null;
  const data = await response.json().catch(() => null);
  if (!response.ok) throw new ApiError(translate(data, response.status), response.status, data?.code);
  return data;
}

// ------------------------------------------------------------------ session and location

export function me() {
  return api('GET', '/api/auth/me');
}

/** Sends to the login page when not signed in. With role 'ADMIN', also checks the profile. */
export async function requireStaff(role) {
  const user = await me();
  if (!user.authenticated) {
    location.href = '/login.html?next=' + encodeURIComponent(location.pathname + location.search);
    return new Promise(() => {}); // page is leaving
  }
  if (role && user.role !== role) {
    document.body.replaceChildren(el('main', {}, el('h1', {}, 'Acesso restrito'),
      el('p', {}, 'Esta página é só para administradores.'), el('a', { href: '/' }, 'Voltar ao início')));
    return new Promise(() => {});
  }
  return user;
}

export async function logout() {
  await api('POST', '/api/auth/logout');
  location.href = '/';
}

const LOCATION_KEY = 'qs-unidade';

export function rememberLocation(id) {
  try { localStorage.setItem(LOCATION_KEY, id); } catch {}
}

/** Location from ?unidade=, then the last one used, then the first one available. */
export async function currentLocation() {
  let id = params.get('unidade');
  if (!id) { try { id = localStorage.getItem(LOCATION_KEY); } catch {} }
  const all = await api('GET', '/api/locations');
  const found = all.find((l) => l.id === id) || all[0];
  if (!found) throw new ApiError('Nenhuma unidade cadastrada.', 404, 'LOCATION_NOT_FOUND');
  rememberLocation(found.id);
  return found;
}

export function withLocation(path, locationId) {
  return `${path}?unidade=${encodeURIComponent(locationId)}`;
}

// ------------------------------------------------------------------ real time

/**
 * Server-Sent Events. `handlers` maps event names (SNAPSHOT, TICKET_CALLED…) to
 * callbacks; `onStatus(true|false)` reports the connection. The browser reconnects alone.
 */
export function liveSse(locationId, handlers, onStatus = () => {}) {
  const source = new EventSource(`/api/locations/${encodeURIComponent(locationId)}/display/stream`);
  source.onopen = () => onStatus(true);
  source.onerror = () => onStatus(false);
  for (const [name, handler] of Object.entries(handlers)) {
    source.addEventListener(name, (e) => handler(JSON.parse(e.data)));
  }
  return source;
}

/** WebSocket with automatic reconnection and a keep-alive ping. Same handlers as liveSse. */
export function liveWs(locationId, handlers, onStatus = () => {}) {
  let delay = 1000;
  let ping;
  const connect = () => {
    const scheme = location.protocol === 'https:' ? 'wss' : 'ws';
    const socket = new WebSocket(`${scheme}://${location.host}/ws?location=${encodeURIComponent(locationId)}`);
    socket.onopen = () => {
      delay = 1000;
      onStatus(true);
      ping = setInterval(() => socket.readyState === 1 && socket.send('{"type":"ping"}'), 20000);
    };
    socket.onmessage = (e) => {
      const message = JSON.parse(e.data);
      handlers[message.type]?.(message.data);
      handlers['*']?.(message.type, message.data);
    };
    socket.onclose = () => {
      clearInterval(ping);
      onStatus(false);
      setTimeout(connect, delay);
      delay = Math.min(delay * 2, 15000);
    };
  };
  connect();
}

// ------------------------------------------------------------------ formatting

export const STATUS = {
  WAITING: 'Aguardando',
  CALLED: 'Chamada',
  IN_SERVICE: 'Em atendimento',
  FINISHED: 'Atendida',
  NO_SHOW: 'Não compareceu',
  CANCELLED: 'Cancelada',
};

export function waitText(seconds) {
  if (seconds === null || seconds === undefined) return 'sem previsão';
  if (seconds < 60) return 'menos de 1 min';
  const minutes = Math.round(seconds / 60);
  if (minutes < 60) return `cerca de ${minutes} min`;
  return `cerca de ${Math.floor(minutes / 60)} h ${String(minutes % 60).padStart(2, '0')} min`;
}

export function aheadText(n) {
  if (n === null || n === undefined) return '';
  if (n === 0) return 'Você é o próximo.';
  return n === 1 ? 'Há 1 pessoa na sua frente.' : `Há ${n} pessoas na sua frente.`;
}

export function time(iso) {
  return iso ? new Date(iso).toLocaleTimeString('pt-BR', { hour: '2-digit', minute: '2-digit' }) : '';
}

/** "P001" → "P, 0, 0, 1" so speech synthesis reads each character. */
export function spell(code) {
  return code.split('').join(', ');
}

// ------------------------------------------------------------------ DOM

export function el(tag, attrs = {}, ...children) {
  const node = document.createElement(tag);
  for (const [k, v] of Object.entries(attrs)) {
    if (v === undefined || v === null || v === false) continue;
    if (k === 'class') node.className = v;
    else if (k.startsWith('on')) node.addEventListener(k.slice(2), v);
    else if (v === true) node.setAttribute(k, '');
    else node.setAttribute(k, v);
  }
  for (const child of children.flat()) {
    if (child !== null && child !== undefined && child !== false) node.append(child);
  }
  return node;
}

/** Top bar of staff pages: location name, user and links. */
export function staffHeader(user, loc, current) {
  const link = (href, label) => el('a', { href: withLocation(href, loc.id), 'aria-current': href === current ? 'page' : null }, label);
  return el('header', { class: 'topbar' },
    el('strong', {}, loc.name),
    el('nav', {}, link('/guiche.html', 'Guichê'), link('/painel.html', 'Painel'), link('/totem.html', 'Totem'),
      user.role === 'ADMIN' ? link('/admin.html', 'Gestão') : null),
    el('span', { class: 'muted' }, user.displayName),
    el('button', { class: 'link', onclick: logout }, 'Sair'));
}

export function beep(audio, notes = [660, 880]) {
  if (!audio) return;
  notes.forEach((freq, i) => {
    const osc = audio.createOscillator();
    const gain = audio.createGain();
    const at = audio.currentTime + i * 0.35;
    osc.frequency.value = freq;
    gain.gain.setValueAtTime(0.25, at);
    gain.gain.exponentialRampToValueAtTime(0.001, at + 0.3);
    osc.connect(gain).connect(audio.destination);
    osc.start(at);
    osc.stop(at + 0.3);
  });
}
