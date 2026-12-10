# How Speedometer 1.3.0 displays a saved ride

## From GPS points to the map card

The trip-detail screen embeds a Google Maps SDK for Android `MapView`. Google supplies the street map and its labels. The app supplies the recorded track, its styling, and the endpoint markers.

| Step | Evidence in the supplied APK |
| --- | --- |
| Open a trip | `HistoryDetailsMapViewActivity.j` reads the `HistoryData` extra. `oh2.invokeSuspend` and `id3.e` look up the local trip by ID. |
| Recover its track | `ee3.a` copies the stored points into the presentation model’s ordered list, `yg2.i`. |
| Load the basemap | `res/layout/activity_history_details_mapview.xml` contains a Google `MapView` inside a card. `HistoryDetailsMapViewActivity.l` registers the map callback. The APK packages Maps SDK 18.1.0 and declares the Google Maps API key metadata. |
| Draw the ride | `nh2.invokeSuspend` passes the list to `gk3.b`. `ek3` adds coordinates to Google `PolylineOptions`. The drawing resources specify blue `#1476FF` and a 4 dp width. |
| Place pins and set zoom | `fk3` uses the from/to positions and the `img_history_from` and `img_history_to` drawables. Its bounds and camera update frame the track with padding. |
| Show addresses | `HistoryDetailsAddressView.n` binds the two endpoint address strings. The address resolution code in `vp4` includes Android’s `Geocoder.getFromLocation`. |
| Refresh a history preview | A separate code path checks for a local file, handles a bitmap and emits `trip_snapshot_path_update`. `HistoryTabListActivity` listens for that event and refreshes the list. The conditions that choose each preview on a device remain unverified. |

The route renderer uses the saved sequence of coordinates. This explains how it can show a detour even when the start and end addresses are the same. The reference app’s map preview and Ride Assistant’s custom route drawing can therefore use the same kind of input.

## Verification scope

Inspected compiled Android resources, the manifest, SDK version metadata and DEX instructions for package `gps.speedometer.gpsspeedometer.odometer`, version 1.3.0 (56). APK SHA-256 is `828438671510dccac32b34921ff5d5270bab8bfdc7127e761650ece59760e4ea`.

The host had no Android emulator or guest image installed, limited free disk space, and firmware virtualization was reported disabled. Runtime appearance, tile loading, offline behavior and the preview selected for a particular ride were not verified.

Google documents the map overlay used here in its [Maps SDK guide to polylines](https://developers.google.com/maps/documentation/android-sdk/shapes).
