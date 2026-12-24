import React, {useEffect, useRef, useState} from 'react';
import {AccessibilityInfo, Animated, Easing, FlatList, I18nManager, Modal, NativeModules, Pressable, Text, View} from 'react-native';
import {themed, useColors} from './theme';
import LottieIcon from './LottieIcon';

const action = name => NativeModules.RideControls.action(name);

function Metric({name, value, accent}) {
  const styles = use_styles();
  return <View style={styles.metric}>
    <Text style={[styles.muted, accent && {color: accent}]}>{name}</Text>
    <Text style={styles.value} numberOfLines={1} adjustsFontSizeToFit>{value}</Text>
  </View>;
}

export function RideData({rides = [], metrics = {}, historyError = false, light = false}) {
  const c = useColors();
  const ripple = {color: c.rippleRow};
  const styles = use_styles();
  const [confirmDelete, setConfirmDelete] = useState(false);
  const [deleteError, setDeleteError] = useState('');
  const deleteRides = async () => {
    try { await NativeModules.RideControls.deleteRideData(); setConfirmDelete(false); setDeleteError(''); }
    catch (error) { setDeleteError(error.message || 'Could not delete saved rides.'); }
  };
  return <FlatList data={rides} keyExtractor={ride => ride.id}
    contentContainerStyle={styles.data}
    ListHeaderComponent={<View style={styles.intro}>
      <View style={styles.row}><Text accessibilityRole="header" style={[styles.title, {flex: 1}, false]}>Ride Data</Text>
        <Pressable accessibilityRole="button" accessibilityLabel="Settings" onPress={() => action('data:settings')} style={styles.back}>
          <LottieIcon name="SETTINGS_LOOP" size={27} />
        </Pressable></View>
      <View style={styles.summary}>
        <Text accessibilityRole="header" style={styles.heading}>{metrics.heading || 'Current ride'}</Text>
        <Text style={styles.muted}>{metrics.trips || 0} rides · {metrics.total || '0.00 km'} total recorded</Text>
        <View style={styles.row}>
          <Metric name="Trip odometer" value={metrics.distance || '0.00 km'} />
          <Metric name="Duration" value={metrics.duration || '00:00:00'} />
        </View>
        <View style={styles.row}>
          <Metric name="Average speed" value={metrics.average || '0.0 km/h'} />
          <Metric name="Highest speed" value={metrics.highest || '0.0 km/h'} />
        </View>
      </View>
      <Text accessibilityRole="header" style={[styles.heading, false]}>Ride history</Text>
    </View>}
    ListEmptyComponent={<Text style={[styles.muted, false]}>{historyError ? 'Ride history is unavailable.' : 'No rides yet'}</Text>}
    ListFooterComponent={rides.length ? <View><Pressable accessibilityRole="button" onPress={() => setConfirmDelete(true)} style={styles.deleteButton}>
      <Text style={styles.deleteText}>Delete all ride data</Text></Pressable>
      <Modal visible={confirmDelete} transparent animationType="fade" onRequestClose={() => setConfirmDelete(false)}>
        <View style={styles.modalBackdrop}><View style={styles.dialog}>
          <Text accessibilityRole="header" style={styles.heading}>Delete all ride data?</Text>
          <Text style={styles.muted}>This removes saved rides, routes and ride-based fuel learning. It keeps your current tank estimate. This cannot be undone.</Text>
          {!!deleteError && <Text accessibilityLiveRegion="polite" style={styles.deleteText}>{deleteError}</Text>}
          <Pressable accessibilityRole="button" onPress={deleteRides} style={[styles.dialogButton, styles.dangerButton]}><Text style={styles.dangerText}>Delete all ride data</Text></Pressable>
          <Pressable accessibilityRole="button" onPress={() => setConfirmDelete(false)} style={styles.dialogButton}><Text style={styles.heading}>Keep my rides</Text></Pressable>
        </View></View>
      </Modal>
    </View> : null}
    renderItem={({item}) => <Pressable accessibilityRole="button"
      accessibilityLabel={`View ${item.title} details, ${item.distance}`}
      android_ripple={ripple} onPress={() => action(`history:${item.id}`)} style={styles.ride}>
      <View style={styles.rowCopy}>
        <Text style={styles.heading}>{item.title}</Text>
        <Text style={styles.muted}>{item.date}</Text>
      </View>
      <Text style={styles.rideDistance}>{item.distance}</Text>
      <LottieIcon name="RIDE_DETAILS" size={25} />
    </Pressable>} />;
}

