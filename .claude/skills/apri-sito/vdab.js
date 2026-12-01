const { chromium } = require('playwright');
const flat=(o,pre='',out=[])=>{ if(o&&typeof o==='object'){ for(const [k,v] of Object.entries(o)){ if(['jobPosting','html','markdown','deelDatabanken','logo','dubbels'].includes(k)) continue; flat(v,pre?pre+'.'+k:k,out);} } else if(o!==null&&o!==''&&o!==false) out.push(pre+': '+String(o).replace(/\s+/g,' ')); return out; };
(async()=>{const b=await chromium.launch();
for (const path of process.argv.slice(2)) {
  const p=await b.newPage(); const id=path.split('/')[0]; let body=null;
  p.on('response', async r=>{ if (r.url().includes(`/rest/vindeenjob/v4/vacatures/${id}?`)) { try { body = await r.json(); } catch(e){} } });
  await p.goto(`https://www.vdab.be/vindeenjob/vacatures/${path}`,{waitUntil:'domcontentloaded',timeout:60000}); await p.waitForTimeout(8000);
  console.log('=====', path); if(body) console.log(flat(body).filter(l=>!/url|Url|id:|code:|uuid|logo|kleur/i.test(l)).join('\n').slice(0,5000)); else console.log('NO BODY');
  await p.close();
}
await b.close();})();
