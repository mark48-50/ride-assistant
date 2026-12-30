import React, {useState} from 'react';
import {Image, NativeModules, Pressable, Text, View} from 'react-native';
import Svg, {Circle, Path} from 'react-native-svg';
import {themed, useColors} from './theme';
import LottieIcon from './LottieIcon';

const command = name => NativeModules.RideControls.action(`music:${name}`);

function Control({label, icon, enabled, onPress, outline = 0, compact = false, micro = false}) {
  const c = useColors();
  const MINT = c.mint;
  const styles = use_styles();
  const circumference = 2 * Math.PI * 23;
  return <Pressable accessibilityRole="button" accessibilityLabel={label}
    accessibilityState={{disabled: !enabled}} disabled={!enabled} onPress={onPress}
    style={({pressed}) => [styles.control, compact && styles.compactControl, micro && styles.microControl,
      (label === 'Play' || label === 'Pause') && {backgroundColor: MINT, borderColor: MINT},
      !enabled && styles.disabled, pressed && {opacity: 0.6, transform: [{scale: 0.94}]}]}>
    {outline > 0 && !micro ? <Svg pointerEvents="none" width={54} height={54} style={styles.outline}>
      <Circle cx={27} cy={27} r={23} stroke={c.coverLine} strokeWidth={3} fill="none" />
      <Circle cx={27} cy={27} r={23} stroke={MINT} strokeWidth={3} fill="none"
        strokeDasharray={`${circumference * outline},${circumference}`}
        rotation={-90} origin="27,27" />
    </Svg> : null}
    {label === 'Play' || label === 'Pause'
      ? <Svg width={micro ? 14 : 22} height={micro ? 14 : 22} viewBox="0 0 24 24">
        <Path d={label === 'Play' ? 'M7 4L20 12L7 20Z' : 'M6 4h4v16H6zM14 4h4v16h-4z'} fill={c.onAccent} />
      </Svg>
      : <LottieIcon name={icon} size={micro ? 18 : 24} color={c.ink} />}
  </Pressable>;
}

export default function NowPlayingCard({music = {}, compact = false, micro = false}) {
  const styles = use_styles();
  const [width, setWidth] = useState(1);
  const [scrub, setScrub] = useState(null);
  const progress = scrub == null ? (music.progress || 0) : scrub;
  const seek = event => {
    if (!music.seekable) return;
    const ratio = Math.max(0, Math.min(1, event.nativeEvent.locationX / Math.max(1, width)));
    setScrub(null);
    NativeModules.RideControls.seekMusic(ratio);
  };
  if (micro) {
    // A single-row control for a very tight height budget (landscape's right-hand column):
    // just enough to see what's playing and hit play/pause, no cover art, no scrub bar.
    return <View style={[styles.microCard, !music.enabled && styles.disabled]}>
      <LottieIcon name="EARBUDS" size={16} />
      <Text numberOfLines={1} ellipsizeMode="tail" style={styles.microTitle}>
        {music.enabled ? (music.title || 'Music') : 'Connect earbuds'}
      </Text>
      <Control label={music.playing ? 'Pause' : 'Play'} icon={music.playing ? 'PAUSE_LOOP' : 'PLAY_LOOP'}
        enabled={music.enabled && music.playAvailable} onPress={() => command('play')} compact micro />
    </View>;
  }
  return <View style={[styles.card, compact && styles.compactCard, !music.enabled && styles.disabled]}>
    <View style={styles.track}>
      {music.artwork ? <Image style={[styles.cover, compact && styles.compactCover]} source={{uri: music.artwork}} />
        : <View style={[styles.cover, compact && styles.compactCover, styles.placeholder]}>
          <LottieIcon name="EARBUDS" size={26} /></View>}
      <View style={styles.metadata}>
        {compact && music.enabled && music.accessNeeded
          ? <Text accessibilityRole="button" onPress={() => command('access')} style={styles.heading}>Enable music access ›</Text>
          : <Text numberOfLines={1} style={styles.heading}>{music.enabled ? 'Now playing' : 'Connect earbuds for music controls'}</Text>}
        <Text numberOfLines={1} style={styles.title}>{music.title || 'Music'}</Text>
        {!compact && <Text numberOfLines={1} style={styles.artist}>{music.artist || ' '}</Text>}
      </View>
      {!compact && <Pressable accessibilityRole="button" accessibilityLabel="Choose music player"
        disabled={!music.enabled} onPress={() => command('source')} style={styles.source}>
        <Text numberOfLines={1} style={styles.sourceText}>{music.source || 'Choose player'}</Text>
      </Pressable>}
    </View>
    {music.accessNeeded && !compact ? <Pressable accessibilityRole="button" disabled={!music.enabled}
      onPress={() => command('access')} style={styles.access}>
      <Text style={styles.sourceText}>Enable music access</Text>
    </Pressable> : null}
    <View style={[styles.transport, compact && styles.compactTransport]}>
      <Control label="Previous track" icon="PREVIOUS" enabled={music.enabled && music.previous}
        onPress={() => command('previous')} compact={compact} />
      <Control label={music.playing ? 'Pause' : 'Play'} icon={music.playing ? 'PAUSE_LOOP' : 'PLAY_LOOP'}
        enabled={music.enabled && music.playAvailable} onPress={() => command('play')}
        outline={music.resumeFraction || 0} compact={compact} />
      <Control label="Next track" icon="NEXT" enabled={music.enabled && music.next}
        onPress={() => command('next')} compact={compact} />
    </View>
    <View accessibilityRole="adjustable" accessibilityLabel="Song progress"
      accessibilityValue={{min: 0, max: 1000, now: progress}}
      onLayout={event => setWidth(event.nativeEvent.layout.width)}
      onStartShouldSetResponder={() => !!music.seekable}
      onMoveShouldSetResponder={() => !!music.seekable}
      onResponderMove={event => setScrub(Math.round(1000 * Math.max(0, Math.min(1,
        event.nativeEvent.locationX / Math.max(1, width)))))}
      onResponderTerminate={() => setScrub(null)}
      onResponderRelease={seek} style={[styles.progressTouch, compact && styles.compactProgress]}>
      <View style={styles.progressTrack}><View style={[styles.progressFill,
        {width: `${Math.max(0, Math.min(1000, progress)) / 10}%`}]} /></View>
    </View>
    {!compact && <View style={styles.times}><Text style={styles.time}>{music.elapsed || '0:00'}</Text>
      <Text style={styles.time}>{music.total || '0:00'}</Text></View>}
    {music.resumeText ? <Text accessibilityLiveRegion="polite" style={styles.countdown}>{music.resumeText}</Text> : null}
  </View>;
}

