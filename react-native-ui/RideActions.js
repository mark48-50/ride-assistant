import React, {useEffect, useRef, useState} from 'react';
import {AccessibilityInfo, Animated, NativeModules, PanResponder, Pressable, Text, View} from 'react-native';
import FuelSheets from './FuelSheets';
import LottieIcon from './LottieIcon';
import {themed, useColors} from './theme';

const THUMB = 52;
const INSET = 5;

const action = name => NativeModules.RideControls.action(name);

function RideSlider({riding}) {
  const c = useColors();
  const styles = use_styles();
  const position = useRef(new Animated.Value(riding ? 1 : 0)).current;
  const state = useRef({riding, width: 1, start: 0, progress: riding ? 1 : 0, reduce: true});
  const [width, setWidth] = useState(1);
  const [reduce, setReduce] = useState(true);
  state.current.reduce = reduce;
  state.current.riding = riding;
  state.current.width = Math.max(1, width - THUMB - INSET * 2);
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
  const responder = useRef(PanResponder.create({
    onStartShouldSetPanResponder: () => true,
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
      if (state.current.riding ? progress <= 0.14 : progress >= 0.86) action('ride');
      const target = state.current.riding ? 1 : 0;
      if (state.current.reduce) position.setValue(target);
      else Animated.spring(position, {toValue: target, damping: 20, stiffness: 210,
        mass: 1, useNativeDriver: true}).start();
    },
    onPanResponderTerminate: () => position.setValue(state.current.riding ? 1 : 0),
  })).current;
  return <View onLayout={event => setWidth(event.nativeEvent.layout.width)}
    style={[styles.slider, {borderColor: riding ? c.stopLine : c.sliderLine}]}>
    <Pressable accessibilityRole="button" accessibilityLabel={riding ? 'End ride' : 'Start ride'}
      onPress={() => action('ride')} style={styles.sliderLabel}>
      <Text numberOfLines={1} adjustsFontSizeToFit style={styles.buttonText}>{riding ? 'Slide left to end' : 'Slide right to start'}</Text>
    </Pressable>
    <Animated.View {...responder.panHandlers} style={[styles.knob,
      {backgroundColor: riding ? c.stopKnob : c.knob, transform: [{
        translateX: position.interpolate({inputRange: [0, 1], outputRange: [0, state.current.width]}),
      }]}]}>
      <LottieIcon name="BACK" size={22} color={c.onStop}
        style={!riding && {transform: [{rotate: '180deg'}]}} />
    </Animated.View>
  </View>;
}

export default function RideActions({riding = false, mileageActive = false, fuel = {}, spotRefs}) {
  const c = useColors();
  const styles = use_styles();
  const [fuelSheet, setFuelSheet] = useState(null);
  const tint = fuel.low ? c.danger : c.mint;
  return <View style={styles.root}>
    <FuelSheets kind={fuelSheet} onClose={() => setFuelSheet(null)} />
    <Pressable accessibilityRole="button" disabled={riding} onPress={() => action('mileage')}
      style={[styles.mileage, riding && styles.disabled]}>
      <Text style={styles.link}>{mileageActive ? 'Stop mileage test' : 'Start mileage test'}</Text>
    </Pressable>
    <View ref={node => { if (spotRefs) spotRefs.current.fuel = node; }} collapsable={false} style={styles.fuel}>
      <View style={styles.row}>
        <Pressable style={styles.tank} accessibilityRole="button" accessibilityLabel="Tank settings"
          onPress={() => setFuelSheet('settings')}>
          <View style={styles.tankHeading}><LottieIcon name="FUEL" size={27} color={tint} />
            <Text style={styles.tankText}>{fuel.tank || 'Fuel unknown'}</Text></View>
          <Text style={[styles.remaining, {color: tint}]}>{fuel.remaining || 'Set tank capacity'}</Text>
        </Pressable>
        <Pressable accessibilityRole="button" onPress={() => setFuelSheet('refill')} style={styles.refill}>
          <Text style={styles.link}>Log refill</Text>
        </Pressable>
      </View>
      <Text numberOfLines={2} style={styles.caption}>{fuel.days || 'Distance after your first completed ride'}</Text>
      <View accessible accessibilityLabel={fuel.tank || 'Fuel level unknown'} style={styles.bar}>
        <View style={[styles.reserve, {width: `${Math.max(0, fuel.reserve || 0) * 100}%`}]} />
        <View style={[styles.fill, {width: `${Math.max(0, fuel.fill || 0) * 100}%`, backgroundColor: tint}]} />
      </View>
      <View style={styles.row}>
        <Text style={styles.caption}>0 L</Text>
        <Text style={styles.caption}>{fuel.capacity || 'Capacity unknown'}</Text>
      </View>
    </View>
    <View ref={node => { if (spotRefs) spotRefs.current.slider = node; }} collapsable={false}><RideSlider riding={riding} /></View>
  </View>;
}

const use_styles = themed(c => ({
  root: {height: 300, gap: 8},
  mileage: {minHeight: 48, alignItems: 'center', justifyContent: 'center', borderRadius: 12, backgroundColor: c.panel},
  disabled: {opacity: 0.4},
  link: {color: c.mint, fontSize: 14, fontWeight: '600'},
  fuel: {padding: 12, gap: 8, borderRadius: 12, backgroundColor: c.panel, borderWidth: 1, borderColor: c.line},
  row: {flexDirection: 'row', alignItems: 'center', justifyContent: 'space-between'},
  tank: {flex: 1, minHeight: 48, justifyContent: 'center'},
  tankHeading: {flexDirection: 'row', alignItems: 'center', gap: 8},
  tankText: {color: c.inkBlue, fontSize: 23, fontWeight: '700', fontVariant: ['tabular-nums']},
  remaining: {fontSize: 14, fontWeight: '600'},
  refill: {minHeight: 48, paddingHorizontal: 12, justifyContent: 'center', borderWidth: 1, borderColor: c.mint, borderRadius: 8},
  caption: {color: c.mutedBlue, fontSize: 12},
  bar: {height: 10, overflow: 'hidden', borderRadius: 5, backgroundColor: c.barTrack},
  reserve: {position: 'absolute', height: '100%', backgroundColor: c.danger},
  fill: {height: '100%'},
  slider: {height: 64, borderRadius: 32, borderWidth: 1, backgroundColor: c.sliderTrack, justifyContent: 'center'},
  sliderLabel: {minHeight: 48, alignItems: 'center', justifyContent: 'center', paddingHorizontal: THUMB + INSET * 2},
  buttonText: {color: c.inkBlue, fontSize: 17, fontWeight: '600', includeFontPadding: false, textAlign: 'center'},
  knob: {position: 'absolute', left: INSET - 1, top: INSET, height: THUMB, width: THUMB, borderRadius: THUMB / 2, alignItems: 'center', justifyContent: 'center'},
}));
