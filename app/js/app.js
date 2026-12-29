import { initTheme, toggleTheme, applyTheme } from './theme.js';
import * as fb from './filebrowser.js';
import * as zip from './zip.js';
import * as viewers from './viewers.js';
import * as fav from './favorites.js';
import * as analyzer from './analyzer.js';
import * as markdown from './markdown.js';
import { Vault } from './vault.js';

const selected = new Set();
let currentView = null;
let currentFileForShare = null;
let objectUrls = [];
const vault = new Vault();

const el = id => document.getElementById(id);

function toast(msg, isError = false) {
  const t = el('toast');
  t.textContent = msg;
  t.classList.toggle('error', isError);
  t.hidden = false;
  clearTimeout(toast._t);
  toast._t = setTimeout(() => { t.hidden = true; }, 3500);
}
const formatSize = bytes => analyzer.formatBytes(bytes);

function clearObjectUrls() {
  objectUrls.forEach(u => URL.revokeObjectURL(u));
  objectUrls = [];
}

// ---------- Navegação home/files ----------
function showHome() {
  clearObjectUrls();
  el('home-view').hidden = false;
  el('file-view').hidden = true;
  el('pill-label').textContent = 'Página Inicial';
  el('location-pill').querySelector('.pill-icon').textContent = '🏠';
  el('btn-premium').hidden = false;
  closeOverflow(); closeDrawer();
}

function showFiles(view) {
  currentView = view;
  el('home-view').hidden = true;
  el('file-view').hidden = false;
  const name = view.path[view.path.length - 1] || 'Local';
  el('pill-label').textContent = name;
  el('location-pill').querySelector('.pill-icon').textContent = '📁';
  el('btn-premium').hidden = true;
  renderBreadcrumb(view.path);
  renderFileGrid(view.entries);
  closeOverflow(); closeDrawer();
}

// ---------- Breadcrumb ----------
function renderBreadcrumb(path) {
  const nav = el('breadcrumb');
  nav.innerHTML = '';
  const root = document.createElement('span');
  root.className = 'crumb'; root.textContent = '/';
  root.addEventListener('click', () => showHome());
  nav.appendChild(root);
  path.forEach((part, i) => {
    const sep = document.createElement('span');
    sep.className = 'crumb-sep'; sep.textContent = '>';
    nav.appendChild(sep);
    const isLast = i === path.length - 1;
    const link = document.createElement('span');
    link.className = 'crumb'; link.textContent = part;
    if (!isLast) link.addEventListener('click', () => navigateToDepth(i + 1));
    nav.appendChild(link);
  });
  // indicador de storage (decorativo, estilo RS)
  const ind = el('storage-indicator');
  ind.hidden = path.length === 0;
}

async function navigateToDepth(depth) {
  while (currentView && currentView.path.length > depth) await fb.navigateUp();
}

// ---------- Grid de arquivos ----------
function renderFileGrid(entries) {
  clearObjectUrls();
  selected.clear();
  const grid = el('file-grid');
  grid.innerHTML = '';
  const empty = el('empty-state');
  const pathStr = currentView.path.join('/');

  if (entries.length === 0) { empty.hidden = false; return; }
  empty.hidden = true;

  const sorted = [...entries].sort((a, b) => {
    const fa = fav.isFavorite(pathStr, a.name) ? 0 : 1;
    const fb2 = fav.isFavorite(pathStr, b.name) ? 0 : 1;
    if (fa !== fb2) return fa - fb2;
    if (a.kind !== b.kind) return a.kind === 'directory' ? -1 : 1;
    return a.name.localeCompare(b.name);
  });

  for (const entry of sorted) {
    const card = document.createElement('div');
    card.className = 'file-card';
    card.setAttribute('role', 'listitem');

    // thumb
    const thumb = document.createElement('div');
    thumb.className = 'file-thumb';
    if (entry.kind === 'directory') {
      thumb.classList.add('folder');
      thumb.textContent = viewers.folderEmoji(entry.name);
    } else {
      const type = viewers.getViewerType(entry.name);
      if (type === 'image' && entry.file) {
        const url = URL.createObjectURL(entry.file);
        objectUrls.push(url);
        const img = document.createElement('img');
        img.src = url; img.alt = entry.name;
        thumb.appendChild(img);
      } else {
        thumb.style.background = viewers.thumbColor(entry.name, entry.kind);
        thumb.textContent = viewers.iconFor(entry.name, entry.kind);
        thumb.style.color = '#fff';
      }
    }
    card.appendChild(thumb);

    // nome
    const name = document.createElement('div');
    name.className = 'file-name';
    name.textContent = entry.name;
    card.appendChild(name);

    // pin favorite
    if (fav.isFavorite(pathStr, entry.name)) {
      const pin = document.createElement('span');
      pin.className = 'file-pin'; pin.textContent = '📌';
      card.appendChild(pin);
    }

    // checkbox (somente arquivos)
    if (entry.kind === 'file') {
      const chk = document.createElement('input');
      chk.type = 'checkbox'; chk.className = 'file-check';
      chk.setAttribute('aria-label', 'Selecionar ' + entry.name);
      chk.addEventListener('click', ev => ev.stopPropagation());
      chk.addEventListener('change', () => {
        if (chk.checked) selected.add(entry.name); else selected.delete(entry.name);
        card.classList.toggle('selected', chk.checked);
        updateCount();
      });
      card.appendChild(chk);
    }

    card.addEventListener('click', async (ev) => {
      if (ev.target.classList.contains('file-check')) return;
      if (entry.kind === 'directory') await fb.navigateInto(entry);
      else await openFile(entry);
    });

    // botão favorite no canto (duplo clique não; adicionamos via context)
    grid.appendChild(card);
  }
  updateCount();
}

