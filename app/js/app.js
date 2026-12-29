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

function formatSize(bytes) { return analyzer.formatBytes(bytes); }

// ---------- Breadcrumb ----------
function renderBreadcrumb(path) {
  const nav = el('breadcrumb');
  nav.innerHTML = '';
  const root = document.createElement('span');
  root.className = 'crumb-root';
  root.textContent = 'Zeus';
  nav.appendChild(root);
  path.forEach((part, i) => {
    const sep = document.createElement('span');
    sep.className = 'crumb-sep';
    sep.textContent = '/';
    nav.appendChild(sep);
    const isLast = i === path.length - 1;
    const link = document.createElement('span');
    link.className = 'crumb';
    link.textContent = part;
    if (!isLast) link.addEventListener('click', () => navigateToDepth(i + 1));
    nav.appendChild(link);
  });
}

async function navigateToDepth(depth) {
  while (currentView && currentView.path.length > depth) {
    await fb.navigateUp();
  }
}

// ---------- Render lista ----------
function renderView(view) {
  currentView = view;
  selected.clear();
  el('search-input').value = '';
  renderBreadcrumb(view ? view.path : []);

  const empty = el('empty-state');
  const fileView = el('file-view');
  if (!view || view.entries.length === 0) {
    empty.hidden = false;
    fileView.hidden = true;
    if (view && view.path.length > 0) {
      empty.querySelector('h2').textContent = 'Pasta vazia';
      empty.querySelector('p').textContent = 'Não há arquivos nesta pasta.';
    }
    return;
  }
  empty.hidden = true;
  fileView.hidden = false;
  renderFileList(view.entries);
}

function renderFileList(entries) {
  const list = el('file-list');
  list.innerHTML = '';
  const pathStr = currentView.path.join('/');

  // ordenação: favoritos primeiro
  const sorted = [...entries].sort((a, b) => {
    const fa = fav.isFavorite(pathStr, a.name) ? 0 : 1;
    const fb2 = fav.isFavorite(pathStr, b.name) ? 0 : 1;
    if (fa !== fb2) return fa - fb2;
    if (a.kind !== b.kind) return a.kind === 'directory' ? -1 : 1;
    return a.name.localeCompare(b.name);
  });

  for (const entry of sorted) {
    const li = document.createElement('li');
    li.className = 'file-item';
    li.setAttribute('role', 'listitem');

    const icon = document.createElement('span');
    icon.className = 'file-icon';
    icon.textContent = viewers.iconFor(entry.name, entry.kind);

    const info = document.createElement('div');
    info.className = 'file-info';
    const nameRow = document.createElement('div');
    nameRow.className = 'file-name';
    nameRow.textContent = entry.name;
    if (fav.isFavorite(pathStr, entry.name)) {
      const pin = document.createElement('span');
      pin.textContent = ' 📌';
      nameRow.appendChild(pin);
    }
    info.appendChild(nameRow);

    if (entry.kind === 'file') {
      const meta = document.createElement('div');
      meta.className = 'file-meta';
      const size = entry.file ? entry.file.size : '';
      meta.textContent = formatSize(size);
      info.appendChild(meta);
    }

    li.appendChild(icon);
    li.appendChild(info);

    // botão favorite (pin)
    const favBtn = document.createElement('button');
    favBtn.className = 'btn btn-icon file-action';
    favBtn.title = fav.isFavorite(pathStr, entry.name) ? 'Remover favorito' : 'Fixar no topo';
    favBtn.textContent = fav.isFavorite(pathStr, entry.name) ? '📌' : '☆';
    favBtn.addEventListener('click', (ev) => {
      ev.stopPropagation();
      const nowFav = fav.toggleFavorite(pathStr, entry.name, entry.kind);
      toast(nowFav ? 'Adicionado aos favoritos' : 'Removido dos favoritos');
      renderFileList(currentView.entries);
    });
    li.appendChild(favBtn);

    if (entry.kind === 'file') {
      const chk = document.createElement('input');
      chk.type = 'checkbox';
      chk.className = 'file-check';
      chk.setAttribute('aria-label', 'Selecionar ' + entry.name);
      chk.addEventListener('change', () => {
        if (chk.checked) selected.add(entry.name); else selected.delete(entry.name);
        li.classList.toggle('selected', chk.checked);
        updateCount();
      });
      li.appendChild(chk);
    }

    li.addEventListener('click', async (ev) => {
      if (ev.target.classList.contains('file-check') || ev.target.classList.contains('file-action')) return;
      if (entry.kind === 'directory') {
        await fb.navigateInto(entry);
      } else {
        await openFile(entry);
      }
    });

    list.appendChild(li);
  }
  updateCount();
}

