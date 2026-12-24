import React, {useEffect, useRef} from 'react';
import {AccessibilityInfo, Animated, NativeModules, Pressable, Text, View} from 'react-native';
import {themed, useColors} from './theme';
import LottieIcon from './LottieIcon';

const modes = [{id: 8, label: 'ANC', command: 'anc'},
  {id: 1, label: 'Normal', command: 'normal'},
  {id: 2, label: 'Transparency', command: 'transparency'}];
const command = name => NativeModules.RideControls.action(`buds:${name}`);

function Mode({mode, selected, pending, enabled}) {
  const styles = use_styles();
  const opacity = useRef(new Animated.Value(1)).current;
  useEffect(() => {
    let active = true;
    let loop;
    AccessibilityInfo.isReduceMotionEnabled().then(reduce => {
      if (!active || reduce || !pending) return;
      loop = Animated.loop(Animated.sequence([
        Animated.timing(opacity, {toValue: 0.48, duration: 450, useNativeDriver: true}),
        Animated.timing(opacity, {toValue: 1, duration: 450, useNativeDriver: true}),
      ]));
      loop.start();
    });
    return () => { active = false; if (loop) loop.stop(); opacity.setValue(1); };
  }, [pending, opacity]);
  return <Pressable accessibilityRole="button" accessibilityLabel={`${mode.label} mode`}
    accessibilityState={{disabled: !enabled, selected}} disabled={!enabled}
    onPress={() => command(mode.command)} style={[styles.mode,
      selected && styles.selected, !enabled && styles.disabled]}>
    <Animated.Text style={[styles.modeText, (selected || pending) && styles.activeText,
      {opacity}]}>{mode.label}</Animated.Text>
  </Pressable>;
}

export default function EarbudsControls({buds = {}, light = false}) {
  const c = useColors();
  const MINT = c.mint;
  const MUTED = c.muted;
  const styles = use_styles();
  const connected = !!buds.connected;
  return <View style={styles.block}>
    <View style={styles.heading}>
      <LottieIcon name="EARBUDS" size={28} color={connected ? MINT : MUTED} />
      <View style={styles.labels}>
        <Text numberOfLines={2} style={[styles.device, false]}>{buds.device || 'No earbuds connected'}</Text>
        <Text style={[styles.volume, false]}>Media volume: {buds.volume || 0}%</Text>
      </View>
      <Pressable accessibilityRole="switch" accessibilityLabel="Automatic earbuds mode"
        accessibilityState={{checked: !!buds.auto, disabled: !connected}}
        disabled={!connected} onPress={() => command('auto')}
        style={[styles.auto, buds.auto && styles.autoOn, !connected && styles.disabled]}>
        <View style={[styles.dot, buds.auto && styles.dotOn]} />
        <Text style={styles.autoText}>{buds.auto ? 'Auto on' : 'Auto off'}</Text>
      </Pressable>
    </View>
    <View style={styles.group}>
      {modes.map(mode => <Mode key={mode.id} mode={mode} enabled={connected}
        selected={buds.mode === mode.id} pending={buds.pending === mode.id} />)}
    </View>
    {buds.pulse ? <Text accessibilityLiveRegion="polite" style={styles.pulse}>{buds.pulse}</Text> : null}
    {buds.permission ? <Pressable accessibilityRole="button" onPress={() => command('permission')}
      style={styles.permission}><Text style={styles.permissionText}>Allow Nearby devices</Text></Pressable> : null}
  </View>;
}

const use_styles = themed(c => ({
  block: {minHeight: 142, paddingTop: 12, gap: 8},
  heading: {flexDirection: 'row', alignItems: 'center', gap: 7},
  icon: {fontSize: 25},
  labels: {flex: 1},
  device: {color: c.ink, fontSize: 15, fontWeight: '700'},
  volume: {color: c.muted, fontSize: 11},
  auto: {minHeight: 48, minWidth: 96, paddingHorizontal: 8, borderRadius: 24,
    borderWidth: 1, borderColor: c.lineBuds, backgroundColor: c.chip, flexDirection: 'row', alignItems: 'center', gap: 7},
  autoOn: {borderColor: c.mint},
  dot: {height: 17, width: 17, borderRadius: 9, backgroundColor: c.dotIdle},
  dotOn: {backgroundColor: c.mint},
  autoText: {color: c.ink, fontSize: 12, fontWeight: '700'},
  group: {height: 52, borderRadius: 27, backgroundColor: c.segment, borderWidth: 1,
    borderColor: c.lineBuds, flexDirection: 'row', padding: 3},
  mode: {flex: 1, alignItems: 'center', justifyContent: 'center', borderRadius: 23},
  selected: {backgroundColor: c.segmentOn, borderWidth: 1, borderColor: c.mint},
  disabled: {opacity: 0.4},
  modeText: {color: c.ink, fontSize: 12, fontWeight: '600'},
  activeText: {color: c.mint},
  pulse: {color: c.mint, fontSize: 12},
  permission: {minHeight: 48, justifyContent: 'center', alignItems: 'center', borderRadius: 10,
    borderWidth: 1, borderColor: c.lineBuds},
  permissionText: {color: c.mint, fontSize: 13},
}));
