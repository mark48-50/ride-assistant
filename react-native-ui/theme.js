import {useEffect, useState} from 'react';
import {DeviceEventEmitter, NativeModules, StyleSheet} from 'react-native';
import palette from './colors.json';

// Native owns the choice; it is read before the first render and pushed as an event on change.
let light = !!NativeModules.RideControls?.getConstants?.().light;
const listeners = new Set();
DeviceEventEmitter.addListener('rideTheme', value => {
  light = value;
  listeners.forEach(listener => listener(value));
});

export function useLight() {
  const [value, setValue] = useState(light);
  useEffect(() => {
    listeners.add(setValue);
    setValue(light);
    return () => { listeners.delete(setValue); };
  }, []);
  return value;
}

export const useColors = () => palette[useLight() ? 'light' : 'dark'];

export function themed(make) {
  const cache = {};
  return function useStyles() {
    const key = useLight() ? 'light' : 'dark';
    return cache[key] || (cache[key] = StyleSheet.create(make(palette[key])));
  };
}
