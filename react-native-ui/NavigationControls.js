import React, {useEffect, useState} from 'react';
import {AccessibilityInfo, Modal, NativeModules, Pressable, Text, TextInput, View, useWindowDimensions} from 'react-native';
import {themed, useColors} from './theme';

const action = name => NativeModules.RideControls.action(`navigation:${name}`);

function DestinationSheet({visible, onClose, light}) {
  const c = useColors();
  const styles = use_styles();
  const [query, setQuery] = useState('');
  const ink = c.ink;
  const muted = c.muted;
  const surface = c.card;
  const find = () => {
    if (!query.trim()) return;
    action(`find:${query.trim()}`);
    onClose();
  };
  return <Modal transparent visible={visible} animationType="fade" onRequestClose={onClose}>
    <View style={styles.scrim}><View style={[styles.sheet, {backgroundColor: surface}]}>
      <Text accessibilityRole="header" style={[styles.title, {color: ink}]}>Destination</Text>
      <TextInput accessibilityLabel="Place, address, Maps link or coordinates"
        placeholder="Place, address, Maps link or coordinates" placeholderTextColor={muted}
        value={query} onChangeText={setQuery} returnKeyType="search" onSubmitEditing={find}
        style={[styles.input, {color: ink, borderColor: muted}]} />
      <Pressable accessibilityRole="button" style={styles.primary} onPress={find}>
        <Text style={styles.primaryText}>Find destination</Text></Pressable>
      <Pressable accessibilityRole="button" style={styles.secondary} onPress={() => {
        action('drop-pin'); onClose();
      }}><Text style={[styles.changeText, {color: ink}]}>Drop pin on map</Text></Pressable>
      <Pressable accessibilityRole="button" style={styles.secondary} onPress={onClose}>
        <Text style={[styles.changeText, {color: ink}]}>Cancel</Text></Pressable>
    </View></View>
  </Modal>;
}

export function NavigationHeader({heading = 'Navigation', instruction = '', change = 'Set destination', light = false,
  showChange = true, duplicate = false, matches = []}) {
  const {width, height} = useWindowDimensions();
  const landscape = width > height;
  const c = useColors();
  const styles = use_styles();
  const [editing, setEditing] = useState(false);
  const ink = c.ink;
  const muted = c.muted;
  const surface = c.card;
  // A live turn arrives as "arrow␠␠distance"; landscape shows the arrow beside the words.
  const [arrow, turnDistance] = heading.split('  ');
  const turn = landscape && !showChange && turnDistance != null;
  return <View style={[styles.header, !showChange && styles.activeHeader,
    landscape && {paddingVertical: 8, paddingHorizontal: 12, gap: 4}, turn && {gap: 12}, {backgroundColor: surface}]}>
    {turn ? <>
      <Text style={{color: ink, fontSize: 38, lineHeight: 44, fontWeight: '800'}}>{arrow}</Text>
      <View style={{flex: 1, borderLeftWidth: 1, borderLeftColor: c.lineCard, paddingLeft: 12}}>
        <Text accessibilityRole="header" numberOfLines={1} style={{color: ink, fontSize: 18, fontWeight: '800'}}>In {turnDistance}</Text>
        <Text numberOfLines={2} style={{color: muted, fontSize: 13}}>{instruction}</Text>
      </View>
    </> : <>
      <Text accessibilityRole="header" numberOfLines={showChange ? 2 : 1}
        style={[styles.title, !showChange && styles.activeTitle, landscape && {fontSize: 16}, {color: ink}]}>{heading}</Text>
      <Text numberOfLines={2} style={[styles.instruction, !showChange && styles.activeInstruction,
        landscape && {fontSize: 12}, {color: muted}]}>{instruction}</Text>
    </>}
    {showChange && !(landscape && duplicate) && <Pressable accessibilityRole="button" onPress={() => setEditing(true)}
      style={styles.change}><Text style={[styles.changeText, {color: ink}]}>{change}</Text></Pressable>}
    <DestinationSheet visible={editing} onClose={() => setEditing(false)} light={light} />
    <Modal transparent visible={matches.length > 0} animationType="fade"
      onRequestClose={() => action('cancel-results')}>
      <View style={styles.scrim}><View style={[styles.sheet, {backgroundColor: surface}]}>
        <Text accessibilityRole="header" style={[styles.title, {color: ink}]}>Choose destination</Text>
        {matches.map((label, index) => <Pressable key={`${index}:${label}`} accessibilityRole="button"
          onPress={() => action(`pick:${index}`)} style={styles.secondary}>
          <Text numberOfLines={3} style={[styles.changeText, {color: ink}]}>{label}</Text>
        </Pressable>)}
        <Pressable accessibilityRole="button" onPress={() => action('cancel-results')} style={styles.secondary}>
          <Text style={[styles.changeText, {color: ink}]}>Cancel</Text></Pressable>
      </View></View>
    </Modal>
  </View>;
}

