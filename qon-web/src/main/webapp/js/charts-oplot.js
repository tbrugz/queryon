/*
 * Observable Plot chart rendering for QueryOn.
 * Depends on: qon-base.js, vendor/oplot.min.js (global Plot)
 */

var OPLOT_MAX_ORDINAL_TICKS = 24;
var OPLOT_DEFAULT_HEIGHT = 500;
var OPLOT_ISO_DATE_RE = /^\d{4}-\d{2}-\d{2}(?:[T ]\d{2}:\d{2}(?::\d{2}(?:\.\d+)?)?(?:Z|[+-]\d{2}:?\d{2})?)?$/;
var OPLOT_TZ_RE = /(?:Z|[+-]\d{2}:?\d{2})$/;

var oplotLastState = null;
var oplotResizeTimer = null;
var oplotResizeBound = false;

function runOPlot(url, columns, xaxis, chartType, containerId, callbackOk, callbackError) {
	qonAjax({
		url: url,
		dataType: 'json',
		success: function(data) {
			try {
				var qondata = getQonData(data);
				if (!Array.isArray(qondata) || qondata.length === 0) {
					throw 'no data returned';
				}
				var validCols = oplotValidateColumns(qondata, columns);
				if (xaxis) {
					oplotValidateXAxis(qondata, xaxis);
				}

				oplotLastState = {
					qondata: qondata,
					columns: validCols,
					xaxis: xaxis || '',
					chartType: chartType || 'line',
					containerId: containerId,
					onRendered: callbackOk
				};
				oplotRenderState(oplotLastState);
				oplotBindResize();

				if (callbackOk) { callbackOk(); }
			}
			catch (e) {
				console.log('runOPlot: error: ', e);
				if (callbackError) { callbackError(e); }
			}
		},
		error: function(xhr, textStatus, errorThrown) {
			var err;
			if (textStatus === 'parsererror') {
				err = 'Error parsing JSON response' + (errorThrown ? ': ' + errorThrown : '');
			}
			else if (xhr && xhr.responseText) {
				err = xhr;
			}
			else if (xhr && xhr.status) {
				err = xhr.status + ': ' + xhr.statusText;
			}
			else {
				err = errorThrown || textStatus || 'Request failed';
			}
			if (callbackError) { callbackError(err); }
			else { console.log('runOPlot: ajax error: ', err); }
		}
	});
}

function oplotValidateColumns(data, columns) {
	var keys = Object.keys(data[0]);
	var requested = [];
	if (columns) {
		for (var i = 0; i < columns.length; i++) {
			var col = columns[i].trim();
			if (col) {
				requested.push(col);
			}
		}
	}
	if (requested.length === 0) {
		throw 'no column selected [columns available: ' + keys.join(', ') + ']';
	}
	var keysOk = [], keysNok = [];
	for (var j = 0; j < requested.length; j++) {
		if (keys.indexOf(requested[j]) >= 0) {
			keysOk.push(requested[j]);
		}
		else {
			keysNok.push(requested[j]);
		}
	}
	if (keysNok.length > 0) {
		console.warn('columns not found: ', keysNok);
		throw 'columns not found: ' + keysNok.join(', ') + ' [columns available: ' + keys.join(', ') + ']';
	}
	return keysOk;
}

function oplotValidateXAxis(data, column) {
	var keys = Object.keys(data[0]);
	if (keys.indexOf(column) < 0) {
		throw 'x-axis column not found: ' + column + ' [columns available: ' + keys.join(', ') + ']';
	}
}

function oplotIsNumericValue(v) {
	if (typeof v === 'number') {
		return Number.isFinite(v);
	}
	if (typeof v === 'string') {
		var trimmed = v.trim();
		if (!trimmed) { return false; }
		return Number.isFinite(Number(trimmed));
	}
	return false;
}

function oplotParseIsoDate(v) {
	if (v instanceof Date) {
		return Number.isNaN(v.getTime()) ? null : { date: v, hasTz: true };
	}
	if (typeof v !== 'string') { return null; }
	var s = v.trim();
	if (!OPLOT_ISO_DATE_RE.test(s)) { return null; }
	var hasTz = OPLOT_TZ_RE.test(s);
	var iso;
	if (s.length === 10) {
		iso = s + 'T00:00:00Z';
	}
	else if (hasTz) {
		iso = s.replace(' ', 'T');
	}
	else {
		iso = s.replace(' ', 'T') + 'Z';
	}
	var d = new Date(iso);
	return Number.isNaN(d.getTime()) ? null : { date: d, hasTz: hasTz };
}

