import React, {useEffect, useRef, useState} from 'react';
import {AccessibilityInfo, Animated, NativeModules, PanResponder, Pressable, Text, View} from 'react-native';
import FuelSheets from './FuelSheets';
import LottieIcon from './LottieIcon';
import {themed, useColors} from './theme';

const THUMB = 52;
const INSET = 5;
const THUMB_COMPACT = 38;
const INSET_COMPACT = 4;

const action = name => NativeModules.RideControls.action(name);

function RideSlider({riding, compact = false}) {
  const c = useColors();
  const styles = use_styles();
  const thumb = compact ? THUMB_COMPACT : THUMB;
  const inset = compact ? INSET_COMPACT : INSET;
  const position = useRef(new Animated.Value(riding ? 1 : 0)).current;
  const state = useRef({riding, width: 1, start: 0, progress: riding ? 1 : 0, reduce: true});
  const [width, setWidth] = useState(1);
  const [reduce, setReduce] = useState(true);
  state.current.reduce = reduce;
  state.current.riding = riding;
  state.current.width = Math.max(1, width - thumb - inset * 2);
  // Saving a ride can take a moment: say so at once and ignore further input until it lands.
  const [pending, setPending] = useState(false);
  const busy = useRef(false);
  const timer = useRef(null);
  const settle = () => {
    if (reduce) position.setValue(state.current.riding ? 1 : 0);
    else Animated.spring(position, {toValue: state.current.riding ? 1 : 0,
      damping: 20, stiffness: 210, mass: 1, useNativeDriver: true}).start();
  };
  useEffect(() => {
    let mounted = true;
    AccessibilityInfo.isReduceMotionEnabled().then(value => { if (mounted) setReduce(value); }, () => {});
    const listener = AccessibilityInfo.addEventListener('reduceMotionChanged', setReduce);
    return () => { mounted = false; listener.remove(); };
  }, []);
  useEffect(settle, [riding, reduce]);
  useEffect(() => { busy.current = false; setPending(false); clearTimeout(timer.current); }, [riding]);
  useEffect(() => () => clearTimeout(timer.current), []);
  const trigger = () => {
    if (busy.current) return;
    busy.current = true;
    setPending(true);
    action('ride');
    // If nothing changed (a permission or GPS prompt), give the slider back.
    timer.current = setTimeout(() => {
      busy.current = false;
      setPending(false);
      position.setValue(state.current.riding ? 1 : 0);
    }, 2500);
  };
  const triggerRef = useRef(trigger);
  triggerRef.current = trigger;
  const responder = useRef(PanResponder.create({
    onStartShouldSetPanResponder: () => !busy.current,
    onMoveShouldSetPanResponder: (_, gesture) => Math.abs(gesture.dx) > Math.abs(gesture.dy),
    onPanResponderGrant: () => {
      position.stopAnimation(value => { state.current.start = value; });
    },
    onPanResponderMove: (_, gesture) => {
      state.current.progress = Math.max(0, Math.min(1, state.current.start + gesture.dx / state.current.width));
      position.setValue(state.current.progress);
    },
    onPanResponderRelease: (_, gesture) => {
      const progress = state.current.start + gesture.dx / state.current.width;
      const done = state.current.riding ? progress <= 0.14 : progress >= 0.86;
      if (done) triggerRef.current();
      // A completed slide stays where the finger left it until the ride state changes.
      const target = done === state.current.riding ? 0 : 1;
      if (state.current.reduce) position.setValue(target);
      else Animated.spring(position, {toValue: target, damping: 20, stiffness: 210,
        mass: 1, useNativeDriver: true}).start();
    },
    onPanResponderTerminate: () => position.setValue(state.current.riding ? 1 : 0),
  })).current;
  return <View onLayout={event => setWidth(event.nativeEvent.layout.width)}
    style={[styles.slider, compact && styles.sliderCompact, {borderColor: riding ? c.stopLine : c.sliderLine}]}>
    <Pressable accessibilityRole="button" accessibilityLabel={riding ? 'End ride' : 'Start ride'}
      onPress={() => triggerRef.current()} style={[styles.sliderLabel, {paddingHorizontal: thumb + inset * 2}]}>
      <Text numberOfLines={1} style={[styles.buttonText, compact && styles.buttonTextCompact]}>{pending ? (riding ? 'Ending ride…' : 'Starting ride…')
        : riding ? 'Slide left to end' : 'Slide right to start'}</Text>
    </Pressable>
    <Animated.View {...responder.panHandlers} style={[styles.knob,
      {left: inset - 1, top: inset, height: thumb, width: thumb, borderRadius: thumb / 2},
      {backgroundColor: riding ? c.stopKnob : c.knob, transform: [{
        translateX: position.interpolate({inputRange: [0, 1], outputRange: [0, state.current.width]}),
      }]}]}>
      <LottieIcon name="BACK" size={compact ? 18 : 22} color={c.onStop}
        style={!riding && {transform: [{rotate: '180deg'}]}} />
    </Animated.View>
  </View>;
}

