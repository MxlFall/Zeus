// Navegador de arquivos usando File System Access API com fallback para input de diretório.

const state = {
  rootHandle: null,      // DirectoryHandle raiz (File System Access API)
  currentHandle: null,   // DirectoryHandle atual
  path: [],              // caminho do handle raiz até o atual (nomes)
  fallbackFiles: [],     // arquivos do fallback (input webkitdirectory)
  useFallback: false,
};

const listeners = { onNavigate: [] };

export function onNavigate(cb) { listeners.onNavigate.push(cb); }
function emitNavigate() { listeners.onNavigate.forEach(cb => cb(getView())); }

export function isSupported() {
  return typeof window.showDirectoryPicker === 'function';
}

export async function openRootPicker() {
  if (isSupported()) {
    try {
      const handle = await window.showDirectoryPicker({ mode: 'read' });
      state.rootHandle = handle;
      state.currentHandle = handle;
      state.path = [handle.name];
      state.useFallback = false;
      emitNavigate();
      return;
    } catch (err) {
      if (err.name === 'AbortError') return; // usuário cancelou
      // cai no fallback em caso de erro
    }
  }
  // Fallback: input de diretório
  document.getElementById('fallback-directory').click();
}

export function handleFallbackSelection(fileList) {
  state.fallbackFiles = Array.from(fileList);
  state.useFallback = true;
  state.path = [state.fallbackFiles[0]?.webkitRelativePath?.split('/')[0] || 'Pasta'];
  emitNavigate();
}

export function getView() {
  if (state.useFallback) return getFallbackView();
  if (!state.currentHandle) return null;
  return getHandleView();
}

async function getHandleView() {
  const entries = [];
  for await (const [name, handle] of state.currentHandle.entries()) {
    entries.push({ name, kind: handle.kind, handle });
  }
  // pastas primeiro, depois arquivos, ordem alfabética
  entries.sort((a, b) => {
    if (a.kind !== b.kind) return a.kind === 'directory' ? -1 : 1;
    return a.name.localeCompare(b.name);
  });
  return {
    mode: 'handle',
    path: state.path,
    entries,
    currentHandle: state.currentHandle,
  };
}

function getFallbackView() {
  const base = state.path[0] || '';
  const entries = [];
  const seen = new Set();
  for (const f of state.fallbackFiles) {
    const rel = f.webkitRelativePath || f.name;
    const parts = rel.split('/');
    if (parts.length < 2) continue;
    // relativa ao base
    const relParts = parts.slice(1); // remove a pasta raiz
    if (relParts.length === 1) {
      // arquivo na raiz da pasta selecionada
      const key = 'f:' + relParts[0];
      if (!seen.has(key)) { seen.add(key); entries.push({ name: relParts[0], kind: 'file', file: f }); }
    } else {
      const dir = relParts[0];
      const key = 'd:' + dir;
      if (!seen.has(key)) { seen.add(key); entries.push({ name: dir, kind: 'directory' }); }
    }
  }
  entries.sort((a, b) => {
    if (a.kind !== b.kind) return a.kind === 'directory' ? -1 : 1;
    return a.name.localeCompare(b.name);
  });
  return { mode: 'fallback', path: state.path, entries, base };
}

export async function navigateInto(entry) {
  if (entry.kind !== 'directory') return;
  if (state.useFallback) {
    // no fallback, filtra arquivos para o subdiretório
    const base = state.path[0];
    const newBase = state.path.join('/');
    state.fallbackFiles = state.fallbackFiles.filter(f => {
      const rel = f.webkitRelativePath || '';
      return rel.startsWith(newBase + '/');
    });
    state.path.push(entry.name);
    emitNavigate();
    return;
  }
  const dirHandle = await state.currentHandle.getDirectoryHandle(entry.name);
  state.currentHandle = dirHandle;
  state.path.push(entry.name);
  emitNavigate();
}

export async function navigateUp() {
  if (state.path.length <= 1) return;
  if (state.useFallback) {
    state.path.pop();
    const newBase = state.path.join('/');
    // rebuilding a partir do dataset original seria ideal; simplificado: recarregar
    emitNavigate();
    return;
  }
  state.path.pop();
  let handle = state.rootHandle;
  for (let i = 1; i < state.path.length; i++) {
    handle = await handle.getDirectoryHandle(state.path[i]);
  }
  state.currentHandle = handle;
  emitNavigate();
}

export async function getFileOf(entry) {
  if (entry.kind !== 'file') return null;
  if (entry.file) return entry.file; // fallback
  const fileHandle = await state.currentHandle.getFileHandle(entry.name);
  return await fileHandle.getFile();
}

export function currentDirectoryHandle() {
  return state.useFallback ? null : state.currentHandle;
}