function updateCount() {
  el('file-count').textContent = selected.size ? `${selected.size} selecionado(s)` : '';
}

// ---------- Abrir arquivo ----------
async function openFile(entry) {
  try {
    const file = await fb.getFileOf(entry);
    if (!file) return;
    const pathStr = currentView.path.join('/');
    fav.pushRecent(pathStr, entry.name, 'file');
    currentFileForShare = { file, name: entry.name };

    if (markdown.isMarkdown(entry.name)) {
      await markdown.openMarkdownEditor(file, entry.name, {
        onOpenModal: viewers.openModal,
        onCloseModal: viewers.closeModal,
      });
      return;
    }

    const type = viewers.getViewerType(entry.name);
    if (type === 'unknown') {
      zip.downloadBlob(file, entry.name);
      toast('Download iniciado: ' + entry.name);
    } else {
      await viewers.openViewer(file, entry.name);
    }
  } catch (err) {
    toast('Erro ao abrir arquivo: ' + err.message, true);
  }
}

// ---------- ZIP ----------
async function compressSelected() {
  if (!currentView) return;
  const entries = currentView.entries.filter(e => e.kind === 'file' && selected.has(e.name));
  if (entries.length === 0) { toast('Selecione ao menos um arquivo.', true); return; }
  toast('Comprimindo ' + entries.length + ' arquivo(s)...');
  try {
    const fileEntries = [];
    for (const e of entries) {
      const file = await fb.getFileOf(e);
      if (file) fileEntries.push({ name: e.name, file });
    }
    const folderName = currentView.path[currentView.path.length - 1] || 'zeus';
    const { blob, name } = await zip.compressFiles(fileEntries, folderName + '.zip');
    zip.downloadBlob(blob, name);
    toast('ZIP criado: ' + name);
  } catch (err) { toast('Erro ao comprimir: ' + err.message, true); }
}

async function compressWholeFolder() {
  if (!currentView) return;
  toast('Compactando pasta inteira...');
  try {
    const dirHandle = fb.currentDirectoryHandle();
    if (!dirHandle) { toast('ZIP de pasta requer File System Access API (Chrome/Edge).', true); return; }
    const JSZip = window.JSZip;
    const zipObj = new JSZip();
    const folderName = currentView.path[currentView.path.length - 1] || 'pasta';
    const folder = zipObj.folder(folderName);
    let count = 0;
    async function walk(dir, zipFolder) {
      for await (const [name, handle] of dir.entries()) {
        if (handle.kind === 'directory') {
          const sub = zipFolder.folder(name);
          await walk(await dir.getDirectoryHandle(name), sub);
        } else {
          const file = await handle.getFile();
          zipFolder.file(name, file);
          count++;
        }
      }
    }
    await walk(dirHandle, folder);
    const blob = await zipObj.generateAsync({ type: 'blob', compression: 'DEFLATE' });
    zip.downloadBlob(blob, folderName + '.zip');
    toast('Pasta compactada (' + count + ' arquivo(s)).');
  } catch (err) { toast('Erro ao compactar pasta: ' + err.message, true); }
}

async function extractZipFlow() { el('fallback-zip-input').click(); }

