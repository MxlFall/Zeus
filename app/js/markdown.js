// Editor Markdown com preview. Usa 'marked' via CDN para renderizar.
// Fallback: se marked não carregado, mostra o texto bruto.

function getMarked() {
  return typeof marked !== 'undefined' ? marked : null;
}

export function renderMarkdown(text) {
  const m = getMarked();
  if (m) {
    return m.parse(text);
  }
  // fallback seguro: escapa HTML e mostra em <pre>
  const div = document.createElement('div');
  div.textContent = text;
  return '<pre style="white-space:pre-wrap">' + div.innerHTML + '</pre>';
}

export function isMarkdown(name) {
  const lower = name.toLowerCase();
  return lower.endsWith('.md') || lower.endsWith('.markdown') || lower.endsWith('.mdown');
}

// Abre editor de markdown: textarea de edição + preview lado a lado (ou alternado).
export function openMarkdownEditor(file, name, { onOpenModal, onCloseModal }) {
  return file.text().then(text => {
    const body = document.getElementById('markdown-body');
    document.getElementById('markdown-title').textContent = name;
    body.innerHTML = `
      <div class="md-editor-wrap">
        <textarea id="md-input" class="md-input" spellcheck="false"></textarea>
        <div id="md-preview" class="md-preview markdown-body"></div>
      </div>
      <div class="zip-actions">
        <button id="md-download" class="btn btn-primary">⬇ Baixar .md</button>
      </div>
    `;
    const input = document.getElementById('md-input');
    const preview = document.getElementById('md-preview');
    input.value = text;
    preview.innerHTML = renderMarkdown(text);
    input.addEventListener('input', () => { preview.innerHTML = renderMarkdown(input.value); });
    document.getElementById('md-download').addEventListener('click', () => {
      const blob = new Blob([input.value], { type: 'text/markdown' });
      const url = URL.createObjectURL(blob);
      const a = document.createElement('a');
      a.href = url; a.download = name;
      document.body.appendChild(a); a.click(); a.remove();
      setTimeout(() => URL.revokeObjectURL(url), 5000);
    });
    onOpenModal('markdown-modal');
  });
}
