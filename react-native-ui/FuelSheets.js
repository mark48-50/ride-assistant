import React, {useEffect, useState} from 'react';
import {KeyboardAvoidingView, Modal, NativeModules, Platform, Pressable, ScrollView, Text, TextInput, View} from 'react-native';
import {themed, useColors} from './theme';

const api = NativeModules.RideControls;
const items = [
  ['capacity', 'Tank capacity (L)'],
  ['economy', 'Steady mileage near 50 km/h (km/L)'],
  ['fast', 'Steady mileage at 70 km/h (km/L)'],
  ['price', 'Petrol price (₹/L)'],
  ['reminder', 'Remind me at (km left)'],
  ['level', 'Fuel in tank now (L), optional'],
];

function Field({label, value, onChange, error}) {
  const c = useColors();
  const styles = use_styles();
  return <View style={styles.field}>
    <Text style={styles.label}>{label}</Text>
    <TextInput accessibilityLabel={label} keyboardType="decimal-pad" selectTextOnFocus
      value={value} onChangeText={onChange} placeholder="0" placeholderTextColor={c.hint}
      style={styles.input} />
    {!!error && <Text accessibilityLiveRegion="polite" style={styles.error}>{error}</Text>}
  </View>;
}

function Choice({label, selected, onPress}) {
  const styles = use_styles();
  return <Pressable accessibilityRole="radio" accessibilityState={{selected}} onPress={onPress}
    style={[styles.choice, selected && styles.selected]}><Text style={[styles.choiceText, selected && styles.selectedText]}>{label}</Text></Pressable>;
}

const numeric = value => value.trim() === '' ? NaN : Number(value);

