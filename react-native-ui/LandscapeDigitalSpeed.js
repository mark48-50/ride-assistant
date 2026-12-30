import React, {useEffect, useRef, useState} from 'react';
import {AccessibilityInfo, View} from 'react-native';
import Svg, {Path, Text} from 'react-native-svg';
import palette from './colors.json';

// The dashboard screen is black in both themes, like a bike's display, so it uses the dark colours.
const c = palette.dark;
const IDLE = '#cfd8da';
const IDLE_RED = '#6e1f1a';
const IDLE_ORANGE = '#7a4a1e';
const STRIPE_OFF = '#3d1215';
const STRIPE = '#e0262f';

// The band wraps the casing: up the left side, over the top and down the right.
const KNOTS = [[420, 462], [370, 430], [350, 360], [352, 280], [378, 220], [440, 188], [560, 178], [678, 176],
  [796, 178], [916, 188], [978, 220], [1004, 280], [1006, 360], [986, 430], [936, 462]];
const SEGMENTS = 36, GAP = 6, SLANT = 7;

// A smooth (Catmull-Rom) centre line through the knots, with the distance along it at each point.
const LINE = [];
for (let i = 0; i < KNOTS.length - 1; i++) {
  const p = KNOTS[Math.max(0, i - 1)], a = KNOTS[i], b = KNOTS[i + 1], n = KNOTS[Math.min(KNOTS.length - 1, i + 2)];
  for (let k = 0; k < 20; k++) {
    const u = k / 20;
    const axis = j => 0.5 * (2 * a[j] + (b[j] - p[j]) * u + (2 * p[j] - 5 * a[j] + 4 * b[j] - n[j]) * u * u
      + (3 * a[j] - p[j] - 3 * b[j] + n[j]) * u * u * u);
    LINE.push([axis(0), axis(1)]);
  }
}
LINE.push(KNOTS[KNOTS.length - 1]);
const ALONG = [0];
for (let i = 1; i < LINE.length; i++) {
  ALONG.push(ALONG[i - 1] + Math.hypot(LINE[i][0] - LINE[i - 1][0], LINE[i][1] - LINE[i - 1][1]));
}
const LENGTH = ALONG[ALONG.length - 1];
const thickness = s => 18 + 22 * s / LENGTH;

// The point `s` along the band, pushed `d` outwards from its centre line.
function at(s, d) {
  const at_ = Math.max(0, Math.min(LENGTH, s));
  let i = 1;
  while (i < LINE.length - 1 && ALONG[i] < at_) i++;
  const a = LINE[i - 1], b = LINE[i];
  const u = (at_ - ALONG[i - 1]) / (ALONG[i] - ALONG[i - 1] || 1);
  const dx = b[0] - a[0], dy = b[1] - a[1], size = Math.hypot(dx, dy) || 1;
  return [a[0] + dx * u + dy / size * d, a[1] + dy * u - dx / size * d];
}

const BLOCKS = Array.from({length: SEGMENTS}, (_, i) => {
  const from = i * LENGTH / SEGMENTS + GAP / 2;
  const to = (i + 1) * LENGTH / SEGMENTS - GAP / 2;
  const steps = [0, 1, 2, 3, 4].map(k => from + (to - from) * k / 4);
  const points = steps.map(s => at(s, -thickness(s) / 2))
    .concat(steps.reverse().map(s => at(s + SLANT, thickness(s) / 2)));
  return `M${points.map(p => p.map(n => n.toFixed(1)).join(',')).join('L')}Z`;
});

// Three dashes each side of the number, listed top first. They stay in place. In the orange zone
// only the short bottom one blinks; in the red zone they light in increasing order.
const STRIPES = [[430, 330, 100], [418, 354, 78], [406, 378, 56]].flatMap(([x, y, w], row) => [
  {level: 3 - row, d: `M${x + 10} ${y}H${x + w + 10}L${x + w} ${y + 9}H${x}Z`},
  {level: 3 - row, d: `M${1346 - x} ${y}H${1346 - x - w}L${1356 - x - w} ${y + 9}H${1356 - x}Z`},
]);

// One frame loop for the whole dial, started once. It reads the latest speed from a ref, so a
// new reading never starts a second loop that could keep drawing an old speed.
function useDial(value, orange, danger, range) {
  const [reduce, setReduce] = useState(true);
  const [frame, setFrame] = useState({shown: value, step: 0});
  const target = useRef({value, orange, danger, range});
  target.current = {value, orange, danger, range};
  useEffect(() => {
    let alive = true;
    AccessibilityInfo.isReduceMotionEnabled().then(on => { if (alive) setReduce(on); });
    const listener = AccessibilityInfo.addEventListener('reduceMotionChanged', setReduce);
    return () => { alive = false; listener.remove(); };
  }, []);
  useEffect(() => {
    if (reduce) return undefined;
    let alive = true, id, last = 0, shown = target.current.value, phase = 0, drawn = '';
    const tick = now => {
      if (!alive) return;
      id = requestAnimationFrame(tick);
      if (last && now - last < 32) return;
      const dt = last ? Math.min(now - last, 64) : 32;
      last = now;
      const {value: goal, orange: warm, danger: hot, range: top} = target.current;
      // Zero, including a lost signal, is shown at once. Other readings ease in quickly.
      shown = goal === 0 ? 0 : shown + (goal - shown) * (1 - Math.exp(-dt / 90));
      if (Math.abs(goal - shown) < 0.5) shown = goal;
      // Blinks once a second in the orange zone and at the start of the red zone, rising to
      // three a second at the top of the dial. Three is the safe limit for flashing lights.
      const rate = shown < hot ? 1 : 1 + 2 * Math.min(1, (shown - hot) / Math.max(1, top - hot));
      phase = shown < warm ? 0 : (phase + dt / 1000 * rate) % 1;
      const step = shown < warm ? 0 : Math.floor(phase * 4);
      const next = `${shown.toFixed(1)}:${step}`;
      if (next !== drawn) {
        drawn = next;
        setFrame({shown, step});
      }
    };
    id = requestAnimationFrame(tick);
    return () => { alive = false; cancelAnimationFrame(id); };
  }, [reduce]);
  return reduce ? {shown: value, step: 3, reduce} : {...frame, reduce};
}