function updateCount() {
  el('file-count').textContent = selected.size ? `${selected.size} sel.` : '';
}

// ---------- Abrir arquivo ----------
async function openFile(entry) {
  try {
    const file = entry.file || await fb.getFileOf(entry);
    if (!file) return;
    const pathStr = currentView.path.join('/');
    fav.pushRecent(pathStr, entry.name, 'file');
    currentFileForShare = { file, name: entry.name };

    if (markdown.isMarkdown(entry.name)) {
      await markdown.openMarkdownEditor(file, entry.name, {
        onOpenModal: viewers.openModal, onCloseModal: viewers.closeModal,
      });
      return;
    }
    const type = viewers.getViewerType(entry.name);
    if (type === 'unknown') { zip.downloadBlob(file, entry.name); toast('Download: ' + entry.name); }
    else await viewers.openViewer(file, entry.name);
  } catch (err) { toast('Erro: ' + err.message, true); }
}

// ---------- ZIP ----------
async function compressSelected() {
  if (!currentView) return;
  const entries = currentView.entries.filter(e => e.kind === 'file' && selected.has(e.name));
  if (!entries.length) { toast('Selecione ao menos um arquivo.', true); return; }
  toast('Comprimindo...');
  try {
    const fileEntries = [];
    for (const e of entries) { const f = e.file || await fb.getFileOf(e); if (f) fileEntries.push({ name: e.name, file: f }); }
    const folderName = currentView.path[currentView.path.length - 1] || 'zeus';
    const { blob, name } = await zip.compressFiles(fileEntries, folderName + '.zip');
    zip.downloadBlob(blob, name);
    toast('ZIP criado: ' + name);
  } catch (err) { toast('Erro: ' + err.message, true); }
}

async function compressWholeFolder() {
  if (!currentView) return;
  const dirHandle = fb.currentDirectoryHandle();
  if (!dirHandle) { toast('ZIP de pasta requer File System Access API (Chrome/Edge).', true); return; }
  toast('Compactando pasta...');
  try {
    const JSZip = window.JSZip;
    const zipObj = new JSZip();
    const folderName = currentView.path[currentView.path.length - 1] || 'pasta';
    const folder = zipObj.folder(folderName);
    let count = 0;
    async function walk(dir, zipFolder) {
      for await (const [name, handle] of dir.entries()) {
        if (handle.kind === 'directory') await walk(await dir.getDirectoryHandle(name), zipFolder.folder(name));
        else { zipFolder.file(name, await handle.getFile()); count++; }
      }
    }
    await walk(dirHandle, folder);
    const blob = await zipObj.generateAsync({ type: 'blob', compression: 'DEFLATE' });
    zip.downloadBlob(blob, folderName + '.zip');
    toast(`Pasta compactada (${count} arquivo(s)).`);
  } catch (err) { toast('Erro: ' + err.message, true); }
}

