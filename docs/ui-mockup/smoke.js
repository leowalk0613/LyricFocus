const fs = require('fs');
const src = fs.readFileSync('docs/ui-mockup/app.js', 'utf8');

const stub = `
const mkEl = () => ({
  innerHTML: '', textContent: '', scrollTop: 0, dataset: {}, style: {}, value: '',
  classList: { add(){}, remove(){}, toggle(){}, contains(){ return false; } },
  appendChild(){}, insertAdjacentHTML(){}, replaceWith(){}, remove(){},
  addEventListener(){}, querySelector(){ return mkEl(); }, querySelectorAll(){ return []; },
  getBoundingClientRect(){ return { left: 0, width: 100 }; }
});
globalThis.document = {
  querySelector: () => mkEl(), querySelectorAll: () => [], addEventListener(){},
  documentElement: { dataset: {} }, createElement: () => mkEl()
};
globalThis.matchMedia = () => ({ matches: false, addEventListener(){} });
globalThis.window = { addEventListener(){}, removeEventListener(){} };
globalThis.requestAnimationFrame = f => f();
globalThis.setTimeout = (f) => 0;
`;

const tests = `
const pages = { welcome: welcomePage, home: homePage, style: stylePage, lock: lockPage, multi: multiLinePage, aod: aodPage,
  sources: sourcesPage, whitelist: whitelistPage, perms: permsPage, about: aboutPage };
const bad = [];
for (const [k, fn] of Object.entries(pages)) {
  let h;
  try { h = fn(); } catch (e) { bad.push(k + ':THROW ' + e.message); continue; }
  if (typeof h !== 'string' || !h.length) bad.push(k + ':empty');
  if (h.includes('undefined')) bad.push(k + ':undefined');
  if (h.includes('NaN')) bad.push(k + ':NaN');
  console.log(k.padEnd(10), h.length);
}
// 三个引导步骤
for (let i = 0; i < 3; i++) { S.wStep = i; try { welcomePage(); } catch (e) { bad.push('welcome step' + i + ':' + e.message); } }
// 四种播放方式 × 全部页面
for (const m of ['off', 'focus', 'aod', 'external']) {
  setMode(m);
  for (const key of ['homePage', 'stylePage', 'lockPage', 'multiLinePage', 'aodPage']) {
    try { const h = eval(key)(); if (h.includes('undefined') || h.includes('NaN')) bad.push(m + '/' + key); }
    catch (e) { bad.push(m + '/' + key + ':THROW ' + e.message); }
  }
}
// 颜色组合
for (const ta of [false, true]) for (const bg of ['default', 'black', 'white', 'custom', 'album']) {
  S.textFromAlbum = ta; S.bgType = bg;
  try { lockPage(); } catch (e) { bad.push('color/' + ta + '/' + bg + ':' + e.message); }
}
// 每个歌词源
for (const [k] of SRC_ITEMS) { S.lyricSource = k; try { sourcesPage(); } catch (e) { bad.push('src/' + k + ':' + e.message); } }
console.log(bad.length ? 'PROBLEMS: ' + bad.join(', ') : 'ALL CLEAN');
`;

new Function(stub + src + tests)();
