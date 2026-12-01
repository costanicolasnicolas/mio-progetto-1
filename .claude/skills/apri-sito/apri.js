// Uso: node apri.js <url> [--links]
// Apre la pagina con Chromium headless (gestisce siti in JavaScript) e stampa il testo visibile.
const { chromium } = require('playwright');
(async () => {
  const url = process.argv[2];
  const showLinks = process.argv.includes('--links');
  const b = await chromium.launch();
  const p = await b.newPage({ locale: 'nl-NL', userAgent: 'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Safari/537.36' });
  try {
    await p.goto(url, { waitUntil: 'domcontentloaded', timeout: 60000 });
    await p.waitForTimeout(6000);
    for (const t of ['Alles toestaan', 'Accepteren', 'Alles accepteren', 'Accept all', 'Accepter', 'Accetta']) {
      const btn = p.getByRole('button', { name: t });
      if (await btn.count()) { await btn.first().click().catch(() => {}); break; }
    }
    const txt = await p.evaluate(() => {
      // testo visibile + testo dentro i shadow DOM (siti con web components, es. VDAB)
      const out = [];
      const walk = (root) => {
        for (const el of root.querySelectorAll('*')) {
          if (el.shadowRoot) { out.push(el.shadowRoot.textContent.replace(/\s+\n/g, '\n')); walk(el.shadowRoot); }
        }
      };
      walk(document);
      return document.body.innerText + (out.length ? '\n\n--- SHADOW DOM ---\n' + out.join('\n') : '');
    });
    console.log(txt);
    if (showLinks) {
      const links = await p.evaluate(() => [...document.querySelectorAll('a')].map(a => a.href));
      console.log('\n--- LINK ---\n' + [...new Set(links)].join('\n'));
    }
  } finally { await b.close(); }
})().catch(e => { console.error('ERRORE: ' + e.message); process.exit(1); });