async function handleExtractFile(file) {
  toast('Lendo ZIP...');
  try {
    const { zip: z, entries } = await zip.readZip(file);
    const body = el('zip-body');
    el('zip-title').textContent = 'Extrair: ' + file.name;
    body.innerHTML = '';
    const p = document.createElement('p');
    p.textContent = entries.length + ' entrada(s):';
    body.appendChild(p);
    const ul = document.createElement('ul');
    ul.className = 'zip-list';
    const filesOnly = entries.filter(e => !e.dir);
    for (const e of filesOnly) {
      const li = document.createElement('li');
      const span = document.createElement('span');
      span.textContent = e.name;
      const btn = document.createElement('button');
      btn.className = 'btn';
      btn.textContent = '⬇';
      btn.addEventListener('click', async () => {
        const { blob, name } = await zip.extractEntry(z, e.name);
        zip.downloadBlob(blob, name);
      });
      li.appendChild(span); li.appendChild(btn);
      ul.appendChild(li);
    }
    body.appendChild(ul);
    if (filesOnly.length > 1) {
      const actions = document.createElement('div');
      actions.className = 'zip-actions';
      const btnAll = document.createElement('button');
      btnAll.className = 'btn btn-primary';
      btnAll.textContent = '⬇ Extrair todos';
      btnAll.addEventListener('click', async () => {
        for (const e of filesOnly) {
          const { blob, name } = await zip.extractEntry(z, e.name);
          zip.downloadBlob(blob, name);
          await new Promise(r => setTimeout(r, 250));
        }
        toast('Extração concluída.');
      });
      actions.appendChild(btnAll);
      body.appendChild(actions);
    }
    viewers.openModal('zip-modal');
  } catch (err) { toast('Erro ao ler ZIP: ' + err.message, true); }
}

// ---------- Vault ----------
async function openVault() {
  const body = el('vault-body');
  body.innerHTML = '';
  const needsSetup = await vault.init();

  if (needsSetup || !vault.pinHashB64) {
    renderVaultSetup(body);
  } else if (!vault.unlocked) {
    renderVaultUnlock(body);
  } else {
    await renderVaultUnlocked(body);
  }
  viewers.openModal('vault-modal');
}

function renderVaultSetup(body) {
  body.innerHTML = `
    <p>Crie um PIN para proteger seus arquivos no cofre. Eles serão criptografados (AES-GCM).</p>
    <input type="password" id="vault-pin" class="text-input" placeholder="PIN (mín. 4 dígitos)" inputmode="numeric">
    <div class="zip-actions"><button id="vault-setup-btn" class="btn btn-primary">Criar Cofre</button></div>
  `;
  el('vault-setup-btn').addEventListener('click', async () => {
    const pin = el('vault-pin').value;
    if (pin.length < 4) { toast('PIN deve ter ao menos 4 dígitos.', true); return; }
    await vault.setupPin(pin);
    toast('Cofre criado e desbloqueado.');
    await renderVaultUnlocked(body);
  });
}

function renderVaultUnlock(body) {
  body.innerHTML = `
    <p>Digite o PIN para desbloquear o cofre.</p>
    <input type="password" id="vault-pin" class="text-input" placeholder="PIN" inputmode="numeric">
    <div class="zip-actions"><button id="vault-unlock-btn" class="btn btn-primary">Desbloquear</button></div>
  `;
  el('vault-unlock-btn').addEventListener('click', async () => {
    try {
      await vault.unlock(el('vault-pin').value);
      toast('Cofre desbloqueado.');
      await renderVaultUnlocked(body);
    } catch (err) { toast(err.message, true); }
  });
}

async function renderVaultUnlocked(body) {
  body.innerHTML = `
    <div class="zip-actions" style="margin-top:0">
      <button id="vault-add" class="btn btn-primary">＋ Adicionar arquivo atual</button>
      <button id="vault-lock" class="btn">🔒 Bloquear</button>
    </div>
    <ul id="vault-list" class="zip-list"></ul>
  `;
  el('vault-add').addEventListener('click', () => el('vault-file-input').click());
  el('vault-lock').addEventListener('click', () => { vault.lock(); openVault(); });
  el('vault-file-input').onchange = async (e) => {
    const file = e.target.files[0];
    if (!file) return;
    try {
      await vault.addFile(file, file.name);
      toast('Arquivo adicionado ao cofre (criptografado).');
      await renderVaultUnlocked(body);
    } catch (err) { toast(err.message, true); }
    e.target.value = '';
  };
  const list = el('vault-list');
  const entries = await vault.list();
  if (entries.length === 0) {
    list.innerHTML = '<li style="color:var(--text-muted)">Cofre vazio.</li>';
    return;
  }
  for (const entry of entries) {
    const li = document.createElement('li');
    const info = document.createElement('span');
    info.textContent = `${entry.name} (${formatSize(entry.size)})`;
    const actions = document.createElement('span');
    const openBtn = document.createElement('button');
    openBtn.className = 'btn'; openBtn.textContent = 'Abrir';
    openBtn.addEventListener('click', async () => {
      const file = await vault.openFile(entry.id);
      currentFileForShare = { file, name: entry.name };
      await viewers.openViewer(file, entry.name);
    });
    const delBtn = document.createElement('button');
    delBtn.className = 'btn btn-danger'; delBtn.textContent = 'Excluir';
    delBtn.addEventListener('click', async () => {
      await vault.remove(entry.id);
      toast('Removido do cofre.');
      await renderVaultUnlocked(body);
    });
    actions.appendChild(openBtn); actions.appendChild(delBtn);
    li.appendChild(info); li.appendChild(actions);
    list.appendChild(li);
  }
}

