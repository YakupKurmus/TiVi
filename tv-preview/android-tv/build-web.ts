import { compile, optimize } from '@tailwindcss/node';
import { Scanner } from '@tailwindcss/oxide';
import { mkdir, readFile, writeFile } from 'node:fs/promises';
import path from 'node:path';
const root = process.cwd();
const dest = process.env['TV_ASSETS'] ?? '/tmp/android-tv/assets';
await mkdir(dest, { recursive: true });
const entry = '/tmp/tivi-tv-entry.ts';
await writeFile(entry, `import React from '${root}/node_modules/react';
import {createRoot} from '${root}/node_modules/react-dom/client';
import Root from '${root}/src/tivi/Root';
createRoot(document.getElementById('root')!).render(React.createElement(Root));`);
const result = await Bun.build({entrypoints:[entry], outdir:dest, target:'browser', minify:true, naming:'app.js', define:{'process.env.NODE_ENV':JSON.stringify('production')}});
if (!result.success) throw new Error(result.logs.map(String).join('\n'));
const css = await compile(await readFile(path.join(root,'src/styles.css'),'utf8'), {base:path.join(root,'src'), onDependency:()=>{}});
const scanner = new Scanner({sources:[{base:root,pattern:'src/**/*.{ts,tsx}',negated:false}]});
await writeFile(path.join(dest,'app.css'), optimize(css.build(scanner.scan()), {minify:true}).code);
await writeFile(path.join(dest,'remote.js'), `window.tiviRemote=(key,down,repeat)=>{
 const active=document.activeElement;
 if(active && /INPUT|TEXTAREA/.test(active.tagName) && key==='Enter' && down){ active.focus(); return; }
 const event=new KeyboardEvent(down?'keydown':'keyup',{key,code:key,bubbles:true,cancelable:true,repeat});
 const allowed=(active||document.body).dispatchEvent(event);
 if(allowed && down && !repeat && key==='Enter' && active){
   if(active.tagName==='BUTTON') active.click();
   else if(active.tagName==='INPUT' || active.tagName==='TEXTAREA'){ active.blur(); }
 }
};`);
await writeFile(path.join(dest,'index.html'), `<!doctype html><html lang="de"><head><meta charset="utf-8"><meta name="viewport" content="width=1280,initial-scale=1"><title>TiVi TV Preview</title><link rel="stylesheet" href="/app.css"></head><body><div id="root"></div><script src="/remote.js"></script><script src="/app.js"></script></body></html>`);
console.log('TV UI bundled to',dest);