const use_styles = themed(c => ({
  card: {minHeight: 194, backgroundColor: c.panel, borderWidth: 1, borderColor: c.lineTool, borderRadius: 14, padding: 10, marginTop: 14},
  compactCard: {flex: 1, minHeight: 0, marginTop: 0, padding: 8, justifyContent: 'space-between'},
  disabled: {opacity: 0.4},
  track: {flexDirection: 'row', alignItems: 'center', gap: 8},
  cover: {width: 52, height: 52, borderRadius: 9},
  compactCover: {width: 38, height: 38, borderRadius: 8},
  placeholder: {backgroundColor: c.cover, justifyContent: 'center', alignItems: 'center'},
  note: {fontSize: 26, color: c.mint},
  metadata: {flex: 1},
  heading: {color: c.mint, fontSize: 12, fontWeight: '700'},
  title: {color: c.ink, fontSize: 16, fontWeight: '700'},
  artist: {color: c.muted, fontSize: 12},
  source: {maxWidth: 82, minHeight: 44, justifyContent: 'center'},
  sourceText: {color: c.mint, fontSize: 12},
  access: {minHeight: 48, alignItems: 'center', justifyContent: 'center'},
  transport: {height: 60, flexDirection: 'row', alignItems: 'center', justifyContent: 'center', gap: 22},
  compactTransport: {height: 52, justifyContent: 'space-between', gap: 0},
  control: {width: 54, height: 54, borderRadius: 27, backgroundColor: c.cardRaised, borderWidth: 1, borderColor: c.lineMedia, alignItems: 'center', justifyContent: 'center'},
  compactControl: {width: 48, height: 48, borderRadius: 24},
  microCard: {height: 40, flexDirection: 'row', alignItems: 'center', gap: 8, backgroundColor: c.panel, borderWidth: 1, borderColor: c.lineTool, borderRadius: 12, paddingHorizontal: 10},
  microTitle: {flex: 1, color: c.ink, fontSize: 12, fontWeight: '600'},
  microControl: {width: 28, height: 28, borderRadius: 14},
  outline: {position: 'absolute', top: 0, left: 0},
  glyph: {color: c.ink, fontSize: 17, fontWeight: '700'},
  primaryGlyph: {color: c.mint, fontSize: 23},
  progressTouch: {height: 24, justifyContent: 'center'},
  compactProgress: {height: 16},
  progressTrack: {height: 4, borderRadius: 2, backgroundColor: c.mediaTrack, overflow: 'hidden'},
  progressFill: {height: 4, backgroundColor: c.mint},
  times: {flexDirection: 'row', justifyContent: 'space-between'},
  time: {color: c.muted, fontSize: 11},
  countdown: {color: c.mint, fontSize: 11, textAlign: 'center'},
}));
