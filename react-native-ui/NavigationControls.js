import React, {useState} from 'react';
import {Modal, NativeModules, Pressable, Text, TextInput, View} from 'react-native';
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
  showChange = true, matches = []}) {
  const c = useColors();
  const styles = use_styles();
  const [editing, setEditing] = useState(false);
  const ink = c.ink;
  const muted = c.muted;
  const surface = c.card;
  return <View style={[styles.header, {backgroundColor: surface}]}>
    <Text accessibilityRole="header" numberOfLines={2} style={[styles.title, {color: ink}]}>{heading}</Text>
    <Text numberOfLines={2} style={[styles.instruction, {color: muted}]}>{instruction}</Text>
    {showChange && <Pressable accessibilityRole="button" onPress={() => setEditing(true)}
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
  const c = useColors();
  const styles = use_styles();
  const [editing, setEditing] = useState(false);
  return <View style={[styles.actionShell, {backgroundColor: c.bg}]}>
    <Pressable accessibilityRole="button" accessibilityLabel={label} accessibilityState={{disabled: !enabled}}
      disabled={!enabled} onPress={() => {
        if (label === 'Set destination') setEditing(true);
        else action('primary');
      }}
      style={[styles.primary, active && styles.end, !enabled && {opacity: 0.5}]}>
      <Text style={[styles.primaryText, active && {color: c.onStopSoft}]}>{label}</Text>
    </Pressable>
    <DestinationSheet visible={editing} onClose={() => setEditing(false)} light={light} />
  </View>;
}

export function NavigationMapButtons({navigating = false, muted = false, light = false}) {
  const c = useColors();
  const styles = use_styles();
  const ink = c.ink;
  return <View style={styles.mapButtons}>
    {navigating && <Pressable accessibilityRole="button" onPress={() => action('mute')}
      style={styles.mapButton}><Text style={[styles.mapButtonText, {color: ink}]}>
        {muted ? 'Unmute' : 'Mute voice'}</Text></Pressable>}
    <Pressable accessibilityRole="button" onPress={() => action('recenter')}
      style={styles.mapButton}><Text style={[styles.mapButtonText, {color: ink}]}>Recenter</Text></Pressable>
  </View>;
}

const use_styles = themed(c => ({
  header: {margin: 8, borderRadius: 14, padding: 12, gap: 5, borderWidth: 1, borderColor: c.lineCard},
  title: {fontSize: 21, fontWeight: '800'},
  instruction: {fontSize: 13, lineHeight: 18},
  change: {minHeight: 48, alignItems: 'center', justifyContent: 'center', borderWidth: 1,
    borderColor: c.lineCard, borderRadius: 12, marginTop: 2},
  changeText: {fontSize: 15, fontWeight: '700'},
  actionShell: {paddingHorizontal: 8, paddingVertical: 4},
  primary: {minHeight: 50, alignItems: 'center', justifyContent: 'center', borderRadius: 12,
    backgroundColor: c.route},
  end: {backgroundColor: c.stopButton},
  primaryText: {fontSize: 16, fontWeight: '800', color: c.bg},
  secondary: {minHeight: 48, alignItems: 'center', justifyContent: 'center', borderWidth: 1,
    borderColor: c.lineCard, borderRadius: 12},
  scrim: {flex: 1, justifyContent: 'center', backgroundColor: c.scrimMid, padding: 18},
  sheet: {padding: 18, gap: 12, borderRadius: 18},
  input: {minHeight: 52, borderWidth: 1, borderRadius: 10, paddingHorizontal: 12, fontSize: 16},
  mapButtons: {flex: 1, justifyContent: 'flex-end', gap: 4},
  mapButton: {minHeight: 48, alignItems: 'center', justifyContent: 'center', borderRadius: 12,
    backgroundColor: c.card, borderWidth: 1, borderColor: c.lineCard},
  mapButtonText: {fontSize: 13, fontWeight: '700'},
}));
