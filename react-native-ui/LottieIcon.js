import React, {useEffect, useState} from 'react';
import {AccessibilityInfo, requireNativeComponent} from 'react-native';
import {useColors} from './theme';

const NativeLottieIcon = requireNativeComponent('RideLottieIcon');

/** Bundled Android Lottie art, cached by its asset name and paused when off screen. */
export default function LottieIcon({name, size = 24, color, style, loop = true}) {
  const c = useColors();
  const [reduceMotion, setReduceMotion] = useState(true);
  useEffect(() => {
    let alive = true;
    AccessibilityInfo.isReduceMotionEnabled().then(value => {
      if (alive) setReduceMotion(value);
    });
    const subscription = AccessibilityInfo.addEventListener('reduceMotionChanged', setReduceMotion);
    return () => {alive = false; subscription.remove();};
  }, []);
  return <NativeLottieIcon name={name} color={color || c.accent} loop={loop && !reduceMotion}
    pointerEvents="none" importantForAccessibility="no-hide-descendants"
    style={[{width: size, height: size}, style]} />;
}
