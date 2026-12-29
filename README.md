# Zeus

Gerenciador de arquivos (file manager) — **MVP em PWA**, inspirado nas functions do RS File Manager.

## Sobre

Zeus é um gerenciador de arquivos instalável (PWA) que roda no browser do celular/desktop. Este MVP entrega:

- **Navegador de arquivos** — navegue por pastas e arquivos do seu dispositivo
- **RS ZIP** — comprima e descomprima arquivos .zip
- **Visualizadores** — imagem, texto e PDF
- **Themes** — claro e escuro

## Stack

- HTML5 + CSS3 (CSS Variables para themes) + JavaScript (ES6+)
- JSZip para comprimação .zip
- PDF.js para visualização de PDF
- Service Worker + Web App Manifest para instalabilidade (PWA)

## Estrutura

```
app/
  index.html
  manifest.webmanifest
  sw.js
  css/styles.css
  js/
    app.js
    filebrowser.js
    zip.js
    viewers.js
    theme.js
  assets/
assets/         # ícones PWA
```

## Developing

Projeto 100% estático. Para rodar localmente:

```bash
# na raiz do repo
npx serve app
# ou qualquer servidor estático
```

Depois acesse `http://localhost:3000` no browser.

## Licença

Código original desenvolvido para o Zeus. Não contém código de terceiros.
