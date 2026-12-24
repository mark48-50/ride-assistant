import fs from 'node:fs';
import path from 'node:path';

// Base JSON is converted from the bundled, ISC licensed Lucide SVGs using
// svg2lottie.py. Motion is applied to the SVG's separate paths, not the icon as a whole.
const base = path.resolve('app/build/lucide-static-lottie');
const output = path.resolve('app/src/main/assets/useanimations');
const frozen = value => ({a: 0, k: value});
const ease = {x: [0.4], y: [0]};
const out = {x: [0.2], y: [1]};
const change = (values, times = [0, 15, 30, 45, 60]) => ({a: 1, k: values.map((v, i) =>
  i === values.length - 1 ? {t: times[i], s: v} : {t: times[i], s: v, o: out, i: ease})});
const layer = (art, number) => art.layers.find(x => x.nm.endsWith(` ${number}`));
const pos = (art, number, x, y) => {
  const l = layer(art, number);
  l.ks.p = change([[x, y, 0], [x + 0.75, y, 0], [x, y, 0], [x - 0.75, y, 0], [x, y, 0]]);
};
function rotate(art, number, angles, pivot) {
  const l = layer(art, number);
  if (!l) throw Error(`${art.nm}: missing layer ${number}`);
  if (pivot) { l.ks.a = frozen([...pivot, 0]); l.ks.p = frozen([...pivot, 0]); }
  l.ks.r = change(angles.map(v => [v]));
}
function pulseOpacity(art, number, values = [100, 55, 100, 55, 100]) {
  layer(art, number).ks.o = change(values.map(v => [v]));
}
function bar(art, number, bottom, values) {
  const l = layer(art, number);
  const x = l.ks.p.k[0];
  l.ks.a = frozen([x, bottom, 0]);
  l.ks.p = frozen([x, bottom, 0]);
  l.ks.s = change(values.map(v => [100, v, 100]));
}
function move(art, number, dx, dy = 0) {
  const l = layer(art, number);
  const [x, y] = l.ks.p.k;
  l.ks.p = change([[x, y, 0], [x + dx, y + dy, 0], [x, y, 0], [x + dx, y + dy, 0], [x, y, 0]]);
}
function spin(art) {
  const ind = Math.max(...art.layers.map(l => l.ind)) + 1;
  for (const l of art.layers) l.parent = ind;
  art.layers.push({ddd: 0, ind, ty: 3, nm: 'gear axle', sr: 1, ip: 0, op: 60, st: 0, bm: 0,
    ks: {o: frozen(100), r: change([[0], [90], [180], [270], [360]]),
      p: frozen([12, 12, 0]), a: frozen([12, 12, 0]), s: frozen([100, 100, 100])}});
}

const icons = {
  'speedometer-loop': ['gauge', a => rotate(a, 1, [-55, -18, 12, -24, -55], [12, 14])],
  'fuel-loop': ['fuel', a => {move(a, 1, 0, -0.65); pulseOpacity(a, 4, [55, 100, 55, 100, 55]);}],
  'clock-loop': ['clock-3', a => rotate(a, 2, [0, 90, 180, 270, 360], [12, 12])],
  'timer-loop': ['timer', a => rotate(a, 2, [0, 90, 180, 270, 360], [12, 14])],
  'arrow-left-loop': ['arrow-left', a => {for (const l of a.layers) move(a, Number(l.nm.match(/\d+$/)[0]), -1.4);}],
  'target-loop': ['map-pin', a => {pulseOpacity(a, 2); move(a, 2, 0, -0.4);}],
  'circle-loop': ['circle-dot', a => pulseOpacity(a, 1, [75, 100, 75, 100, 75])],
  'map-loop': ['map', a => {
    const paper = layer(a, 1);
    paper.ks.a = frozen([12,12,0]); paper.ks.p = frozen([12,12,0]);
    paper.ks.s = change([[100,100,100],[91,100,100],[100,100,100],
      [91,100,100],[100,100,100]]);
    move(a, 2, 1.1); move(a, 3, -1.1);
  }],
  'play-loop': ['play', a => pulseOpacity(a, 1, [75, 100, 75, 100, 75])],
  'pause-loop': ['pause', a => {move(a, 1, -0.5); move(a, 2, 0.5);}],
  'skip-back-loop': ['skip-back', a => {for (const l of a.layers) move(a, Number(l.nm.match(/\d+$/)[0]), -1.25);}],
  'skip-forward-loop': ['skip-forward', a => {for (const l of a.layers) move(a, Number(l.nm.match(/\d+$/)[0]), 1.25);}],
  'converter-loop': ['arrow-left-right', a => {move(a, 1, 1.15);move(a, 2, 1.15);move(a, 3, -1.15);move(a, 4, -1.15);}],
  'planner-loop': ['route', a => {move(a, 2, 0, -1.0);move(a, 3, 0, 1.0);pulseOpacity(a, 1, [65, 100, 65, 100, 65]);}],
  'average-loop': ['chart-no-axes-column-increasing', a => {bar(a, 1, 21, [100, 70, 100, 82, 100]);bar(a, 2, 21, [80, 100, 75, 100, 80]);bar(a, 3, 21, [100, 78, 100, 72, 100]);}],
  'gforce-loop': ['crosshair', a => {
    const dotArt = JSON.parse(fs.readFileSync(path.join(base, 'circle-dot.json'), 'utf8'));
    const dot = structuredClone(layer(dotArt, 1));
    dot.ind = Math.max(...a.layers.map(l => l.ind)) + 1;
    dot.nm = 'official center dot';
    a.layers.unshift(dot);
    dot.ks.p = change([[12,12,0],[13.1,11.2,0],[12,12,0],[10.9,12.8,0],[12,12,0]]);
  }],
  'tools-loop': ['layout-grid', a => {for (let n=1;n<=4;n++)
    layer(a,n).ks.o = change([65,1,2,3,4,0].map(index => [index===n ? 100 : 65]),
      [0,12,24,36,48,60]);}],
  'check-loop': ['check', a => pulseOpacity(a, 1)],
  'headphones-loop': ['headphones', a => {move(a, 1, 0, -0.5);}],
  'gear-loop': ['settings', spin],
  'bar-chart-2-loop': ['chart-no-axes-column', a => {bar(a,1,21,[100,75,100,65,100]);bar(a,2,21,[70,100,65,100,70]);bar(a,3,21,[100,70,100,80,100]);}],
  'visibility-v3-loop': ['eye', a => move(a, 1, 1.0)],
};

for (const [name, [source, animate]] of Object.entries(icons)) {
  const file = path.join(base, `${source}.json`);
  if (!fs.existsSync(file)) throw Error(`Convert ${source}.svg first: ${file}`);
  const art = JSON.parse(fs.readFileSync(file, 'utf8'));
  art.nm = `Lucide ${source}: ${name}`;
  art.ip = 0; art.op = 60; art.fr = 30;
  for (const l of art.layers) {l.ip=0;l.op=60;l.st=0;}
  animate(art);
  fs.writeFileSync(path.join(output, `${name}.json`), JSON.stringify(art));
}
console.log(`Generated ${Object.keys(icons).length} Lucide motion assets.`);
