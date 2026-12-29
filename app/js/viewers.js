// Visualizadores de arquivo: imagem, texto e PDF.

const TEXT_EXTENSIONS = new Set([
  'txt', 'md', 'json', 'xml', 'html', 'htm', 'css', 'js', 'ts', 'csv',
  'log', 'yml', 'yaml', 'toml', 'ini', 'cfg', 'conf', 'sh', 'py', 'java',
  'c', 'cpp', 'h', 'sql', 'rtf',
]);

export function getExtension(name) {
  const idx = name.lastIndexOf('.');
  return idx === -1 ? '' : name.slice(idx + 1).toLowerCase();
}

export function getViewerType(name) {
  const ext = getExtension(name);
  if (['png', 'jpg', 'jpeg', 'gif', 'webp', 'bmp', 'svg', 'avif'].includes(ext)) return 'image';
  if (ext === 'pdf') return 'pdf';
  if (TEXT_EXTENSIONS.has(ext)) return 'text';
  if (['mp3', 'wav', 'ogg', 'm4a', 'aac', 'flac'].includes(ext)) return 'audio';
  if (['mp4', 'webm', 'mov', 'mkv', 'avi'].includes(ext)) return 'video';
  return 'unknown';
}

export function iconFor(name, kind) {
  if (kind === 'directory') return '📁';
  const t = getViewerType(name);
  switch (t) {
    case 'image': return '🖼️';
    case 'pdf': return '📕';
    case 'text': return '📄';
    case 'audio': return '🎵';
    case 'video': return '🎬';
    default:
      if (name.toLowerCase().endsWith('.zip')) return '🗜️';
      if (name.toLowerCase().endsWith('.apk')) return '📱';
      return '📄';
  }
}

export async function openViewer(file, name) {
  const type = getViewerType(name);
  const body = document.getElementById('viewer-body');
  const title = document.getElementById('viewer-title');
  title.textContent = name;
  body.innerHTML = '';

  if (type === 'image') {
    const url = URL.createObjectURL(file);
    const img = document.createElement('img');
    img.src = url;
    img.alt = name;
    img.onload = () => URL.revokeObjectURL(url);
    body.appendChild(img);
  } else if (type === 'text') {
    const text = await file.text();
    const pre = document.createElement('pre');
    pre.textContent = text;
    body.appendChild(pre);
  } else if (type === 'pdf') {
    const url = URL.createObjectURL(file);
    const iframe = document.createElement('iframe');
    iframe.src = url;
    iframe.title = name;
    body.appendChild(iframe);
  } else if (type === 'audio') {
    const url = URL.createObjectURL(file);
    const audio = document.createElement('audio');
    audio.src = url;
    audio.controls = true;
    audio.style.width = '100%';
    body.appendChild(audio);
  } else if (type === 'video') {
    const url = URL.createObjectURL(file);
    const video = document.createElement('video');
    video.src = url;
    video.controls = true;
    video.style.maxWidth = '100%';
    body.appendChild(video);
  } else {
    body.innerHTML = `<p style="text-align:center;color:var(--text-muted)">
      Não há visualizador para este tipo de arquivo.<br>Faça download para abrir com um app externo.
    </p>`;
  }

  openModal('viewer-modal');
}

export function openModal(id) {
  document.getElementById(id).hidden = false;
}
export function closeModal(id) {
  const el = document.getElementById(id);
  if (el) {
    el.hidden = true;
    // limpa conteúdo de viewers para liberar object URLs
    if (id === 'viewer-modal') document.getElementById('viewer-body').innerHTML = '';
    if (id === 'zip-modal') document.getElementById('zip-body').innerHTML = '';
  }
}
