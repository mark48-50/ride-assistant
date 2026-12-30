import React from 'react';
import {Image, Modal, NativeModules, Pressable, ScrollView, Text, useWindowDimensions, View} from 'react-native';
import {themed, useColors} from './theme';
import LottieIcon from './LottieIcon';

const SECTIONS = [
  ['Developer and support', [
    'Ride Assistant by Harish Sontakke.',
    'Support and privacy inquiries: rideassistantapp@gmail.com',
    '© 2026 Harish Sontakke. All rights reserved.',
  ]],
  ['What it does', [
    'A motorcycle dashboard for your phone.',
    '• GPS speedometer, trip odometer and highest speed',
    '• Ride history with saved routes and statistics',
    '• Petrol level, range and mileage tracking',
    '• Route planning with voice guidance on OpenStreetMap maps',
    '• Music controls through your earbuds or headphones',
    '• Tools: speed converter, trip planner, timers and G-force meter',
  ]],
  ['Safety', [
    'Do not operate the app while riding. Stop somewhere safe first.',
    'Follow road signs and traffic law, even when the app says otherwise.',
  ]],
  ['Accuracy', [
    'Speed, distance, fuel and mileage are estimates. Do not rely on them in place of your bike’s instruments.',
  ]],
  ['Privacy', [
    'Privacy Policy · Effective 28 December 2026 · Harish Sontakke · rideassistantapp@gmail.com',
    'Stored on this phone: ride history with GPS routes, petrol and mileage records, and your settings. Saved rides and their routes are encrypted with a key held by Android Keystore. It is all kept in the app’s private storage, and is excluded from Android backup.',
    'What leaves the phone:',
    '• Map views request tiles for the area shown from OpenStreetMap and OpenFreeMap. The map drawing library is downloaded from jsDelivr.',
    '• Route planning sends your start and destination to the OpenStreetMap routing server (Valhalla, run by FOSSGIS).',
    '• Searching a place, and naming the start and end of a saved ride, uses your phone’s location lookup service, usually Google’s.',
    '• Opening a shared Google Maps short link contacts Google to read it.',
    '• Cover art may be downloaded from the address your music app provides.',
    'Those services also see your internet address. The app has no analytics or advertising.',
    'To delete: “Delete all ride data” in Ride Data removes saved rides. To erase everything, clear the app’s storage in Android settings or uninstall it.',
    'Online providers may keep request logs under their own policies. Ride Assistant cannot erase those logs.',
  ]],
  ['Terms of Use', [
    'Effective 28 December 2026. Ride Assistant is provided by Harish Sontakke. Questions: rideassistantapp@gmail.com.',
    'Set destinations, audio and preferences while stopped. Follow traffic laws, road signs and your motorcycle’s instruments. Do not operate the phone while riding.',
    'GPS speed, routes, arrival times, distance, petrol level, fuel use and mileage are estimates. Reception, map data, network access and sensors can be delayed, inaccurate or unavailable.',
    'Online maps, routing, geocoding, shared links and music depend on third-party services and compatible apps or devices. Their availability and terms may change.',
    'Keep a backup of data you want to retain before clearing app data or changing phones. The software is provided as available, without a guarantee of uninterrupted service or measurement accuracy, to the extent permitted by law. Rights that cannot legally be excluded remain unaffected.',
    '© 2026 Harish Sontakke. All rights reserved for first-party code and artwork except where a separate license applies. Third-party copyrights remain with their owners.',
  ]],
  ['Permissions', [
    '• Location: speed, distance, routes and navigation',
    '• Notifications: ride status and petrol reminders',
    '• Notification access (optional): show and control the music that is playing',
    '• Internet, network and Wi-Fi state: maps, routes and connection warnings',
    '• Background services and audio settings: keep a ride recording and play voice guidance',
  ]],
  ['Map credits', [
    '© OpenStreetMap contributors · OpenFreeMap · © OpenMapTiles · Leaflet',
  ]],
  ['Open-source licences', [
    'MIT: React, React Native, Hermes, Yoga, Fresco, react-native-svg. © Meta Platforms, Inc. and the respective authors.',
    'Apache License 2.0: Lottie (Airbnb), SoLoader and fbjni (Meta), OkHttp and Okio (Square), AndroidX (Android Open Source Project). apache.org/licenses/LICENSE-2.0',
    'BSD 2-Clause: Leaflet © Vladimir Agafonkin and CloudMade.',
    'MIT licence text: Permission is hereby granted, free of charge, to any person obtaining a copy of this software and associated documentation files (the “Software”), to deal in the Software without restriction, including without limitation the rights to use, copy, modify, merge, publish, distribute, sublicense, and/or sell copies of the Software, and to permit persons to whom the Software is furnished to do so, subject to the following conditions: The above copyright notice and this permission notice shall be included in all copies or substantial portions of the Software. THE SOFTWARE IS PROVIDED “AS IS”, WITHOUT WARRANTY OF ANY KIND.',
    'BSD 2-Clause text: Redistribution and use in source and binary forms, with or without modification, are permitted provided that redistributions retain the copyright notice, this list of conditions and the disclaimer. THE SOFTWARE IS PROVIDED “AS IS”, WITHOUT ANY EXPRESS OR IMPLIED WARRANTIES.',
  ]],
];

export default function About({onClose}) {
  const styles = useStyles();
  const c = useColors();
  const {height} = useWindowDimensions();
  const app = NativeModules.RideControls.getConstants();
  return <Modal visible statusBarTranslucent animationType="slide" onRequestClose={onClose}>
    <ScrollView style={[styles.page, {height}]} contentContainerStyle={styles.body}>
      <Pressable accessibilityRole="button" accessibilityLabel="Back" onPress={onClose} style={styles.back}>
        <LottieIcon name="BACK" size={21} color={c.accent} />
        <Text style={styles.backText}>Settings</Text>
      </Pressable>
      <View style={styles.identity}>
        {app.icon && <Image source={{uri: app.icon}} style={styles.icon} />}
        <Text accessibilityRole="header" style={styles.name}>{app.appName}</Text>
        <Text style={styles.version}>Version {app.version} (build {app.build})</Text>
      </View>
      {SECTIONS.map(([title, lines]) => <View key={title} style={styles.card}>
        <Text accessibilityRole="header" style={styles.heading}>{title}</Text>
        {lines.map(line => <Text key={line} style={styles.text}>{line}</Text>)}
      </View>)}
    </ScrollView>
  </Modal>;
}

const useStyles = themed(c => ({
  page: {flexGrow: 0, backgroundColor: c.bgSettings},
  body: {padding: 20, paddingBottom: 40, gap: 12},
  back: {minHeight: 48, flexDirection: 'row', alignItems: 'center', gap: 4,
    justifyContent: 'center', alignSelf: 'flex-start', paddingRight: 16},
  backText: {color: c.accent, fontSize: 16, fontWeight: '700'},
  identity: {alignItems: 'center', gap: 4, marginBottom: 8},
  icon: {width: 80, height: 80, borderRadius: 18},
  name: {color: c.ink, fontSize: 24, fontWeight: '800'},
  version: {color: c.muted, fontSize: 14, fontVariant: ['tabular-nums']},
  card: {backgroundColor: c.card, borderColor: c.lineCard, borderWidth: 1, borderRadius: 14, padding: 16, gap: 8},
  heading: {color: c.ink, fontSize: 17, fontWeight: '700'},
  text: {color: c.muted, fontSize: 14, lineHeight: 21},
}));
