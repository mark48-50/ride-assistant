import React, {useState} from 'react';
import {KeyboardAvoidingView, Modal, Pressable, ScrollView, Text, TextInput, View} from 'react-native';
import {themed, useColors} from './theme';

const fields = {
  converter: ['Speed (km/h)'],
  planner: ['Distance (km)', 'Average speed (km/h)', 'Breaks (minutes, optional)'],
  average: ['Section distance (km)', 'Elapsed time including stops (minutes)', 'Speed limit (km/h)'],
  speedometer: ['Dashboard speed (km/h)'],
};
const titles = {converter: 'Speed and pace converter', planner: 'Trip planner',
  average: 'Average speed check', speedometer: 'Dash vs GPS'};
const valid = value => value.trim() !== '' && Number.isFinite(Number(value)) && Number(value) >= 0;
const pace = seconds => {
  const total = Math.round(seconds);
  return `${Math.floor(total / 60)}:${String(total % 60).padStart(2, '0')}`;
};

export function calculateTool(kind, values, now = Date.now(), gpsSpeed = null) {
  const first = values[0] || '';
  if (!valid(first)) return 'Enter a valid number.';
  const value = Number(first);
  if (kind === 'converter') {
    return `${(value / 1.609344).toFixed(2)} mph · ${(value / 1.852).toFixed(2)} knots\n${
      value === 0 ? 'Pace unavailable at zero speed' : `${pace(3600 / value)} /km · ${pace(3600 * 1.609344 / value)} /mi`}`;
  }
  if (kind === 'planner') {
    if (!valid(values[1] || '') || Number(values[1]) <= 0 ||
        (values[2] && !valid(values[2]))) return 'Enter a positive average speed and valid break time.';
    const minutes = value / Number(values[1]) * 60 + Number(values[2] || 0);
    const date = new Date(now + Math.round(minutes * 60000));
    const hour = date.getHours();
    const arrival = `${hour % 12 || 12}:${String(date.getMinutes()).padStart(2, '0')} ${hour < 12 ? 'am' : 'pm'}`;
    return `${Math.round(minutes)} min · Arrival ${arrival}`;
  }
  if (kind === 'average') {
    if (!valid(values[1] || '') || Number(values[1]) <= 0 ||
        !valid(values[2] || '') || Number(values[2]) <= 0) {
      return 'Enter distance, elapsed time and speed limit.';
    }
    const average = value * 60 / Number(values[1]);
    const delta = average - Number(values[2]);
    return `Average: ${average.toFixed(1)} km/h · ${delta >= 0 ? '+' : ''}${delta.toFixed(1)} km/h vs limit`;
  }
  if (kind === 'speedometer') {
    if (gpsSpeed == null || !Number.isFinite(gpsSpeed)) return 'A fresh, reliable GPS speed is needed.';
    const difference = value - gpsSpeed;
    return `Captured GPS: ${gpsSpeed.toFixed(1)} km/h\nDash minus GPS: ${difference >= 0 ? '+' : ''}${difference.toFixed(1)} km/h`;
  }
  return '';
}

export default function ToolCalculators({kind, onClose, light, gpsSpeed}) {
  const c = useColors();
  const styles = use_styles();
  const [values, setValues] = useState(['', '', '']);
  const [result, setResult] = useState('');
  const ink = c.ink;
  const muted = c.muted;
  return <Modal transparent visible={!!kind} animationType="fade" onRequestClose={onClose}>
    <KeyboardAvoidingView style={styles.backdrop} behavior="height">
      <View style={[styles.dialog, {backgroundColor: c.card}]}>
        <Text accessibilityRole="header" style={[styles.title, {color: ink}]}>{titles[kind] || 'Tool'}</Text>
        <ScrollView keyboardShouldPersistTaps="handled" contentContainerStyle={styles.fields}>
          {(fields[kind] || []).map((name, index) => <View key={name}>
            <Text style={[styles.label, {color: muted}]}>{name}</Text>
            <TextInput accessibilityLabel={name} keyboardType="decimal-pad" value={values[index]}
              onChangeText={text => {const next = [...values]; next[index] = text; setValues(next); setResult('');}}
              style={[styles.input, {color: ink, borderColor: muted}]} />
          </View>)}
          {!!result && <Text accessibilityLiveRegion="polite" style={[styles.result, {color: ink}]}>{result}</Text>}
        </ScrollView>
        <Pressable accessibilityRole="button" onPress={() => setResult(calculateTool(kind, values, Date.now(), gpsSpeed))}
          style={styles.primary}><Text style={styles.primaryText}>Calculate</Text></Pressable>
        <Pressable accessibilityRole="button" onPress={onClose} style={[styles.close, {borderColor: muted}]}>
          <Text style={[styles.closeText, {color: ink}]}>Close</Text></Pressable>
      </View>
    </KeyboardAvoidingView>
  </Modal>;
}

const use_styles = themed(c => ({
  backdrop: {flex: 1, justifyContent: 'center', padding: 18, backgroundColor: c.scrim},
  dialog: {borderRadius: 18, padding: 18, gap: 14, maxHeight: '88%'},
  title: {fontSize: 22, fontWeight: '800'},
  fields: {gap: 12},
  label: {fontSize: 13, marginBottom: 4},
  input: {minHeight: 52, borderWidth: 1, borderRadius: 10, paddingHorizontal: 12, fontSize: 18},
  result: {fontSize: 17, fontWeight: '700', lineHeight: 24, marginTop: 10},
  primary: {minHeight: 50, borderRadius: 12, backgroundColor: c.accent, alignItems: 'center', justifyContent: 'center'},
  primaryText: {color: c.onAccent, fontSize: 16, fontWeight: '800'},
  close: {minHeight: 48, borderRadius: 12, borderWidth: 1, alignItems: 'center', justifyContent: 'center'},
  closeText: {fontSize: 15, fontWeight: '700'},
}));