export function NavigationAction({label = 'Set destination', enabled = true, active = false, light = false}) {
  const {width, height} = useWindowDimensions();
  const wide = width > height;
  const outlined = active && wide;
  const c = useColors();
  const styles = use_styles();
  const [editing, setEditing] = useState(false);
  const [confirmEnd, setConfirmEnd] = useState(false);
  const [reduceMotion, setReduceMotion] = useState(false);
  useEffect(() => {
    AccessibilityInfo.isReduceMotionEnabled().then(setReduceMotion);
    const subscription = AccessibilityInfo.addEventListener('reduceMotionChanged', setReduceMotion);
    return () => subscription.remove();
  }, []);
  useEffect(() => {
    if (!active) setConfirmEnd(false);
  }, [active]);
  const chooseEnd = command => {
    setConfirmEnd(false);
    action(command);
  };
  return <View style={[styles.actionShell, {backgroundColor: c.bg}, wide && {flex: 1, justifyContent: 'center', paddingHorizontal: 0, paddingVertical: 0, backgroundColor: 'transparent'}]}>
    <Pressable accessibilityRole="button" accessibilityLabel={label} accessibilityState={{disabled: !enabled}}
      disabled={!enabled} onPress={() => {
        if (active) setConfirmEnd(true);
        else if (label === 'Set destination') setEditing(true);
        else action('primary');
      }}
      style={[styles.primary, active && styles.end, outlined && styles.endOutline, !enabled && {opacity: 0.5}]}>
      <Text numberOfLines={1} style={[styles.primaryText, active && {color: c.onStopSoft}, outlined && {color: c.ink, fontSize: 14}]}>
        {outlined ? <Text style={{color: '#ef4444'}}>✕  </Text> : null}{label}</Text>
    </Pressable>
    <DestinationSheet visible={editing} onClose={() => setEditing(false)} light={light} />
    <Modal transparent visible={confirmEnd} animationType={reduceMotion ? 'none' : 'fade'}
      onRequestClose={() => setConfirmEnd(false)} statusBarTranslucent>
      <View style={styles.endScrim}>
        <View accessibilityViewIsModal style={styles.endSheet}>
          <Text accessibilityRole="header" style={styles.endTitle}>End Ride?</Text>
          <Text style={styles.endMessage}>What would you like to end? You can either end the entire ride or stop navigation while keeping your ride active.</Text>
          <Pressable accessibilityRole="button" onPress={() => chooseEnd('end-ride')}
            style={({pressed}) => [styles.endRideButton, pressed && styles.pressed]}>
            <Text style={styles.endRideText}>End Ride Also</Text>
          </Pressable>
          <Pressable accessibilityRole="button" onPress={() => chooseEnd('end-navigation')}
            style={({pressed}) => [styles.endNavigationButton, pressed && styles.pressed]}>
            <Text style={styles.endNavigationText}>Only End Navigation</Text>
          </Pressable>
          <Pressable accessibilityRole="button" onPress={() => setConfirmEnd(false)}
            style={({pressed}) => [styles.cancelButton, pressed && styles.pressed]}>
            <Text style={styles.cancelText}>Cancel</Text>
          </Pressable>
        </View>
      </View>
    </Modal>
  </View>;
}

