// Storage Analyzer: agrega tamanho de arquivos por categoria/tipo.

import { getViewerType, getExtension } from './viewers.js';

const CATEGORY_LABELS = {
  image: 'Imagens',
  video: 'Vídeos',
  audio: 'Áudio',
  pdf: 'PDF',
  text: 'Texto/Código',
  zip: 'Compactados',
  unknown: 'Outros',
};

export function categorize(name) {
  const lower = name.toLowerCase();
  if (lower.endsWith('.zip') || lower.endsWith('.rar') || lower.endsWith('.7z') || lower.endsWith('.tar')) return 'zip';
  const t = getViewerType(name);
  if (t === 'unknown') return 'unknown';
  if (t === 'text') return 'text';
  return t; // image, video, audio, pdf
}

// entries: [{ name, size }] — size pode ser null
// Retorna { total, categories: [{key, label, size, count, color}], files: [...] }
export function analyze(entries) {
  const buckets = {};
  let total = 0;
  const files = [];

  for (const e of entries) {
    const size = e.size || 0;
    total += size;
    const cat = categorize(e.name);
    if (!buckets[cat]) buckets[cat] = { size: 0, count: 0 };
    buckets[cat].size += size;
    buckets[cat].count += 1;
    files.push({ name: e.name, size, category: cat });
  }

  const colors = {
    image: '#8b5cf6', video: '#ec4899', audio: '#f59e0b', pdf: '#ef4444',
    text: '#3b82f6', zip: '#10b981', unknown: '#6b7280',
  };

  const categories = Object.keys(buckets).map(key => ({
    key,
    label: CATEGORY_LABELS[key] || key,
    size: buckets[key].size,
    count: buckets[key].count,
    color: colors[key] || '#6b7280',
    pct: total ? (buckets[key].size / total) * 100 : 0,
  })).sort((a, b) => b.size - a.size);

  files.sort((a, b) => b.size - a.size);
  return { total, categories, files };
}

export function formatBytes(bytes) {
  if (bytes == null) return '—';
  if (bytes < 1024) return bytes + ' B';
  if (bytes < 1024 * 1024) return (bytes / 1024).toFixed(1) + ' KB';
  if (bytes < 1024 * 1024 * 1024) return (bytes / 1024 / 1024).toFixed(1) + ' MB';
  return (bytes / 1024 / 1024 / 1024).toFixed(2) + ' GB';
}
