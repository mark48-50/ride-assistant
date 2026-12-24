import React from 'react';
import {NativeModules, Pressable, ScrollView, StyleSheet, Text, View} from 'react-native';
import {themed, useColors} from './theme';

// The dialog that setup, permission, warning and picker sheets share. Android owns the
// content and what each button does; this only draws it.
export default function Sheet({sheetId, title = '', items = [], alert = false, light = false}) {
  const c = useColors();
  const styles = use_styles();
  const send = target => NativeModules.RideControls.action(`sheet:${sheetId}:${target}`);
  const ink = c.ink;
  const muted = c.muted;
  const surface = c.card;
  const back = c.bg;
  const line = c.lineCard;
  const accent = c.accent;
  return <View style={styles.screen}>
    <Pressable accessibilityLabel="Close" style={StyleSheet.absoluteFill} onPress={() => send('close')} />
    <View style={[styles.card, {backgroundColor: surface, borderColor: alert ? c.danger : line}]}>
      <ScrollView contentContainerStyle={styles.body}>
        <Text accessibilityRole="header" style={[styles.title, {color: ink}]}>{title}</Text>
        {items.map((item, index) => item.button
          ? <Pressable key={index} accessibilityRole="button" disabled={!item.enabled}
              accessibilityState={{disabled: !item.enabled}} onPress={() => send(index)}
              style={({pressed}) => [styles.button, {backgroundColor: item.danger ? c.stopButton : item.primary ? accent : back,
                borderColor: item.danger ? c.stopButton : item.primary ? accent : line}, (pressed || !item.enabled) && styles.dim]}>
              <Text style={[styles.label, {color: item.danger ? c.onStop : item.primary ? back : ink}]}>{item.text}</Text>
            </Pressable>
          : <Text key={index} style={[styles.message, {color: muted}]}>{item.text}</Text>)}
      </ScrollView>
    </View>
  </View>;
}

const use_styles = themed(c => ({
  screen: {flex: 1, alignItems: 'center', justifyContent: 'center', padding: 16},
  card: {width: '100%', maxWidth: 420, maxHeight: '92%', borderRadius: 22, borderWidth: 1},
  body: {padding: 18, gap: 10},
  title: {fontSize: 24, fontWeight: '800'},
  message: {fontSize: 14, lineHeight: 20},
  button: {minHeight: 48, borderRadius: 14, borderWidth: 1, alignItems: 'center',
    justifyContent: 'center', paddingHorizontal: 12, paddingVertical: 8},
  label: {fontSize: 15, fontWeight: '700', textAlign: 'center'},
  dim: {opacity: 0.65},
}));
