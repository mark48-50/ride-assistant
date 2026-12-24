import React, {useEffect, useRef, useState} from 'react';
import {AccessibilityInfo, Animated, AppState, Dimensions, Modal, NativeModules, Pressable, ScrollView, Text, TextInput, View} from 'react-native';
import {themed, useColors} from './theme';
import Spotlight, {createBox, placeBox} from './Spotlight';

const api = NativeModules.RideControls;
const steps = [
  ['slider', 'Slide to start a ride', 'Drag right to start tracking speed and distance. Drag left to end the ride.'],
  ['dial', 'Read the speed dial', 'The dial shows speed. Adaptive expands its range as you ride faster; the switch at the top right keeps a fixed range.'],
  ['fuel', 'Watch your petrol', 'See litres left, remaining range and the tank bar. It warns you when a refill is due.'],
  ['fuel', 'Log a refill', 'Choose Amount or Litres. Select Filled to the top when the tank is full; two measured fills can teach mileage.'],
  ['music', 'Music controls', 'See the current song, choose a player, and use previous, play or pause and next.'],
  ['earbuds', 'Control your earbuds', 'With compatible earbuds connected, choose ANC, Normal or Transparency, or turn on Auto.'],
  ['tabs', 'Your rides and settings', 'Ride Data shows saved rides and their routes. Settings holds the bike and display choices.'],
];

// The Kotlin build's timings: scroll and box leave together, and the box settles on a gentle spring.
const SCROLL_MS = 400;
const lerp = (a, b, p) => ({x: a.x + (b.x - a.x) * p, y: a.y + (b.y - a.y) * p,
  width: a.width + (b.width - a.width) * p, height: a.height + (b.height - a.height) * p});
const measure = view => new Promise(resolve => {
  if (!view) { resolve(null); return; }
  view.measureInWindow((x, y, width, height) => resolve({x, y, width, height}));
});

