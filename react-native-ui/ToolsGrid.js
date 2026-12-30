import React, {useEffect, useState} from 'react';
import {Modal, NativeModules, Pressable, ScrollView, Text, useWindowDimensions, View} from 'react-native';
import ToolCalculators from './ToolCalculators';
import LottieIcon from './LottieIcon';
import {themed, useColors} from './theme';

const tools = [
  {id: 'gps', icon: 'GPS', title: 'GPS diagnostics', description: 'Location and signal'},
  {id: 'converter', icon: 'CONVERTER', title: 'Speed converter', description: 'Speed and pace'},
  {id: 'planner', icon: 'PLANNER', title: 'Trip planner', description: 'Travel time and arrival'},
  {id: 'performance', icon: 'TIMER', title: 'Performance timer', description: 'Acceleration and distance'},
  {id: 'statistics', icon: 'RIDE_DATA', title: 'Ride statistics', description: 'Trends and records'},
  {id: 'average', icon: 'AVERAGE', title: 'Average speed check', description: 'Distance and elapsed time'},
  {id: 'speedometer', icon: 'SPEEDOMETER', title: 'Speedometer check', description: 'Dashboard vs GPS'},
  {id: 'gforce', icon: 'G_FORCE', title: 'G-force meter', description: 'Acceleration and braking'},
];

const open = id => NativeModules.RideControls.action(`tools:${id}`);

export default function ToolsGrid({light = false, gpsState = 'Waiting for GPS',
  gpsMode = 'Balanced', gpsModeIndex = 0, gpsDetails = '', gpsModeLocked = false}) {
  const c = useColors();
  const styles = use_styles();
  const {width, height} = useWindowDimensions();
  const portrait = height >= width;
  const tileSize = Math.floor((width - 40) / 2);
  const [dialog, setDialog] = useState(null);
  const [calculator, setCalculator] = useState(null);
  const [nativeData, setNativeData] = useState(null);
  const [liveData, setLiveData] = useState(null);
  useEffect(() => {
    if (dialog !== 'performance' && dialog !== 'gforce') return;
    let active = true;
    const refresh = () => NativeModules.RideControls.liveTool('snapshot', dialog).then(
      value => {if (active) setLiveData(value);},
      () => {if (active) setLiveData({text: 'Sensor data unavailable.'});});
    NativeModules.RideControls.liveTool('open', dialog).then(value => {
      if (active) setLiveData(value);
    });
    const timer = setInterval(refresh, 150);
    return () => {active = false; clearInterval(timer);
      NativeModules.RideControls.liveTool('close', dialog).catch(() => {});};
  }, [dialog]);
  const run = id => {
    if (id === 'gps' || id === 'mode') setDialog(id);
    else if (id === 'converter' || id === 'planner' || id === 'average') setCalculator(id);
    else if (id === 'statistics' || id === 'speedometer') {
      NativeModules.RideControls.getToolSnapshot(id).then(value => {
        setNativeData(value);
        if (id === 'statistics' || value.error) setDialog(id);
        else setCalculator(id);
      }, () => {setNativeData({error: 'Could not read the tool data.'}); setDialog(id);});
    }
    else if (id === 'performance' || id === 'gforce') {setLiveData(null); setDialog(id);}
    else open(id);
  };
  const foreground = c.ink;
  const muted = c.muted;
  const surface = c.card;
  return <ScrollView style={{backgroundColor: c.bgTools}}
    contentContainerStyle={styles.content}>
    <Text accessibilityRole="header" style={[styles.title, {color: foreground}]}>Tools</Text>
    <View style={styles.grid}>
      {tools.map(tool => <Pressable key={tool.id} accessibilityRole="button"
        accessibilityLabel={tool.title} accessibilityHint={tool.description}
        onPress={() => run(tool.id)} style={[styles.card, {backgroundColor: surface},
          portrait ? {width: tileSize, height: tileSize, flexDirection: 'column',
            alignItems: 'flex-start', justifyContent: 'space-between'} : {width: '23.5%'}]}>
        <View style={styles.iconBox}><LottieIcon name={tool.icon} size={20} /></View>
        <View style={{flex: portrait ? 0 : 1}}>
          <Text numberOfLines={2} style={[styles.name, {color: foreground}]}>{tool.title}</Text>
          <Text numberOfLines={2} style={[styles.description, {color: muted}]}>
            {tool.id === 'gps' ? gpsState : tool.description}</Text>
        </View>
      </Pressable>)}
    </View>
    <Pressable accessibilityRole="button" accessibilityLabel={`GPS mode ${gpsMode}`}
      onPress={() => run('mode')} style={[styles.mode, {backgroundColor: surface}]}>
      <Text style={[styles.modeLabel, {color: foreground}]}>GPS mode</Text>
      <View style={{flexDirection: 'row', alignItems: 'center', gap: 6}}>
        <Text style={styles.modeValue}>{gpsMode}</Text>
        <LottieIcon name="BACK" size={19} style={{transform: [{rotate: '180deg'}]}} />
      </View>
    </Pressable>
    <Modal transparent visible={dialog != null} animationType="fade" onRequestClose={() => setDialog(null)}>
      <View style={styles.backdrop}><View style={[styles.dialog, {backgroundColor: c.card}]}>
        <Text accessibilityRole="header" style={[styles.dialogTitle, {color: foreground}]}>
          {dialog === 'gps' ? 'GPS diagnostics' : dialog === 'mode' ? 'GPS mode' :
            dialog === 'statistics' ? 'Ride statistics' : dialog === 'performance' ? 'Performance timer' :
            dialog === 'gforce' ? 'G-force meter' : 'Dash vs GPS'}</Text>
        {dialog === 'gps' ? <Text style={[styles.details, {color: foreground}]}>{gpsDetails || gpsState}</Text>
          : dialog === 'performance' || dialog === 'gforce' ? <>
            <Text accessibilityLiveRegion="polite" style={[styles.details, {color: foreground}]}>
              {liveData?.text || 'Reading sensor…'}</Text>
            {dialog === 'gforce' && <Text style={[styles.details, {color: muted}]}>
              Mount the phone firmly. X, Y and Z follow the phone’s orientation.</Text>}
            <Pressable accessibilityRole="button" disabled={dialog === 'gforce' &&
              liveData?.text === 'Linear acceleration sensor unavailable.'}
              accessibilityState={{disabled: dialog === 'gforce' &&
                liveData?.text === 'Linear acceleration sensor unavailable.'}}
              style={[styles.liveAction, dialog === 'gforce' &&
                liveData?.text === 'Linear acceleration sensor unavailable.' && {opacity: 0.4}]}
              onPress={() => NativeModules.RideControls.liveTool(dialog === 'performance' ? 'arm' : 'reset', dialog)
                .then(setLiveData)}>
              <Text style={styles.liveActionText}>{dialog === 'performance' ? 'Arm' : 'Reset peak'}</Text>
            </Pressable>
          </>
          : dialog !== 'mode' ? <Text style={[styles.details, {color: foreground}]}>{nativeData?.text || nativeData?.error || ''}</Text>
          : <View style={styles.options}>
            {['Balanced · 1 Hz', 'High accuracy · 2 Hz', 'Performance · 10 Hz'].map((label, index) =>
              <Pressable key={label} accessibilityRole="radio" accessibilityState={{checked: gpsModeIndex === index, disabled: gpsModeLocked}}
                disabled={gpsModeLocked} onPress={() => {open(`mode:${index}`); setDialog(null);}}
                style={[styles.option, {borderColor: c.lineTool}]}>
                <Text style={[styles.optionText, {color: foreground}]}>{label}</Text>
                {gpsModeIndex === index && <LottieIcon name="CHECK" size={21} />}
              </Pressable>)}
            {gpsModeLocked && <Text style={[styles.details, {color: muted}]}>End the ride to change GPS mode.</Text>}
          </View>}
        <Pressable accessibilityRole="button" onPress={() => setDialog(null)} style={styles.close}>
          <Text style={[styles.modeLabel, {color: foreground}]}>Close</Text>
        </Pressable>
      </View></View>
    </Modal>
    <ToolCalculators key={calculator || 'none'} kind={calculator} onClose={() => setCalculator(null)}
      light={light} gpsSpeed={nativeData?.speed} />
  </ScrollView>;
}

