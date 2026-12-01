/*
 * Jawk
 * Copyright (C) 2006 - 2026 MetricsHub
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Lesser General Public License as
 * published by the Free Software Foundation, either version 3 of the
 * License, or (at your option) any later version.
 */
(function() {
	'use strict';

	function installBenchmarkSupport(angular) {
		var siteModule = angular.module('sentry.site');
		var host = document.getElementById('benchmark-application');
		if (host) {
			host.innerHTML = '<jawk-benchmark-report></jawk-benchmark-report>';
		}

		siteModule.component('jawkBenchmarkReport', {
			controller: ['$http', '$q', BenchmarkController],
			controllerAs: '$ctrl',
			templateUrl: 'templates/benchmarks.html'
		});
	}

	// JMH modes in which a lower score is better (time per operation)
	var LOWER_IS_BETTER = { avgt: true, sample: true, ss: true };
	var ALLOCATION_METRIC = 'gc.alloc.rate.norm';
	// a change beyond the error margins and at least this large is highlighted
	var MAJOR_CHANGE = 0.10;

	function toNumber(value) {
		// JMH writes NaN and infinities as strings
		var number = typeof value === 'number' ? value : parseFloat(value);
		return isFinite(number) ? number : null;
	}

	function paramsLabel(params) {
		if (!params) {
			return '';
		}
		return Object.keys(params).sort().map(function(name) {
			return name + '=' + params[name];
		}).join(', ');
	}

	/*
	 * The parameters of a result, with the number of threads when it is not
	 * one: a run with -t 16 measures another workload than a run with -t 1.
	 */
	function runLabel(result) {
		var label = paramsLabel(result.params);
		if (result.threads && result.threads !== 1) {
			label += (label ? ', ' : '') + 'threads=' + result.threads;
		}
		return label;
	}

	function resultKey(result) {
		return result.benchmark + '|' + runLabel(result) + '|' + result.mode;
	}

	// System properties that describe the machine the run happened on (network
	// proxy, TLS trust store, HTTP authentication, temporary directory, user
	// account) and change from one run to the next without changing what is
	// measured. user.language and user.country are kept: they set the locale.
	var ENVIRONMENT_PROPERTY = /^-D(https?\.|ftp\.|socksProxy|javax\.net\.|jdk\.http\.|java\.io\.tmpdir=|user\.(home|dir|name)=)/;

	/*
	 * The arguments of the forked JVM (heap, GC, -XX flags, agents, and system
	 * properties such as -Djawk.forceGreedyRS that change what Jawk does),
	 * without the properties that only describe the environment.
	 */
	function jvmOptions(result) {
		return (result.jvmArgs || []).filter(function(argument) {
			return !ENVIRONMENT_PROPERTY.test(argument);
		}).join(' ');
	}

	/*
	 * The JMH settings that change what a score measures, e.g. "JMH 1.37,
	 * OpenJDK 64-Bit Server VM 21.0.5+11, 2 forks, warmup 2 × 500 ms,
	 * measurement 3 × 500 ms, JVM -Xmx1g".
	 */
	function settingsLabel(result) {
		function iterations(count, time, batchSize) {
			return count + ' \u00d7 ' + time + (batchSize && batchSize !== 1 ? ' (batch ' + batchSize + ')' : '');
		}
		var options = jvmOptions(result);
		// the harness and the forked JVM (which @Fork(jvm) can choose), not its
		// path, which differs between runners for the same JVM
		return 'JMH ' + result.jmhVersion + ', ' + [result.vmName, result.vmVersion].filter(Boolean).join(' ') + ', ' +
			result.forks + ' forks, warmup ' +
			iterations(result.warmupIterations, result.warmupTime, result.warmupBatchSize) + ', measurement ' +
			iterations(result.measurementIterations, result.measurementTime, result.measurementBatchSize) +
			(options ? ', JVM ' + options : '');
	}

	function summarize(result) {
		var metric = result.primaryMetric || {};
		var allocation = result.secondaryMetrics && result.secondaryMetrics[ALLOCATION_METRIC];
		return {
			score: toNumber(metric.score),
			error: toNumber(metric.scoreError),
			unit: metric.scoreUnit,
			forks: metric.rawData ? metric.rawData.length : null,
			settings: settingsLabel(result),
			allocation: allocation ? toNumber(allocation.score) : null
		};
	}

	/*
	 * Compares a benchmark of the selected release with the same benchmark of
	 * the baseline: "better" or "worse" when the difference is larger than
	 * the sum of the two error margins, "same" otherwise, "unknown" when a
	 * margin is missing.
	 */
	function compare(row) {
		var current = row.current;
		var baseline = row.baseline;
		var difference;
		var improved;
		if (!current || !baseline) {
			row.verdict = current ? 'new' : 'removed';
			return;
		}
		if (current.unit !== baseline.unit) {
			row.verdict = 'incomparable';
			return;
		}
		if (current.score === null || baseline.score === null || !baseline.score) {
			// JMH writes "NaN" when it could not compute a score
			row.verdict = 'noScore';
			return;
		}
		row.change = current.score / baseline.score - 1;
		if (current.settings !== baseline.settings) {
			// e.g. @Warmup or @Fork changed between the two tags
			row.verdict = 'settingsDiffer';
			return;
		}
		if (current.error === null || baseline.error === null) {
			// e.g. a run with one measurement iteration: no margin to judge by
			row.verdict = 'unknown';
			return;
		}
		difference = Math.abs(current.score - baseline.score);
		if (difference <= current.error + baseline.error) {
			row.verdict = 'same';
			return;
		}
		improved = LOWER_IS_BETTER[row.mode] ? current.score < baseline.score : current.score > baseline.score;
		row.verdict = improved ? 'better' : 'worse';
	}

	function buildRows(results, baselineResults) {
		var rowsByKey = {};
		var rows = [];

		function rowFor(result) {
			var key = resultKey(result);
			var row = rowsByKey[key];
			if (!row) {
				row = {
					benchmark: result.benchmark,
					params: runLabel(result),
					mode: result.mode,
					current: null,
					baseline: null,
					change: null,
					verdict: null
				};
				rowsByKey[key] = row;
				rows.push(row);
			}
			return row;
		}

		results.forEach(function(result) {
			rowFor(result).current = summarize(result);
		});
		if (baselineResults) {
			baselineResults.forEach(function(result) {
				rowFor(result).baseline = summarize(result);
			});
		}
		rows.forEach(compare);
		rows.sort(function(left, right) {
			return left.benchmark.localeCompare(right.benchmark) || left.params.localeCompare(right.params);
		});
		return rows;
	}

	function BenchmarkController($http, $q) {
		var $ctrl = this;
		var indexUrl = 'benchmarks/index.json';
		var loadCount = 0;

		$ctrl.loading = true;
		$ctrl.releaseLoading = false;
		$ctrl.error = null;
		$ctrl.releaseError = null;
		$ctrl.releases = [];
		$ctrl.rows = [];
		$ctrl.summary = null;
		$ctrl.hasAllocation = false;
		$ctrl.environment = null;
		$ctrl.baselineEnvironment = null;
		// the environments shown at the bottom of the page: selected, then baseline
		$ctrl.environments = [];
		$ctrl.selectedRelease = null;
		$ctrl.baselineRelease = null;

		$ctrl.shortBenchmarkName = function(benchmark) {
			var lastSeparatorIndex;
			var classSeparatorIndex;
			if (!benchmark) {
				return '';
			}
			lastSeparatorIndex = benchmark.lastIndexOf('.');
			if (lastSeparatorIndex < 0) {
				return benchmark;
			}
			classSeparatorIndex = benchmark.lastIndexOf('.', lastSeparatorIndex - 1);
			return benchmark.substring(classSeparatorIndex + 1);
		};

		$ctrl.releaseKey = function(release) {
			// null is the "No comparison" choice of the baseline
			return release ? release.versionPath || release.version : null;
		};

		$ctrl.releaseLabel = function(release) {
			if (!release) {
				return '';
			}
			return release.date ? release.version + ' (' + release.date + ')' : release.version;
		};

		$ctrl.baselineCandidates = function() {
			var selectedKey = $ctrl.releaseKey($ctrl.selectedRelease);
			return $ctrl.releases.filter(function(release) {
				return $ctrl.releaseKey(release) !== selectedKey;
			});
		};

		$ctrl.changeLabel = function(row) {
			var percent;
			if (row.verdict === 'new') {
				return 'new';
			}
			if (row.verdict === 'removed') {
				return 'removed';
			}
			if (row.verdict === 'incomparable') {
				return 'units differ';
			}
			if (row.verdict === 'noScore') {
				return 'no score';
			}
			percent = row.change * 100;
			return (percent > 0 ? '+' : '') + percent.toFixed(1) + '%';
		};

		// the unit of a row, "us/op \u2192 ns/op" when the baseline used another one
		$ctrl.unitLabel = function(row) {
			if (row.current && row.baseline && row.current.unit !== row.baseline.unit) {
				return row.baseline.unit + ' \u2192 ' + row.current.unit;
			}
			return (row.current || row.baseline).unit;
		};

		$ctrl.changeClass = function(row) {
			var major = row.change !== null && Math.abs(row.change) >= MAJOR_CHANGE;
			switch (row.verdict) {
			case 'better':
				return major ? 'bg-success text-success' : 'text-success';
			case 'worse':
				return major ? 'bg-danger text-danger' : 'text-danger';
			default:
				return 'text-muted';
			}
		};

		$ctrl.changeTitle = function(row) {
			switch (row.verdict) {
			case 'better':
				return 'Better than the baseline, beyond the error margins' +
					(Math.abs(row.change) >= MAJOR_CHANGE ? ', by ' + Math.round(MAJOR_CHANGE * 100) + '% or more' : '');
			case 'worse':
				return 'Worse than the baseline, beyond the error margins' +
					(Math.abs(row.change) >= MAJOR_CHANGE ? ', by ' + Math.round(MAJOR_CHANGE * 100) + '% or more' : '');
			case 'same':
				return 'Within the error margins of the baseline';
			case 'unknown':
				return 'No error margin for one of the two releases: the change cannot be judged';
			case 'new':
				return 'Not measured in the baseline release';
			case 'removed':
				return 'Not measured in the selected release';
			case 'noScore':
				return 'One of the two releases has no score (or a zero score) for this benchmark';
			case 'settingsDiffer':
				return 'Measured with other JMH settings: ' + row.baseline.settings + ' in the baseline, ' +
					row.current.settings + ' in the selected release';
			default:
				return 'The two releases report this benchmark in different units';
			}
		};

		$ctrl.runnerLabel = function(environment) {
			if (!environment || !environment.runner) {
				return '';
			}
			return [environment.runner.os, environment.runner.arch, environment.runner.name].filter(Boolean).join(' / ');
		};

		$ctrl.systemLabel = function(environment) {
			var label;
			var system;
			if (!environment || !environment.system) {
				return '';
			}
			system = environment.system;
			label = [system.platform, system.release, system.arch].filter(Boolean).join(' / ');
			if (system.cpuCount) {
				label += ' / ' + system.cpuCount + ' CPUs';
			}
			if (system.cpus && system.cpus.length) {
				label += ' / ' + system.cpus.join(', ');
			}
			if (system.totalMemory) {
				// rounded, so that two runners of the same kind compare equal; the
				// memory sets the default heap of the JVM, so it is compared too
				label += ' / ' + (system.totalMemory / 1073741824).toFixed(1) + ' GiB';
			}
			return label;
		};

		function javaIdentity(environment) {
			// the whole "java -version" output: the first line alone does not tell
			// distributions and VMs apart
			return environment && environment.javaVersion ? environment.javaVersion.trim() : '';
		}

		// true once the environments of the displayed releases were requested
		$ctrl.environmentsLoaded = false;

		/*
		 * Whether an environment tells on what the release was measured: the
		 * release workflow publishes a record with environmentCaptureError, and
		 * no system or Java details, when it could not capture them.
		 */
		function known(environment) {
			return !!environment && !environment.environmentCaptureError;
		}

		$ctrl.environmentUnknown = function() {
			return $ctrl.environmentsLoaded && !!$ctrl.baselineRelease &&
				(!known($ctrl.environment) || !known($ctrl.baselineEnvironment));
		};

		// the releases whose environment is missing, e.g. "7.3.00" or "7.4.00 and 7.3.00"
		$ctrl.missingEnvironments = function() {
			var missing = [];
			if (!known($ctrl.environment) && $ctrl.selectedRelease) {
				missing.push($ctrl.selectedRelease.version);
			}
			if (!known($ctrl.baselineEnvironment) && $ctrl.baselineRelease) {
				missing.push($ctrl.baselineRelease.version);
			}
			return missing.join(' and ');
		};

		$ctrl.environmentsDiffer = function() {
			var current = $ctrl.environment;
			var baseline = $ctrl.baselineEnvironment;
			if (!known(current) || !known(baseline)) {
				return false;
			}
			// the JMH arguments of the run (e.g. -f 1 -i 1, or JVM options) change the scores too
			return $ctrl.systemLabel(current) !== $ctrl.systemLabel(baseline) ||
				javaIdentity(current) !== javaIdentity(baseline) ||
				(current.jmhArgs || '').trim() !== (baseline.jmhArgs || '').trim();
		};

		function loadJson(url) {
			return url ? $http.get(url, { cache: false }).then(function(response) {
				return response.data;
			}) : $q.when(null);
		}

		function defaultBaseline(release) {
			// the release published just before the selected one
			var key = $ctrl.releaseKey(release);
			var index;
			for (index = 0; index + 1 < $ctrl.releases.length; index++) {
				if ($ctrl.releaseKey($ctrl.releases[index]) === key) {
					return $ctrl.releases[index + 1];
				}
			}
			return null;
		}

		$ctrl.selectRelease = function(release) {
			// ng-options with "track by" may hold copies: compare the keys
			if ($ctrl.baselineRelease && $ctrl.releaseKey($ctrl.baselineRelease) === $ctrl.releaseKey(release)) {
				$ctrl.baselineRelease = defaultBaseline(release);
			}
			$ctrl.load();
		};

		$ctrl.load = function() {
			var release = $ctrl.selectedRelease;
			var baseline = $ctrl.baselineRelease;
			var token = ++loadCount;
			if (!release) {
				return;
			}

			$ctrl.releaseLoading = true;
			$ctrl.releaseError = null;
			$ctrl.rows = [];
			$ctrl.summary = null;
			$ctrl.environment = null;
			$ctrl.baselineEnvironment = null;
			$ctrl.environments = [];
			$ctrl.environmentsLoaded = false;

			$q.all([
				loadJson(release.jmh),
				baseline ? loadJson(baseline.jmh) : $q.when(null)
			]).then(function(data) {
				var summary = { better: 0, worse: 0, same: 0, oneRelease: 0, notComparable: 0 };
				if (token !== loadCount) {
					return;
				}
				$ctrl.rows = buildRows(data[0] || [], baseline ? data[1] || [] : null);
				$ctrl.hasAllocation = $ctrl.rows.some(function(row) {
					return (row.current && row.current.allocation !== null) ||
						(row.baseline && row.baseline.allocation !== null);
				});
				if (baseline) {
					$ctrl.rows.forEach(function(row) {
						if (row.verdict === 'new' || row.verdict === 'removed') {
							summary.oneRelease++;
						} else if (row.verdict === 'incomparable' || row.verdict === 'noScore' ||
							row.verdict === 'settingsDiffer' || row.verdict === 'unknown') {
							summary.notComparable++;
						} else {
							summary[row.verdict]++;
						}
					});
					$ctrl.summary = summary;
				}
			}, function() {
				if (token === loadCount) {
					$ctrl.releaseError = 'Benchmark results could not be loaded for ' + release.version +
						(baseline ? ' or ' + baseline.version : '') + '.';
				}
			}).finally(function() {
				if (token === loadCount) {
					$ctrl.releaseLoading = false;
				}
			});

			$q.all([
				loadJson(release.environment).catch(function() {
					return null;
				}),
				baseline ? loadJson(baseline.environment).catch(function() {
					return null;
				}) : $q.when(null)
			]).then(function(environments) {
				if (token !== loadCount) {
					return;
				}
				$ctrl.environment = environments[0];
				$ctrl.baselineEnvironment = environments[1];
				$ctrl.environmentsLoaded = true;
				if (environments[0]) {
					$ctrl.environments.push({ release: release, environment: environments[0] });
				}
				if (environments[1]) {
					$ctrl.environments.push({ release: baseline, environment: environments[1] });
				}
			});
		};

		$http.get(indexUrl, { cache: false }).then(function(response) {
			var data = response.data || {};
			var latest = data.latest;
			var releases = data.releases || [];
			var selected = releases.length ? releases[0] : null;
			var index;

			$ctrl.releases = releases;
			for (index = 0; index < releases.length; index++) {
				if (releases[index].version === latest) {
					selected = releases[index];
					break;
				}
			}

			if (!selected) {
				$ctrl.error = 'No published benchmark releases were found in ' + indexUrl + '.';
				return;
			}

			$ctrl.selectedRelease = selected;
			$ctrl.baselineRelease = defaultBaseline(selected);
			$ctrl.load();
		}, function() {
			$ctrl.error = 'No benchmark index is published yet. Release benchmarks will create ' + indexUrl + '.';
		}).finally(function() {
			$ctrl.loading = false;
		});
	}

	function showAngularMissing() {
		var host = document.getElementById('benchmark-application');
		if (host) {
			host.innerHTML = '<div class="alert alert-warning">AngularJS is not available, so benchmark results cannot be loaded dynamically.</div>';
		}
	}

	function installWhenReady() {
		if (!window.angular) {
			showAngularMissing();
			return;
		}
		installBenchmarkSupport(window.angular);
	}

	document.addEventListener('DOMContentLoaded', installWhenReady);
}());