function Tutorial({refs, onDone, onDemo}) {
  const c = useColors();
  const styles = use_styles();
  const [index, setIndex] = useState(0);
  const [move, setMove] = useState(null);
  const [reduce, setReduce] = useState(null);
  const [cutout, setCutout] = useState(null);
  const [size, setSize] = useState(Dimensions.get('window'));
  const [cardHeight, setCardHeight] = useState(0);
  const words = useRef(new Animated.Value(1)).current;
  const current = useRef(null);
  const box = useRef(null);
  if (!box.current) box.current = createBox();
  useEffect(() => {
    api.tutorialMode(true);
    AccessibilityInfo.isReduceMotionEnabled().then(setReduce, () => setReduce(false));
    api.tutorialCutout().then(setCutout, () => setCutout(0));
    const sub = AccessibilityInfo.addEventListener('reduceMotionChanged', setReduce);
    return () => { sub.remove(); api.tutorialMode(false); };
  }, []);
  const spot = steps[index][0];
  // The card sits at the bottom, except on the step that points at the tab bar.
  const cardTop = spot === 'tabs';
  const ready = reduce !== null && cutout !== null && cardHeight > 0;
  useEffect(() => {
    if (!ready) return undefined;
    let live = true;
    const aim = async () => {
      // Stop any scroll still running so the part is measured where it is.
      await api.tutorialScroll(0, 0);
      let goal;
      if (spot === 'tabs') {
        await api.tutorialScroll(-100000, reduce ? 0 : SCROLL_MS);
        goal = {x: 2, y: size.height - 82, width: size.width - 4, height: 75};
      } else {
        const found = await measure(refs.current[spot]);
        if (!live || !found) return;
        const pad = 6;
        const top = found.y + cutout - pad, bottom = found.y + cutout + found.height + pad;
        const margin = 20 + cutout, limit = size.height - 26 - cardHeight - 14;
        const delta = bottom > limit ? Math.min(bottom - limit, top - margin) : top < margin ? top - margin : 0;
        const applied = await api.tutorialScroll(Math.abs(delta) < 4 ? 0 : delta, reduce ? 0 : SCROLL_MS);
        const x = Math.max(2, found.x - pad);
        const y = Math.max(2, top - applied);
        goal = {x, y, width: Math.min(size.width - 2 - x, found.width + pad * 2),
          height: Math.min(size.height - 2 - y, bottom - top)};
      }
      if (!live) return;
      // Leave from wherever the box is now, so Next or Back pressed mid-move only re-aims it.
      const previous = current.current;
      let from = goal;
      if (previous) {
        // The native driver reports where it stopped a moment later.
        const reached = await new Promise(resolve => box.current.t.stopAnimation(resolve));
        if (!live) return;
        from = lerp(previous.from, previous.to, reached);
      } else if (!reduce) {
        // The first box closes in on its part from slightly larger.
        from = {x: goal.x - 18, y: goal.y - 18, width: goal.width + 36, height: goal.height + 36};
      }
      const next = {from, to: goal};
      placeBox(box.current, from, goal, reduce ? 1 : 0);
      current.current = next;
      setMove(next);
    };
    // One frame for the extra scroll room and the new step to be laid out.
    const timer = setTimeout(aim, 60);
    return () => { live = false; clearTimeout(timer); };
  }, [index, ready, size.width, size.height, cardHeight]);
  useEffect(() => {
    if (!move || reduce) return;
    Animated.spring(box.current.t, {toValue: 1, stiffness: 190, damping: 22, mass: 1, useNativeDriver: true}).start();
  }, [move]);
  const step = next => {
    words.setValue(reduce ? 1 : 0);
    setIndex(next);
    Animated.timing(words, {toValue: 1, duration: reduce ? 0 : 140, useNativeDriver: true}).start();
  };
  useEffect(() => {
    onDemo(null);
    if (reduce !== false) return undefined;
    const timers = [];
    const sequence = index === 0 ? [[800, {riding: true}], [2300, null]]
      : index === 1 ? [[350, {speed: 24}], [900, {speed: 42}], [1450, {speed: 56}],
        [2000, {speed: 30}], [2550, {speed: 0}], [3100, null]]
      : index === 4 ? [[0, {music: true}]]
      : index === 5 ? [[800, {mode: 2}], [1700, {mode: 8}], [2600, {mode: 1}], [3100, null]] : [];
    sequence.forEach(([delay, state]) => timers.push(setTimeout(() => onDemo(state), delay)));
    const background = AppState.addEventListener('change', state => { if (state !== 'active') onDemo(null); });
    return () => { timers.forEach(clearTimeout); background.remove(); onDemo(null); };
  }, [index, reduce]);
  return <Modal visible transparent statusBarTranslucent animationType="fade" onRequestClose={() => index ? step(index - 1) : onDone()}>
    <View style={styles.tutorial} onLayout={event => {
      const {width, height} = event.nativeEvent.layout;
      setSize(old => old.width === width && old.height === height ? old : {width, height});
    }}>
      {move ? <Spotlight box={box.current} size={size} scrim={c.scrimStrong} rim={c.mint} />
        : <View style={styles.scrim} />}
      <View style={[styles.card, cardTop ? styles.cardTop : styles.cardBottom]}
        onLayout={event => { const next = Math.round(event.nativeEvent.layout.height);
          setCardHeight(next); }}>
        <View style={styles.row}><Text style={styles.muted}>Step {index + 1} of {steps.length}</Text>
          <Pressable accessibilityRole="button" onPress={onDone} style={styles.small}><Text style={styles.mint}>Skip</Text></Pressable></View>
        <Animated.View style={{opacity: words, gap: 8}}>
          <Text accessibilityRole="header" style={styles.heading}>{steps[index][1]}</Text>
          <Text style={styles.body}>{steps[index][2]}</Text>
        </Animated.View>
        <View style={styles.dots}>{steps.map((_, i) => <View key={i} style={[styles.dot, i === index && styles.activeDot]} />)}</View>
        <View style={styles.row}><Pressable accessibilityRole="button" disabled={index === 0} onPress={() => step(index - 1)} style={[styles.button, index === 0 && styles.disabled]}><Text style={styles.body}>Back</Text></Pressable>
          <Pressable accessibilityRole="button" onPress={() => index === steps.length - 1 ? onDone() : step(index + 1)} style={[styles.button, styles.primary]}><Text style={styles.primaryText}>{index === steps.length - 1 ? 'Get started' : 'Next'}</Text></Pressable></View>
      </View>
    </View>
  </Modal>;
}