function extractZipFlow() { el('fallback-zip-input').click(); }

async function handleExtractFile(file) {
  toast('Lendo ZIP...');
  try {
    const { zip: z, entries } = await zip.readZip(file);
    const body = el('zip-body');
    el('zip-title').textContent = 'Extrair: ' + file.name;
    body.innerHTML = '';
    const filesOnly = entries.filter(e => !e.dir);
    const ul = document.createElement('ul'); ul.className = 'zip-list';
    for (const e of filesOnly) {
      const li = document.createElement('li');
      const span = document.createElement('span'); span.textContent = e.name;
      const btn = document.createElement('button'); btn.className = 'btn'; btn.textContent = '⬇';
      btn.addEventListener('click', async () => {
        const { blob, name } = await zip.extractEntry(z, e.name); zip.downloadBlob(blob, name);
      });
      li.append(span, btn); ul.appendChild(li);
    }
    body.appendChild(ul);
    if (filesOnly.length > 1) {
      const actions = document.createElement('div'); actions.className = 'zip-actions';
      const btnAll = document.createElement('button');
      btnAll.className = 'btn btn-primary'; btnAll.textContent = '⬇ Extrair todos';
      btnAll.addEventListener('click', async () => {
        for (const e of filesOnly) {
          const { blob, name } = await zip.extractEntry(z, e.name); zip.downloadBlob(blob, name);
          await new Promise(r => setTimeout(r, 250));
        }
        toast('Extração concluída.');
      });
      actions.appendChild(btnAll); body.appendChild(actions);
    }
    viewers.openModal('zip-modal');
  } catch (err) { toast('Erro: ' + err.message, true); }
}

// ---------- Vault ----------
async function openVault() {
  const body = el('vault-body'); body.innerHTML = '';
  const needsSetup = await vault.init();
  if (needsSetup || !vault.pinHashB64) renderVaultSetup(body);
  else if (!vault.unlocked) renderVaultUnlock(body);
  else await renderVaultUnlocked(body);
  viewers.openModal('vault-modal'); closeDrawer();
}
function renderVaultSetup(body) {
  body.innerHTML = `<p>Crie um PIN para proteger seus arquivos (AES-GCM).</p>
    <input type="password" id="vault-pin" class="text-input" placeholder="PIN (mín. 4 dígitos)" inputmode="numeric">
    <div class="zip-actions"><button id="vault-setup-btn" class="btn btn-primary">Criar Cofre</button></div>`;
  el('vault-setup-btn').addEventListener('click', async () => {
    const pin = el('vault-pin').value;
    if (pin.length < 4) { toast('PIN mínimo 4 dígitos.', true); return; }
    await vault.setupPin(pin); toast('Cofre criado.'); await renderVaultUnlocked(body);
  });
}
function renderVaultUnlock(body) {
  body.innerHTML = `<p>Digite o PIN para desbloquear.</p>
    <input type="password" id="vault-pin" class="text-input" placeholder="PIN" inputmode="numeric">
    <div class="zip-actions"><button id="vault-unlock-btn" class="btn btn-primary">Desbloquear</button></div>`;
  el('vault-unlock-btn').addEventListener('click', async () => {
    try { await vault.unlock(el('vault-pin').value); toast('Desbloqueado.'); await renderVaultUnlocked(body); }
    catch (err) { toast(err.message, true); }
  });
}
async function renderVaultUnlocked(body) {
  body.innerHTML = `<div class="zip-actions" style="margin-top:0">
      <button id="vault-add" class="btn btn-primary">＋ Adicionar arquivo</button>
      <button id="vault-lock" class="btn">🔒 Bloquear</button></div><ul id="vault-list" class="zip-list"></ul>`;
  el('vault-add').addEventListener('click', () => el('vault-file-input').click());
  el('vault-lock').addEventListener('click', () => { vault.lock(); openVault(); });
  el('vault-file-input').onchange = async (e) => {
    const file = e.target.files[0]; if (!file) return;
    try { await vault.addFile(file, file.name); toast('Adicionado (criptografado).'); await renderVaultUnlocked(body); }
    catch (err) { toast(err.message, true); } e.target.value = '';
  };
  const list = el('vault-list');
  const entries = await vault.list();
  if (!entries.length) { list.innerHTML = '<li class="muted">Cofre vazio.</li>'; return; }
  for (const entry of entries) {
    const li = document.createElement('li');
    const info = document.createElement('span');
    info.textContent = `${entry.name} (${formatSize(entry.size)})`;
    const openBtn = document.createElement('button'); openBtn.className = 'btn'; openBtn.textContent = 'Abrir';
    openBtn.addEventListener('click', async () => {
      const file = await vault.openFile(entry.id);
      currentFileForShare = { file, name: entry.name };
      await viewers.openViewer(file, entry.name);
    });
    const delBtn = document.createElement('button'); delBtn.className = 'btn btn-danger'; delBtn.textContent = 'Excluir';
    delBtn.addEventListener('click', async () => { await vault.remove(entry.id); toast('Removido.'); await renderVaultUnlocked(body); });
    li.append(info, openBtn, delBtn); list.appendChild(li);
  }
}

