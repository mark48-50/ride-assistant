import React, {useEffect, useState} from 'react';
import {NativeModules, Pressable, Text, TextInput, View} from 'react-native';
import {useColors} from './theme';

const send = command => NativeModules.RideControls.action(`settings:mileage:${command}`);

export const METHODS = [
  {key: 'tank', label: 'Full tank refill', result: 'Measured',
    how: 'Fill the tank to the brim, then start. After about 1 L, refill to the same brim at the same pump and enter the litres it shows.'},
  {key: 'measured', label: 'Measured amounts', result: 'Measured',
    how: 'Enter the fuel you measured yourself (measuring jar or drained tank) at the start and again at the end.'},
  {key: 'approx', label: 'Approximate', result: 'Estimated',
    how: 'Enter roughly how much fuel you used. The result is marked as estimated.'},
];

// The form lives in the Settings screen so typed values survive rotation and layout changes.
export function useMileageForm(active) {
  const [method, setMethod] = useState(0);
  const [amount, setAmount] = useState('');
  const [confirmCancel, setConfirmCancel] = useState(false);
  useEffect(() => { setAmount(''); setConfirmCancel(false); }, [!!active]);
  return {method, setMethod, amount, setAmount, confirmCancel, setConfirmCancel};
}

export default function MileageCard({test = {}, riding, form}) {
  const c = useColors();
  const ink = {color: c.ink, fontSize: 15, fontWeight: '700'};
  const hint = {color: c.muted, fontSize: 12};
  const active = !!test.active;
  const method = active ? METHODS.find(m => m.key === test.method) || METHODS[0] : METHODS[form.method];
  const startField = !active && method.key === 'measured';
  const endField = active;
  const fieldLabel = startField ? 'Fuel in the tank now (litres)'
    : method.key === 'tank' ? 'Litres added to reach full'
    : method.key === 'measured' ? 'Fuel left in the tank now (litres)' : 'Approximate litres used';
  const button = (label, onPress, primary, disabled) => <Pressable accessibilityRole="button" disabled={disabled}
    accessibilityState={{disabled: !!disabled}} onPress={onPress}
    style={{flexGrow: 1, minHeight: 48, borderRadius: 10, alignItems: 'center', justifyContent: 'center', paddingHorizontal: 14,
      borderWidth: 1, borderColor: primary ? c.accent : c.lineCard, backgroundColor: primary ? c.accent : 'transparent',
      opacity: disabled ? 0.45 : 1}}>
    <Text style={{color: primary ? c.onAccent : c.ink, fontWeight: '700'}}>{label}</Text>
  </Pressable>;
  const submit = () => {
    form.setConfirmCancel(false);
    if (active) send(`finish:${form.amount.trim()}`);
    else send(`start:${method.key}:${startField ? form.amount.trim() : ''}`);
    // A rejected entry keeps the text; the native side reports success by changing `active`.
  };
  return <View nativeID={`ra:${test.layout}:mileage`} collapsable={false}
    style={{backgroundColor: c.card, borderRadius: 16, padding: 16, gap: 10, marginBottom: 8}}>
    <Text style={{color: c.ink, fontSize: 14, fontWeight: '800', letterSpacing: 2}}>MILEAGE TEST</Text>
    <Text accessibilityLiveRegion="polite" style={ink}>
      {active ? `Running · ${Number(test.km || 0).toFixed(2)} km recorded` : 'Not running'}</Text>
    {active ? <Text style={hint}>
      Method: {method.label}{test.method === 'measured' ? ` · started with ${Number(test.startLitres).toFixed(2)} L` : ''}. Open
      Ride and slide to start recording. Distance counts only while a ride is recording. After about 1 L, stop, end the
      ride, then come back here.</Text> : null}
    {!active ? <View style={{flexDirection: 'row', flexWrap: 'wrap', gap: 8}}>
      {METHODS.map((m, index) => <Pressable key={m.key} accessibilityRole="radio"
        accessibilityState={{selected: form.method === index}}
        onPress={() => { form.setMethod(index); form.setAmount(''); }}
        style={{minHeight: 48, justifyContent: 'center', paddingHorizontal: 12, borderRadius: 10, borderWidth: 1,
          borderColor: form.method === index ? c.accent : c.lineCard}}>
        <Text style={{color: form.method === index ? c.mint : c.ink, fontWeight: '700', fontSize: 13}}>{m.label}</Text>
      </Pressable>)}
    </View> : null}
    <Text style={hint}>{method.how}</Text>
    {startField || endField ? <TextInput accessibilityLabel={fieldLabel} placeholder={fieldLabel}
      placeholderTextColor={c.muted} keyboardType="decimal-pad" value={form.amount} onChangeText={form.setAmount}
      style={{minHeight: 48, borderWidth: 1, borderColor: c.lineCard, borderRadius: 10, paddingHorizontal: 12, color: c.ink}} /> : null}
    {test.error ? <Text accessibilityLiveRegion="polite" style={{color: c.danger, fontSize: 13}}>{test.error}</Text> : null}
    <View style={{flexDirection: 'row', flexWrap: 'wrap', gap: 8}}>
      {button(active ? 'Stop and calculate' : 'Start mileage test', submit, true, riding)}
      {active ? button('Open Ride', () => send('ride')) : null}
      {active ? button(form.confirmCancel ? 'Tap again to discard' : 'Cancel test', () => {
        if (!form.confirmCancel) { form.setConfirmCancel(true); return; }
        form.setConfirmCancel(false); form.setAmount(''); send('cancel');
      }) : null}
    </View>
    {riding ? <Text style={hint}>End the current ride to {active ? 'finish' : 'start'} a test.</Text> : null}
    {!active && test.result ? <Text accessibilityLiveRegion="polite" style={[ink, {fontSize: 13}]}>{test.result}</Text> : null}
  </View>;
}