function oplotPrepareXValues(data, xaxis) {
	if (!xaxis) {
		var idxVals = [];
		for (var i = 0; i < data.length; i++) {
			idxVals.push(i);
		}
		return { values: idxVals, type: 'linear', label: 'Row #', domain: null };
	}

	var raw = [];
	var nonNullCount = 0;
	var allNumeric = true;
	var allDates = true;
	var anyHasTz = false;

	for (var j = 0; j < data.length; j++) {
		var v = data[j][xaxis];
		raw.push(v);
		if (v === null || v === undefined || v === '') {
			continue;
		}
		nonNullCount++;
		if (allNumeric && !oplotIsNumericValue(v)) {
			allNumeric = false;
		}
		if (allDates) {
			var parsed = oplotParseIsoDate(v);
			if (!parsed) {
				allDates = false;
			}
			else if (parsed.hasTz) {
				anyHasTz = true;
			}
		}
	}

	if (nonNullCount > 0 && allNumeric) {
		var numVals = raw.map(function(v) {
			return (v === null || v === undefined || v === '') ? null : Number(v);
		});
		return { values: numVals, type: 'linear', label: xaxis, domain: null };
	}

	if (nonNullCount > 0 && allDates) {
		var dateVals = raw.map(function(v) {
			if (v === null || v === undefined || v === '') { return null; }
			var p = oplotParseIsoDate(v);
			return p ? p.date : null;
		});
		return { values: dateVals, type: anyHasTz ? 'time' : 'utc', label: xaxis, domain: null };
	}

	// Categorical / ordinal: preserve query row order
	var strVals = [];
	var domain = [];
	var seen = Object.create(null);
	for (var k = 0; k < raw.length; k++) {
		var label = (raw[k] === null || raw[k] === undefined) ? '' : String(raw[k]);
		strVals.push(label);
		if (!seen[label]) {
			seen[label] = true;
			domain.push(label);
		}
	}
	return { values: strVals, type: 'ordinal', label: xaxis, domain: domain };
}

function oplotThinTicks(domain, maxTicks) {
	if (!domain || domain.length <= maxTicks) {
		return domain;
	}
	var step = Math.ceil(domain.length / maxTicks);
	var ticks = [];
	for (var i = 0; i < domain.length; i += step) {
		ticks.push(domain[i]);
	}
	var last = domain[domain.length - 1];
	if (ticks[ticks.length - 1] !== last) {
		ticks.push(last);
	}
	return ticks;
}

function oplotBuildPoints(data, columns, xValues) {
	var points = [];
	var hasNumeric = false;
	for (var c = 0; c < columns.length; c++) {
		var col = columns[c];
		for (var i = 0; i < data.length; i++) {
			var rawY = data[i][col];
			var yVal = (rawY === null || rawY === undefined || rawY === '') ? null : Number(rawY);
			if (yVal !== null && Number.isFinite(yVal)) {
				hasNumeric = true;
			}
			else {
				yVal = null;
			}
			points.push({
				x: xValues[i],
				y: yVal,
				series: col
			});
		}
	}
	if (!hasNumeric) {
		throw 'Series data for columns [' + columns.join(', ') + '] is not numeric';
	}
	return points;
}