function BikeQuestions({onDone}) {
  const c = useColors();
  const mint = c.mint;
  const styles = use_styles();
  const [capacity, setCapacity] = useState('');
  const [level, setLevel] = useState('');
  const [mileage, setMileage] = useState('');
  const [knows, setKnows] = useState(true);
  const [error, setError] = useState('');
  const save = async () => {
    const tank = Number(capacity), fuel = level ? Number(level) : -1, economy = Number(mileage);
    if (!(tank > 0) || level && !(fuel >= 0 && fuel <= tank) || knows && !(economy > 0 && economy <= 300)) {
      setError('Check tank size, fuel level and mileage, or choose Not sure.'); return;
    }
    try {
      const state = await api.getFuelSettings();
      await api.saveFuelSettings({capacity: tank, level: fuel, economy: knows ? economy : state.economy,
        fast: knows ? Math.round(economy * 55 / 62.5 * 10) / 10 : state.fast,
        price: state.price, reminder: state.reminder, learn: !knows});
      onDone();
    } catch (cause) { setError(cause.message || 'Could not save bike details.'); }
  };
  const field = (label, value, setter) => <View style={styles.field}><Text style={styles.muted}>{label}</Text><TextInput value={value} onChangeText={setter} keyboardType="decimal-pad" placeholder="Optional" placeholderTextColor={c.hintField} style={styles.input} accessibilityLabel={label} /></View>;
  return <Modal visible transparent animationType="slide" onRequestClose={onDone}>
    <View style={styles.questionOverlay}><ScrollView keyboardShouldPersistTaps="handled" contentContainerStyle={styles.questions}>
      <Text style={styles.heading}>Set up your bike</Text>
      <Text style={styles.body}>A few details make the tank bar and range useful from your first ride.</Text>
      {field('1. How much petrol does the tank hold? (L)', capacity, setCapacity)}
      {field('2. How much petrol is in the tank now? (L)', level, setLevel)}
      <Pressable accessibilityRole="button" onPress={() => capacity && setLevel(capacity)} style={styles.button}><Text style={styles.mint}>The tank is full right now</Text></Pressable>
      <Text style={styles.muted}>3. What mileage does your bike give?</Text>
      <View style={styles.row}><Pressable accessibilityRole="radio" accessibilityState={{selected: knows}} onPress={() => setKnows(true)} style={[styles.button, knows && styles.primary]}><Text style={knows ? styles.primaryText : styles.body}>I know it</Text></Pressable>
        <Pressable accessibilityRole="radio" accessibilityState={{selected: !knows}} onPress={() => setKnows(false)} style={[styles.button, !knows && styles.primary]}><Text style={!knows ? styles.primaryText : styles.body}>Not sure</Text></Pressable></View>
      {knows ? field('Mileage (km/L)', mileage, setMileage) : <Text style={styles.body}>Two fills to the top can teach Ride Assistant your mileage.</Text>}
      {!!error && <Text style={styles.error}>{error}</Text>}
      <Pressable accessibilityRole="button" onPress={save} style={[styles.button, styles.primary]}><Text style={styles.primaryText}>Save and continue</Text></Pressable>
      <Pressable accessibilityRole="button" onPress={onDone} style={styles.button}><Text style={styles.body}>Skip for now</Text></Pressable>
    </ScrollView></View>
  </Modal>;
}

export default function Onboarding({refs, onDemo}) {
  const [stage, setStage] = useState(null);
  useEffect(() => {
    let active = true;
    const check = async () => {
      try {
        const state = await api.onboardingState();
        if (!active || state.setupShowing) return;
        if (!state.tutorialSeen) setStage('tutorial');
        else if (!state.bikeSeen) setStage('bike');
      } catch (_) {}
    };
    check();
    const timer = setInterval(check, 2000);
    return () => { active = false; clearInterval(timer); };
  }, []);
  const endTutorial = async () => {
    await api.markOnboarding('tutorial_seen');
    const state = await api.onboardingState();
    setStage(state.bikeSeen ? null : 'bike');
  };
  const endBike = async () => { await api.markOnboarding('bike_seen'); setStage(null); };
  return stage === 'tutorial' ? <Tutorial refs={refs} onDone={endTutorial} onDemo={onDemo} />
    : stage === 'bike' ? <BikeQuestions onDone={endBike} /> : null;
}

const use_styles = themed(c => ({
  tutorial: {flex: 1}, scrim: {position: 'absolute', top: 0, bottom: 0, left: 0, right: 0, backgroundColor: c.scrimStrong},
  card: {position: 'absolute', left: 12, right: 12, backgroundColor: c.panel, borderWidth: 1, borderColor: c.mint, borderRadius: 18, padding: 16, gap: 8},
  cardTop: {top: 46}, cardBottom: {bottom: 26}, row: {flexDirection: 'row', gap: 12, alignItems: 'center', justifyContent: 'space-between'},
  muted: {color: c.mutedTutorial, fontSize: 13}, mint: {color: c.mint, fontSize: 14, fontWeight: '700'}, small: {minWidth: 48, minHeight: 48, alignItems: 'center', justifyContent: 'center'},
  heading: {color: c.inkBlue, fontSize: 22, fontWeight: '700'}, body: {color: c.inkBlue, fontSize: 15, lineHeight: 21},
  dots: {flexDirection: 'row', justifyContent: 'center', gap: 8, marginVertical: 4}, dot: {height: 8, width: 8, borderRadius: 4, backgroundColor: c.dotOff}, activeDot: {backgroundColor: c.mint, width: 10, height: 10},
  button: {flex: 1, minHeight: 48, borderRadius: 12, borderWidth: 1, borderColor: c.lineField, justifyContent: 'center', alignItems: 'center', paddingHorizontal: 10}, disabled: {opacity: 0.35},
  primary: {backgroundColor: c.mint, borderColor: c.mint}, primaryText: {color: c.onAccentDeep, fontWeight: '700', fontSize: 15},
  questionOverlay: {flex: 1, backgroundColor: c.scrimStrong, justifyContent: 'flex-end'}, questions: {backgroundColor: c.panel, borderTopLeftRadius: 24, borderTopRightRadius: 24, padding: 20, gap: 12},
  field: {gap: 5}, input: {height: 48, color: c.inkBlue, fontSize: 17, borderWidth: 1, borderColor: c.lineField, borderRadius: 10, paddingHorizontal: 12}, error: {color: c.danger, fontSize: 14},
}));
