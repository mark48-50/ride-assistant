import MileageCard, {useMileageForm} from './MileageCard';
import React, {useEffect, useState} from 'react';
import About from './About';
import {NativeModules, Pressable, ScrollView, Text, View, useWindowDimensions} from 'react-native';
import {themed, useColors, useLight} from './theme';
import LottieIcon from './LottieIcon';

const action = value => NativeModules.RideControls.action(`settings:${value}`);

// Drawn here: React Native's Switch needs an AppCompat theme this activity does not use.
function Toggle({value, disabled, onValueChange, accessibilityLabel, knob}) {
  const styles = use_styles();
  return <Pressable accessibilityRole="switch" accessibilityLabel={accessibilityLabel}
    accessibilityState={{checked: value, disabled}} disabled={disabled}
    onPress={() => onValueChange(!value)} style={styles.toggleTarget}>
    <View style={[styles.track, value && styles.trackOn]}>
      <View style={[styles.thumb, value && styles.thumbOn, value && knob && {backgroundColor: knob}]} />
    </View>
  </Pressable>;
}


const GPS_MODES = ['Balanced', 'High accuracy', 'Performance'];

function Segments({choices, selected, disabled, onSelect}) {
  const c = useColors();
  return <View style={{flexDirection: 'row', borderWidth: 1, borderColor: c.lineCard, borderRadius: 10,
    overflow: 'hidden', opacity: disabled ? 0.45 : 1}}>
    {choices.map((label, index) => <Pressable key={label} accessibilityRole="button" disabled={disabled}
      accessibilityState={{selected: selected === index, disabled}} onPress={() => onSelect(index)}
      style={{flex: 1, minHeight: 48, alignItems: 'center', justifyContent: 'center',
        borderLeftWidth: index ? 1 : 0, borderColor: c.lineCard,
        backgroundColor: selected === index ? c.accent : 'transparent'}}>
      <Text numberOfLines={1} adjustsFontSizeToFit
        style={{color: selected === index ? c.onAccent : c.ink, fontWeight: '700', fontSize: 13}}>{label}</Text>
    </Pressable>)}
  </View>;
}

