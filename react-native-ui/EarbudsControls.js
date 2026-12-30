import React from 'react';
import {Text, View} from 'react-native';
import {themed, useColors} from './theme';
import LottieIcon from './LottieIcon';

/** Name of the connected earbuds or headphones, so it is clear why music controls are available. */
export default function EarbudsControls({buds = {}, compact = false}) {
  const c = useColors();
  const styles = use_styles();
  if (!buds.device) return null;
  return <View style={styles.heading}>
    <LottieIcon name="EARBUDS" size={compact ? 20 : 28} color={c.mint} />
    <View style={styles.labels}>
      <Text numberOfLines={2} style={[styles.device, compact && styles.deviceCompact]}>{buds.device}</Text>
      {!compact && <Text style={styles.volume}>Media volume: {buds.volume || 0}%</Text>}
    </View>
  </View>;
}

const use_styles = themed(c => ({
  heading: {flexDirection: 'row', alignItems: 'center', gap: 7, paddingVertical: 4},
  labels: {flex: 1},
  device: {color: c.ink, fontSize: 15, fontWeight: '700'},
  deviceCompact: {fontSize: 12},
  volume: {color: c.muted, fontSize: 11},
}));