// ---------- Analyzer ----------
async function openAnalyzer() {
  const body = el('analyzer-body');
  body.innerHTML = '<p>Analisando arquivos da pasta atual...</p>';
  viewers.openModal('analyzer-modal');
  if (!currentView || currentView.entries.length === 0) {
    body.innerHTML = '<p style="color:var(--text-muted)">Abra uma pasta com arquivos para analisar.</p>';
    return;
  }
  try {
    const entries = [];
    for (const e of currentView.entries) {
      if (e.kind !== 'file') continue;
      let size = e.file ? e.file.size : null;
      if (size == null) {
        try { const f = await fb.getFileOf(e); size = f ? f.size : 0; } catch { size = 0; }
      }
      entries.push({ name: e.name, size });
    }
    renderAnalyzer(body, analyzer.analyze(entries));
  } catch (err) {
    body.innerHTML = '<p style="color:var(--danger)">Erro: ' + err.message + '</p>';
  }
}

function renderAnalyzer(body, result) {
  body.innerHTML = '';
  const total = document.createElement('p');
  total.innerHTML = `<strong>Total:</strong> ${formatSize(result.total)} em ${result.files.length} arquivo(s)`;
  body.appendChild(total);

  // barra empilhada
  const bar = document.createElement('div');
  bar.className = 'analyzer-bar';
  for (const c of result.categories) {
    const seg = document.createElement('div');
    seg.className = 'analyzer-seg';
    seg.style.width = c.pct + '%';
    seg.style.background = c.color;
    seg.title = `${c.label}: ${formatSize(c.size)} (${c.pct.toFixed(1)}%)`;
    bar.appendChild(seg);
  }
  body.appendChild(bar);

  const legend = document.createElement('ul');
  legend.className = 'analyzer-legend';
  for (const c of result.categories) {
    const li = document.createElement('li');
    li.innerHTML = `<span class="dot" style="background:${c.color}"></span>
      ${c.label}: <strong>${formatSize(c.size)}</strong> (${c.pct.toFixed(1)}%) — ${c.count} arquivo(s)`;
    legend.appendChild(li);
  }
  body.appendChild(legend);

  const top = document.createElement('h4');
  top.textContent = 'Maiores arquivos:';
  body.appendChild(top);
  const ul = document.createElement('ul');
  ul.className = 'zip-list';
  for (const f of result.files.slice(0, 10)) {
    const li = document.createElement('li');
    li.innerHTML = `<span>${f.name}</span><span>${formatSize(f.size)}</span>`;
    ul.appendChild(li);
  }
  body.appendChild(ul);
}

// ---------- Favoritos & Recentes ----------
function openFavorites() {
  const body = el('favorites-body');
  body.innerHTML = '';

  const favs = fav.getFavorites();
  const h1 = document.createElement('h4'); h1.textContent = '📌 Favoritos';
  body.appendChild(h1);
  if (favs.length === 0) {
    const p = document.createElement('p'); p.className = 'muted'; p.textContent = 'Nenhum favorito. Use a estrela ☆ nos arquivos.';
    body.appendChild(p);
  } else {
    const ul = document.createElement('ul'); ul.className = 'zip-list';
    for (const f of favs) {
      const li = document.createElement('li');
      li.innerHTML = `<span>${f.path ? f.path + '/' : ''}${f.name} ${f.kind === 'directory' ? '📁' : '📄'}</span>`;
      const rm = document.createElement('button');
      rm.className = 'btn btn-danger'; rm.textContent = 'Remover';
      rm.addEventListener('click', () => { fav.removeFavorite(f.path, f.name); openFavorites(); });
      li.appendChild(rm);
      ul.appendChild(li);
    }
    body.appendChild(ul);
  }

  const h2 = document.createElement('h4'); h2.textContent = '🕘 Recentes';
  body.appendChild(h2);
  const recents = fav.getRecents();
  if (recents.length === 0) {
    const p = document.createElement('p'); p.className = 'muted'; p.textContent = 'Nenhum arquivo recente.';
    body.appendChild(p);
  } else {
    const ul = document.createElement('ul'); ul.className = 'zip-list';
    for (const r of recents) {
      const li = document.createElement('li');
      li.innerHTML = `<span>${r.path ? r.path + '/' : ''}${r.name}</span>`;
      ul.appendChild(li);
    }
    body.appendChild(ul);
    const clearBtn = document.createElement('button');
    clearBtn.className = 'btn'; clearBtn.textContent = 'Limpar recentes';
    clearBtn.addEventListener('click', () => { fav.clearRecents(); openFavorites(); });
    body.appendChild(clearBtn);
  }
  viewers.openModal('favorites-modal');
}

