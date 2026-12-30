import React, {useEffect, useRef, useState} from 'react';
import SpeedDial from './SpeedDial';
import LandscapeDigitalSpeed from './LandscapeDigitalSpeed';
import RideActions, {RideSliderStandalone} from './RideActions';
import {RideData, RideDetailHeader, RideDetailFooter} from './RideData';
import ToolsGrid from './ToolsGrid';
import RideSettings from './Settings';
import {NavigationHeader, NavigationAction, NavigationMapButtons} from './NavigationControls';
import NowPlayingCard from './NowPlayingCard';
import Sheet from './Sheet';
import EarbudsControls from './EarbudsControls';
import Svg, {Circle, Path} from 'react-native-svg';
import LottieIcon from './LottieIcon';
import Onboarding from './Onboarding';
import {AccessibilityInfo, Animated, AppRegistry, Easing, NativeModules, Pressable, StyleSheet, Text, View} from 'react-native';
import {themed, useColors} from './theme';


function RouteIcon() {
  const c = useColors();
  return <LottieIcon name="GPS" size={18} color={c.inkSoft} />;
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
        <Text numberOfLines={1} style={styles.value}>
          {prefix ? <Text style={styles.prefix}>{prefix}</Text> : null}
          {value}
        </Text>
      </View>
      <Text numberOfLines={1} style={styles.label}>{label || ' '}</Text>
    </View>
  );
}

function NavigationMetrics({remaining = '—', eta = '—', speed = '—', time = '—', highest = '—', minutes = '', landscape = false}) {
  const styles = use_styles();
  const arrivalSpoken = minutes ? `Arrival ${eta}, ${minutes}` : `Arrival ${eta}`;
  if (landscape) return <View style={{flex: 1, flexDirection: 'row', alignItems: 'center'}}>
    <BarMetric icon="route" label="Remaining" value={remaining} spoken={`Remaining ${remaining}`} />
    <View style={styles.separator} />
    <BarMetric icon="clock" label="ETA" value={eta} spoken={arrivalSpoken} />
    <View style={styles.separator} />
    <BarMetric icon="bike" label="Live speed" value={speed} spoken={`Live speed ${speed}`} />
    <View style={[styles.separator, {marginRight: 8}]} />
  </View>;
  return (
    <View style={styles.metrics}>
      <View style={[styles.row, styles.route]}>
        <Metric icon={<RouteIcon />} value={remaining} label="remaining" spoken={`Remaining ${remaining}`} />
        <View style={styles.separator} />
        <Metric value={eta} label={minutes ? `ETA · ${minutes}` : 'ETA'} spoken={arrivalSpoken} />
      </View>
      <View style={styles.row}>
        <Metric value={speed} label="Live speed" spoken={`Live speed ${speed}`} />
        <View style={styles.separator} />
        <Metric value={highest} label="Highest" spoken={`Highest speed ${highest}`} />
      </View>
    </View>
  );
}

const BAR_ICONS = {
  route: 'M6 21s-4-3.6-4-7a4 4 0 0 1 8 0c0 3.4-4 7-4 7zM18 11s-4-3.6-4-6a4 4 0 0 1 8 0c0 2.4-4 6-4 6zM9 20h6a3 3 0 0 0 0-6h-1',
  clock: 'M12 3a9 9 0 1 0 0 18a9 9 0 0 0 0-18zM12 7v5l3 2',
  bike: 'M5 13a4 4 0 1 0 0 8a4 4 0 0 0 0-8zM19 13a4 4 0 1 0 0 8a4 4 0 0 0 0-8zM5 17l5-6h6l3 6M10 11L8 8h3M14 11l2-5h3',
};

