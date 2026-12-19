import React, {useEffect, useRef, useState} from 'react';
import SpeedDial from './SpeedDial';
import RideActions from './RideActions';
import {RideData, RideDetailHeader, RideDetailFooter} from './RideData';
import ToolsGrid from './ToolsGrid';
import RideSettings from './Settings';
import {NavigationHeader, NavigationAction, NavigationMapButtons} from './NavigationControls';
import NowPlayingCard from './NowPlayingCard';
import Sheet from './Sheet';
import EarbudsControls from './EarbudsControls';
import Onboarding from './Onboarding';
import {AccessibilityInfo, Animated, AppRegistry, Easing, NativeModules, Pressable, StyleSheet, Text, View} from 'react-native';
import {themed, useColors} from './theme';


// Small icons are drawn from views so no image or icon library is needed.
function RouteIcon() {
  const c = useColors();
  const INK = c.inkSoft;
  const styles = use_styles();
  const line = {position: 'absolute', bottom: 0, width: 2, height: 22, backgroundColor: INK, borderRadius: 1};
  return (
    <View style={styles.icon} importantForAccessibility="no-hide-descendants">
      <View style={[line, {left: 6, transform: [{rotate: '20deg'}]}]} />
      <View style={[line, {left: 16, transform: [{rotate: '-20deg'}]}]} />
      {[1, 7, 13, 19].map(top => <View key={top} style={{position: 'absolute', left: 11, top, width: 2, height: 3, backgroundColor: INK}} />)}
    </View>
  );
}

function FlagIcon() {
  const c = useColors();
  const INK = c.inkSoft;
  const styles = use_styles();
  return (
    <View style={styles.icon} importantForAccessibility="no-hide-descendants">
      <View style={{position: 'absolute', left: 5, top: 1, width: 2, height: 22, backgroundColor: INK, borderRadius: 1}} />
      {[0, 1, 2, 3, 4, 5].map(i => (
        <View key={i} style={{
          position: 'absolute', left: 7 + (i % 3) * 5, top: 1 + Math.floor(i / 3) * 5, width: 5, height: 5,
          backgroundColor: (i + Math.floor(i / 3)) % 2 ? c.bg : INK,
        }} />
      ))}
    </View>
  );
}

// A value over its label. The label is always drawn so the block never changes height.
function Metric({value, label, prefix, icon, spoken}) {
  const styles = use_styles();
  return (
    <View accessible accessibilityLabel={spoken} style={styles.metric}>
      <View style={styles.valueLine}>
        {icon}
        <Text numberOfLines={1} adjustsFontSizeToFit style={styles.value}>
          {prefix ? <Text style={styles.prefix}>{prefix}</Text> : null}
          {value}
        </Text>
      </View>
      <Text numberOfLines={1} style={styles.label}>{label || ' '}</Text>
    </View>
  );
}

function NavigationMetrics({remaining = '—', eta = '—', speed = '—', time = '—', highest = '—', minutes = ''}) {
  const styles = use_styles();
  const arrivalSpoken = minutes ? `Arrival ${eta}, ${minutes}` : `Arrival ${eta}`;
  return (
    <View style={styles.metrics}>
      <View style={[styles.row, styles.route]}>
        <Metric icon={<RouteIcon />} value={remaining} label="remaining" spoken={`Remaining ${remaining}`} />
        <View style={styles.separator} />
        <Metric icon={<FlagIcon />} prefix="ETA " value={eta} label={minutes ? `(${minutes})` : ''} spoken={arrivalSpoken} />
      </View>
      <View style={styles.row}>
        <Metric value={speed} label="Live" spoken={`Live speed ${speed}`} />
        <View style={styles.separator} />
        <Metric value={time} label="Time" spoken={`Time ${time}`} />
        <View style={styles.separator} />
        <Metric value={highest} label="Highest" spoken={`Highest speed ${highest}`} />
      </View>
    </View>
  );
}

function useReduceMotion() {
  const [reduceMotion, setReduceMotion] = useState(true);
  useEffect(() => {
    let mounted = true;
    AccessibilityInfo.isReduceMotionEnabled().then(enabled => {
      if (mounted) setReduceMotion(enabled);
    }, () => {});
    const subscription = AccessibilityInfo.addEventListener('reduceMotionChanged', setReduceMotion);
    return () => {
      mounted = false;
      subscription.remove();
    };
  }, []);
  return reduceMotion;
}