// ---------- Analyzer ----------
async function openAnalyzer() {
  const body = el('analyzer-body');
  body.innerHTML = '<p>Analisando...</p>';
  viewers.openModal('analyzer-modal'); closeOverflow();
  if (!currentView || !currentView.entries.length) {
    body.innerHTML = '<p class="muted">Abra uma pasta com arquivos para analisar.</p>'; return;
  }
  try {
    const entries = [];
    for (const e of currentView.entries) {
      if (e.kind !== 'file') continue;
      let size = e.file ? e.file.size : null;
      if (size == null) { try { const f = await fb.getFileOf(e); size = f ? f.size : 0; } catch { size = 0; } }
      entries.push({ name: e.name, size });
    }
    renderAnalyzer(body, analyzer.analyze(entries));
  } catch (err) { body.innerHTML = '<p style="color:var(--danger)">Erro: ' + err.message + '</p>'; }
}
function renderAnalyzer(body, result) {
  body.innerHTML = '';
  const total = document.createElement('p');
  total.innerHTML = `<strong>Total:</strong> ${formatSize(result.total)} em ${result.files.length} arquivo(s)`;
  body.appendChild(total);
  const bar = document.createElement('div'); bar.className = 'analyzer-bar';
  for (const c of result.categories) {
    const seg = document.createElement('div'); seg.className = 'analyzer-seg';
    seg.style.width = c.pct + '%'; seg.style.background = c.color;
    seg.title = `${c.label}: ${formatSize(c.size)}`; bar.appendChild(seg);
  }
  body.appendChild(bar);
  const legend = document.createElement('ul'); legend.className = 'analyzer-legend';
  for (const c of result.categories) {
    const li = document.createElement('li');
    li.innerHTML = `<span class="dot" style="background:${c.color}"></span>${c.label}: <strong>${formatSize(c.size)}</strong> (${c.pct.toFixed(1)}%) — ${c.count}`;
    legend.appendChild(li);
  }
  body.appendChild(legend);
  const top = document.createElement('h4'); top.textContent = 'Maiores arquivos:'; body.appendChild(top);
  const ul = document.createElement('ul'); ul.className = 'zip-list';
  for (const f of result.files.slice(0, 10)) {
    const li = document.createElement('li');
    li.innerHTML = `<span>${f.name}</span><span>${formatSize(f.size)}</span>`; ul.appendChild(li);
  }
  body.appendChild(ul);
}

// ---------- Favoritos & Recentes ----------
function openFavorites() {
  const body = el('favorites-body'); body.innerHTML = '';
  const h1 = document.createElement('h4'); h1.textContent = '📌 Favoritos'; body.appendChild(h1);
  const favs = fav.getFavorites();
  if (!favs.length) { const p = document.createElement('p'); p.className = 'muted'; p.textContent = 'Nenhum favorito.'; body.appendChild(p); }
  else {
    const ul = document.createElement('ul'); ul.className = 'zip-list';
    for (const f of favs) {
      const li = document.createElement('li');
      li.innerHTML = `<span>${f.path ? f.path + '/' : ''}${f.name}</span>`;
      const rm = document.createElement('button'); rm.className = 'btn btn-danger'; rm.textContent = 'Remover';
      rm.addEventListener('click', () => { fav.removeFavorite(f.path, f.name); openFavorites(); });
      li.appendChild(rm); ul.appendChild(li);
    }
    body.appendChild(ul);
  }
  const h2 = document.createElement('h4'); h2.textContent = '🕘 Recentes'; body.appendChild(h2);
  const recents = fav.getRecents();
  if (!recents.length) { const p = document.createElement('p'); p.className = 'muted'; p.textContent = 'Nenhum recente.'; body.appendChild(p); }
  else {
    const ul = document.createElement('ul'); ul.className = 'zip-list';
    for (const r of recents) { const li = document.createElement('li'); li.textContent = (r.path ? r.path + '/' : '') + r.name; ul.appendChild(li); }
    body.appendChild(ul);
    const clearBtn = document.createElement('button'); clearBtn.className = 'btn'; clearBtn.textContent = 'Limpar recentes';
    clearBtn.addEventListener('click', () => { fav.clearRecents(); openFavorites(); }); body.appendChild(clearBtn);
  }
  viewers.openModal('favorites-modal'); closeDrawer();
}

