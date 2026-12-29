import { initTheme, toggleTheme } from './theme.js';
import * as fb from './filebrowser.js';
import * as zip from './zip.js';
import * as viewers from './viewers.js';

const selected = new Set(); // nomes dos itens selecionados (nesta vision)
let currentView = null;

const el = id => document.getElementById(id);

function toast(msg, isError = false) {
  const t = el('toast');
  t.textContent = msg;
  t.classList.toggle('error', isError);
  t.hidden = false;
  clearTimeout(toast._t);
  toast._t = setTimeout(() => { t.hidden = true; }, 3500);
}

function formatSize(bytes) {
  if (bytes == null) return '';
  if (bytes < 1024) return bytes + ' B';
  if (bytes < 1024 * 1024) return (bytes / 1024).toFixed(1) + ' KB';
  if (bytes < 1024 * 1024 * 1024) return (bytes / 1024 / 1024).toFixed(1) + ' MB';
  return (bytes / 1024 / 1024 / 1024).toFixed(2) + ' GB';
}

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
    if (i === path.length - 1) {
      const cur = document.createElement('span');
      cur.className = 'crumb';
      cur.textContent = part;
      nav.appendChild(cur);
    } else {
      const link = document.createElement('span');
      link.className = 'crumb';
      link.textContent = part;
      link.addEventListener('click', () => navigateToDepth(i + 1));
      nav.appendChild(link);
    }
  });
}

async function navigateToDepth(depth) {
  // navega até um nível específico do path
  while (fb && currentView && currentView.path.length > depth) {
    await fb.navigateUp();
  }
}

function renderView(view) {
  currentView = view;
  selected.clear();
  renderBreadcrumb(view.path);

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

  const list = el('file-list');
  list.innerHTML = '';
  for (const entry of view.entries) {
    const li = document.createElement('li');
    li.className = 'file-item';
    li.setAttribute('role', 'listitem');

    const icon = document.createElement('span');
    icon.className = 'file-icon';
    icon.textContent = viewers.iconFor(entry.name, entry.kind);

    const info = document.createElement('div');
    info.className = 'file-info';
    const name = document.createElement('div');
    name.className = 'file-name';
    name.textContent = entry.name;
    info.appendChild(name);

    if (entry.kind === 'file') {
      const meta = document.createElement('div');
      meta.className = 'file-meta';
      const size = entry.file ? entry.file.size : (entry.handle ? '—' : '');
      meta.textContent = (entry.kind === 'file' ? formatSize(size) : '');
      info.appendChild(meta);
    }

    li.appendChild(icon);
    li.appendChild(info);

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
      if (ev.target.classList.contains('file-check')) return;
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

async function openFile(entry) {
  try {
    const file = await fb.getFileOf(entry);
    if (!file) return;
    const type = viewers.getViewerType(entry.name);
    if (type === 'unknown') {
      // download direto para tipos não visualizáveis
      zip.downloadBlob(file, entry.name);
      toast('Download iniciado: ' + entry.name);
    } else {
      await viewers.openViewer(file, entry.name);
    }
  } catch (err) {
    toast('Erro ao abrir arquivo: ' + err.message, true);
  }
}

async function compressSelected() {
  if (!currentView) return;
  const entries = currentView.entries.filter(e => e.kind === 'file' && selected.has(e.name));
  if (entries.length === 0) {
    toast('Selecione ao menos um arquivo para comprimir.', true);
    return;
  }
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
  } catch (err) {
    toast('Erro ao comprimir: ' + err.message, true);
  }
}

async function extractZipFlow() {
  el('fallback-zip-input').click();
}

async function handleExtractFile(file) {
  toast('Lendo ZIP...');
  try {
    const { zip: z, entries } = await zip.readZip(file);
    const body = el('zip-body');
    el('zip-title').textContent = 'Extrair: ' + file.name;
    body.innerHTML = '';

    const p = document.createElement('p');
    p.textContent = entries.length + ' entrada(s) no arquivo:';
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
      btn.textContent = '⬇ Extrair';
      btn.addEventListener('click', async () => {
        try {
          const { blob, name } = await zip.extractEntry(z, e.name);
          zip.downloadBlob(blob, name);
        } catch (err) {
          toast('Erro ao extrair: ' + err.message, true);
        }
      });
      li.appendChild(span);
      li.appendChild(btn);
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
          try {
            const { blob, name } = await zip.extractEntry(z, e.name);
            zip.downloadBlob(blob, name);
            await new Promise(r => setTimeout(r, 300));
          } catch (err) { /* ignora */ }
        }
        toast('Extração concluída.');
      });
      actions.appendChild(btnAll);
      body.appendChild(actions);
    }

    viewers.openModal('zip-modal');
  } catch (err) {
    toast('Erro ao ler ZIP: ' + err.message, true);
  }
}

function bindEvents() {
  el('btn-theme').addEventListener('click', () => toggleTheme());
  el('btn-open-folder').addEventListener('click', () => fb.openRootPicker());
  el('btn-open-folder-2').addEventListener('click', () => fb.openRootPicker());
  el('btn-zip-selected').addEventListener('click', compressSelected);
  el('btn-extract').addEventListener('click', extractZipFlow);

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
    modal.addEventListener('click', (e) => {
      if (e.target === modal) viewers.closeModal(modal.id);
    });
  });
  document.addEventListener('keydown', (e) => {
    if (e.key === 'Escape') {
      document.querySelectorAll('.modal:not([hidden])').forEach(m => viewers.closeModal(m.id));
    }
  });
}

function registerSW() {
  if ('serviceWorker' in navigator) {
    navigator.serviceWorker.register('sw.js').catch(() => {});
  }
}

initTheme();
bindEvents();
fb.onNavigate(renderView);
registerSW();
renderView(null);