export default function FuelSheets({kind, onClose}) {
  const styles = use_styles();
  const [base, setBase] = useState(null);
  const [fields, setFields] = useState({});
  const [errors, setErrors] = useState({});
  const [learn, setLearn] = useState(false);
  const [byAmount, setByAmount] = useState(true);
  const [full, setFull] = useState(false);
  const [quantity, setQuantity] = useState('');
  const [message, setMessage] = useState('');
  useEffect(() => {
    if (!kind) return;
    let active = true;
    api.getFuelSettings().then(data => {
      if (!active) return;
      setBase(data);
      setFields(Object.fromEntries(items.map(([key]) => [key,
        key === 'level' && data.level < 0 ? '' : String(data[key])])));
      setLearn(data.learn);
      setErrors({});
      setMessage('');
      setQuantity('');
      setFull(false);
      setByAmount(true);
    }).catch(error => { if (active) setMessage(error.message || 'Could not load fuel settings.'); });
    return () => { active = false; };
  }, [kind]);
  const change = (key, value) => { setFields({...fields, [key]: value}); setErrors({...errors, [key]: ''}); };
  const saveSettings = async () => {
    const parsed = Object.fromEntries(items.map(([key]) => [key, numeric(fields[key] || '')]));
    const found = {};
    if (!(parsed.capacity > 0)) found.capacity = 'Enter a positive capacity';
    if (!(parsed.economy > 0 && parsed.economy <= 300)) found.economy = 'Enter valid km/L';
    if (!(parsed.fast > 0 && parsed.fast <= 300)) found.fast = 'Enter valid km/L';
    if (!(parsed.price > 0)) found.price = 'Enter a valid price';
    if (!(parsed.reminder > 0)) found.reminder = 'Enter a positive range';
    if (fields.level && !(parsed.level >= 0 && parsed.level <= parsed.capacity)) found.level = 'Enter fuel between 0 and tank capacity';
    if (!fields.level && base.level > parsed.capacity) found.level = 'Update the fuel level to fit the tank';
    setErrors(found);
    if (Object.keys(found).length) return;
    try {
      await api.saveFuelSettings({...parsed, level: fields.level ? parsed.level : -1, learn});
      setMessage('Saved');
    } catch (error) { setMessage(error.message || 'Could not save settings.'); }
  };
  const saveRefill = async () => {
    const qty = numeric(quantity), price = numeric(fields.price || ''), reminder = numeric(fields.reminder || '');
    const startingFuel = fields.level ? numeric(fields.level) : -1;
    if (!(qty > 0 && price > 0 && reminder > 0 && (startingFuel === -1 || startingFuel >= 0))) {
      setMessage('Enter a valid quantity, price, reminder and starting level.'); return;
    }
    try {
      const result = await api.logFuelRefill({quantity: qty, price, reminder, startingFuel, byAmount, fullTank: full});
      setMessage(result.message);
      setBase({...base, level: full ? base.capacity : Math.min(base.capacity, Math.max(0, base.level) + result.litres)});
      setQuantity('');
    } catch (error) { setMessage(error.message || 'Could not save refill.'); }
  };
  const litres = byAmount ? numeric(quantity) / numeric(fields.price || '') : numeric(quantity);
  return <Modal visible={!!kind} animationType="slide" transparent onRequestClose={onClose}>
    <KeyboardAvoidingView behavior={Platform.OS === 'ios' ? 'padding' : 'height'} style={styles.overlay}>
      <Pressable style={styles.scrim} onPress={onClose} accessibilityLabel="Close fuel sheet" />
      <View style={styles.sheet}>
        <View style={styles.header}><Text style={styles.title}>{kind === 'settings' ? 'Fuel and mileage' : 'Log refill'}</Text>
          <Pressable accessibilityRole="button" accessibilityLabel="Close" onPress={onClose} style={styles.close}><Text style={styles.closeText}>×</Text></Pressable></View>
        <ScrollView keyboardShouldPersistTaps="handled" contentContainerStyle={styles.content}>
          {base && kind === 'settings' ? <>
            <Text style={styles.hint}>Tank bar, range and refill reminder use these values.</Text>
            <Text style={styles.label}>Do you know your bike's mileage?</Text>
            <View style={styles.choices}><Choice label="I know it" selected={!learn} onPress={() => setLearn(false)} />
              <Choice label="Learn it from my fills" selected={learn} onPress={() => setLearn(true)} /></View>
            {learn && <Text style={styles.hint}>Two fills to the top, at least 30 km apart, teach the bike's mileage.</Text>}
            {items.map(([key, label]) => <Field key={key} label={label} value={fields[key]} onChange={value => change(key, value)} error={errors[key]} />)}
            <Pressable accessibilityRole="button" onPress={saveSettings} style={styles.primary}><Text style={styles.primaryText}>Save settings</Text></Pressable>
            <Text style={styles.section}>How to use</Text>
            <Text style={styles.hint}>Enter tank capacity and the fuel currently in the tank. Ride Assistant estimates range from the mileage figures above. To learn mileage, choose “Learn it from my fills”, log a fill to the top, ride at least 30 km, then log the next fill to the top. Amount paid is divided by price per litre; choose Litres to use the pump reading directly.</Text>
          </> : base && <>
            <View style={styles.choices}><Choice label="Amount" selected={byAmount} onPress={() => { setByAmount(true); setQuantity(''); }} />
              <Choice label="Litres" selected={!byAmount} onPress={() => { setByAmount(false); setQuantity(''); }} /></View>
            <Field label={byAmount ? 'Amount paid (₹)' : 'Litres added'} value={quantity} onChange={setQuantity} />
            <Field label="Petrol price (₹/L)" value={fields.price} onChange={value => change('price', value)} />
            {base.level < 0 && <Field label="Fuel in tank before refill (L), optional" value={fields.level} onChange={value => change('level', value)} />}
            <Field label="Remind me at (km left)" value={fields.reminder} onChange={value => change('reminder', value)} />
            <Text style={styles.hint}>Fuel added: {Number.isFinite(litres) && litres > 0 ? litres.toFixed(2) + ' L' : '— L'}</Text>
            <View style={styles.choices}><Choice label="Not full" selected={!full} onPress={() => setFull(false)} />
              <Choice label="Filled to the top" selected={full} onPress={() => setFull(true)} /></View>
            <Pressable accessibilityRole="button" onPress={saveRefill} style={styles.primary}><Text style={styles.primaryText}>Save refill</Text></Pressable>
          </>}
          {!!message && <Text accessibilityLiveRegion="polite" style={styles.message}>{message}</Text>}
        </ScrollView>
      </View>
    </KeyboardAvoidingView>
  </Modal>;
}

const use_styles = themed(c => ({
  overlay: {flex: 1, justifyContent: 'flex-end'}, scrim: {position: 'absolute', top: 0, bottom: 0, left: 0, right: 0, backgroundColor: c.scrimStrong},
  sheet: {maxHeight: '88%', backgroundColor: c.panel, borderTopLeftRadius: 24, borderTopRightRadius: 24, borderWidth: 1, borderColor: c.line},
  header: {flexDirection: 'row', alignItems: 'center', justifyContent: 'space-between', paddingLeft: 20, paddingRight: 12, paddingTop: 12},
  title: {color: c.inkBlue, fontSize: 24, fontWeight: '700'}, close: {width: 48, height: 48, alignItems: 'center', justifyContent: 'center'}, closeText: {color: c.inkBlue, fontSize: 30},
  content: {paddingHorizontal: 20, paddingBottom: 36, gap: 12}, field: {gap: 5}, label: {color: c.mutedBlue, fontSize: 14},
  input: {minHeight: 48, color: c.inkBlue, fontSize: 17, borderRadius: 10, borderWidth: 1, borderColor: c.line, paddingHorizontal: 12},
  error: {color: c.danger, fontSize: 13}, hint: {color: c.mutedBlue, fontSize: 13, lineHeight: 20}, section: {color: c.inkBlue, fontSize: 19, fontWeight: '700', marginTop: 8},
  choices: {flexDirection: 'row', gap: 8}, choice: {flex: 1, minHeight: 48, borderRadius: 24, borderWidth: 1, borderColor: c.line, justifyContent: 'center', alignItems: 'center', paddingHorizontal: 6},
  selected: {backgroundColor: c.chosen, borderColor: c.mint}, choiceText: {color: c.mutedBlue, textAlign: 'center', fontSize: 13}, selectedText: {color: c.inkBlue, fontWeight: '700'},
  primary: {minHeight: 52, borderRadius: 14, backgroundColor: c.mint, alignItems: 'center', justifyContent: 'center', marginTop: 4}, primaryText: {color: c.onAccentDeep, fontSize: 17, fontWeight: '700'},
  message: {color: c.mint, fontSize: 14, lineHeight: 20},
}));