// ---------- Web Share ----------
async function shareCurrentFile() {
  if (!currentFileForShare) return;
  const { file, name } = currentFileForShare;
  if (navigator.canShare && navigator.canShare({ files: [file] })) {
    try {
      await navigator.share({ files: [file], name });
    } catch (err) { if (err.name !== 'AbortError') toast('Compartilhar falhou: ' + err.message, true); }
  } else {
    // fallback: download
    zip.downloadBlob(file, name);
    toast('Compartilhamento não suportado. Download iniciado.');
  }
}

// ---------- Configurações ----------
const ACCENTS = [
  { name: 'Azul', value: '#2563eb' },
  { name: 'Roxo', value: '#7c3aed' },
  { name: 'Verde', value: '#059669' },
  { name: 'Laranja', value: '#ea580c' },
  { name: 'Rosa', value: '#db2777' },
  { name: 'Cinza', value: '#475569' },
];

function openSettings() {
  const body = el('settings-body');
  const saved = localStorage.getItem('zeus-accent') || '#2563eb';
  body.innerHTML = `<h4>Cor de destaque</h4>`;
  const wrap = document.createElement('div');
  wrap.className = 'accent-grid';
  for (const a of ACCENTS) {
    const btn = document.createElement('button');
    btn.className = 'accent-btn' + (a.value === saved ? ' active' : '');
    btn.style.background = a.value;
    btn.title = a.name;
    btn.addEventListener('click', () => {
      localStorage.setItem('zeus-accent', a.value);
      applyAccent(a.value);
      openSettings();
      toast('Cor de destaque alterada.');
    });
    wrap.appendChild(btn);
  }
  body.appendChild(wrap);
  viewers.openModal('settings-modal');
}

export function applyAccent(color) {
  document.documentElement.style.setProperty('--primary', color);
  document.documentElement.style.setProperty('--primary-hover', color);
}

// ---------- Busca ----------
function bindSearch() {
  el('search-input').addEventListener('input', (e) => {
    if (!currentView) return;
    const q = e.target.value;
    const filtered = fav.filterByQuery(currentView.entries, q);
    renderFileList(filtered);
  });
}

// ---------- Events ----------
function bindEvents() {
  el('btn-theme').addEventListener('click', () => toggleTheme());
  el('btn-open-folder').addEventListener('click', () => fb.openRootPicker());
  el('btn-open-folder-2').addEventListener('click', () => fb.openRootPicker());
  el('btn-zip-selected').addEventListener('click', compressSelected);
  el('btn-zip-folder').addEventListener('click', compressWholeFolder);
  el('btn-extract').addEventListener('click', extractZipFlow);
  el('btn-vault').addEventListener('click', openVault);
  el('btn-analyzer').addEventListener('click', openAnalyzer);
  el('btn-favorites').addEventListener('click', openFavorites);
  el('btn-settings').addEventListener('click', openSettings);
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
    if (e.key === 'Escape') document.querySelectorAll('.modal:not([hidden])').forEach(m => viewers.closeModal(m.id));
  });
}

function registerSW() {
  if ('serviceWorker' in navigator) navigator.serviceWorker.register('sw.js').catch(() => {});
}

// init
initTheme();
const accent = localStorage.getItem('zeus-accent');
if (accent) applyAccent(accent);
bindEvents();
bindSearch();
fb.onNavigate(renderView);
registerSW();
renderView(null);