export default function RideActions({riding = false, mileageActive = false, fuel = {}, spotRefs, landscape = false}) {
  const c = useColors();
  const styles = use_styles();
  const [fuelSheet, setFuelSheet] = useState(null);
  const tint = fuel.low ? c.danger : c.mint;
  return <View style={[styles.root, landscape && styles.rootLandscape]}>
    <FuelSheets kind={fuelSheet} onClose={() => setFuelSheet(null)} />
    <View ref={node => { if (spotRefs) spotRefs.current.fuel = node; }} collapsable={false}
      style={[styles.fuel, landscape && styles.fuelCompact]}>
      <View style={styles.row}>
        <Pressable style={styles.tank} accessibilityRole="button" accessibilityLabel="Tank settings"
          onPress={() => setFuelSheet('settings')}>
          <View style={styles.tankHeading}><LottieIcon name="FUEL" size={landscape ? 20 : 27} color={tint} />
            <Text style={[styles.tankText, landscape && styles.tankTextCompact]}>{fuel.tank || 'Fuel unknown'}</Text></View>
          <Text style={[styles.remaining, landscape && styles.remainingCompact, {color: tint}]}>{fuel.remaining || 'Set tank capacity'}</Text>
        </Pressable>
        <Pressable accessibilityRole="button" onPress={() => setFuelSheet('refill')}
          style={[styles.refill, landscape && styles.refillCompact]}>
          <Text style={styles.link}>Log refill</Text>
        </Pressable>
      </View>
      {!landscape && <Text numberOfLines={2} style={styles.caption}>{fuel.days || 'Distance after your first completed ride'}</Text>}
      {landscape ? <View accessible accessibilityLabel={fuel.tank || 'Fuel level unknown'}
        style={{height: 7, flexDirection: 'row', gap: 3}}>
        {Array.from({length: 9}, (_, index) => <View key={index} style={{flex: 1, borderRadius: 2,
          backgroundColor: (fuel.fill || 0) * 9 > index + 0.25 ? tint
            : index < (fuel.reserve || 0) * 9 ? c.danger : c.barTrack}} />)}
      </View> : <View accessible accessibilityLabel={fuel.tank || 'Fuel level unknown'} style={styles.bar}>
        <View style={[styles.reserve, {width: `${Math.max(0, fuel.reserve || 0) * 100}%`}]} />
        <View style={[styles.fill, {width: `${Math.max(0, fuel.fill || 0) * 100}%`, backgroundColor: tint}]} />
      </View>}
      {!landscape && <View style={styles.row}>
        <Text style={styles.caption}>0 L</Text>
        <Text style={styles.caption}>{fuel.capacity || 'Capacity unknown'}</Text>
      </View>}
    </View>
    {!landscape && <View ref={node => { if (spotRefs) spotRefs.current.slider = node; }} collapsable={false}><RideSlider riding={riding} /></View>}
  </View>;
}

export function RideSliderStandalone({riding, spotRefs, compact = false}) {
  return <View ref={node => { if (spotRefs) spotRefs.current.slider = node; }} collapsable={false}>
    <RideSlider riding={riding} compact={compact} />
  </View>;
}

const use_styles = themed(c => ({
  root: {height: 300, gap: 8},
  rootLandscape: {height: 70, gap: 0},
  mileage: {minHeight: 48, alignItems: 'center', justifyContent: 'center', borderRadius: 12, backgroundColor: c.panel},
  disabled: {opacity: 0.4},
  link: {color: c.mint, fontSize: 14, fontWeight: '600'},
  fuel: {padding: 12, gap: 8, borderRadius: 12, backgroundColor: c.panel, borderWidth: 1, borderColor: c.line},
  fuelCompact: {padding: 7, gap: 3, borderWidth: 0, borderTopWidth: 1, borderRadius: 0},
  row: {flexDirection: 'row', alignItems: 'center', justifyContent: 'space-between'},
  tank: {flex: 1, minHeight: 42, justifyContent: 'center'},
  tankHeading: {flexDirection: 'row', alignItems: 'center', gap: 8},
  tankText: {color: c.inkBlue, fontSize: 23, fontWeight: '700', fontVariant: ['tabular-nums']},
  tankTextCompact: {fontSize: 17},
  remaining: {fontSize: 14, fontWeight: '600'},
  remainingCompact: {fontSize: 12},
  refill: {minHeight: 48, paddingHorizontal: 12, justifyContent: 'center', borderWidth: 1, borderColor: c.mint, borderRadius: 8},
  refillCompact: {minHeight: 34, paddingHorizontal: 10},
  caption: {color: c.mutedBlue, fontSize: 12},
  bar: {height: 10, overflow: 'hidden', borderRadius: 5, backgroundColor: c.barTrack},
  barCompact: {height: 6},
  reserve: {position: 'absolute', height: '100%', backgroundColor: c.danger},
  fill: {height: '100%'},
  slider: {height: 64, borderRadius: 32, borderWidth: 1, backgroundColor: c.sliderTrack, justifyContent: 'center'},
  sliderCompact: {height: 46, borderRadius: 23},
  sliderLabel: {minHeight: 48, alignItems: 'center', justifyContent: 'center', paddingHorizontal: THUMB + INSET * 2},
  buttonText: {color: c.inkBlue, fontSize: 17, fontWeight: '600', includeFontPadding: false, textAlign: 'center'},
  buttonTextCompact: {fontSize: 14},
  knob: {position: 'absolute', left: INSET - 1, top: INSET, height: THUMB, width: THUMB, borderRadius: THUMB / 2, alignItems: 'center', justifyContent: 'center'},
}));