// One odometer digit. Only a digit that changed rolls; reduced motion swaps it at once.
function OdometerDigit({digit, reduceMotion, variant}) {
  const styles = use_styles();
  const c = useColors();
  const offset = useRef(new Animated.Value(0)).current;
  const previous = useRef(digit);
  const prior = previous.current;
  useEffect(() => {
    previous.current = digit;
    if (reduceMotion || digit === prior) {
      offset.setValue(0);
      return;
    }
    offset.setValue(1);
    const roll = Animated.timing(offset, {
      toValue: 0,
      duration: 220,
      easing: Easing.out(Easing.cubic),
      useNativeDriver: true,
    });
    roll.start();
    return () => roll.stop();
  }, [digit, offset, prior, reduceMotion]);
  const look = variant === 'trip' ? tripDigit : navDigit;
  const translateY = offset.interpolate({inputRange: [0, 1], outputRange: [-look.height, 0]});
  return (
    <View style={[styles.digitWindow, look.window]}>
      <Animated.View style={{transform: [{translateY}]}}>
        <Text style={[styles.digit, look.text, variant === 'trip' && {color: c.accent}]}>{prior}</Text>
        <Text style={[styles.digit, look.text, variant === 'trip' && {color: c.accent}]}>{digit}</Text>
      </Animated.View>
    </View>
  );
}

function NavigationOdometer({distance = '0.00'}) {
  const styles = use_styles();
  const reduceMotion = useReduceMotion();
  return (
    <View accessible accessibilityLabel={`Trip odometer, ${distance} kilometres`} style={styles.odometer}>
      <Text style={styles.label}>Odometer</Text>
      <View style={styles.digits}>
        {Array.from(distance).map((digit, index) => /\d/.test(digit) ? (
          <OdometerDigit key={distance.length - index} digit={digit} reduceMotion={reduceMotion} />
        ) : <Text key={distance.length - index} style={styles.value}>{digit}</Text>)}
        <Text style={styles.label}> km</Text>
      </View>
    </View>
  );
}

const navDigit = {height: 25, window: null, text: null};
const tripDigit = {
  height: 30,
  window: {width: 14, height: 30, borderRadius: 0, backgroundColor: 'transparent'},
  text: {height: 30, width: 14, fontSize: 22, fontFamily: 'monospace', fontWeight: '700'},
};

// The clock glyph is built from views; the minute hand steps when the minute changes.
function ClockGlyph({tick, reduceMotion, light}) {
  const styles = use_styles();
  const turn = useRef(new Animated.Value(0)).current;
  const first = useRef(true);
  useEffect(() => {
    if (first.current) {
      first.current = false;
      return undefined;
    }
    if (reduceMotion) return undefined;
    turn.setValue(-1);
    const step = Animated.spring(turn, {toValue: 0, friction: 5, tension: 160, useNativeDriver: true});
    step.start();
    return () => step.stop();
  }, [tick, reduceMotion, turn]);
  const rotate = turn.interpolate({inputRange: [-1, 0], outputRange: ['-40deg', '0deg']});
  return (
    <View style={styles.clockGlyph} importantForAccessibility="no-hide-descendants">
      <View style={[styles.clockFace, false]} />
      <Animated.View style={[styles.clockHandBox, {transform: [{rotate}]}]}>
        <View style={[styles.clockMinute, false]} />
      </Animated.View>
      <View style={[styles.clockHour, false]} />
    </View>
  );
}

