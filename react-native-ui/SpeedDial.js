import React, {useEffect, useRef, useState} from 'react';
import {AccessibilityInfo, Animated, Easing, StyleSheet, Text, View} from 'react-native';
import Svg, {Circle, Line, Path, Text as SvgText} from 'react-native-svg';
import {themed, useColors} from './theme';

const start = 145;
const sweep = 250;

function point(angle, radius) {
  const radians = angle * Math.PI / 180;
  return [150 + radius * Math.cos(radians), 150 + radius * Math.sin(radians)];
}

function arc(from, to, radius) {
  const [x, y] = point(from, radius);
  const [endX, endY] = point(to, radius);
  return `M ${x} ${y} A ${radius} ${radius} 0 ${to - from > 180 ? 1 : 0} 1 ${endX} ${endY}`;
}

function DialFace({range, orange, danger, speed}) {
  const c = useColors();
  const ink = c.dialInk;
  const cyan = c.mint;
  const amber = c.warn;
  const red = c.dialDanger;
  const angle = value => start + sweep * value / range;
  return <Svg width="100%" height="100%" viewBox="0 0 300 300">
    <Circle cx={150} cy={150} r={146} fill={c.dialRim} stroke={c.rimLine} strokeWidth={2} />
    <Circle cx={150} cy={150} r={137} fill={c.dialFace} stroke={c.dialLine} strokeWidth={3} />
    <Path d={arc(start, start + sweep, 102)} fill="none" stroke={c.dialTrack} strokeWidth={9} />
    {range > 60 && <Path d={arc(angle(30), angle(50), 102)} fill="none" stroke={c.good} strokeWidth={3} />}
    {[[0, orange, cyan], [orange, danger, amber], [danger, range, red]].map(([from, to, color]) =>
      <Path key={from} d={arc(angle(from), angle(to), 122)} fill="none" stroke={color} strokeWidth={7} />)}
    {[[0, orange, cyan, 9], [orange, danger, amber, 5], [danger, range, red, 5]]
      .flatMap(([from, to, color, count]) => Array.from({length: count}, (_, i) => {
        const mark = from + (to - from) * i / (from === danger ? count - 1 : count);
        const [x, y] = point(angle(mark), 130);
        const lit = speed >= range || (from === danger && speed >= mark);
        return <Circle key={mark} cx={x} cy={y} r={3.5} fill={color} opacity={lit ? 1 : 0.28} />;
      }))}
    {Array.from({length: range / 5 + 1}, (_, i) => {
      const mark = i * 5;
      const large = mark % (range === 120 ? 20 : 10) === 0;
      const [x1, y1] = point(angle(mark), large ? 105 : 113);
      const [x2, y2] = point(angle(mark), 119);
      const [x, y] = point(angle(mark), 90);
      return <React.Fragment key={mark}>
        <Line x1={x1} y1={y1} x2={x2} y2={y2}
          stroke={mark >= danger ? red : mark >= orange ? amber : large ? cyan : c.tickMinor}
          strokeWidth={large ? 2.5 : 1} />
        {large && <SvgText x={x} y={y + 4} fill={ink} fontSize={13} fontWeight="bold" textAnchor="middle">{mark}</SvgText>}
      </React.Fragment>;
    })}
  </Svg>;
}

export default function SpeedDial({range = 60, orange = 40, danger = 55, speed = 0, forecast = 0, braking = 0, sweepId = 0}) {
  const c = useColors();
  const ink = c.dialInk;
  const styles = use_styles();
  const rotation = useRef(new Animated.Value(0)).current;
  const lastSweep = useRef(0);
  const [reduceMotion, setReduceMotion] = useState(true);
  useEffect(() => {
    let mounted = true;
    AccessibilityInfo.isReduceMotionEnabled().then(value => { if (mounted) setReduceMotion(value); }, () => {});
    const subscription = AccessibilityInfo.addEventListener('reduceMotionChanged', setReduceMotion);
    return () => { mounted = false; subscription.remove(); };
  }, []);
  useEffect(() => {
    const target = sweep * Math.min(range, Math.max(0, speed)) / range;
    const ease = (toValue, duration) => Animated.timing(rotation, {
      toValue, duration, easing: Easing.out(Easing.cubic), useNativeDriver: true,
    });
    const runSweep = sweepId !== lastSweep.current;
    lastSweep.current = sweepId;
    if (reduceMotion) {
      rotation.setValue(target);
      return;
    }
    const lead = sweep * Math.min(range, Math.max(0, forecast)) / range;
    const duration = Math.round(420 - braking * 220);
    const movement = runSweep && speed <= 2
      ? Animated.sequence([ease(sweep, 600), ease(target, 650)])
      : lead === target ? ease(target, duration)
        : Animated.sequence([ease(lead, duration), ease(target, 450)]);
    movement.start();
    return () => movement.stop();
  }, [braking, forecast, range, reduceMotion, rotation, speed, sweepId]);
  return <View style={styles.gauge} accessible accessibilityLabel={`Speedometer, ${Math.round(speed)} kilometers per hour`}>
    <DialFace range={range} orange={orange} danger={danger} speed={speed} />
    <Animated.View pointerEvents="none" style={[StyleSheet.absoluteFill, {transform: [{
      rotate: rotation.interpolate({inputRange: [0, sweep], outputRange: ['0deg', `${sweep}deg`]}),
    }]}]}>
      <Svg width="100%" height="100%" viewBox="0 0 300 300">
        <Line x1={150} y1={150} x2={point(start, 111)[0]} y2={point(start, 111)[1]} stroke={c.needle} strokeWidth={3} strokeLinecap="round" />
        <Circle cx={150} cy={150} r={10} fill={c.hub} stroke={c.hubLine} strokeWidth={2} />
      </Svg>
    </Animated.View>
    <View pointerEvents="none" style={styles.reading}>
      <Text style={styles.number}>{Math.round(speed)}</Text>
      <Text style={styles.unit}>km/h</Text>
    </View>
  </View>;
}

const use_styles = themed(c => ({
  gauge: {width: '100%', height: '100%'},
  reading: {position: 'absolute', top: '61%', width: '100%', alignItems: 'center'},
  number: {color: c.dialInk, fontWeight: '800', fontSize: 32, fontVariant: ['tabular-nums'], includeFontPadding: false},
  unit: {color: c.mint, fontSize: 12},
}));