export function RideDetailHeader({title, date, distance, duration, average, highest, total}) {
  const c = useColors();
  const ripple = {color: c.rippleRow};
  const styles = use_styles();
  const animation = useRef(new Animated.Value(0)).current;
  const [reduce, setReduce] = useState(true);
  useEffect(() => {
    let active = true;
    AccessibilityInfo.isReduceMotionEnabled().then(value => { if (active) setReduce(value); }, () => {});
    const listener = AccessibilityInfo.addEventListener('reduceMotionChanged', setReduce);
    return () => { active = false; listener.remove(); };
  }, []);
  useEffect(() => {
    if (reduce) return;
    const reveal = Animated.timing(animation, {toValue: 1, duration: 220,
      easing: Easing.out(Easing.cubic), useNativeDriver: true});
    reveal.start();
    return () => reveal.stop();
  }, [animation, reduce]);
  const offset = animation.interpolate({inputRange: [0, 1], outputRange: [I18nManager.isRTL ? -12 : 12, 0]});
  return <Animated.View style={[styles.detail, !reduce && {transform: [{translateX: offset}]}]}>
    <View style={styles.row}>
      <Pressable accessibilityRole="button" accessibilityLabel="Back" onPress={() => action('history:close')}
        android_ripple={ripple} style={styles.back}>
        <LottieIcon name="BACK" size={25} style={I18nManager.isRTL && {transform: [{rotate: '180deg'}]}} />
      </Pressable>
      <View style={styles.rowCopy}>
        <Text accessibilityRole="header" style={styles.title}>{title}</Text>
        <Text style={styles.muted}>{date}</Text>
      </View>
    </View>
    <View style={styles.summary}>
      <View style={styles.row}><Metric name="Trip distance" value={distance} /><Metric name="Duration" value={duration} /></View>
      <View style={styles.row}><Metric name="Average speed" value={average} /><Metric name="Highest speed" value={highest} /></View>
      <View style={styles.row}><Metric name="Total recorded distance · all saved rides" value={total} /></View>
    </View>
  </Animated.View>;
}

export function RideDetailFooter({start, end, fuel, mileage, cost}) {
  const c = useColors();
  const styles = use_styles();
  return <View style={styles.detail}>
    <View style={styles.row}>
      <View style={styles.markerMetric}><LottieIcon name="ROUTE_START" size={22} color={c.accent} />
        <Metric name="Start" value={start} accent={c.accent} /></View>
      <View style={styles.markerMetric}><LottieIcon name="ROUTE_END" size={22} color={c.danger} />
        <Metric name="End" value={end} accent={c.danger} /></View>
    </View>
    <View style={styles.summary}>
      <View style={styles.row}>
        <Metric name="Petrol estimate" value={fuel} />
        {mileage ? <Metric name="Effective mileage" value={mileage} /> : null}
      </View>
      {cost ? <View style={styles.row}><Metric name="Estimated cost" value={cost} /></View> : null}
    </View>
  </View>;
}

const use_styles = themed(c => ({
  data: {padding: 16, gap: 8, paddingBottom: 24},
  intro: {gap: 14, marginBottom: 8},
  detail: {gap: 10, paddingBottom: 8},
  title: {fontSize: 28, fontWeight: '800', color: c.ink},
  heading: {fontSize: 17, fontWeight: '700', color: c.ink},
  muted: {fontSize: 13, color: c.muted},
  summary: {backgroundColor: c.card, borderColor: c.lineCard, borderWidth: 1, borderRadius: 14, padding: 12, gap: 10},
  row: {flexDirection: 'row', alignItems: 'center', gap: 10},
  metric: {flex: 1, gap: 2, minWidth: 0},
  markerMetric: {flex: 1, flexDirection: 'row', alignItems: 'center', gap: 6, minWidth: 0},
  value: {fontSize: 19, fontWeight: '700', color: c.inkSoft, fontVariant: ['tabular-nums']},
  ride: {minHeight: 68, padding: 12, flexDirection: 'row', alignItems: 'center', gap: 10,
    borderRadius: 12, backgroundColor: c.card, overflow: 'hidden'},
  rowCopy: {flex: 1, gap: 2},
  rideDistance: {fontSize: 16, fontWeight: '700', color: c.accent, fontVariant: ['tabular-nums']},
  arrow: {color: c.accent, fontSize: 25, includeFontPadding: false},
  back: {width: 48, height: 48, alignItems: 'center', justifyContent: 'center', borderRadius: 24, overflow: 'hidden'},
  gear: {color: c.accent, fontSize: 29},
  deleteButton: {minHeight: 48, alignItems: 'center', justifyContent: 'center', marginTop: 14},
  deleteText: {color: c.danger, fontSize: 14, fontWeight: '700'},
  modalBackdrop: {flex: 1, justifyContent: 'center', padding: 20, backgroundColor: c.scrimStrong},
  dialog: {backgroundColor: c.card, borderRadius: 18, borderWidth: 1, borderColor: c.lineCard, padding: 18, gap: 16},
  dialogButton: {minHeight: 48, alignItems: 'center', justifyContent: 'center', borderRadius: 12, borderWidth: 1, borderColor: c.lineCard},
  dangerButton: {backgroundColor: c.danger, borderColor: c.danger},
  dangerText: {color: c.onDanger, fontSize: 15, fontWeight: '700'},
}));
