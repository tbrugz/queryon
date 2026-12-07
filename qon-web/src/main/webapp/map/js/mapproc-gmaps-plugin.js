/*
 * Optional Google Maps basemap plugin for Leaflet (mapproc-geojs.html).
 * Activated when maps.json defines a non-empty `gmapsKey`.
 * Lazily loads vendor Leaflet.GoogleMutant.js on init and Google Maps JS API
 * when a Google Maps base layer is first selected.
 */
(function() {
	'use strict';

	var GOOGLE_MUTANT_SRC = '../js/vendor/leaflet/Leaflet.GoogleMutant.js';
	var GMAPS_TYPE_LABELS = {
		roadmap: 'Google Roadmap',
		satellite: 'Google Satellite',
		hybrid: 'Google Hybrid',
		terrain: 'Google Terrain',
	};
	var DEFAULT_GMAPS_TYPES = ['roadmap', 'satellite', 'hybrid', 'terrain'];

	var gmapsApiRequested = false;
	var mutantLoadCallbacks = null;

	function ensureGoogleMapsApiLoaded(gmapsKey) {
		if(gmapsApiRequested || (window.google && window.google.maps && window.google.maps.Map)) {
			return;
		}
		gmapsApiRequested = true;
		window.__qonGoogleMapsLoaded = function() {};
		var script = document.createElement('script');
		script.async = true;
		script.defer = true;
		script.src = 'https://maps.googleapis.com/maps/api/js?key='
			+ encodeURIComponent(gmapsKey)
			+ '&callback=__qonGoogleMapsLoaded';
		script.onerror = function() {
			gmapsApiRequested = false;
			console.warn('Error loading Google Maps JS API');
		};
		document.head.appendChild(script);
	}

	function ensureGoogleMutantLoaded(callback) {
		if(L.gridLayer && typeof L.gridLayer.googleMutant === 'function') {
			callback();
			return;
		}
		if(mutantLoadCallbacks) {
			mutantLoadCallbacks.push(callback);
			return;
		}
		mutantLoadCallbacks = [callback];
		var script = document.createElement('script');
		script.src = GOOGLE_MUTANT_SRC;
		script.onload = function() {
			var cbs = mutantLoadCallbacks;
			mutantLoadCallbacks = null;
			for(var i = 0; i < cbs.length; i++) {
				cbs[i]();
			}
		};
		script.onerror = function() {
			mutantLoadCallbacks = null;
			console.warn('Error loading ' + GOOGLE_MUTANT_SRC);
		};
		document.head.appendChild(script);
	}

	function registerGoogleLayers(map, ctx, gmapsKey) {
		if(!map || !map._container || !L.gridLayer || typeof L.gridLayer.googleMutant !== 'function') {
			return;
		}
		console.info("registerGoogleLayers [gmapsKey ",(gmapsKey?'defined':'undefined'),"]");
		var types = (Array.isArray(ctx.mapsData.gmapsTypes) && ctx.mapsData.gmapsTypes.length > 0)
			? ctx.mapsData.gmapsTypes
			: DEFAULT_GMAPS_TYPES;
		var gmapsDefault = ctx.mapsData.gmapsDefault;

		for(var i = 0; i < types.length; i++) {
			var type = types[i];
			var label = GMAPS_TYPE_LABELS[type];
			if(!label) {
				console.warn('Unknown Google Maps layer type:', type);
				continue;
			}
			var layer = L.gridLayer.googleMutant({
				type: type,
				maxZoom: 21,
				maxNativeZoom: 21,
			});
			layer.on('add', function() {
				ensureGoogleMapsApiLoaded(gmapsKey);
			});
			var setActive = (gmapsDefault === type) || (gmapsDefault === true && i === 0);
			ctx.registerMapBaseLayer(label, layer, setActive);
		}
	}

	window.qonMapPlugins = window.qonMapPlugins || [];
	window.qonMapPlugins.push(function(map, ctx) {
		var gmapsKey = (ctx && ctx.mapsData && typeof ctx.mapsData.gmapsKey === 'string')
			? ctx.mapsData.gmapsKey.trim()
			: '';
		if(!gmapsKey) {
			console.info("gmapsKey undefined");
			return;
		}
		ensureGoogleMutantLoaded(function() {
			registerGoogleLayers(map, ctx, gmapsKey);
		});
	});
})();
