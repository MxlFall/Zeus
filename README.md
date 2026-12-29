# Zeus

Gerenciador de arquivos (file manager) — **PWA instalável**, inspirado nas functions do RS File Manager.
Código 100% original, desenvolvido do zero.

## Functions

### MVP (Fase 1)
- **Navegador de arquivos** — File System Access API + fallback
- **RS ZIP** — comprima selecionados ou a pasta inteira; extraia .zip
- **Visualizadores** — imagem, texto, PDF, áudio, vídeo
- **Themes** claro/escuro

### Fase 2 — Privacidade & Produtividade
- **🔒 Vault/Cofre com PIN** — criptografia AES-GCM (chave derivada de PIN via PBKDF2), armazenamento IndexedDB
- **📊 Storage Analyzer** — gráfico de uso por categoria (imagem, vídeo, PDF, etc.) e maiores arquivos
- **⭐ Favoritos (pin to top) + Recentes** — persistidos localmente
- ** Busca de arquivos** na pasta atual
- **Editor Markdown** com preview em tempo real (marked)

### Fase 3 — Compartilhamento & Extras
- **Web Share API** — compartilhe arquivos (com fallback de download)
- **Download de pasta inteira como ZIP**
- **Configurações** — cor de destaque personalizável

## Stack

HTML5 + CSS3 (CSS Variables) + JavaScript (ES6+ modules)
JSZip (ZIP) · marked (Markdown) · Web Crypto API (Vault) · IndexedDB · Service Worker

## Estrutura

```
app/
  index.html
  manifest.webmanifest
  sw.js
  css/styles.css
  js/
    app.js           # orquestração
    filebrowser.js   # navegação de pastas
    zip.js           # comprimir/extrair
    viewers.js       # visualizadores
    vault.js         # cofre criptografado
    analyzer.js      # análise de armazenamento
    favorites.js     # favoritos + recentes + busca
    markdown.js      # editor markdown
    theme.js         # themes
  assets/            # ícones PWA
```

## Developing

Projeto 100% estático. Para rodar:

```bash
npx serve app
# abra http://localhost:3000 no Chrome/Edge
```

> Para File System Access API e Web Crypto, use Chrome/Edge em `localhost` ou HTTPS.

## Testado

Lógica de ZIP, viewers, Vault (crypto), analyzer e busca validada com testes Node.

## Limitações do PWA

Funções que exigem sistema operacional nativo **não sãoviable em browser**: Root Explorer,
instalar/desinstalar apps, USB OTG, Bluetooth e servidor FTP nativo. Para essas, seria
necessário um app Android nativo.

## Licença

Código original desenvolvido para o Zeus. Não contém código de terceiros.
