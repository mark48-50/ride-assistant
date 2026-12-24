import React, {useEffect, useState} from 'react';
import About from './About';
import {NativeModules, Pressable, ScrollView, Text, View} from 'react-native';
import {themed, useColors, useLight} from './theme';
import LottieIcon from './LottieIcon';

const action = value => NativeModules.RideControls.action(`settings:${value}`);

// Drawn here: React Native's Switch needs an AppCompat theme this activity does not use.
function Toggle({value, disabled, onValueChange, accessibilityLabel}) {
  const styles = use_styles();
  return <Pressable accessibilityRole="switch" accessibilityLabel={accessibilityLabel}
    accessibilityState={{checked: value, disabled}} disabled={disabled}
    onPress={() => onValueChange(!value)} style={styles.toggleTarget}>
    <View style={[styles.track, value && styles.trackOn]}>
      <View style={[styles.thumb, value && styles.thumbOn]} />
    </View>
  </Pressable>;
}

export default function RideSettings({theme = 0}) {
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
  return <ScrollView style={{backgroundColor: c.bgSettings}}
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
      <Toggle accessibilityLabel="Animated icons" value={animateIcons === true}
        disabled={animateIcons === null || iconSettingBusy} onValueChange={changeIconMotion} />
    </View>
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
