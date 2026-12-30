/* Code-level checks for the self-contained simulated web dashboard. */
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');
const assert = require('node:assert/strict');
const html = fs.readFileSync(path.join(__dirname, '../docs/index.html'), 'utf8');
const js = html.match(/<script>([\s\S]*?)<\/script>/)[1];
function element(text = '', attr = {}) {
  return {textContent: text, attributes: {...attr}, dataset: {}, style: {}, hidden: false,
    handlers: {}, classList: {toggle() {}},
    addEventListener(k, f) { this.handlers[k] = f; },
    setAttribute(k, v) { this.attributes[k] = v; },
    getAttribute(k) { return this.attributes[k]; },
    querySelectorAll() { return this.children || []; },
    click() { this.handlers.click?.(); }};
}
const ids = Object.fromEntries([...html.matchAll(/id="([^"]+)"/g)].map(x => [x[1], element()]));
ids.adaptive.setAttribute('aria-pressed', 'true');
ids['mode-label'].textContent = 'Balanced →';
ids['nav-action'].textContent = 'End navigation demo';
const names = ['ride', 'data', 'tools', 'navigation', 'settings'];
const tabs = names.map(t => Object.assign(element(), {dataset: {tab: t}}));
const labels = Array.from({length: 7}, () => element());
labels[6] = ids.max;
const groups = ['themes', 'modes'].map(t => {
  ids[t].children = Array.from({length: 3}, () => element());
  return ids[t];
});
const document = {
  querySelector(s) { return ids[s.slice(1)]; },
  querySelectorAll(s) {
    return s === '[data-tab]' ? tabs : s === '.segmented' ? groups : s === '.dial svg text' ? labels : [];
  },
};
const timers = [];
const context = vm.createContext({document, Intl, Date, Math, String,
  setInterval(fn, ms) { timers.push({fn, ms}); }, alert() {}});
vm.runInContext(js, context);
function range(expected) {
  assert.equal(Number(ids.max.textContent), expected);
  assert.equal(Number(ids['land-max'].textContent), expected);
}
range(50);
ids.adaptive.click(); range(120);
ids.adaptive.click(); range(50);
for (const tab of tabs) {
  tab.click();
  for (const name of names) assert.equal(ids[name].hidden, name !== tab.dataset.tab);
}
ids['gps-mode'].click(); assert.match(ids['mode-label'].textContent, /High accuracy/);
ids['nav-action'].click(); assert.equal(ids['nav-action'].textContent, 'Start navigation demo');
ids.play.click(); assert.equal(ids.play.getAttribute('aria-label'), 'Pause');
ids['ride-action'].click();
for (let i = 0; i < 12; i++) timers.find(t => t.ms === 1000).fn();
assert.ok(Number.parseFloat(ids.distance.textContent) > 0);
assert.ok(Number(ids.speed.textContent) > 0);
assert.equal(Number(ids['land-speed'].textContent), Number(ids.speed.textContent));
vm.runInContext('speed=50;elapsed=20;updateAdaptiveRange();elapsed=35;updateAdaptiveRange();render()', context);
range(70);
vm.runInContext('speed=30;elapsed=40;updateAdaptiveRange();elapsed=45;updateAdaptiveRange();render()', context);
range(50);
assert(!html.includes('Earbud modes'));
assert(!html.includes('Turn-by-turn navigation is coming soon'));
assert(html.includes('/blob/Harish-React-Native/PRIVACY.md'));
assert(html.includes('/blob/Harish-React-Native/TERMS.md'));
assert(html.includes('class="landscape-dial"'));
assert(html.includes('class="tool-grid"'));
assert(html.includes('Testing preview, not a stable release.'));
assert(html.includes('/releases/tag/v0.9.1'));
assert(html.includes('https://ride-assistant-website.vercel.app/'));
assert(html.includes('https://t.me/rideassistantapp'));
for (const name of ['ride-landscape','tools-landscape','navigation-landscape','navigation-portrait','landscape-settings']) {
  assert(html.includes('preview/'+name+'.png'));
  assert(fs.existsSync(path.join(__dirname,'../docs/preview/',name+'.png')));
}
assert.equal(ids['land-trip'].textContent,ids.distance.textContent);
assert.equal(ids['land-top'].textContent,ids.top.textContent);
console.log('Web preview behavior passed: tabs, ride, both gauges, media, navigation, GPS mode and legal URLs.');