function BarMetric({icon, label, value, spoken}) {
  const c = useColors();
  return <View accessible accessibilityLabel={spoken}
    style={{flex: 1, flexDirection: 'row', alignItems: 'center', justifyContent: 'center', gap: 10}}>
    <Svg width={26} height={26} viewBox="0 0 24 24">
      <Path d={BAR_ICONS[icon]} stroke={c.mint} strokeWidth={1.7} strokeLinecap="round" strokeLinejoin="round" fill="none" />
    </Svg>
    <View style={{minWidth: 76}}>
      <Text style={{color: c.mutedCool, fontSize: 11}}>{label}</Text>
      <Text numberOfLines={1} style={{color: c.ink, fontSize: 18, fontWeight: '700', fontVariant: ['tabular-nums']}}>{value}</Text>
    </View>
  </View>;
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

function RideReadouts({clock = '', status = '', distance = '0.00', highest = '0.0 km/h', animate = false, light = false, compact = false}) {
  const styles = use_styles();
  const c = useColors();
  const reduceMotion = useReduceMotion();
  const rolling = animate && !reduceMotion;
  return (
    <View>
      {!compact && <View style={styles.clockRow}>
        <LottieIcon name="CLOCK" size={20} color={c.ink} />
        <Text accessibilityLabel={clock ? `Time ${clock}` : undefined} style={[styles.clockText, false]}>{clock}</Text>
        <Text accessibilityLiveRegion="polite" numberOfLines={2} style={[styles.rideStatus, !status && styles.hidden]}>
          {status || ' '}
        </Text>
      </View>}
      <View style={[styles.readoutRow, compact && styles.readoutRowCompact]}>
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
  readoutRowCompact: {paddingTop: 4},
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
  metric: {alignItems: 'center', justifyContent: 'center', flex: 1, paddingHorizontal: 2},
  valueLine: {flexDirection: 'row', alignItems: 'center', gap: 3},
  icon: {width: 18, height: 24},
  prefix: {color: c.mutedCool, fontSize: 13, fontWeight: '600'},
  separator: {width: StyleSheet.hairlineWidth, height: 26, backgroundColor: c.lineCard},
  value: {
    color: c.inkSoft,
    fontSize: 15,
    fontWeight: '700',
    fontVariant: ['tabular-nums'],
  },
  label: {color: c.mutedCool, fontSize: 11, marginTop: 1},
  odometer: {flex: 1, flexDirection: 'row', alignItems: 'center', justifyContent: 'space-between', paddingHorizontal: 12},
  digits: {flexDirection: 'row', alignItems: 'center', gap: 3},
  digitWindow: {width: 17, height: 25, borderRadius: 4, overflow: 'hidden', backgroundColor: c.press},
  digit: {height: 25, textAlign: 'center', textAlignVertical: 'center', color: c.inkSoft, fontSize: 17, fontWeight: '700', fontVariant: ['tabular-nums']},
  rideHeader: {height: 48, flexDirection: 'row', alignItems: 'center', justifyContent: 'space-between'},
  rideHeaderLandscape: {height: 28, justifyContent: 'flex-start'},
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
AppRegistry.registerComponent('RideNavigationMusic', () => props => <NowPlayingCard {...props} micro />);
AppRegistry.registerComponent('RideSheet', () => Sheet);
AppRegistry.registerComponent('RideDetailHeader', () => RideDetailHeader);
AppRegistry.registerComponent('RideDetailFooter', () => RideDetailFooter);
// Rotating must not rebuild the screen: both layouts stay mounted and only one is shown. The hidden
// one skips updates, then catches up with the current values in one pass when it is shown.
const FrozenRideLayout = React.memo(RideLayout, (previous, next) => next.hidden);

function RideInstrumentPanel(props) {
  const portraitRefs = useRef({});
  const landscapeRefs = useRef({});
  const [demo, setDemo] = useState(null);
  const [prepared, setPrepared] = useState(false);
  const current = !!props.landscape;
  useEffect(() => {
    // Build the other orientation after the first screen is up, so startup is not slowed.
    const timer = setTimeout(() => setPrepared(true), 1200);
    return () => clearTimeout(timer);
  }, []);
  return <View style={{flex: 1}}>
    <Onboarding refs={current ? landscapeRefs : portraitRefs} onDemo={setDemo} />
    {[false, true].map(landscape => landscape === current || (prepared && props.bigDial)
      ? <View key={String(landscape)} collapsable={false} style={landscape === current ? {flex: 1} : {display: 'none'}}>
          <FrozenRideLayout {...props} hidden={landscape !== current} landscape={landscape}
            demo={demo} spotRefs={landscape ? landscapeRefs : portraitRefs} />
        </View>
      : null)}
  </View>;
}

function RideLayout({demo, spotRefs, ...props}) {
  const c = useColors();
  const styles = use_styles();
  const part = name => ({nativeID: `ra:${props.landscape ? 'L' : 'P'}:${name}`, collapsable: false});
  const color = props.adaptive ? c.mint : c.mutedCool;
  const header = <View style={[styles.rideHeader, props.landscape && styles.rideHeaderLandscape]}>
    {!props.landscape && <Text numberOfLines={1} style={[styles.rideTitle, false]}>Ride Assistant</Text>}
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
  </View>;
  const dial = <View ref={node => { spotRefs.current.dial = node; }} collapsable={false}
    style={{height: props.bigDial ? 340 : 226}}>
    <SpeedDial {...props} speed={demo?.speed ?? props.speed} demo={demo?.speed != null} />
  </View>;
  const readouts = <View style={{height: 104}}><RideReadouts {...props} /></View>;
  const actions = <RideActions {...props} riding={demo?.riding ?? props.riding} spotRefs={spotRefs} landscape={props.landscape || props.bigDial} />;
  const music = <View ref={node => { spotRefs.current.music = node; }} collapsable={false}
    style={!props.music?.enabled && !demo?.music ? {display: 'none'} : null}>
    <NowPlayingCard music={props.music} />
  </View>;
  const buds = <EarbudsControls buds={props.buds} />;
  if (props.landscape) {
    // Landscape: the native host now gives this panel a real, bounded pixel height (the actual
    // screen minus chrome — see MainActivity#sizeRideBox), instead of the tall fixed canvas
    // portrait scrolls through. So here every element is sized with flex, not fixed pixels, to
    // fit whatever height that is with no scrolling: the dial and the music card (the least
    // essential element moment-to-moment) are the ones that flex and absorb any shortfall,
    // while fuel/buds/slider — always-relevant controls — keep their natural compact size.
    const showBuds = !!props.buds?.device;
    return <View style={{flex: 1, paddingHorizontal: 8, paddingVertical: 6}}>
      <View style={{flex: 1, flexDirection: 'row', gap: 12, minHeight: 0}}>
        <View style={{flex: 1.45, minWidth: 0}}>
          <View {...part('strip')} style={{height: 42, flexDirection: 'row', justifyContent: 'space-around', alignItems: 'center',
            borderWidth: 1, borderColor: c.lineCard, borderRadius: 12, backgroundColor: c.card}}>
            {[['Trip', `${props.distance || '0.00'} km`], ['Time', props.clock || '—'], ['Top', props.highest || '—']]
              .map(([label, value]) => <Text key={label} numberOfLines={1}
                style={{color: c.ink, fontSize: 13, fontVariant: ['tabular-nums']}}>
                {label}  <Text style={{color: c.mint, fontWeight: '700'}}>{value}</Text></Text>)}
          </View>
          <View style={{flex: 1, minHeight: 0, borderWidth: 1, borderColor: c.lineCard, borderRadius: 12,
            backgroundColor: c.card, marginTop: 6, overflow: 'hidden'}}>
            <View ref={node => { spotRefs.current.dial = node; }} {...part('speed')}
              style={{flex: 1, minHeight: 0}}>
              <LandscapeDigitalSpeed speed={demo?.speed ?? props.speed} range={props.range} orange={props.orange}
                danger={props.danger} adaptive={props.adaptive} status={demo?.speed != null ? '' : props.status}
                gps={demo?.speed != null ? '' : props.gps} />
            </View>
            <View {...part('fuel')}>{actions}</View>
          </View>
        </View>
        <View style={{flex: 1, gap: 8, minWidth: 0, minHeight: 0}}>
          <View ref={node => { spotRefs.current.music = node; }} {...part('music')} style={{height: 150, flexShrink: 1}}>
            <NowPlayingCard music={demo?.music ? {...props.music, enabled: true, title: 'Demo track'} : props.music} compact />
          </View>
          {showBuds ? <View {...part('buds')} style={{flexShrink: 0}}><EarbudsControls compact buds={props.buds} /></View> : null}
          <View style={{flex: 1}} />
          <View {...part('slider')}><RideSliderStandalone riding={demo?.riding ?? props.riding} spotRefs={spotRefs} /></View>
        </View>
      </View>
    </View>;
  }
  if (props.bigDial) {
    // Portrait fits the visible screen: the dial takes whatever height the compact cards leave.
    return <View style={{flex: 1, gap: 8}}>
      <View {...part('header')}>{header}</View>
      <View ref={node => { spotRefs.current.dial = node; }} {...part('speed')} style={{flex: 1, minHeight: 0}}>
        <SpeedDial {...props} speed={demo?.speed ?? props.speed} demo={demo?.speed != null} />
        {props.gps ? <Text pointerEvents="none" style={{position: 'absolute', left: 4, bottom: 2, fontSize: 12, fontWeight: '700',
          color: props.gps.startsWith('Good') ? c.mint : props.gps.startsWith('Signal') ? c.danger : c.warn}}>GPS · {props.gps}</Text> : null}
      </View>
      <View {...part('strip')} style={{height: 42, flexDirection: 'row', justifyContent: 'space-around', alignItems: 'center',
        borderWidth: 1, borderColor: c.lineCard, borderRadius: 10, backgroundColor: c.card}}>
        <Text style={{color: c.ink, fontSize: 13}}>Trip  <Text style={{color: c.mint, fontWeight: '700'}}>{props.distance || '0.00'} km</Text></Text>
        <Text style={{color: c.ink, fontSize: 13}}>Time  <Text style={{color: c.mint, fontWeight: '700'}}>{props.clock || '—'}</Text></Text>
        <Text style={{color: c.ink, fontSize: 13}}>Top  <Text style={{color: c.mint, fontWeight: '700'}}>{props.highest || '—'}</Text></Text>
      </View>
      <View {...part('fuel')} style={{borderWidth: 1, borderColor: c.lineCard, borderRadius: 12, backgroundColor: c.card, overflow: 'hidden'}}>
        {actions}
      </View>
      <View ref={node => { spotRefs.current.music = node; }} {...part('music')}>
        <NowPlayingCard music={demo?.music ? {...props.music, enabled: true, title: 'Demo track'} : props.music} micro />
      </View>
      {props.buds?.device ? <View {...part('buds')}><EarbudsControls compact buds={props.buds} /></View> : null}
      <View {...part('slider')}><RideSliderStandalone riding={demo?.riding ?? props.riding} spotRefs={spotRefs} /></View>
    </View>;
  }
  return <View style={{flex: 1}}>
    {header}
    {dial}
    {readouts}
    {actions}
    {music}
    {buds}
  </View>;
}

AppRegistry.registerComponent('RideInstrumentPanel', () => RideInstrumentPanel);