function oplotRenderState(state) {
	var container = document.getElementById(state.containerId);
	if (!container) { return; }

	var xInfo = oplotPrepareXValues(state.qondata, state.xaxis);
	var chartType = state.chartType || 'line';

	// For bar charts, force a band/ordinal X scale so bars render cleanly for any X data type
	var xValues = xInfo.values;
	var xType = xInfo.type;
	var xDomain = xInfo.domain;
	if (chartType === 'bar' && xType !== 'ordinal') {
		var barLabels = [];
		var barDomain = [];
		var barSeen = Object.create(null);
		for (var i = 0; i < xValues.length; i++) {
			var v = xValues[i];
			var lbl;
			if (v instanceof Date) {
				lbl = state.qondata[i][state.xaxis] != null ? String(state.qondata[i][state.xaxis]) : v.toISOString();
			}
			else {
				lbl = (v === null || v === undefined) ? '' : String(v);
			}
			barLabels.push(lbl);
			if (!barSeen[lbl]) {
				barSeen[lbl] = true;
				barDomain.push(lbl);
			}
		}
		xValues = barLabels;
		xType = 'ordinal';
		xDomain = barDomain;
	}

	var points = oplotBuildPoints(state.qondata, state.columns, xValues);

	var width = Math.max(container.clientWidth || 800, 300);
	var containerHeight = container.clientHeight || OPLOT_DEFAULT_HEIGHT;
	var legendSpace = 32;
	var height = Math.max(containerHeight - legendSpace, 240);

	var xOpts = {
		grid: true,
		label: xInfo.label
	};
	var marginBottom = 40;

	if (xType === 'ordinal') {
		xOpts.domain = xDomain;
		var ticks = oplotThinTicks(xDomain, OPLOT_MAX_ORDINAL_TICKS);
		xOpts.ticks = ticks;
		var maxLabelLen = 0;
		for (var t = 0; t < ticks.length; t++) {
			if (ticks[t].length > maxLabelLen) {
				maxLabelLen = ticks[t].length;
			}
		}
		if (ticks.length > 8 || maxLabelLen > 10) {
			xOpts.tickRotate = -35;
			marginBottom = Math.min(110, Math.max(55, Math.round(maxLabelLen * 4.5) + 25));
		}
	}
	else if (xType === 'utc') {
		xOpts.type = 'utc';
	}
	else if (xType === 'time') {
		xOpts.type = 'time';
	}

	var marks;
	if (chartType === 'bar') {
		marks = [
			Plot.ruleY([0]),
			Plot.barY(points, { x: 'x', y: 'y', fill: 'series', tip: true })
		];
	}
	else if (chartType === 'area') {
		marks = [
			Plot.areaY(points, { x: 'x', y1: 0, y2: 'y', z: 'series', fill: 'series', fillOpacity: 0.25 }),
			Plot.lineY(points, { x: 'x', y: 'y', stroke: 'series', strokeWidth: 2 }),
			Plot.ruleX(points, Plot.pointerX({ x: 'x', strokeOpacity: 0.25 })),
			Plot.dot(points, Plot.pointerX({ x: 'x', y: 'y', stroke: 'series', fill: '#fff', r: 4 })),
			Plot.tip(points, Plot.pointerX({ x: 'x', y: 'y', stroke: 'series' }))
		];
	}
	else if (chartType === 'dot') {
		marks = [
			Plot.dot(points, { x: 'x', y: 'y', stroke: 'series', fill: 'series', fillOpacity: 0.7, r: 3.5, tip: true })
		];
	}
	else {
		// default: line chart
		marks = [
			Plot.lineY(points, { x: 'x', y: 'y', stroke: 'series', strokeWidth: 2 }),
			Plot.ruleX(points, Plot.pointerX({ x: 'x', strokeOpacity: 0.25 })),
			Plot.dot(points, Plot.pointerX({ x: 'x', y: 'y', stroke: 'series', fill: '#fff', r: 4 })),
			Plot.tip(points, Plot.pointerX({ x: 'x', y: 'y', stroke: 'series' }))
		];
	}

	var plot = Plot.plot({
		width: width,
		height: height,
		marginLeft: 65,
		marginRight: 20,
		marginTop: 20,
		marginBottom: marginBottom,
		style: {
			background: '#fff',
			fontSize: '11px'
		},
		x: xOpts,
		y: {
			grid: true,
			label: state.columns.length === 1 ? state.columns[0] : null
		},
		color: {
			legend: true,
			domain: state.columns
		},
		marks: marks
	});

	container.innerHTML = '';
	container.appendChild(plot);
}

function oplotBindResize() {
	if (oplotResizeBound) { return; }
	oplotResizeBound = true;
	window.addEventListener('resize', function() {
		if (!oplotLastState) { return; }
		if (oplotResizeTimer) { clearTimeout(oplotResizeTimer); }
		oplotResizeTimer = setTimeout(function() {
			if (!oplotLastState) { return; }
			oplotRenderState(oplotLastState);
			if (oplotLastState.onRendered) {
				oplotLastState.onRendered();
			}
		}, 150);
	});
}

function svgDownloadLink(svg) {
	if (!svg) { return ''; }
	var clone = svg.cloneNode(true);
	clone.setAttribute('version', '1.1');
	clone.setAttribute('xmlns', 'http://www.w3.org/2000/svg');

	var svgText = clone.outerHTML;
	var bytes = new TextEncoder().encode(svgText);
	var binary = '';
	for (var i = 0; i < bytes.length; i++) {
		binary += String.fromCharCode(bytes[i]);
	}
	var b64 = btoa(binary);

	return "<a href-lang='image/svg+xml' href='data:image/svg+xml;base64," + b64 + "' download='plot.svg' title='plot.svg'>download SVG</a>";
}