function RideReadouts({clock = '', status = '', distance = '0.00', highest = '0.0 km/h', animate = false, light = false}) {
  const styles = use_styles();
  const reduceMotion = useReduceMotion();
  const rolling = animate && !reduceMotion;
  return (
    <View>
      <View style={styles.clockRow}>
        <ClockGlyph tick={clock} reduceMotion={reduceMotion} light={light} />
        <Text accessibilityLabel={clock ? `Time ${clock}` : undefined} style={[styles.clockText, false]}>{clock}</Text>
        <Text accessibilityLiveRegion="polite" numberOfLines={2} style={[styles.rideStatus, !status && styles.hidden]}>
          {status || ' '}
        </Text>
      </View>
      <View style={styles.readoutRow}>
        <View accessible accessibilityLabel={`Trip odometer, ${distance} kilometres`} style={styles.readoutColumn}>
          <Text style={styles.readoutLabel}>Trip odometer</Text>
          <View style={styles.tripDigits}>
            {Array.from(distance).map((digit, index) => /\d/.test(digit) ? (
              <OdometerDigit key={distance.length - index} digit={digit} variant="trip" reduceMotion={!rolling} />
            ) : <Text key={distance.length - index} style={[styles.tripSeparator]}>{digit}</Text>)}
            <Text style={styles.tripUnit}> km</Text>
          </View>
        </View>
        <View accessible accessibilityLabel={`Highest speed ${highest}`} style={styles.readoutColumn}>
          <Text style={styles.readoutLabel}>Highest speed</Text>
          <Text numberOfLines={1} adjustsFontSizeToFit style={[styles.highest, false]}>{highest}</Text>
        </View>
      </View>
    </View>
  );
}

const use_styles = themed(c => ({
  clockRow: {height: 34, flexDirection: 'row', alignItems: 'center'},
  clockGlyph: {width: 20, height: 26, alignItems: 'center', justifyContent: 'center'},
  clockFace: {position: 'absolute', width: 16, height: 16, borderRadius: 8, borderWidth: 2, borderColor: c.ink},
  clockHandBox: {position: 'absolute', width: 16, height: 16, alignItems: 'center'},
  clockMinute: {width: 2, height: 6, marginTop: 3, backgroundColor: c.ink, borderRadius: 1},
  clockHour: {position: 'absolute', width: 5, height: 2, left: 10, top: 12, backgroundColor: c.ink, borderRadius: 1},
  clockText: {color: c.ink, fontSize: 16, fontWeight: '700', paddingLeft: 4},
  rideStatus: {flex: 1, color: c.muted, fontSize: 11, textAlign: 'right', paddingLeft: 6},
  hidden: {opacity: 0},
  readoutRow: {flexDirection: 'row'},
  readoutColumn: {flex: 1, paddingVertical: 6},
  readoutLabel: {color: c.muted, fontSize: 13},
  tripDigits: {height: 38, flexDirection: 'row', alignItems: 'center'},
  tripSeparator: {color: c.accent, fontSize: 22, fontFamily: 'monospace', fontWeight: '700', width: 14, textAlign: 'center'},
  tripUnit: {color: c.accent, fontSize: 22, fontFamily: 'monospace', fontWeight: '700'},
  highest: {height: 38, color: c.ink, fontSize: 22, fontWeight: '700', fontVariant: ['tabular-nums'], textAlignVertical: 'center'},
  metrics: {
    flex: 1,
    backgroundColor: c.card,
    borderColor: c.lineCard,
    borderWidth: 1,
    borderRadius: 12,
    paddingHorizontal: 8,
    overflow: 'hidden',
  },
  row: {flexDirection: 'row', alignItems: 'center', flex: 1},
  route: {borderBottomWidth: StyleSheet.hairlineWidth, borderBottomColor: c.lineCard},
  metric: {alignItems: 'center', justifyContent: 'center', flex: 1, paddingHorizontal: 4},
  valueLine: {flexDirection: 'row', alignItems: 'center', gap: 8},
  icon: {width: 24, height: 24},
  prefix: {color: c.mutedCool, fontSize: 13, fontWeight: '600'},
  separator: {width: StyleSheet.hairlineWidth, height: 26, backgroundColor: c.lineCard},
  value: {
    color: c.inkSoft,
    fontSize: 17,
    fontWeight: '700',
    fontVariant: ['tabular-nums'],
  },
  label: {color: c.mutedCool, fontSize: 11, marginTop: 1},
  odometer: {flex: 1, flexDirection: 'row', alignItems: 'center', justifyContent: 'space-between', paddingHorizontal: 12},
  digits: {flexDirection: 'row', alignItems: 'center', gap: 3},
  digitWindow: {width: 17, height: 25, borderRadius: 4, overflow: 'hidden', backgroundColor: c.press},
  digit: {height: 25, textAlign: 'center', textAlignVertical: 'center', color: c.inkSoft, fontSize: 17, fontWeight: '700', fontVariant: ['tabular-nums']},
  rideHeader: {height: 48, flexDirection: 'row', alignItems: 'center', justifyContent: 'space-between'},
  rideTitle: {flexShrink: 1, color: c.inkSoft, fontSize: 27, fontWeight: '700'},
  dialSwitch: {minHeight: 48, minWidth: 48, flexDirection: 'row', alignItems: 'center', gap: 8, paddingHorizontal: 8},
  dialSwitchLabel: {fontSize: 13, color: c.inkSoft},
  dialSwitchTrack: {width: 32, height: 21, borderWidth: 2, borderRadius: 11, justifyContent: 'center', paddingHorizontal: 3},
  dialSwitchKnob: {height: 9, width: 9, borderRadius: 5},
}));

