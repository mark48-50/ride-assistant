import React from 'react';
import {requireNativeComponent} from 'react-native';

const NativeGauge = requireNativeComponent('RideSpeedGauge');

export default function SpeedDial({range = 60, speed = 0, fixTime = -1, sweepId = 0, demo = false}) {
  return <NativeGauge style={{width: '100%', height: '100%'}}
    reading={{range, speed, fixTime, sweepId, demo}} />;
}