// ---------- Web Share ----------
async function shareCurrentFile() {
  if (!currentFileForShare) return;
  const { file, name } = currentFileForShare;
  if (navigator.canShare && navigator.canShare({ files: [file] })) {
    try { await navigator.share({ files: [file], name }); }
    catch (err) { if (err.name !== 'AbortError') toast('Falhou: ' + err.message, true); }
  } else { zip.downloadBlob(file, name); toast('Download iniciado.'); }
}

// ---------- Configurações ----------
const ACCENTS = [
  { name: 'Azul', value: '#3b82f6' }, { name: 'Roxo', value: '#8b5cf6' },
  { name: 'Verde', value: '#10b981' }, { name: 'Laranja', value: '#f59e0b' },
  { name: 'Rosa', value: '#ec4899' }, { name: 'Cinza', value: '#6b7280' },
];
function openSettings() {
  const body = el('settings-body');
  const saved = localStorage.getItem('zeus-accent') || '#3b82f6';
  body.innerHTML = `<h4>Aparência</h4>
    <div class="zip-actions" style="margin-top:0">
      <button id="set-theme" class="btn">🌓 Alternar tema claro/escuro</button>
    </div>
    <h4 style="margin-top:16px">Cor de destaque</h4>`;
  el('set-theme').addEventListener('click', () => toggleTheme());
  const wrap = document.createElement('div'); wrap.className = 'accent-grid';
  for (const a of ACCENTS) {
    const btn = document.createElement('button');
    btn.className = 'accent-btn' + (a.value === saved ? ' active' : '');
    btn.style.background = a.value; btn.title = a.name;
    btn.addEventListener('click', () => {
      localStorage.setItem('zeus-accent', a.value); applyAccent(a.value); openSettings(); toast('Cor alterada.');
    });
    wrap.appendChild(btn);
  }
  body.appendChild(wrap);
  viewers.openModal('settings-modal'); closeDrawer(); closeOverflow();
}
export function applyAccent(color) {
  document.documentElement.style.setProperty('--primary', color);
  document.documentElement.style.setProperty('--primary-hover', color);
}

// ---------- Menu dropdown & Drawer ----------
function closeOverflow() { el('overflow-menu').hidden = true; }
function closeDrawer() { el('drawer').classList.remove('open'); el('drawer-overlay').hidden = true; }

function bindMenus() {
  el('btn-overflow').addEventListener('click', (e) => {
    e.stopPropagation();
    el('overflow-menu').hidden = !el('overflow-menu').hidden;
  });
  document.addEventListener('click', (e) => {
    if (!el('overflow-menu').contains(e.target) && e.target !== el('btn-overflow')) closeOverflow();
  });
  el('overflow-menu').querySelectorAll('.dropdown-item').forEach(item => {
    item.addEventListener('click', () => {
      const action = item.dataset.action;
      closeOverflow();
      if (action === 'analyze') openAnalyzer();
      else if (action === 'history') openFavorites();
      else if (action === 'refresh' && currentView) fb.onNavigate && renderFileGrid(currentView.entries);
      else if (action === 'view') { /* alterna grid/lista - futuro */ toast('Visualização em grid'); }
      else toast('Ação: ' + action);
    });
  });

  el('btn-menu').addEventListener('click', () => {
    el('drawer').classList.add('open');
    el('drawer-overlay').hidden = false;
  });
  el('drawer-overlay').addEventListener('click', closeDrawer);
  el('drawer').querySelectorAll('.drawer-item').forEach(item => {
    item.addEventListener('click', () => {
      const view = item.dataset.view; const action = item.dataset.action;
      if (view === 'home') showHome();
      else if (view === 'local') fb.openRootPicker();
      else if (action === 'favorites') openFavorites();
      else if (action === 'vault') openVault();
      else if (action === 'settings') openSettings();
      closeDrawer();
    });
  });

  el('btn-pill-close').addEventListener('click', (e) => { e.stopPropagation(); showHome(); });
  el('location-pill').addEventListener('click', () => { if (currentView) showFiles(currentView); });
  el('btn-search').addEventListener('click', () => {
    const si = el('search-input');
    si.hidden = !si.hidden;
    if (!si.hidden) si.focus();
  });
}

