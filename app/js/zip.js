// Compressão e extração de .zip usando JSZip (carregado via CDN no index.html).

function getJSZip() {
  if (typeof JSZip === 'undefined') {
    throw new Error('JSZip não carregado. Verifique a conexão com o CDN.');
  }
  return JSZip;
}

export async function compressFiles(fileEntries, zipName = 'zeus-archive.zip') {
  // fileEntries: [{ name, file: File }]
  const JSZip = getJSZip();
  const zip = new JSZip();
  for (const { name, file } of fileEntries) {
    zip.file(name, file);
  }
  const blob = await zip.generateAsync({ type: 'blob', compression: 'DEFLATE' });
  return { blob, name: zipName };
}

export async function readZip(file) {
  const JSZip = getJSZip();
  const zip = await JSZip.loadAsync(file);
  const entries = [];
  zip.forEach((relativePath, zipEntry) => {
    entries.push({
      name: relativePath,
      dir: zipEntry.dir,
      size: zipEntry._data ? zipEntry._data.uncompressedSize : null,
    });
  });
  return { zip, entries };
}

export async function extractEntry(zip, entryName) {
  const zipEntry = zip.file(entryName);
  if (!zipEntry) throw new Error('Entrada não encontrada no ZIP: ' + entryName);
  const blob = await zipEntry.async('blob');
  const baseName = entryName.split('/').pop();
  return { blob, name: baseName };
}

export function downloadBlob(blob, name) {
  const url = URL.createObjectURL(blob);
  const a = document.createElement('a');
  a.href = url;
  a.download = name;
  document.body.appendChild(a);
  a.click();
  a.remove();
  setTimeout(() => URL.revokeObjectURL(url), 5000);
}