AppRegistry.registerComponent('RideNavigationMetrics', () => NavigationMetrics);
AppRegistry.registerComponent('RideNavigationOdometer', () => NavigationOdometer);
AppRegistry.registerComponent('RideReadouts', () => RideReadouts);
AppRegistry.registerComponent('RideData', () => RideData);
AppRegistry.registerComponent('RideToolsGrid', () => ToolsGrid);
AppRegistry.registerComponent('RideSettings', () => RideSettings);
AppRegistry.registerComponent('RideNavigationHeader', () => NavigationHeader);
AppRegistry.registerComponent('RideNavigationAction', () => NavigationAction);
AppRegistry.registerComponent('RideNavigationMapButtons', () => NavigationMapButtons);
AppRegistry.registerComponent('RideNavigationMusic', () => props => <NowPlayingCard {...props} compact />);
AppRegistry.registerComponent('RideSheet', () => Sheet);
AppRegistry.registerComponent('RideDetailHeader', () => RideDetailHeader);
AppRegistry.registerComponent('RideDetailFooter', () => RideDetailFooter);
function RideInstrumentPanel(props) {
  const c = useColors();
  const styles = use_styles();
  const spotRefs = useRef({});
  const [demo, setDemo] = useState(null);
  const color = props.adaptive ? c.mint : c.mutedCool;
  return <View style={{flex: 1}}>
    <Onboarding refs={spotRefs} onDemo={setDemo} />
    <View style={styles.rideHeader}>
      <Text numberOfLines={1} adjustsFontSizeToFit style={[styles.rideTitle, false]}>Ride Assistant</Text>
      <Pressable accessibilityRole="switch" accessibilityLabel="Adaptive dial"
        accessibilityState={{checked: props.adaptive}} style={styles.dialSwitch}
        android_ripple={{color: c.ripple, borderless: false}}
        onPress={() => NativeModules.RideControls.toggleAdaptive()}>
        <Text style={[styles.dialSwitchLabel, false]}>{props.adaptive ? 'Adaptive' : '0–120'}</Text>
        <View style={[styles.dialSwitchTrack, {borderColor: color,
          alignItems: props.adaptive ? 'flex-end' : 'flex-start'}]}>
          <View style={[styles.dialSwitchKnob, {backgroundColor: color}]} />
        </View>
      </Pressable>
    </View>
    <View ref={node => { spotRefs.current.dial = node; }} collapsable={false} style={{height: 226}}><SpeedDial {...props} speed={demo?.speed ?? props.speed} demo={demo?.speed != null} /></View>
    <View style={{height: 104}}><RideReadouts {...props} /></View>
    <RideActions {...props} riding={demo?.riding ?? props.riding} spotRefs={spotRefs} />
    <View ref={node => { spotRefs.current.music = node; }} collapsable={false}><NowPlayingCard music={props.music} /></View>
    <View ref={node => { spotRefs.current.earbuds = node; }} collapsable={false}><EarbudsControls buds={demo?.mode == null ? props.buds : {...props.buds, connected: true, mode: demo.mode, device: 'realme Buds T200'}} light={props.light} /></View>
  </View>;
}

AppRegistry.registerComponent('RideInstrumentPanel', () => RideInstrumentPanel);