export default function LandscapeDigitalSpeed({speed, range = 50, orange = 25, danger = 40, adaptive, status = '', gps = ''}) {
  // A lost or missing fix must not leave the last speed on screen.
  const stale = status === 'GPS signal lost' || status === 'Waiting for GPS';
  const value = stale ? 0 : Math.max(0, Math.min(999, Math.round(Number(speed) || 0)));
  const {shown, step: tick, reduce: reduceMotion} = useDial(value, orange, danger, range);
  // Orange zone: only the bottom dash blinks. Red zone: dashes and red blocks blink in red,
  // in increasing order. With reduced motion (tick 3) everything due is simply on.
  const hot = shown >= danger;
  const dashes = shown < orange ? 0 : hot ? tick : tick < 2 || tick === 3 && reduceMotion ? 1 : 0;
  const redBlocks = Array.from({length: SEGMENTS}, (_, i) => i)
    .filter(i => (i + 0.5) * range / SEGMENTS >= danger && (i + 0.5) * range / SEGMENTS <= shown);
  const digits = stale ? '––' : String(Math.round(shown));
  const step = range / SEGMENTS;
  const marks = [0, range === 50 ? 10 : range === 70 ? 20 : 40, orange, danger, range]
    .filter((mark, i, all) => all.indexOf(mark) === i);
  const signal = gps || status;

  return <View style={{width: '100%', height: '100%'}} accessible
    accessibilityLabel={stale ? status : `Speed ${value} kilometres per hour, dial range 0 to ${range}`}>
    <Svg width="100%" height="100%" viewBox="308 143 741 354">
      <Path d="M322 238C340 190 372 166 430 152C530 142 826 142 926 152C984 166 1016 190 1036 238C1046 300 1040 400 1018 452C1004 480 972 490 930 493H428C386 490 354 480 340 452C316 400 312 300 322 238Z"
        fill="#000000" stroke={hot ? '#f46049' : '#77858a'} strokeWidth={4} />
      {BLOCKS.map((d, i) => {
        const middle = (i + 0.5) * step;
        const red = middle >= danger;
        const lit = middle <= shown;
        // Red blocks brighten a third at a time, lowest first.
        const place = redBlocks.indexOf(i);
        const flash = hot && place >= 0 && Math.floor(place * 3 / redBlocks.length) < tick;
        return <Path key={i} d={d}
          fill={lit ? (red ? (flash ? '#ff2a1a' : IDLE_RED) : middle >= orange ? c.warn : c.mint)
            : red ? IDLE_RED : middle >= orange ? IDLE_ORANGE : IDLE} />;
      })}
      {marks.map(mark => {
        const s = Math.max(8, Math.min(LENGTH - 8, LENGTH * mark / range));
        const [x, y] = at(s, -thickness(s) / 2 - 20);
        return <Text key={mark} x={x} y={y + 6} fontSize={19} fontWeight="bold" fontStyle="italic" textAnchor="middle"
          fill={mark >= danger ? c.dialDanger : mark >= orange ? c.warn : '#ffffff'}>{mark}</Text>;
      })}
      {STRIPES.map(({level, d}) => <Path key={d} d={d}
        fill={level <= dashes ? STRIPE : STRIPE_OFF} />)}
      <Text x={672} y={404} fontSize={digits.length > 2 ? 136 : 168} fontWeight="bold" fontStyle="italic"
        textAnchor="middle" fill={shown >= danger ? '#ffe1dc' : '#ffffff'} stroke={shown >= danger ? '#ffe1dc' : '#ffffff'} strokeWidth={6}>{digits}</Text>
      <Text x={678} y={444} fontSize={26} fontWeight="bold" fontStyle="italic" letterSpacing={6}
        textAnchor="middle" fill={c.mint}>KM/H</Text>
      <Text x={678} y={480} fontSize={17} fontWeight="bold" textAnchor="middle" fill="#aebdc4">
        {`0–${range}${adaptive ? ' · Adaptive' : ''}  ·  ${signal ? `GPS · ${signal}` : 'GPS'}`}
      </Text>
    </Svg>
  </View>;
}