export default function RideSettings({theme = 0, gpsMode = 1, riding = false, mileage = {}}) {
  const mileageForm = useMileageForm(mileage.active);
  const {width, height} = useWindowDimensions();
  const landscape = width > height;
  const light = useLight();
  const [about, setAbout] = useState(false);
  const [animateIcons, setAnimateIcons] = useState(null);
  const [iconSettingBusy, setIconSettingBusy] = useState(false);
  useEffect(() => {
    let active = true;
    NativeModules.RideControls.getIconAnimationsEnabled().then(value => {
      if (active) setAnimateIcons(value);
    }, () => { if (active) setAnimateIcons(true); });
    return () => { active = false; };
  }, []);
  const changeIconMotion = enabled => {
    setIconSettingBusy(true);
    NativeModules.RideControls.setIconAnimationsEnabled(enabled).then(value => {
      setAnimateIcons(value);
      setIconSettingBusy(false);
    }, () => setIconSettingBusy(false));
  };
  const c = useColors();
  const styles = use_styles();
  const ink = c.ink;
  const muted = c.muted;
  const panel = c.card;
  if (landscape) {
    const card = {flex: 1, backgroundColor: panel, borderRadius: 16, padding: 16, gap: 8};
    const caps = {color: ink, fontSize: 14, fontWeight: '800', letterSpacing: 2};
    const rule = {height: 1, backgroundColor: c.lineCard};
    const name = {color: ink, fontSize: 15, fontWeight: '700'};
    const hint = {color: muted, fontSize: 12};
    const link = {minHeight: 48, justifyContent: 'center', paddingHorizontal: 4};
    return <ScrollView keyboardShouldPersistTaps="handled" style={{backgroundColor: c.bgSettings}} contentContainerStyle={{padding: 14, gap: 12}}>
      <Text accessibilityRole="header" style={{fontSize: 28, fontWeight: '800', color: ink}}>Settings</Text>
      <View style={{flexDirection: 'row', gap: 12}}>
        <View nativeID="ra:L:display" collapsable={false} style={card}>
          <Text style={caps}>DISPLAY</Text><View style={rule} />
          <View><Text style={name}>Theme</Text><Text style={hint}>Choose the app theme</Text></View>
          <Segments choices={['System', 'Dark', 'Light']} selected={theme} onSelect={index => action(`theme:${index}`)} />
          <View style={rule} />
          <View style={{flexDirection: 'row', alignItems: 'center'}}>
            <View style={styles.rowText}><Text style={name}>Animated icons</Text>
              <Text style={hint}>Use subtle icon animations in the app</Text></View>
            <Toggle accessibilityLabel="Animated icons" knob="#fff" value={animateIcons === true}
              disabled={animateIcons === null || iconSettingBusy} onValueChange={changeIconMotion} />
          </View>
        </View>
        <View nativeID="ra:L:gps" collapsable={false} style={card}>
          <Text style={caps}>RIDE & GPS</Text><View style={rule} />
          <View><Text style={name}>GPS mode</Text>
            <Text style={hint}>{riding ? 'End the ride to change GPS mode' : 'Balance accuracy, battery use, and performance'}</Text></View>
          <Segments choices={GPS_MODES} selected={gpsMode} disabled={riding} onSelect={index => action(`gps:${index}`)} />
          <View style={rule} />
          <Pressable accessibilityRole="button" onPress={() => action('fuel')}
            style={{minHeight: 48, flexDirection: 'row', alignItems: 'center', gap: 12}}>
            <LottieIcon name="FUEL" size={24} color={ink} />
            <Text style={[name, {flex: 1}]}>Fuel setup</Text>
            <Text style={{color: ink, fontSize: 24}}>›</Text>
          </Pressable>
        </View>
      </View>
      <MileageCard test={{...mileage, layout: 'L'}} riding={riding} form={mileageForm} />
      <View style={{flexDirection: 'row', flexWrap: 'wrap', gap: 20}}>
        <Pressable accessibilityRole="button" onPress={() => action('tutorial')} style={link}>
          <Text style={{color: c.mint}}>Show the welcome tutorial again</Text>
        </Pressable>
        <Pressable accessibilityRole="button" onPress={() => setAbout(true)} style={link}>
          <Text style={{color: c.mint}}>About</Text>
        </Pressable>
      </View>
      {about && <About onClose={() => setAbout(false)} />}
    </ScrollView>;
  }
  return <ScrollView keyboardShouldPersistTaps="handled" style={{backgroundColor: c.bgSettings}}
    contentContainerStyle={styles.body}>
    <Text accessibilityRole="header" style={[styles.title, {color: ink}]}>Settings</Text>
    <Text style={[styles.section, {color: muted}]}>DISPLAY</Text>
    <View style={[styles.row, {backgroundColor: c.card}]}>
      <View style={styles.rowText}><Text style={[styles.label, {color: c.ink}]}>Use system theme</Text>
        <Text style={[styles.description, {color: c.muted}]}>Follow your phone's light or dark setting</Text></View>
      <Toggle accessibilityLabel="Use system theme" value={theme === 0}
        onValueChange={on => action(`theme:${on ? 0 : light ? 2 : 1}`)} />
    </View>
    <View style={[styles.row, {backgroundColor: c.card}, theme === 0 && styles.disabled]}>
      <View style={styles.rowText}><Text style={[styles.label, {color: c.ink}]}>Dark mode</Text></View>
      <Toggle accessibilityLabel="Dark mode" value={!light} disabled={theme === 0}
        onValueChange={on => action(`theme:${on ? 1 : 2}`)} />
    </View>
    <View style={[styles.row, {backgroundColor: c.card}]}>
      <View style={styles.rowText}><Text style={[styles.label, {color: c.ink}]}>Animated icons</Text>
        <Text style={[styles.description, {color: c.muted}]}>Keep icon motion on while the app is open</Text></View>
      <Toggle accessibilityLabel="Animated icons" knob="#fff" value={animateIcons === true}
        disabled={animateIcons === null || iconSettingBusy} onValueChange={changeIconMotion} />
    </View>
    <MileageCard test={{...mileage, layout: 'P'}} riding={riding} form={mileageForm} />
    <Pressable accessibilityRole="button" onPress={() => action('fuel')}
      style={[styles.row, {backgroundColor: panel}]}>
      <View><Text style={[styles.label, {color: ink}]}>Fuel and mileage</Text>
        <Text style={[styles.description, {color: muted}]}>Tank, current level and learning</Text></View>
      <LottieIcon name="BACK" size={22} style={{transform: [{rotate: '180deg'}]}} />
    </Pressable>
    <Pressable accessibilityRole="button" onPress={() => action('tutorial')}
      style={[styles.row, {backgroundColor: panel}]}>
      <Text style={[styles.label, {color: ink}]}>Show the welcome tutorial again</Text>
      <LottieIcon name="BACK" size={22} style={{transform: [{rotate: '180deg'}]}} />
    </Pressable>
    <Pressable accessibilityRole="button" onPress={() => setAbout(true)}
      style={[styles.row, {backgroundColor: c.card}]}>
      <Text style={[styles.label, {color: c.ink}]}>About</Text>
      <LottieIcon name="BACK" size={22} style={{transform: [{rotate: '180deg'}]}} />
    </Pressable>
    {about && <About onClose={() => setAbout(false)} />}
  </ScrollView>;
}

const use_styles = themed(c => ({
  body: {padding: 20, paddingTop: 28, paddingBottom: 36, gap: 8},
  title: {fontSize: 32, fontWeight: '800', marginBottom: 24},
  section: {fontSize: 12, fontWeight: '800', letterSpacing: 1, marginBottom: 10},
  label: {fontSize: 18, fontWeight: '700'},
  description: {fontSize: 13},
  rowText: {flex: 1, paddingRight: 12}, disabled: {opacity: 0.45},
  row: {minHeight: 72, borderRadius: 14, paddingHorizontal: 16, paddingVertical: 12,
    flexDirection: 'row', alignItems: 'center', justifyContent: 'space-between', marginBottom: 8},
  toggleTarget: {minWidth: 56, minHeight: 48, alignItems: 'center', justifyContent: 'center'},
  track: {width: 52, height: 30, borderRadius: 15, padding: 3, backgroundColor: c.barTrack},
  trackOn: {backgroundColor: c.accent},
  thumb: {width: 24, height: 24, borderRadius: 12, backgroundColor: c.muted},
  thumbOn: {backgroundColor: c.onAccent, transform: [{translateX: 22}]},
  chevron: {fontSize: 28, color: c.accent},
}));