// ---------- Busca ----------
function bindSearch() {
  el('search-input').addEventListener('input', (e) => {
    if (!currentView) return;
    renderFileGrid(fav.filterByQuery(currentView.entries, e.target.value));
  });
}

// ---------- Filtro rápido por categoria ----------
const CAT_MAP = {
  image: ['image'], video: ['video'], audio: ['audio'],
  app: ['unknown'], book: ['text', 'pdf'], zip: ['unknown'],
};
function applyCategoryFilter(cat) {
  if (!currentView) { toast('Abra uma pasta primeiro para filtrar por categoria.'); return; }
  const types = CAT_MAP[cat] || [];
  const lower = cat;
  const filtered = currentView.entries.filter(e => {
    if (e.kind === 'directory') return false;
    const name = e.name.toLowerCase();
    if (lower === 'zip') return name.endsWith('.zip') || name.endsWith('.rar') || name.endsWith('.7z');
    if (lower === 'app') return name.endsWith('.apk');
    const t = viewers.getViewerType(e.name);
    return types.includes(t);
  });
  showFiles({ ...currentView, entries: filtered });
  toast(`Filtro: ${cat} (${filtered.length})`);
}

// ---------- Home cards ----------
function bindHome() {
  el('card-analyze').addEventListener('click', openAnalyzer);
  el('category-grid').querySelectorAll('.category-item').forEach(btn => {
    btn.addEventListener('click', () => applyCategoryFilter(btn.dataset.cat));
  });
  el('tools-grid')?.querySelectorAll('.tool-item')?.forEach(btn => {
    btn.addEventListener('click', () => {
      const t = btn.dataset.tool;
      if (t === 'ftp' || t === 'cloud' || t === 'tv' || t === 'remote' || t === 'lan' || t === 'transfer') {
        toast('Ferramenta ' + t + ' requer app Android nativo.');
      }
    });
  });
}

// ---------- Events ----------
function bindEvents() {
  el('btn-open-folder').addEventListener('click', () => fb.openRootPicker());
  el('btn-zip-selected').addEventListener('click', compressSelected);
  el('btn-zip-folder').addEventListener('click', compressWholeFolder);
  el('btn-extract').addEventListener('click', extractZipFlow);
  el('btn-viewer-share').addEventListener('click', shareCurrentFile);

  el('fallback-directory').addEventListener('change', (e) => {
    if (e.target.files.length) fb.handleFallbackSelection(e.target.files);
  });
  el('fallback-zip-input').addEventListener('change', (e) => {
    if (e.target.files.length) handleExtractFile(e.target.files[0]);
    e.target.value = '';
  });

  document.querySelectorAll('.modal-close').forEach(btn => {
    btn.addEventListener('click', () => viewers.closeModal(btn.dataset.close));
  });
  document.querySelectorAll('.modal').forEach(modal => {
    modal.addEventListener('click', (e) => { if (e.target === modal) viewers.closeModal(modal.id); });
  });
  document.addEventListener('keydown', (e) => {
    if (e.key === 'Escape') {
      document.querySelectorAll('.modal:not([hidden])').forEach(m => viewers.closeModal(m.id));
      closeOverflow(); closeDrawer();
    }
  });
}

function registerSW() {
  if ('serviceWorker' in navigator) navigator.serviceWorker.register('sw.js').catch(() => {});
}

// init
initTheme();
const accent = localStorage.getItem('zeus-accent');
if (accent) applyAccent(accent);
bindEvents(); bindMenus(); bindSearch(); bindHome();
fb.onNavigate(showFiles);
registerSW();
showHome();