const use_styles = themed(c => ({
  content: {paddingHorizontal: 16, paddingTop: 16, paddingBottom: 20, gap: 10},
  title: {fontSize: 22, fontWeight: '800'},
  grid: {flexDirection: 'row', flexWrap: 'wrap', justifyContent: 'space-between', gap: 8},
  card: {width: '47%', minHeight: 72, borderRadius: 12, padding: 10,
    flexDirection: 'row', alignItems: 'center', gap: 10},
  iconBox: {width: 34, height: 34, borderRadius: 9, backgroundColor: c.iconBox,
    alignItems: 'center', justifyContent: 'center'},
  icon: {color: c.accent, fontSize: 26, fontWeight: '700'},
  name: {fontSize: 13, fontWeight: '800'},
  description: {fontSize: 11, marginTop: 2},
  mode: {minHeight: 54, paddingHorizontal: 16, borderRadius: 14, flexDirection: 'row', alignItems: 'center', justifyContent: 'space-between'},
  modeLabel: {fontSize: 15, fontWeight: '700'},
  modeValue: {fontSize: 14, color: c.accent, fontWeight: '700'},
  backdrop: {flex: 1, justifyContent: 'center', padding: 18, backgroundColor: c.scrim},
  dialog: {borderRadius: 18, padding: 18, gap: 16},
  dialogTitle: {fontSize: 22, fontWeight: '800'},
  details: {fontSize: 15, lineHeight: 22},
  options: {gap: 8},
  option: {minHeight: 52, paddingHorizontal: 12, borderWidth: 1, borderRadius: 12,
    flexDirection: 'row', alignItems: 'center', justifyContent: 'space-between'},
  optionText: {fontSize: 15},
  close: {minHeight: 48, alignItems: 'center', justifyContent: 'center', borderRadius: 12,
    borderWidth: 1, borderColor: c.lineTool},
  liveAction: {minHeight: 48, alignItems: 'center', justifyContent: 'center', borderRadius: 12,
    backgroundColor: c.accent},
  liveActionText: {color: c.onAccent, fontSize: 16, fontWeight: '800'},
}));
