// Favoritos (pin to top) e Histórico de arquivos recentes, persistidos em localStorage.

const FAV_KEY = 'zeus-favorites';
const RECENT_KEY = 'zeus-recent';
const MAX_RECENT = 50;

function read(key) {
  try { return JSON.parse(localStorage.getItem(key)) || []; } catch { return []; }
}
function write(key, val) {
  localStorage.setItem(key, JSON.stringify(val));
}

// ---------- Favoritos ----------
// um favorito é { path, name, kind, addedAt }
// path é o caminho da pasta (join '/'), name o nome do item.

export function isFavorite(path, name) {
  return read(FAV_KEY).some(f => f.path === path && f.name === name);
}

export function toggleFavorite(path, name, kind) {
  const favs = read(FAV_KEY);
  const idx = favs.findIndex(f => f.path === path && f.name === name);
  if (idx >= 0) {
    favs.splice(idx, 1);
    write(FAV_KEY, favs);
    return false;
  }
  favs.push({ path, name, kind, addedAt: Date.now() });
  write(FAV_KEY, favs);
  return true;
}

export function getFavorites() {
  return read(FAV_KEY).sort((a, b) => b.addedAt - a.addedAt);
}

export function removeFavorite(path, name) {
  const favs = read(FAV_KEY).filter(f => !(f.path === path && f.name === name));
  write(FAV_KEY, favs);
}

// ---------- Recentes ----------
// um recente é { path, name, kind, openedAt }

export function pushRecent(path, name, kind) {
  const recents = read(RECENT_KEY).filter(r => !(r.path === path && r.name === name));
  recents.unshift({ path, name, kind, openedAt: Date.now() });
  write(RECENT_KEY, recents.slice(0, MAX_RECENT));
}

export function getRecents() {
  return read(RECENT_KEY);
}

export function clearRecents() {
  write(RECENT_KEY, []);
}

// Busca simples por nome em uma lista de entries [{name, kind}]
export function filterByQuery(entries, query) {
  const q = query.trim().toLowerCase();
  if (!q) return entries;
  return entries.filter(e => e.name.toLowerCase().includes(q));
}