export function NavigationMapButtons({navigating = false, muted = false, light = false}) {
  const {width, height} = useWindowDimensions();
  const landscape = width > height;
  const c = useColors();
  const styles = use_styles();
  const ink = c.ink;
  return <View style={styles.mapButtons}>
    {navigating && <Pressable accessibilityRole="button" onPress={() => action('mute')}
      style={styles.mapButton}><Text style={[styles.mapButtonText, {color: ink}]}>
        {muted ? 'Unmute' : 'Mute voice'}</Text></Pressable>}
    <Pressable accessibilityRole="button" onPress={() => action('recenter')}
      style={styles.mapButton}><Text style={[styles.mapButtonText, {color: ink}]}>{landscape ? '⌖  ' : ''}Recenter</Text></Pressable>
  </View>;
}

const use_styles = themed(c => ({
  header: {margin: 8, borderRadius: 14, padding: 12, gap: 5, borderWidth: 1, borderColor: c.lineCard},
  activeHeader: {flexDirection: 'row', alignItems: 'center', minHeight: 58, gap: 10},
  activeTitle: {fontSize: 19, flexShrink: 0},
  activeInstruction: {flex: 1, borderLeftWidth: 1, borderLeftColor: c.lineCard, paddingLeft: 10},
  title: {fontSize: 21, fontWeight: '800'},
  instruction: {fontSize: 13, lineHeight: 18},
  change: {minHeight: 48, alignItems: 'center', justifyContent: 'center', borderWidth: 1,
    borderColor: c.lineCard, borderRadius: 12, marginTop: 2},
  changeText: {fontSize: 15, fontWeight: '700'},
  actionShell: {paddingHorizontal: 8, paddingVertical: 4},
  primary: {minHeight: 50, alignItems: 'center', justifyContent: 'center', borderRadius: 12,
    backgroundColor: c.route},
  end: {backgroundColor: c.stopButton},
  endOutline: {backgroundColor: 'transparent', borderWidth: 1.5, borderColor: '#ef4444'},
  primaryText: {fontSize: 16, fontWeight: '800', color: c.bg},
  secondary: {minHeight: 48, alignItems: 'center', justifyContent: 'center', borderWidth: 1,
    borderColor: c.lineCard, borderRadius: 12},
  scrim: {flex: 1, justifyContent: 'center', backgroundColor: c.scrimMid, padding: 18},
  sheet: {padding: 18, gap: 12, borderRadius: 18},
  endScrim: {flex: 1, justifyContent: 'center', alignItems: 'center', backgroundColor: c.scrimStrong,
    paddingHorizontal: 20},
  endSheet: {width: '100%', maxWidth: 420, padding: 20, borderRadius: 20, gap: 12,
    backgroundColor: c.card, borderWidth: 1, borderColor: c.lineCard},
  endTitle: {color: c.ink, fontSize: 23, fontWeight: '800'},
  endMessage: {color: c.muted, fontSize: 15, lineHeight: 22, marginBottom: 8},
  endRideButton: {minHeight: 52, borderRadius: 12, alignItems: 'center', justifyContent: 'center',
    backgroundColor: c.stopButton},
  endRideText: {color: c.onStop, fontSize: 16, fontWeight: '800'},
  endNavigationButton: {minHeight: 52, borderRadius: 12, alignItems: 'center', justifyContent: 'center',
    backgroundColor: c.route},
  endNavigationText: {color: c.onAccent, fontSize: 16, fontWeight: '800'},
  cancelButton: {minHeight: 48, borderRadius: 12, alignItems: 'center', justifyContent: 'center'},
  cancelText: {color: c.muted, fontSize: 15, fontWeight: '700'},
  pressed: {opacity: 0.76},
  input: {minHeight: 52, borderWidth: 1, borderRadius: 10, paddingHorizontal: 12, fontSize: 16},
  mapButtons: {gap: 4},
  mapButton: {minHeight: 48, alignItems: 'center', justifyContent: 'center', borderRadius: 12,
    backgroundColor: c.card, borderWidth: 1, borderColor: c.lineCard},
  mapButtonText: {fontSize: 13, fontWeight: '700'},
}));
