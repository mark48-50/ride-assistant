/* Shared street layer for Navigation and Ride Details. Leaflet keeps ownership of route overlays. */
let rideLight = false;
let rideRestyle = () => {};

/* Called by the native pages; the map position, route and markers are left as they are. */
function setRideTheme(light) {
    rideLight = light;
    document.documentElement.classList.toggle('light', light);
    rideRestyle();
    if (window.rideRecolour) window.rideRecolour();
}

function addRideBasemap(map) {
    const raster = L.tileLayer('https://tile.openstreetmap.org/{z}/{x}/{y}.png', {
        attribution: '&copy; <a href="https://www.openstreetmap.org/copyright">OpenStreetMap contributors</a>',
        maxZoom: 19,
    }).addTo(map);
    const pane = map.createPane('rideVector');
    pane.style.zIndex = '199';
    pane.style.pointerEvents = 'none';

    const cdn = 'https://cdn.jsdelivr.net/npm/';
    const renderer = cdn + 'maplibre-gl@4.7.1/dist/maplibre-gl';
    const credits = '<a href="https://openfreemap.org/">OpenFreeMap</a> ' +
        '© <a href="https://openmaptiles.org/">OpenMapTiles</a> · ' +
        '<a href="https://www.openstreetmap.org/copyright">OpenStreetMap contributors</a>';

    function load(tag, url, integrity) {
        return new Promise((resolve, reject) => {
            const element = document.createElement(tag);
            element.integrity = 'sha384-' + integrity;
            element.crossOrigin = 'anonymous';
            element.onload = resolve;
            element.onerror = reject;
            if (tag === 'link') {
                element.rel = 'stylesheet';
                element.href = url;
            } else {
                element.src = url;
            }
            document.head.append(element);
        });
    }

    async function style(light) {
        const response = await fetch('https://tiles.openfreemap.org/styles/' + (light ? 'positron' : 'dark'), {
            signal: AbortSignal.timeout(8000),
        });
        if (!response.ok) throw new Error('Vector style unavailable');
        const result = await response.json();
        const fills = light ? {} : {
            background: '#101b21', water: '#173543', building: '#1e2f37',
            landuse_residential: '#15222a', landcover_wood: '#172d2a', landuse_park: '#1b3631',
        };
        const roads = light ? {} : {
            highway_minor: '#344750', highway_major_casing: '#15232a',
            highway_major_inner: '#52666e', highway_motorway_casing: '#3c352d',
            highway_motorway_inner: '#8e7859',
        };
        for (const layer of result.layers) {
            if (fills[layer.id]) {
                layer.paint[layer.type === 'background' ? 'background-color' : 'fill-color'] = fills[layer.id];
            }
            if (roads[layer.id]) layer.paint['line-color'] = roads[layer.id];
            if (layer['source-layer'] === 'transportation_name') {
                layer.minzoom = Math.max(layer.minzoom || 0, layer.id === 'highway_name_other' ? 14 : 11);
                if (!light) layer.paint['text-color'] = '#bccbd2';
                if (!light) layer.paint['text-halo-color'] = '#101b21';
            }
            if (layer.id === 'building') layer.minzoom = 16;
        }
        return result;
    }

    async function upgrade() {
        let styled = rideLight;
        await load('script', renderer + '.js', 'SYKAG6cglRMN0RVvhNeBY0r3FYKNOJtznwA0v7B5Vp9tr31xAHsZC0DqkQ/pZDmj');
        const [, , mapStyle] = await Promise.all([
            load('script', cdn + '@maplibre/maplibre-gl-leaflet@0.1.4/leaflet-maplibre-gl.js',
                'tXYNKOHx4T02jMP7YYCtBxPIv1B5gaA5mcVPBzqMp6d7VzWzxJgI2aWF/nJLrQdS'),
            load('link', renderer + '.css', 'MinO0mNliZ3vwppuPOUnGa+iq619pfMhLVUXfC4LHwSCvF9H+6P/KO4Q7qBOYV5V'),
            style(styled),
        ]);
        const vector = MaplibreGLLeaflet.maplibreGL({
            pane: 'rideVector', style: mapStyle, interactive: false, attributionControl: false,
        }).addTo(map);
        const gl = vector.getMaplibreMap();
        rideRestyle = async () => {
            if (styled === rideLight || !map.hasLayer(vector)) return;
            const wanted = rideLight;
            styled = wanted;
            try {
                const next = await style(wanted);
                if (wanted === rideLight) gl.setStyle(next);
            } catch (offline) { styled = !wanted; }
        };
        rideRestyle();
        function restoreRaster() {
            if (!map.hasLayer(raster)) raster.addTo(map);
            if (map.hasLayer(vector)) map.removeLayer(vector);
            map.attributionControl.removeAttribution(credits);
        }
        const deadline = setTimeout(restoreRaster, 12000);
        gl.once('idle', () => {
            if (!map.hasLayer(vector)) return;
            clearTimeout(deadline);
            map.attributionControl.addAttribution(credits);
            map.removeLayer(raster);
        });
        gl.getCanvas().addEventListener('webglcontextlost', () => {
            clearTimeout(deadline);
            restoreRaster();
        }, {once: true});
    }

    upgrade().catch(() => { /* The raster layer stays available. */ });
}
