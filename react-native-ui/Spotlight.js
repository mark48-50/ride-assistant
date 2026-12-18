import React, {useMemo} from 'react';
import {Animated, View} from 'react-native';
import Svg, {Path} from 'react-native-svg';

const R = 16;
const RIM = 2.5;
// Each corner is one quarter turn of the same drawing: the dim outside the curve, then the rim.
const CORNERS = [[0, 0, '0deg'], [1, 0, '90deg'], [1, 1, '180deg'], [0, 1, '270deg']];

/** The box's animated numbers. They live as long as the tutorial, so nothing is ever re-attached mid-move. */
export function createBox() {
  const make = () => new Animated.Value(0);
  return {t: make(), from: [make(), make(), make(), make()], by: [make(), make(), make(), make()]};
}

/** Puts the box at `from`, ready to travel to `to` as t goes 0 to 1. */
export function placeBox(box, from, to, t) {
  ['x', 'y', 'width', 'height'].forEach((key, i) => {
    box.from[i].setValue(from[key]);
    box.by[i].setValue(to[key] - from[key]);
  });
  box.t.setValue(t);
}

/**
 * Dims everything except a rounded box. Only translate and scale change, so a whole move runs on
 * the native driver.
 */
export default function Spotlight({box, size, scrim, rim}) {
  const W = size.width, H = size.height;
  const n = useMemo(() => {
    const [x, y, width, height] = box.from.map((from, i) => Animated.add(from, Animated.multiply(box.by[i], box.t)));
    const plus = (node, amount) => Animated.add(node, new Animated.Value(amount));
    const times = (node, factor) => Animated.multiply(node, new Animated.Value(factor));
    const right = Animated.add(x, width), bottom = Animated.add(y, height);
    return {x, y, right, bottom,
      aboveY: plus(y, -H), beforeX: plus(x, -W),
      midX: plus(Animated.add(x, times(width, 0.5)), -W / 2),
      midY: plus(Animated.add(y, times(height, 0.5)), -H / 2),
      sideScale: times(height, 1 / H), edgeScaleX: times(plus(width, -2 * R), 1 / W), edgeScaleY: times(plus(height, -2 * R), 1 / H),
      rimBottom: plus(bottom, -RIM), rimRight: plus(right, -RIM), cornerRight: plus(right, -R), cornerBottom: plus(bottom, -R)};
  }, [box, W, H]);
  const piece = (key, width, height, transform, color) => <Animated.View key={key} pointerEvents="auto"
    style={{position: 'absolute', left: 0, top: 0, width, height, backgroundColor: color, transform}} />;
  return <View style={{position: 'absolute', left: 0, top: 0, width: W, height: H}}>
    {piece('top', W, H, [{translateY: n.aboveY}], scrim)}
    {piece('bottom', W, H, [{translateY: n.bottom}], scrim)}
    {piece('left', W, H, [{translateX: n.beforeX}, {translateY: n.midY}, {scaleY: n.sideScale}], scrim)}
    {piece('right', W, H, [{translateX: n.right}, {translateY: n.midY}, {scaleY: n.sideScale}], scrim)}
    {piece('rimTop', W, RIM, [{translateX: n.midX}, {translateY: n.y}, {scaleX: n.edgeScaleX}], rim)}
    {piece('rimBottom', W, RIM, [{translateX: n.midX}, {translateY: n.rimBottom}, {scaleX: n.edgeScaleX}], rim)}
    {piece('rimLeft', RIM, H, [{translateX: n.x}, {translateY: n.midY}, {scaleY: n.edgeScaleY}], rim)}
    {piece('rimRight', RIM, H, [{translateX: n.rimRight}, {translateY: n.midY}, {scaleY: n.edgeScaleY}], rim)}
    {CORNERS.map(([right, bottom, turn]) => <Animated.View key={turn} pointerEvents="none"
      style={{position: 'absolute', left: 0, top: 0, width: R, height: R, transform: [
        {translateX: right ? n.cornerRight : n.x},
        {translateY: bottom ? n.cornerBottom : n.y}, {rotate: turn}]}}>
      <Svg width={R} height={R}>
        <Path d={`M0 0H${R}A${R} ${R} 0 0 0 0 ${R}Z`} fill={scrim} />
        <Path d={`M${RIM / 2} ${R}A${R - RIM / 2} ${R - RIM / 2} 0 0 1 ${R} ${RIM / 2}`} fill="none" stroke={rim} strokeWidth={RIM} />
      </Svg>
    </Animated.View>)}
  </View>;
}
