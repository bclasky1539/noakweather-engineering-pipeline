# Changelog

All notable changes to the NoakWeather Engineering Pipeline project will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.0.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## Unreleased

### Added
- SonarQube Cloud analysis of the Python Glue jobs (`glue-jobs`) as a separate project, run by `.github/workflows/sonarcloud-python.yml` (#267)

## Version 1.35.17-SNAPSHOT - December 23, 2026

### Fixed
- A single-match main-body group (wind, visibility, altimeter, temperature/dewpoint, ...) could match a later token and replace the value it stored, with no parse issue recorded. A single-match handler now parses once per section; a second matching token is left in unparsedMainBody. The minimum visibility group is only recognized directly after the prevailing visibility (#270)

### Changed
- When the main body holds both a Q and an A altimeter group (MHTE, MHLC), the first is kept and the second is left in unparsedMainBody; previously the A value replaced the Q value, so pressure for these stations changes from inHg to hPa (#270)

### Known Issues
- A repeating group (sky condition, present weather, RVR) that follows a stray token is still added, for example the sky layers after "YLO 27009KT 6000" in an EHEH report (#270)

## Version 1.35.16-SNAPSHOT - December 23, 2026

### Fixed
- A bare number in the METAR main body (for example "A 2982" at MHTE) was parsed as the altimeter setting and replaced a pressure group parsed earlier. The main-body altimeter pattern now requires a unit prefix (A, AA, Q, QNH) or the INS suffix, as the remarks pattern does (#269)

### Known Issues
- A single-match group handler can match again later in the main body and replace the value it stored, for example a bare 4-digit number stored as the visibility or minimum visibility (#270)

## Version 1.35.15-SNAPSHOT - December 18, 2026

### Added
- Parsing of the sea state group in the METAR main body (`WTsTs/SS'` and `WTsTs/HHsHsHs`), for example `W13/H9` at EHJR. A new `seaState` field holds the sea surface temperature (°C), the state of sea (WMO code table 3700, 0-9) and the significant wave height (decimetres, converted to metres). Values of `//` are stored as null (#194)

### Known Issues
- A missing wind group reported as `/////KT` stays in the unparsed main body and is recorded as a REJECTED parse issue by the wind handler (#194)

## Version 1.35.14-SNAPSHOT - December 17, 2026

### Fixed
- likelyIMC/likelyVMC now consider visibility reported in metres (#260)
  - `isLikelyIMC()` treats visibility below 5000 m as IMC, matching the existing 5 KM threshold. Previously only SM and KM visibility were compared, so metre visibility never affected the result.
  - Example: `METAR EGLL 151750Z 27005KT 2000 BR SCT020 10/09 Q1012` is now likelyIMC true and likelyVMC false.
  - 9999 (10 km or more) and CAVOK are not IMC on visibility alone.

### Added
- UAT watch pattern `260-imc-metre-visibility` for prevailing visibility below 5000 m.

## Version 1.35.13-SNAPSHOT - December 17, 2026

### Added
- Ceilometer cloud remark parsed into a structured field (#59)
  - `CLD FROM CEILOMETER RWY nn ...`, reported by MKJP when the main-body sky group is not available (`//////`), is now parsed instead of landing in `remarks.freeText`.
  - New records `CeilometerCloud` (runway and a list of layers) and `CeilometerLayer` (coverage FEW, SCT, BKN or OVC, and height in feet as reported, with a derived height in metres).
  - `NCD` (no cloud detected) is stored as a reading with no layers; `noCloudDetected` is true.
  - `CeilingRemarks` gains a fourth component, `ceilometer`. JSON path: `remarks.ceiling.ceilometer`.
  - Main-body `skyConditions` are not changed: the remark supplements the `//////` sky group and does not replace it.
  - Example: `RMK CLD FROM CEILOMETER RWY 30 SCT 3400FT` gives runway 30 with one SCATTERED layer at 3400 ft.
- UAT watch pattern `59-ceilometer-remark`.

### Changed
- Golden output: every `remarks.ceiling` line now includes `ceilometer=null` when no ceilometer remark is reported.

### Known Issues
- A misspelled remark marker (`RMRKS`, `RMKS`) still puts the ceilometer text in the main body (#220).

## Version 1.35.12-SNAPSHOT - December 15, 2026

### Fixed
- Unparsed (fallback) reports now keep the raw report text and the real observation time (#262)
  - When a report fails to parse, the fallback record now sets `rawText` to the extracted report text (header line plus report for METAR), matching what a successfully parsed report stores. Previously only `rawData` was set and `rawText` was empty.
  - `observationTime` now comes from the NOAA response header line (`yyyy/MM/dd HH:mm`, UTC), validated strictly so that impossible dates such as `2026/02/30` are rejected. Previously it was the fetch time.
  - When the header is missing or invalid, the fetch time is still used, because the DynamoDB sort key requires a non-null observation time.
  - New metadata key `observation_time_source` (`header` or `fetch`) records which source was used. Successfully parsed reports are unchanged and do not carry the key.
  - Example: HKJK `151530Z06013KT` (no space between the time and wind groups) now stores the full report text and an observation time of 2026-12-15T15:30Z.

### Added
- UAT watch pattern `262-time-wind-no-space` for reports with no space between the observation time and wind groups.

### Known issues
- An invalid header date makes the METAR parser throw an unexpected `DateTimeException` (logged at ERROR) before the fallback takes over. The fallback result is correct, but the parser does not reject the date cleanly.

## Version 1.35.11-SNAPSHOT - December 14, 2026

### Fixed
- A sky coverage code without a height (bare FEW, SCT, BKN, OVC or VV) no longer creates a sky layer; the token stays in unparsedMainBody (#223)
- VV/// (obscured sky, vertical visibility not measurable) is accepted as a vertical visibility layer with no height instead of being rejected, and is treated as IMC (#223)

## Version 1.35.10-SNAPSHOT - December 13, 2026

### Fixed
- Temperature and dewpoint reported as minus zero (`M00`, or a sign of 1 with a value of 000 in the remark groups) are stored as 0.0 instead of -0.0 (#257). The `Temperature` value object normalizes all components (current, dewpoint, maximum, minimum), so every parser path is covered.

### Added
- Golden corpus: KFSI report covering the bare `M` sky condition (#207) and the `M00` dewpoint (#257).
- `TemperatureTest`: coverage for a forecast time without a temperature (pre-existing gap).
- UAT discovery watch patterns for #257.

### Changed
- Golden output: two temperatures corrected from -0.0 to 0.0.
- UAT discovery script: #207, #225, #241, #242, #249 and #251 marked as closed.

## Version 1.35.9-SNAPSHOT - December 10, 2026

### Documentation
- Replaced user-specific paths and environment names in the setup guides with generic ones, so the guides work for anyone who clones the repository
- Corrected the IAM user and DynamoDB table steps in AWS_IAM_DYNAMODB_SETUP.md
- Corrected the example epoch in PHASE_4_GSI_DEPLOYMENT_GUIDE.md
- Corrected the bucket naming rule and cost assumption in S3_BUCKET_SETUP.md
- Corrected the CLR and report-modifier definitions in WEATHER_FORMAT_REFERENCES.md
- Added the required `--source_date` argument to the local Docker command in glue-jobs/README.md
- Updated README.md: removed Snowflake, clarified that ingestion writes to S3 only, and marked placeholder modules
- Removed contractions and first-person wording. Also, updated maintenance dates

## Version 1.35.8-SNAPSHOT - December 9, 2026

### Fixed
- The Russian and CIS cloud base remark QBBhhh is now parsed as the lowest
  cloud base in metres (with feet derived) and stored with the ceiling
  remarks, instead of staying in freeText (#251).

## Version 1.35.7-SNAPSHOT - December 9, 2026

### Security
- Jackson 2.18.2 -> 2.23.0 (now managed through the Jackson BOM),
  Log4j 2.25.3 -> 2.26.1, AWS SDK 2.41.10 -> 2.60.1 and
  SLF4J API 2.0.7 -> 2.0.20, clearing their known vulnerabilities.
- The unused async Netty client is excluded from the AWS SDK
  dependencies; commons-codec no longer ships with the AWS SDK.
- The unused Snowflake JDBC driver and AWS CDK library are removed.

### Changed
- WireMock is declared only in weather-ingestion, the one module that
  uses it, instead of being inherited by every module.
- Test libraries updated: AssertJ 3.27.7, Mockito 5.25.0,
  Testcontainers 2.0.5, Awaitility 4.4.0. Mockito and Awaitility
  versions are now managed in the platform parent.

## Version 1.35.6-SNAPSHOT - December 7, 2026

### Fixed
- The variable wind direction group (e.g. 360V140) is now stored in
  variabilityFrom and variabilityTo. Previously it was consumed and
  lost without a trace (#249).

## Version 1.35.5-SNAPSHOT - December 4, 2026

### Fixed
- A wind group with its unit written twice (e.g. 02012G22KTKT) is now
  parsed as the single-unit group, with a WARNING parse issue recording
  the correction. Other malformed units remain unparsed (#236).

## Version 1.35.4-SNAPSHOT - December 3, 2026

### Fixed
- A lone intensity sign ("-" or "+") is no longer read as present weather.
  In remarks, it stays in freeText. In the main body it goes to
  unparsedMainBody (#229).

## Version 1.35.3-SNAPSHOT - December 3, 2026

### Fixed
- Runway visual range without the FT suffix is now read as metres, as ICAO
  specifies (#242). Values are stored as reported with their unit, and the
  feet values used by Silver are converted from it. Previously metric RVR was
  stored as feet, about a third of its real value.

## Version 1.35.2-SNAPSHOT - December 3, 2026

### Fixed
- METAR minimum visibility group (VNVNVNVNDv) no longer overwrites the prevailing visibility (#241). A four-digit meter group that follows a metric prevailing visibility (for example `0350 0250SW`) is stored as the minimum visibility with its direction and the prevailing visibility is preserved.

### Added
- `MinimumVisibility` value object (distance in meters, compass direction or null).
- `minimumVisibility` field on `NoaaWeatherData` (METAR/SPECI only; null for products that do not carry it). New nullable top-level field in the Bronze JSON; the Glue/Athena impact is reviewed under #123.
- Parse issues for the minimum visibility group: WARNING when the minimum is not below the prevailing visibility and REJECTED for an invalid direction (for example `0250EW`), with the prevailing visibility preserved.
- UAT discovery watch patterns for #223 (malformed cloud group) and #241 (minimum visibility).

### Changed
- Golden output renders `minimumVisibility`; TTPP prevailing visibility corrected from 4000 m to 9000 m.
- UAT discovery script: status updates for closed issues.

## Version 1.35.1-SNAPSHOT - November 30, 2026

### Fixed
- A dewpoint reported above the temperature no longer causes the temperature
  to be lost (#221). Within 2 °C both values are kept and flagged for review;
  beyond that, only the dewpoint is dropped. This applies to the main-body
  group and the remarks T-group.

### Added
- WARNING parse issue kind for values that were kept but need review, with a
  parse_warning metric and warning= in the batch summary line

## Version 1.35.0-SNAPSHOT - November 27, 2026

### Added
- Significant cloud types in remarks are parsed with directions,
  location and movement, for example `ACSL NE`, `ACC DSNT N AND W`
  and `ACSL SW-S MOV E` (#225)
- New cloud type codes: SCSL, CCSL and CBMAM
- New cloud locations: DSNT, VC and DSIPTD

### Changed
- ACC and CBMAM are parsed as cloud types instead of thunderstorm
  locations (#225)

## Version 1.34.0-SNAPSHOT - November 25, 2026

### Added
- Parsing of QFE and QNH remark groups reported in millimeters of mercury by
  Russian-region stations (#193). These groups previously fell into
  `remarks.freeText`.
  - `QNHnnn` (for example `QNH768`) is stored in `remarks.secondaryAltimeter`
    as mmHg. A four-digit QNH remains hPa, and main-body altimeter parsing is
    unchanged.
  - `QFEnnn` and `QFEnnn/nnnn` (for example `QFE752/1003`) are stored in the
    new `remarks.qfe` component as an `AerodromePressure`, keeping both the
    mmHg value and the reported hPa value.
- `MILLIMETERS_HG` unit in `PressureUnit`, with mmHg conversions in `Pressure`.

### Notes
- QFE is the pressure at aerodrome elevation and is not reduced to sea level,
  so `AerodromePressure` accepts a wider range (400-820 mmHg) than `Pressure`.
  A reported hPa value that disagrees with the mmHg value by more than 2 hPa
  is rejected and left in `remarks.freeText`.
- The Bronze JSON gains a `remarks.qfe` key. The Glue job does not read it, so
  Silver is unaffected.

## Version 1.33.2-SNAPSHOT - November 25, 2026

### Fixed
- Removed the duplicate `preciseDewpoint` field from `NoaaMetarRemarks` (#217).
  The parser stored the same `Temperature` object in both `preciseTemperature`
  and `preciseDewpoint`, so the Bronze JSON carried the T-group twice. The
  dewpoint remains available as `preciseTemperature.dewpointCelsius`.

### Changed
- Removed the twelve top-level copies of remark values from `NoaaMetarData`
  (#217), along with `copyRemarksToTopLevel()` in `NoaaMetarParser`. Values
  such as sea level pressure, peak wind, the temperature extremes and the
  three-hour pressure tendency are now read only from `remarks`. No main
  code, Glue job or Silver table read the copies.
- Removed the unused helpers `hasAO1`, `hasAO2`, `isAutomated`,
  `hasPrecipitationData` and `hasTemperatureExtremes` from `NoaaMetarData`.

## Version 1.33.1-SNAPSHOT - November 23, 2026

### Fixed
- Pressure tendency descriptions and derived fields are consistent (#218)
    - Tendency descriptions for codes 0 to 8 follow the WMO code 0200 wording; code 3 and code 8
      no longer read as "Rising rapidly" and "Falling rapidly"
    - `MODERATE_CHANGE_HPA` (1.0 hPa) added alongside the significant and rapid thresholds
    - `isSignificant()`, `isRapidChange()`, `isNegligible()`, `getChangeMagnitude()` and
      `getWeatherImplication()` use one classification of the change, so they always agree
    - Weather implications gain a moderate level that matches `changeMagnitude`
    - Discovery watch pattern for pressure tendency codes 3 and 8

## Version 1.33.0-SNAPSHOT - November 21, 2026

### Added
- Pressure tendency groups with missing elements are recognized (#198)
    - `5////` (every element missing), `5a///` (change missing) and `5/ccc` (tendency code missing)
    - `PressureTendency.fromMetarGroup()` factory method for the two elements as reported
    - `PressureTendency.missing()` factory method for a group with every element missing
    - `hasTendencyCode()`, `hasChange()` and `isMissing()` query methods
    - MMCM `5////` report added to the golden output corpus
    - Discovery watch patterns for missing-element groups and for solidi mixed with digits in the change

### Changed
- `PressureTendency` uses rising/falling terminology
    - `isIncreasing()` and `isDecreasing()` renamed to `isRising()` and `isFalling()`
    - Tendency descriptions read "Rising" and "Falling" in place of "Increasing" and "Decreasing"
- `PressureTendency` components may be null individually; a present value is still validated
- `getChangeInchesHg()` and `getSignedChange()` return `Double`, null when the needed element is missing
- `toMetarCode()` writes each element separately, so a group converts back to its reported form
- The top-level three-hour pressure tendency is set only when the change element is reported

## Version 1.32.1-SNAPSHOT - November 19, 2026

### Fixed
- METAR main body parsing no longer stops at the first unrecognized token (#211). The token is moved to unparsedMainBody and parsing continues, so later groups (visibility, clouds, temperature/dewpoint, altimeter, NOSIG) are no longer lost. Evidence: KTRK, KGUS (#207), EIDW, DNMM, MHLC.
- The METAR trend (TEMPO, BECMG, PROBnn, FMhhmm) is now a section boundary, like RMK. Trend groups stay in unparsedMainBody and are never parsed as current conditions (#55 remains open for trend parsing).
- SKY_CONDITION_PATTERN ends on a token boundary, so a malformed group such as BKNN070 is kept whole instead of being split at BKN.
- NO_SIG_CHANGE_PATTERN ends on a token boundary, so NOSIG is parsed when it is the last token of the main body.

### Added
- Watch patterns for #211 in wethuat_discover_stations.sh: 4-digit wind, bare M sky condition, cloud cover joined to text, and visibility joined to weather.

## Version 1.32.0-SNAPSHOT - November 12, 2026

### Fixed
- A temperature/dewpoint group whose temperature or dewpoint does not have
  exactly two digits (e.g. the truncated `04/0` at EGKK) is now rejected instead
  of storing a false value (#180). The group stays in `unparsedMainBody` as a
  REJECTED `tempDewpoint` parse issue (`Temperature.celsius` or
  `Temperature.dewpointCelsius`), and no temperature or dewpoint is stored.
  Missing values (`//`, `XX`, `MM`, `15/`) are unchanged.

### Added
- `NoaaMetarParserTest` cases for one- and three-digit values, the live EGKK
  report, and the valid `04/00`, `04/M01` and `04///` forms.
- UAT discovery patterns `180-temp-dewpoint-truncated-dewpoint` and
  `180-temp-dewpoint-bad-temperature`.

Data impact: reports with a truncated or malformed temperature/dewpoint group
no longer store a false temperature, dewpoint or relative humidity; the group
is now visible in `unparsedMainBody` and in `parseIssues`.

## Version 1.31.0-SNAPSHOT - November 9, 2026

### Fixed
- Directional weather with a hyphenated direction range (e.g. `VCSH S-SW`) is
  now stored with its direction instead of no direction and `-SW` left in
  freeText (#179). `DIRECTION_LIST_PATTERN` accepts ranges, and each point or
  range must still end at a token boundary, so the #118 guard is unchanged.

### Changed
- `DirectionalWeather.directions` (`List<String>`) is replaced by
  `directionSegments` (`List<DirectionSegment>`), using the same segment model
  as thunderstorm locations, lightning and except-directions (#179).
- Added `DirectionalWeather.getDirectionsSummary()`; summaries now join
  segments with `AND` (e.g. `S-SW AND W`) instead of commas.
- METAR golden output re-recorded for the `directionSegments` field.

### Added
- `RegExprConstTest` and `NoaaMetarParserTest` cases for direction ranges,
  including a range followed by a compass-letter token (#118).
- UAT discovery pattern `179-directional-weather-direction-range`.

Data impact: the Bronze JSON shape of `remarks.directionalWeather` changes:
`directions` (array of strings) becomes `directionSegments` (array of
`{points: [...]}`) plus `directionsSummary`. Reports with a direction range now
keep the range and no longer leave it in freeText. Reprocessing affected dates
is needed for consistent history.

## Version 1.30.1-SNAPSHOT - November 8, 2026

### Removed
- Unused `NoaaAviationWeatherClient` methods: the batch methods `fetchMetarReports` and
  `fetchTafReports` (with `fetchReports` and `FetchFunction`), and the single-station
  `fetchMetarReport`, `fetchTafReport` and `dataOf` (#168). Ingestion fetches through
  `fetchMetar`/`fetchTaf` (`ParsedReport`), which the client and orchestrator tests now use.

### Added
- Tests for the client's TAF network-error path and for an interrupted METAR or TAF fetch.
- UAT discovery watch patterns for rejected main-body groups (zero-denominator visibility,
  `VV///`, altimeter/QNH out of range) and rejected remark values (variable and
  tower/surface visibility with a zero denominator, invalid hail size) (#173).

No change to stored data.

## Version 1.30.0-SNAPSHOT - November 5, 2026

### Added
- `parseIssues` on the weather data record: each report carries the problems the parser
  found (rejected groups, groups a handler failed on, handlers disabled by their circuit
  breaker) as `ParseIssueRecord` (kind, section, handler, text, component, rejectedValue,
  reason) (#166).
- Bronze JSON always includes `parseIssues` (`[]` when the report parsed cleanly); the
  DynamoDB `dataJson` carries it too, and items written before this read back with an
  empty list.
- `ParseIssue.toRecord()`; the base parser's `withParseIssues` attaches the issues to the
  data of a successful METAR or TAF parse.
- Golden-output tests render each report's parse issues, so a change in what the parser
  rejects fails the golden test.

### Changed
- `ParseIssue.Kind` moved to `weather.model.enums.ParseIssueKind`, shared by the parser and
  the stored record; `isParserBug()` is on the enum.

Bronze JSON shape change: Silver Glue/Athena to read `parseIssues` with an explicit schema,
to be reviewed in the Silver pre-UAT review.

## Version 1.29.1-SNAPSHOT - November 3, 2026

### Added
- `CONTRIBUTING.md`: workflow from issue to merge, build/test/coverage steps, versioning
  and changelog format, UAT conventions, and the parser and logging conventions (#132).
- Tests for the guarded debug lines (DEBUG enabled through `LogCapture`) and for
  `parseDistance` (blank, non-numeric and zero-denominator input).

### Changed
- Variable visibility, tower/surface visibility, hail size and secondary altimeter values
  that cannot be parsed are recorded as REJECTED parse issues on the `Rejected` log
  category, instead of a parser debug line; the text is still kept in `freeText`.
- `parseVisibilityDistance` and `parsePressure` throw `InvalidObservationException`
  instead of returning `null`; hail size is parsed with the new `parseDistance` helper.
- One debug-logging style across `NoaaMetarParser`, `NoaaAviationWeatherParser` and
  `NoaaTafParser`: `isDebugEnabled()` guards only for computed arguments, documented on
  `NoaaAviationWeatherParser`.
- `recordSectionIssues` is package-private, so it no longer exposes the package-internal
  `SectionResult`.

### Fixed
- A rejected remark was logged and recorded twice when the remarks section took more than
  one pass, overcounting rejected groups in the ingestion `ParseIssueSummary` since 1.29.0.

No change to stored data. Runtime-configurable log levels and a test logging config
are #174.

## Version 1.29.0-SNAPSHOT - November 3, 2026

### Added
- `ParseIssue` and `ParseResult.getIssues()`: each parse now returns the problems found
  (rejected groups with the domain exception's component/value/reason, groups a handler
  failed on, and handlers disabled by their circuit breaker) (#139).
- METAR (main body and remarks) and TAF parsers collect issues per report;
  `SectionResult` records failed groups and converts a section run to issues.
- Ingestion logs one `ParseIssueSummary` line per batch (`ingestStationsSequential`,
  `ingestStationsBatch`): INFO normally, WARN when there are parser bugs. Stable
  `key=value` format for a future CloudWatch Logs metric filter.
- Orchestrator metrics: `parse_rejected`, `parse_failed`, `parse_handler_disabled`.

### Changed
- The orchestrators' `fetchFromNoaa` hook returns `ParsedReport` (data plus issues);
  the client's public fetch methods are unchanged.

### Removed
- Unused `NoaaAviationWeatherClient.fetchLatestMetar` alias.

No change to stored data: issues are not written to the record (that is #166).

## Version 1.28.0-SNAPSHOT - November 1, 2026

### Changed
- Rejected METAR main-body groups are now kept in `unparsedMainBody` instead of
  being dropped (#138). Covers wind, visibility, RVR, runway state, sky condition,
  temperature/dewpoint and altimeter; a group a handler fails on is kept too.
- A zero-denominator visibility (e.g. `1/0SM`) is rejected and kept in
  `unparsedMainBody` (#130).
- Main-body handlers no longer catch their own rejections; the parsing engine logs
  each rejection once on the `Rejected` category under the handler name
  (`skyCondition`, `runway`, `tempDewpoint`, …).

### Added
- `SectionPolicy.RejectedText.MOVE_TO_UNPARSED` and
  `SectionResult.unparsedAndRemainingText()` in the group parsing engine.
- METAR golden corpus: a report with two rejected main-body groups followed by an
  unrecognized group, covering the order of `unparsedMainBody`.

Data impact: `unparsedMainBody` can now be non-null for reports that contain a
rejected main-body group. No schema change. TAF output is unchanged.

## Version 1.27.4-SNAPSHOT - October 31, 2026

### Removed
- `NoaaAviationWeatherPatternRegistry` and `NoaaAviationWeatherPatternHandler`, with their
  tests (#<phase 5 issue>, #153 phase 5). METAR and TAF now share one group parsing
  mechanism, `SectionParser`.
- Registry-only patterns from `RegExprConst`: `TAF_STR_PATTERN`, `VALTMPER_PATTERN`,
  `GROUP_BECMG_TEMPO_PROB_PATTERN`, `GROUP_FM_PATTERN`.

### Changed
- Comments and Javadoc in the engine (`PatternGroupHandler`, `SectionPolicy`) and both
  parsers describe the engine rather than the registry.

Parsed output is unchanged; both golden-output tests pass without re-recording.

## Version 1.27.3-SNAPSHOT - October 30, 2026

### Added
- `NoaaTafParserGoldenOutputTest`: golden-output regression test over 37 dated TAF
  reports, recorded before the engine move (#<new issue>).
- `GoldenOutput` test support shared by the METAR and TAF golden tests.

### Changed
- TAF forecast-period conditions now parse through the group parsing engine
  (`SectionParser` with `FIRST_MATCH_RESTART` / `CONSUME` / `STOP` and a change-group
  boundary) (#<new issue>, #153 phase 4).
- `REPORT_TYPE_PATTERN` moved to `RegExprConst`.
- TAF handler errors log through the engine (rejections at DEBUG, failures at ERROR)
  instead of WARN with a stack trace.

### Removed
- TAF's copy of the registry loop: `parseWithHandlers`, `tryAllPatterns`, `tryPattern`,
  `handlePattern`, and the `patternRegistry` field.

Parsed output is unchanged; both golden-output tests pass without re-recording.

## Version 1.27.2-SNAPSHOT - October 30, 2026

### Changed
- METAR remarks now parse through the group parsing engine (`SectionParser` with
  `PASSES` / `KEEP` / `SKIP_TO_UNPARSED`); the 31 remark handlers keep their names
  and order via the new `GroupHandler.textStep` adapter (#159, #153 phase 3).
- The remark circuit-breaker WARN now logs from `SectionParser`.

### Removed
- Duplicate remark registry pass (#137) and its helpers in `NoaaMetarParser`.
- `NoaaAviationWeatherPatternRegistry.getRemarksHandlers()`.
- `RemarkHandler` and `RemarkHandlerChain`, replaced by `SectionParser`.

Parsed output is unchanged; the golden-output test passes without re-recording.

## Version 1.27.1-SNAPSHOT - October 30, 2026

### Changed
- The METAR main body runs on the shared group parsing engine (#153 phase 2,
  #156): `NoaaMetarParser.createMainBodyHandlers()` declares the groups,
  with the condition groups METAR and TAF share coming from
  `NoaaAviationWeatherParser.conditionHandlers()`. Parsed output and log text
  are unchanged (golden-output test passes without re-recording).
- A main-body handler that throws unexpectedly is logged at ERROR by
  `SectionParser` (was `NoaaMetarParser`); the group is consumed and parsing
  continues, as before.

### Added
- `GroupOutcome.Failed`: per-group failure from a pattern-based handler,
  logged at ERROR, text consumed or kept per policy, handler stays enabled.
- `PatternGroupHandler.consumeOnly`: a group that is recognized and consumed
  but not stored.
- Default `NoaaAviationWeatherParser.handleRunwayState` (consumes without
  storing); `NoaaMetarParser` overrides it.

### Tests
- Engine: Failed outcome (consume and keep), `consumeOnly`.
- `NoaaMetarParserTest`: handler-throws test now also checks later groups are
  parsed; direct test of the international-visibility rejection path.
- `NoaaTafParserTest`: default `handleRunwayState`.

## Version 1.27.0-SNAPSHOT - October 30, 2026

### Added
- Shared group parsing engine (#153 phase 1, #154), in
  `weather.processing.parser.noaa`; no parser uses it yet:
  - `GroupHandler` / `GroupOutcome`: one kind of report group and what its
    step did (`Parsed`, `Rejected`, `NoMatch`). Steps report rejections
    instead of logging them.
  - `SectionPolicy`: per-section scheduling (`FIRST_MATCH_RESTART`, the
    registry's behavior, or `PASSES`, the remark chain's), rejected text
    (`CONSUME` or `KEEP`), unrecognized tokens (`STOP` or
    `SKIP_TO_UNPARSED`) and an optional boundary (e.g. a TAF change group).
  - `SectionParser`: runs a section's handlers under its policy, with a
    per-handler circuit breaker (WARN, handler disabled for the rest of the
    run); logs each rejection once via `RejectedGroupLog` and returns it in
    `SectionResult`.
  - `PatternGroupHandler`: `single` / `repeating` adapters for pattern-based
    groups, reproducing the registry's text handling (including its
    trailing-space rule); actions take `(target, matcher)` so parser methods
    can be passed as method references.

### Tests
- `SectionParserTest`, `PatternGroupHandlerTest`, `GroupParsingContractTest`:
  each policy value, boundary stop, breaker trip and reset, rejection
  recording and logging, and the adapter's text handling.

## Version 1.26.1-SNAPSHOT

### Added
- `NoaaMetarParserGoldenOutputTest`: parses 57 reports (the
  remarks-recovery cases, the diagnostics raws and synthetic reports
  covering every remark pattern the registry pass tried) and compares a
  field-by-field rendering of each with
  `golden/metar-golden-expected.txt`, recorded on main. Run with
  `-Dgolden.record=true` to re-record after an intended output change.
  (#137)

### Notes
- The remark registry pass stores nothing (its handlers only log); it is
  not removed here. It will go when remarks move onto the unified group
  parsing engine (see the epic).
- Observation time is left out of the rendering, because reports without
  a date header take their year and month from the current date.

## Version 1.26.0-SNAPSHOT

### Added
- `CompassDirection` enum (`weather.model.enums`) is the single compass
  vocabulary: the 16 points N, NNE … NNW in clockwise order, each with a
  description and an `isPrincipal()` flag for the 8 principal points
  (N, NE, E, SE, S, SW, W, NW). `fromDegrees(int)` converts 0-360 degrees
  to the nearest point. (#141)

### Changed
- `Wind.getCardinalDirection` and `PeakWind.getCardinalDirection` convert
  degrees with `CompassDirection.fromDegrees`; output is unchanged for
  every degree 0-360, and `CALM`, `VRB` and `UNKNOWN` are still returned
  as before. (#141)
- `VariableVisibility`, `DirectionSegment` and `CloudType` (movement
  direction) validate against the 8 principal points of
  `CompassDirection`; accepted values are unchanged. Rejection messages
  are built from the enum. (#141)
- `CloudType`'s movement-direction rejection message lists the valid
  directions clockwise (`N, NE, E, SE, S, SW, W, NW`, was
  `N, S, E, W, NE, NW, SE, SW`). (#141)

### Removed
- The private direction lists in `Wind`, `PeakWind`,
  `VariableVisibility`, `DirectionSegment` and `CloudType`. (#141)

### Downstream impact
- None to Bronze JSON: accepted directions and degree conversions are
  unchanged.
- DEBUG `Rejected` lines for an invalid `CloudType` movement direction
  show the reordered list.

### Known gaps
- Location qualifiers remain per-class (`CloudType`: OHD, OHD-ALQDS,
  ALQDS, TR, EMBDD; `DirectionalWeather`: OHD, VC, DSNT, DSIPTD, TOP, TR).
  A shared `LocationQualifier` vocabulary would be a separate issue.
- Parser regexes still list compass letters inline (`[NSEW]` patterns).

### Tests
- `CompassDirectionTest`: constant order, principal subset, descriptions,
  `fromDegrees` at each bearing and boundary, out-of-range input, `find`,
  `isPrincipal`.
- `WindTest`, `PeakWindTest`: every degree 0-360 agrees with the enum;
  `WindTest` gains the 8 in-between points.
- `VariableVisibilityTest`, `CloudTypeTest`: full rejection messages
  pinned; `ESE` (and `OHD` for movement) rejected. `DirectionSegmentTest`:
  `OHD` and `ALQDS` rejected as compass points.

### Housekeeping
- `Wind.rangeErrorMessage` drops parameters that were always the same
  constants.
- `VariableVisibilityTest` asserts the spread is non-null before
  comparing, instead of risking an unboxing `NullPointerException`.

## Version 1.25.0-SNAPSHOT

### Added
- `CloudTypeAbbreviation` enum (`weather.model.enums`) is the single
  cloud type vocabulary: `CU`, `TCU`, `CB`, `CF`, `ST`, `SC`, `SF`, `NS`,
  `AS`, `AC`, `CS`, `CC`, `CI`, `ACC`, `ACSL`, each with its description.
  (#140)

### Changed
- `SkyCondition` validates its cloud type against `CloudTypeAbbreviation`,
  so main-body layers such as `BKN030ACC`, `SCT045ACSL`, `FEW020CF` and
  `OVC010SF` are now stored instead of rejected. The rejection reason
  lists the valid codes from the enum. (#140)
- `CloudType` (Okta remarks) validates and describes against the same
  enum; its accepted codes and messages are unchanged. (#140)
- `AviationWeatherDecoder.decodeCloudType` reads descriptions from the
  enum, so `CF`, `SF`, `ACC` and `ACSL` decode (e.g. `ACC` →
  "Altocumulus Castellanus") instead of being echoed back. (#140)

### Removed
- `ValidationPatterns.CLOUD_TYPE`, `CloudType.VALID_CLOUD_TYPES` and the
  decoder's private `CLOUD_TYPES` map; all three duplicated the
  vocabulary. (#140)

### Downstream impact
- Bronze JSON: sky layers with `CF`, `SF`, `ACC` or `ACSL` now appear in
  `skyConditions` where they were previously dropped.
- Decoded cloud type text for those four codes changes from the raw code
  to its description.

### Known gaps
- The remark regexes (`CLOUD_OKTA_PATTERN`, the thunderstorm/cloud
  location pattern) still list their codes inline rather than reading
  the enum.

### Tests
- `CloudTypeAbbreviationTest`: lookup, validity, description and display
  order for all 15 codes.
- `SkyConditionTest`: all 15 codes accepted; rejection message,
  component and rejected value pinned.
- `CloudTypeTest`: `ACC` and `ACSL` added to validity and description
  tests.
- `ValidationPatternsTest`: `CLOUD_TYPE` tests removed.
- `AviationWeatherDecoderTest`: all 15 codes decoded; `@EnumSource`
  check that the decoder and the enum agree.
- `NoaaMetarParserTest`: `BKN030ACC`, `SCT045ACSL`, `FEW020CF` and
  `OVC010SF` parse into one sky layer with no Rejected event.

## Version 1.24.3-SNAPSHOT

### Added
- `DirectionalWeather` has an optional location qualifier (`OHD`, `VC`,
  `DSNT`, `DSIPTD`, `TOP`, `TR`). Remark weather such as `SH DSNT N`
  (showers, distant, north) and `SHRA OHD` is now stored with its
  location; an unknown qualifier is rejected with
  `InvalidObservationException`. (#129)
- The hyphen-joined remark form `VCSH-NE` (seen at MBSC) is stored as
  `VCSH` with direction `NE`. (#129)

### Changed
- A remark weather code is stored as directional weather only when it says
  where: a location qualifier, a direction, `ALQDS`, or the `VC` prefix.
  A bare code without one (e.g. `HZ`, `SH`) is left whole for freeText.
  Bare `VCSH` is still stored. (#129)

### Fixed
- A rejected hail group (`GR 0`, `GR 1/0`) lost `GR` to directional
  weather, so only the size reached freeText. The whole group now
  surfaces in freeText. (#129)

### Downstream impact
- Bronze JSON: directional weather entries gain a `location` field
  (null when absent).
- Bare non-VC remark weather codes move from `directionalWeather` to
  `freeText`.

### Known gaps
- A hyphenated direction range after a weather code (e.g. `VCSH-NE-E`) and
  a range after a qualifier (`SH DSNT N-NE`) are not modeled.
- `STNRY` and movement (`MOV …`) after remark weather remain in freeText.

### Tests
- `DirectionalWeatherTest`: location qualifier, validation, summary,
  equality.
- `RegExprConstTest`: `REMARK_WEATHER_LOCATION_PATTERN` and
  `WEATHER_HYPHEN_DIRECTION_PATTERN`, matches and boundaries.
- `NoaaMetarParserTest`: the agreed location forms, bare `SH`/`HZ` to
  freeText, and both hail known-gap tests flipped.
- `NoaaMetarParserRemarksRecoveryTest`: MBSC `VCSH-NE` real-data case.

## Version 1.24.2-SNAPSHOT

### Fixed
- Main-body visibility with a zero-denominator fraction (`1/0SM`,
  `1 1/0SM`, `0/0SM`) was stored as `Infinity` or `NaN`. `parseFraction`
  now rejects a zero denominator with `InvalidObservationException`
  (`Visibility.distanceValue`), so the group is logged at DEBUG on the
  Rejected category and the rest of the main body keeps parsing. Applies
  to METAR and TAF. (#130)
- `Visibility` accepted a non-finite distance (`Infinity`, `NaN`); only
  negative values were checked. A distance must now be finite, which
  guards every caller. (#130)

### Known gaps
- The rejected visibility group is not yet kept in `unparsedMainBody`;
  that follows with #138 for all main-body rejections.

### Tests
- `FractionalDistanceTests`: zero-denominator cases; guard rows and a
  parser-level test in `NoaaMetarParserTest`; a TAF case in
  `NoaaTafParserTest`; non-finite distances in `VisibilityTest`.
- `NoaaTafParserTest.testParseInvalidInputs` now labels each case with
  its description.

## Version 1.24.1-SNAPSHOT

### Fixed
- A METAR with remarks but no station failed through a `NullPointerException`
  in `handleRemarks`, logged at ERROR as an unexpected parsing error. Remark
  parsing is now skipped when no station was found, so the report fails
  cleanly with `Could not extract station ID from METAR` and is logged at
  INFO like other rejected reports. (#146)

## Version 1.24.0-SNAPSHOT

### Changed
- Parser log levels follow the exception-handling policy: expected bad data
  no longer logs at WARN, and ERROR is reserved for unexpected failures.
  (#136, part of #133)
  - Rejected report groups (main body and remarks) are logged at DEBUG on a
    single category, `weather.processing.parser.noaa.Rejected`, with the
    group type, the reported text and, for `InvalidObservationException`,
    the component, e.g.
    `Rejected altimeter 'A9999' [Pressure.value]: Pressure out of reasonable range ...: 99.99`.
    Enable DEBUG for that category alone to audit rejections.
  - `handlePattern` no longer catches `Exception`: rejected data that reaches
    it is logged on the Rejected category at DEBUG, and any other
    `RuntimeException` is a bug logged at ERROR with its stack trace and the
    matched text. Parsing continues in both cases.
  - `parse()` logs a rejected report at INFO
    (`METAR rejected: <reason> [<raw report>]`), so failed reports are no
    longer silent. A plain `IllegalArgumentException` reaching `parse()` is
    now treated as a bug: ERROR log and "Unexpected parsing error".
  - Main-body handler catches narrowed to `InvalidObservationException`
    (visibility, sky condition, altimeter, RVR, runway state,
    temperature/dewpoint), mirroring the remark handlers in 1.23.0.
- Sky condition helpers `parseCoverage` and `parseHeight` throw
  `InvalidObservationException` for unknown coverage, vertical visibility
  without a height, and a non-numeric height. Null or blank coverage remains
  `IllegalArgumentException`.
- Catches that the patterns make unreachable were removed instead of being
  re-leveled: RVR low/high value parsing, temperature value parsing,
  `handleAutoType`, `parseTimeDigits`, and the present/recent weather
  handlers (`PresentWeather.parse` never rejects data). `handlePattern` is the
  safety net if one ever fires.

### Fixed
- `handleAutoType` logged a WARN with a full stack trace; it no longer
  catches at all (the pattern only matches `AO1`/`AO2`). (#136)
- A visibility group with unit `U` (e.g. `5U`) and a wind direction over 360
  (e.g. `40016KT`) escaped to `handlePattern` and logged a WARN with a stack
  trace. Both are now DEBUG rejections. (#136)

### Downstream impact
- No Bronze JSON shape change; the same values are parsed or rejected.
- Log output: WARN lines for bad report data are gone. Rejection messages
  move from the `NoaaMetarParser` / `NoaaAviationWeatherParser` categories to
  `weather.processing.parser.noaa.Rejected` and change format. New INFO line
  per rejected report.

### Known gaps
- Unreachable by pattern, kept as defensive guards: the international
  visibility catch, the `parsePressure` `NumberFormatException` catch, the
  unknown pressure prefix fallback, and the runway state catch.
- The two RVR "missing runway identifier / low value" checks still log WARN;
  the pattern rules both states out, so a WARN would signal a real problem.
- Out of scope (separate issues): the duplicate registry pass for remarks,
  the main-body equivalent of #92, and recording parse issues in the result.

### Tests
- `LogCapture` gains `of(loggerName, level)` for capturing a named category
  below WARN.
- `NoaaAviationWeatherParserTest.RejectedLoggingTests`: component included
  for `InvalidObservationException`, omitted for `NumberFormatException`,
  nothing logged when DEBUG is off.
- `NoaaMetarParserTest.testRejectedMainBodyGroupLoggedAtDebugNotWarn`: seven
  rows of expected bad main-body data (`A9999`, `5U`, `VV///`, `BKN020XX`,
  `R04/1200V0800FT`, `10/15`, `40016KT`), each one DEBUG rejection and no
  WARN.
- `testParse_RejectedReportLoggedAtInfo` (new); the handler-bug test now
  expects ERROR.

## Version 1.23.1-SNAPSHOT

### Fixed
- Fixed a SonarCloud issue (java:S9435) in `WeatherConditions`. Inverted
  negated ternary in WeatherConditions.getSummary. There is No behavior change.
- Includes IDE reformatting of the Javadoc @param alignment.

## Version 1.23.0-SNAPSHOT

### Added
- Per-handler circuit breaker for METAR remark handlers. The 31 sequential
  remark handlers now run as a `RemarkHandler` list through a
  `RemarkHandlerChain` created once per report. A handler that throws
  anything other than a rejected-data exception is logged once at WARN with
  its stack trace and skipped for the rest of that report; the other handlers,
  the main body and the report itself are unaffected. (#135, part of #133)
  - Rejected data is not a failure: handlers still catch
    `InvalidObservationException` themselves and leave the group for freeText.
  - Breakers reset with each report, so one unusual METAR cannot disable a
    handler for the rest of a batch.
  - A handler that returns null also trips its breaker.

### Changed
- Remark handler catches narrowed from `IllegalArgumentException` to
  `InvalidObservationException` (plus `NumberFormatException` where the
  handler parses digits from the report text). A plain
  `IllegalArgumentException` is now treated as a bug and trips the breaker
  instead of being silently filed as freeText. (#135)
  - The ad-hoc `RuntimeException` catches in the thunderstorm-location and
    except-direction handlers were removed; the breaker covers them.
  - Main-body catches (`handlePattern` and the base-class handlers) are
    unchanged and belong to sub-issue 3 of #133.

### Fixed
- A bare cloud type with no qualifier (e.g. `SC` in `SC AC2`) threw a plain
  `IllegalArgumentException`. It now throws `InvalidObservationException`, so
  it stays a rejected group and the following `AC2` still parses. Found by the
  narrowed catches. (#135)
- `ObservationProgramStatus` accepted impossible next-observation times:
  `LAST OBS/NEXT 322500Z` was stored as day 32 at 25:00, contrary to the
  1.21.0 entry. Day (1-31), hour (0-23) and minute (0-59) are now validated
  and rejected with `InvalidObservationException`. (#135)

### Downstream impact
- No Bronze JSON shape change.
- `LAST OBS/NEXT` groups with an out-of-range day, hour or minute are no
  longer stored in `observationProgramStatus`; they surface whole in remarks
  freeText.
- A remark handler bug no longer fails the whole METAR. Previously any
  unexpected exception reached `parse()` and returned `ParseResult.failure`;
  now only that handler's remarks for that report fall through to freeText.
- New WARN log line on a breaker trip:
  `Remark handler '<name>' failed on '<text>' and is disabled for the rest of this report`.

### Known gaps
- Thirteen remark catch blocks cannot be reached because their patterns only
  match values the value objects accept. They are automated station type, sea level
  pressure, wind shift, directional weather, tower/surface visibility, hourly
  and multi-hour precipitation, predominant cloud type, PP group, icing,
  ceiling second site, obscuration, automated maintenance. They stay as
  defensive guards.
- A METAR with remarks but no station fails through a `NullPointerException`
  in `handleRemarks`, logged as an unexpected error, instead of the clean
  "Could not extract station ID" failure (follow-up issue).

### Tests
- `RemarkHandlerChainTest`: multi-pass progress, trip on any
  `RuntimeException` (including a plain `IllegalArgumentException`), skip
  after trip, log once per trip, null result trips, fresh chain per report,
  and constructor validation.
- `LogCapture` test helper captures one class's WARN and ERROR events in
  memory. Expected-failure tests assert the log instead of printing stack
  traces into the build output.
- `NoaaMetarParserTest`: the three expected-failure tests now assert their
  log events; the bare cloud type test asserts no breaker trip; new
  `LAST OBS/NEXT 322500Z` row in `testRejectedRemarkSurfacesWhole`.
- `ObservationProgramStatusTest`: out-of-range and boundary times, plus one
  test pinning component, rejected value and message.

## Version 1.22.0-SNAPSHOT

### Added
- `InvalidObservationException` (`weather.exception`), a subclass of
  `IllegalArgumentException` that marks rejected observation data, as opposed
  to a programming error. It carries the rejected `component` (e.g.
  `RunwayVisualRange.variableLow`), the `rejectedValue` and the `reason`, with
  an optional cause; the message is `reason: rejectedValue`. Existing
  `catch (IllegalArgumentException ...)` blocks keep working. (#134, part of #133)

### Changed
- Enums, main-body components and all remark value objects in
  `weather-common` now throw `InvalidObservationException` for invalid report
  codes and physically impossible values. Null, blank and structural checks
  (fields the caller assembles) remain plain `IllegalArgumentException`. (#134)
  - Enums: `SkyCoverage`, `FrictionCoefficient`, `DepthOfDeposit`,
    `RunwayDeposit`, `RunwayContaminationExtent`, `AutomatedStationType`
    (non-numeric digit text now rejected with the `NumberFormatException` as
    cause) and the cloud-type code enums.
  - Components: `Wind`, `Visibility`, `Temperature`, `Pressure`,
    `SkyCondition`, `RunwayVisualRange`, `RunwayState` (runway identifier only;
    derived-field consistency stays `IllegalArgumentException`).
    `PresentWeather` is unchanged: unrecognized text is still kept as `other`.
  - Remarks: ceiling, maintenance, visibility, pressure and wind remark
    packages, plus `LightningFrequency`, `HailSize`, `ObscurationLayer`,
    `DirectionSegment`, `PrecipitationAmount` (non-numeric encoded value keeps
    the `NumberFormatException` as cause), `WeatherEvent` and `CloudType`.
  - Null checks split out of bundled format checks, so null is a programming
    error and malformed text a domain rejection: `Pressure.fromMetarAltimeter`,
    `Pressure.fromMetarQNH`, `PressureTendency.fromMetar`, and the enum
    `fromCode` methods.
  - `VariableCeiling` reports negative minimum and maximum heights separately.
  - `WeatherEvent` hour/minute rejections name the field (`beginHour`,
    `endMinute`, ...).
  - Where a set of valid values exists, the rejection message lists it, built
    from the class's own constants so it cannot drift from the check.
- `Visibility.isIFR` and `isLowVisibility` now share `isBelowStatuteMiles`
  (no behavior change).

### Fixed
- `RunwayVisualRange` low/high message said "must be less than" while equal
  values were allowed; it now reads "cannot be greater than".
- `SkyCondition` cloud-type message listed 11 types; it now lists all 15.
- `CloudType` oktas message and Javadoc said 1-8 while the check (and
  `CLOUD_OKTA_PATTERN`) allow 0 (`CI0`); both now say 0-8, and the valid-oktas
  test includes 0.
- Missing license headers added to `WindAtLocation`, `DirectionalWeather`,
  `LightningFrequency` and `DirectionSegment`.

### Downstream impact
- No Bronze JSON shape change, and no change to which values are parsed or
  rejected.
- Rejection messages change shape to `reason: rejectedValue`, so WARN/debug
  log lines for rejected groups read differently (e.g.
  `Invalid prefix (valid values: P, M): X` instead of
  `Invalid prefix: X (valid values: P, M, or null)`).

### Known gaps
- `SkyCondition` rejects main-body cloud types CF, SF, ACC and ACSL because its
  regex predates `CloudType`'s list (issue #140).
- Compass direction codes are duplicated across six classes (issue #141).
- `VV///` (vertical visibility, height not measurable) is rejected; the rule
  is duplicated in `NoaaAviationWeatherParser.parseHeight` and `SkyCondition`.
- TAF value objects (`ValidityPeriod`, `ForecastPeriod`, `Temperature`
  forecast times) are unchanged until the TAF work.
- `PrecipitationAmount.fromEncoded(null)` still throws `NullPointerException`
  (sub-issue 3 of #133).

### Tests
- `InvalidObservationExceptionTest` for the new exception.
- Domain-rejection tests assert `InvalidObservationException`; one test per
  class pins `component`, `rejectedValue` and the exact message.
- Programming-error tests assert a plain `IllegalArgumentException` that is
  not `InvalidObservationException` (`isNotInstanceOf` /
  `assertThrowsExactly`), so a future reclassification fails a test.
- New: `RunwayState` null/blank vs bad-format runway split,
  `PresentWeather` unparsed-remainder-kept-as-other,
  `PressureTendency` null change code, `WeatherEvent` end-minute rejection.
- `PressureRapidChangeTest` moved from `assertThatIllegalArgumentException`
  (accepts subclasses) to `assertThatThrownBy`.

## Version 1.21.0-SNAPSHOT

### Fixed
- Remark handlers no longer silently drop a group they match but reject.
  Previously a pattern could match, the value object could reject the value
  (or the handler could fail to store it), and the text was still consumed,
  so the group disappeared from both the parsed fields and `freeText`. A
  rejected group is now left in place and surfaces whole in `remarks.freeText`,
  and parsing continues with the remarks after it. (#115)
  - Patterns tightened to require their value group and end at a token
    boundary: variable visibility (`minVmax` only), AUTO, SLP, hourly
    temperature, peak wind, wind shift, tower/surface visibility, hourly and
    3/6/24-hour precipitation, hail size, variable ceiling, ceiling at second
    site, obscuration, 6-hour and 24-hour max/min temperature.
  - Range limits: peak wind and wind shift hour/minute; observation program
    status day/hour/minute (`LAST OBS/NEXT 322500` is no longer stored).
  - 3/6/24-hour precipitation requires exactly four digits or `////`; 6-hour
    max/min temperature requires three digits.
  - Remarks secondary altimeter now requires a unit (`A`/`AA`/`Q`/`QNH` prefix
    or `INS` suffix). A bare 4-digit token (e.g. the time in `WSHFT 2530`) is
    no longer read as an altimeter. Main-body `ALTIMETER_PATTERN` unchanged.
  - Peak wind `/mm` is read as the minute per FMH-1 `(hh)mm`.
  - Remarks visibility with a zero denominator (`TWR VIS 1/0`) is rejected
    instead of being stored as infinity. Main-body equivalent tracked in #130.
  - Repeating handlers (weather events, lightning, thunderstorm location,
    except direction, wind at location, etc.) stop at the first rejected entry
    instead of skipping it.
  - Rejected-remark debug logging consolidated into a single
    `logRejectedRemark` helper (same messages; removes ~30 duplicated guards).

### Not yet modeled
- Sector visibility and visibility at a second location (`VIS N-NE 2`,
  `VIS 1/2 E-SE-SW-W`, `VIS 2 RWY11`) now surface whole in `freeText`
  instead of being partly consumed (KMCO, CYLK). UAT watch pattern
  `115-vis-sector-or-second-location` added.

### Downstream impact
- No Bronze JSON shape change.
- Values change for malformed or out-of-range remark groups: fields that were
  previously populated with wrong values (e.g. `secondaryAltimeter` from a
  wind-shift time, infinite tower visibility, impossible observation-program
  times) are now null, and the original text appears in `remarks.freeText`.
  `freeText` will be non-null more often for such reports.
- Peak wind `PK WND dddff/mm` now stores `minute=mm` with no hour, where it
  previously stored the value as the hour.

### Known gaps
- #129: a rejected hail group's `GR` is claimed by directional weather
  (guarded by `knownGap_RejectedHailGroupLosesGrToDirectionalWeather`).

### Tests
- `NoaaMetarParserTest`: rejected-group-surfaces-whole parameterized test
  (batches 1, 3 and 4, with an `SLP210` canary after the rejected group);
  secondary altimeter, observation program, lightning loop and
  valid-remarks-still-parse tests; #129 known-gap test.
- Existing tests changed to match the stricter behavior:
  - `testParsePeakWindHourOnly` → `testParsePeakWindMinuteOnly`;
    `testParsePeakWindMinimal` → `testParsePeakWindNoTime_SurfacesInFreeText`
    and `testParsePeakWindPrefixedSpeedWithTime`.
  - `RegExprConstTest`: variable-ceiling partial-match row →
    `…DoesNotPartiallyMatchVariableCeiling`; precipitation digit-length →
    `…FourDigits` and `…RejectsOtherDigitLengths`; trace slash-length →
    `…RejectsOtherSlashLengths`; mixed slashes →
    `…DoesNotPartiallyMatchMixedSlashesAndLetters`.
- `RegExprConstTest`: exact-digit and token-boundary rows for every tightened pattern.
- `NoaaMetarParserRemarksRecoveryTest`: KMCO, CYLK, RPLL and KCLT rows;
  KMCO, CYLK, RPLL and a #129 tracker raw added to the diagnostics, with new
  `LOGGER.info` fields for every remark type touched.

## Version 1.20.15-SNAPSHOT

### Fixed
- Lightning remarks with an AND-chained direction (e.g. `LTG DSNT S AND SW`,
  `OCNL LTGIC DSNT SE AND S-SW`) now capture every sector. Previously only the
  first sector was stored and `AND <direction>` was left in `freeText`
  (K46D: `'AND SW'`, KFMY: `'AND NE'`). (#117)
  - `LIGHTNING_PATTERN` now captures either `ALQDS` (`alqds` group) or a direction
    chain (`dirchain` group) of one or more points/ranges joined by `AND`, each with
    a token-boundary lookahead. The `dir`/`dir2` groups are removed.
  - The chain is split by the same `parseDirectionChain` used for thunderstorm
    locations: `SE AND S-SW` → `[SE]`, `[S, SW]`.
- `LightningMatcher.hasType` now checks only 2-letter-aligned positions in the
  discharge-type string. Previously a substring search reported `CC` for
  `ICCG`/`ICCA`/`ICCW`, where `CC` straddles the `IC|C?` boundary. No Bronze data
  impact: `LightningRemark.types` is built by `extractLightningTypes`, and the only
  virtual group read by the parser (`typeic`) cannot be falsely matched. Found while
  adding #117 tests.

### Changed
- `LightningRemark` now holds `List<DirectionSegment> directionSegments` instead of a
  single `DirectionSegment directionSegment`. An AND chain is one lightning observation
  seen in several sectors, so it is one remark with several segments, consistent with
  `ThunderstormLocation.directionSegments` (#69). Adds `getDirectionsSummary()`
  (e.g. `"SE AND S-SW"`). (#117)

### Downstream impact
- Bronze JSON shape change for **every** lightning remark, not only AND chains:
  - `lightningRemarks[].directionSegment` (object, or null) is replaced by
    `lightningRemarks[].directionSegments` (array, empty when no direction or ALQDS).
  - `lightningRemarks[].directionsSummary` (string) is added, matching
    `thunderstormLocations[].directionsSummary`.
- Silver Glue/Athena schema to be updated in the Silver pre-UAT review.

### Tests
- `RegExprConstTest`: lightning group assertions moved to `alqds`/`dirchain`; AND-chain
  and token-boundary cases (K46D, KFMY, KSPG, KTPA).
- `LightningMatcherTest`: direction assertions moved to `dirchain`; AND-chain and
  virtual-type-group cases; `hasType` boundary-alignment and edge cases.
- `NoaaMetarParserTest`: K46D, KFMY and KTPA real-world tests; AND-chain segment modeling.
- `NoaaMetarParserRemarksRecoveryTest`: K46D and KFMY rows; diagnostics raws added;
  existing lightning assertions moved to `directionSegments`.
- `LightningRemarkTest`, `NoaaMetarRemarksTest`: updated for `directionSegments`; new
  tests for multiple segments, null default, defensive copy and the all-quadrants summary.
- UAT watch pattern `117-lightning-and-chain` added to
  `scripts/uat/wethuat_discover_stations.sh`.

## Version 1.20.14-SNAPSHOT - October 12, 2026

### Fixed
- Thunderstorm/cloud location remarks with space-separated direction points
  (e.g. `CB DSNT E SE MOV SW`) now parse completely. Previously only the first
  point was captured, and the remaining point and the `MOV` direction were left
  in `freeText` (KCRP: `'SE MOV SW SE'`). (#114)
  - `TS_CLD_LOC_PATTERN` direction chain now accepts a whitespace-separated
    continuation in addition to `-` ranges and `AND` chains. Each continuation
    step carries its own token-boundary lookahead so it cannot consume the start
    of a following token (`SLP142`, `SNINCR`, `SEMOV`).
  - Space-separated points are modeled as separate `DirectionSegment`s
    (`E SE` → `[E],[SE]`), consistent with the #106 continuation behavior;
    hyphenated ranges remain a single segment (`E-SE` → `[E,SE]`).
  - `movingDirection` is now captured when `MOV` follows space-separated points.

### Downstream impact
- No Bronze JSON shape change. `thunderstormLocations[].directionSegments` may now
  hold additional segments, and `movingDirection` is populated, for remarks that
  were previously truncated; the corresponding text no longer appears in
  `remarks.freeText`.

### Tests
- `RegExprConstTest`: space-separated point cases (KCRP) and token-boundary cases.
- `NoaaMetarParserTest`: KCRP real-world, the supporting form, and points-vs-range modeling.
- `NoaaMetarParserRemarksRecoveryTest`: KCRP recovery row; KCRP added to diagnostics raws.
- UAT watch pattern `114-ts-location-space-separated-points` added to
  `scripts/uat/wethuat_discover_stations.sh`.

## Version 1.20.13-SNAPSHOT - October 11, 2026

### Fixed
- Directional weather in remarks no longer loses its direction when the next token starts with a
  compass letter (e.g. `VCSH S SLP186`, `VCSH S STNRY`, `VCSH NE SLP186`). The possessive continuation
  in `DIRECTION_LIST_PATTERN` consumed the leading letter of the next token, then failed without backtracking;
  the direction and the follower were left in `remarks.freeText` (KDPG) (#118)
- Multipoint direction lists where a later point is `NE`, `NW` or `SW` (e.g. `VCSH N NE S SW`,
  `VCSH SE NE`, `HZ E SW`) are now kept. The same continuation matched `N` or `S` before trying the two-letter
  point and could not recover, so the whole list was lost (#118)

### Changed
- `DIRECTION_LIST_PATTERN`: token-boundary lookahead moved inside each continuation step; `@SuppressWarnings`
  comment corrected (#118)
- `knownGap_DirectionLost_BeforeCompassLetterToken` flipped to `testDirectionKept_BeforeCompassLetterToken`,
  asserting the fixed behavior (#118)

### Added
- Tests: compass-letter follower matrix (`SLP186`, `STNRY`, `WSHFT`, `NOSPECI`, `SNINCR`) with the previously
  working followers as regressions; multipoint direction lists; `VCSH STNRY` with no direction;
  `DIRECTION_LIST_PATTERN` pattern tests (#118)
- `NoaaMetarParserRemarksRecoveryTest`: KDPG recovery case; KDPG entry in `printRemarksParsingDiagnostics()`
- `scripts/uat/wethuat_discover_stations.sh`: `118-directional-weather-compass-follower` watch pattern

### Not yet modeled
- `NOSPECI` and `SNINCR` remarks have no handler and remain in `remarks.freeText`; found while testing #118

## Version 1.20.12-SNAPSHOT - October 11, 2026

### Fixed
- Recent weather groups (`RE` + weather code, e.g. `REDZRA`, `RESHRA`) in the METAR main body are now
  parsed. Previously they were left in `unparsedMainBody`, and because main-body parsing stops at the
  first unrecognized token, a following `NOSIG` was stranded too (BIRK, LIMC) (#116)
- `PresentWeather.parse()` now keeps consecutive precipitation types together (`DZRA`, `RASN`, `RAGR`).
  Previously only the first type was stored in `precipitation` and the rest fell into `other`; this affected
  present weather as well as recent weather (#116)

### Added
- `RECENT_WEATHER_PATTERN`, registered before `NO_SIG_CHANGE_PATTERN`, and `handleRecentWeather()`;
  intensity and vicinity forms (`RE-RA`, `REVCSH`) are rejected and stay visible in `unparsedMainBody` (#116)
- `recentWeather` list (`List<PresentWeather>`) and `recentWeatherNotObservable` flag (`RE//`)
   on `NoaaWeatherData`, included in `equals`, `hashCode` and `toString` (#116)
- `PresentWeather`: mixed-precipitation descriptions (e.g. "Drizzle and Rain")
- Tests: BIRK and LIMC parser tests, single/combined/multiple `RE` groups, `RE//`, regression
  with no `RE`, invalid `RE` forms, mixed present-weather precipitation; `RECENT_WEATHER_PATTERN`
  pattern tests; `PresentWeather` mixed-precipitation tests; `NoaaWeatherData` recent-weather tests (#116)
- `printRemarksParsingDiagnostics()` logs `recentWeather`, `recentWeatherNotObservable`
   and `noSignificantChange`, with BIRK and LIMC entries
- `scripts/uat/wethuat_discover_stations.sh`: `116-recent-weather` watch pattern

### Changed
- `knownGap_RecentWeatherGroup_BlocksNoSig` flipped to `testRecentWeatherGroupFollowedByNoSig`,
   asserting the fixed behavior (#116)

### Downstream impact
- Bronze JSON shape change: records gain a `recentWeather` array (same struct as `presentWeather`)
  and a `recentWeatherNotObservable` boolean. `precipitation` in present and recent weather can now
  hold mixed codes (e.g. `"RASN"`), and `other` no longer receives the second precipitation type.
  Silver Glue job and Athena schema to be reviewed in Silver pre-UAT.

## Version 1.20.11-SNAPSHOT - October 11, 2026

### Fixed
- Runway state groups (`Rdd/ERCReeBB`, e.g. `R23R/1///60`, `R05R/090060`) are no longer parsed as
  RVR. Previously `RUNWAY_PATTERN` accepted them, producing false runway visual ranges (UAAA: 1 ft
  and 2 ft entries, minimum RVR 1; UHHH: a 900 ft RVR on a CAVOK report) (#121)
  - `RUNWAY_PATTERN` tightened: removed the `CLRD` alternative, the `/?/?/?/?` run and the numeric
    `unit` alternative
  - Malformed runway groups (undefined codes, bare `CLRD`) now stay visible in `unparsedMainBody`
    instead of becoming RVR records

### Added
- `RunwayState` record (`weather-common`) for runway state groups, including the `CLRD`
  (contamination cleared) and `//////` (report not updated) forms, with `getEquivalentBrakingAction()`
  mapping measured friction to braking action (#121)
- Enums `RunwayDeposit`, `RunwayContaminationExtent`, `DepthOfDeposit` and `FrictionCoefficient`
  covering the full runway state code tables, including not-reported and not-significant codes (#121)
- `RUNWAY_STATE_PATTERN`, registered before `RUNWAY_PATTERN`, and `handleRunwayState()`
  in `NoaaMetarParser` (#121)
- `runwayStates` list on `NoaaWeatherData`, included in `equals`, `hashCode` and `toString` (#121)
- Tests: `RunwayStateTest`, `RunwayStateEnumsTest`; parser tests for UAAA and UHHH
  and for runway state groups continuing the main body; pattern tests for `RUNWAY_STATE_PATTERN`
  and for `RUNWAY_PATTERN` rejecting runway state groups (#121)
- `printRemarksParsingDiagnostics()` logs `runwayStates`
- `scripts/uat/wethuat_discover_stations.sh`: `121-runway-state-group` watch pattern

### Changed
- `RunwayVisualRange`: removed the `cleared` component, `cleared()` and `isCleared()`.
  `CLRD` is a runway state concept and is now modeled by `RunwayState`. **Bronze JSON
  shape change**: the RVR struct no longer has `cleared`, and records gain a `runwayStates`
  array (#121)
- `NoaaMetarParser.extractRvrTrend()`: removed the unreachable numeric-suffix branch
- Rewrote `NoaaMetarParserTest` cases `testParseRvrCleared`, `testParseRvrClrd` and
  `testParseRvrWithNumericSuffix`, and `RegExprConstTest` CLRD cases, which asserted
  the misreading (#121)

### Deferred
- 8-figure runway designator conventions (`88` all runways, `99` repeat, 50 added for
  right runways) and `SNOCLO`

### Downstream impact
- Bronze JSON shape changed (new `runwayStates` array; `cleared` removed from the RVR struct).
  The Silver Glue job and Athena schema are to be reviewed against these changes in Silver pre-UAT.

## Version 1.20.10-SNAPSHOT - October 10, 2026

### Fixed
- RVR groups with a slash trend suffix after the FT unit (e.g. `R08L/0800V1000FT/N`, `R28L/1200FT/U`)
  are now parsed. Previously `RUNWAY_PATTERN` rejected them, stopping main-body
  parsing and leaving present weather, vertical visibility, temperature/dewpoint and
  altimeter in `unparsedMainBody` (#113)
  - `RUNWAY_PATTERN`: new optional `trend` group (`/U`, `/D`, `/N`) after the unit
  - `extractRvrTrend()`: reads the slash-form trend first, falls back to the metre-form
     trend in the `unit` group

### Added
- `NoaaMetarParserTest`: trend-suffix cases for fixed and variable FT RVR
   (`/U`, `/D`, `/N`, none), each asserting the trailing main-body tokens
   parse; CYVR acceptance test; guard test that an unrecognized RVR suffix surfaces 
   in `unparsedMainBody` (#113)
- `NoaaMetarParserTest`: `knownGap_unrecognizedMainBodyTokenStrandsLaterTokens`,
   documenting that the main-body loop stops at the first unmatched token
- `RegExprConstTest`: pattern-level tests for FT plus trend suffix, metre-form
   trend staying in `unit`, CYVR single-group consumption, and rejection of
   unrecognized suffixes (#113)
- `NoaaMetarParserRemarksRecoveryTest`: CYVR recovery case; `printRemarksParsingDiagnostics()`
   now logs `unparsedMainBody`, `runwayVisualRange` and `conditions`, with CYVR (#113)
   and UAAA/UHHH (#121) entries
- `scripts/uat/wethuat_discover_stations.sh`: `113-rvr-ft-trend-suffix` watch pattern

### Known issues
- Runway state groups (`Rdd/ERCReeBB`, e.g. `R23R/1///60`, `R05R/090060`) are
  matched by `RUNWAY_PATTERN` and stored as false RVR values; found during #113
  diagnostics, tracked in #121
- Main-body parsing stops at the first unrecognized token, stranding later
  tokens in `unparsedMainBody`; documented by `knownGap_unrecognizedMainBodyTokenStrandsLaterTokens`

## Version 1.20.9-SNAPSHOT - October 7, 2026

### Fixed
- **#92: `handleCloudTypeSequential` silently consumed rejected matches**
  (data loss on bare cloud-type codes). `CLOUD_OKTA_PATTERN` can match a bare
  code (`SC`, `CI`) with no oktas, intensity, location or movement.
  `extractCloudTypeFromMatcher` correctly rejected it, but
  `processCloudTypeMatch` still advanced past the matched text, so the token
  vanished from the parse output instead of reaching `freeText`.
  - `processCloudTypeMatch` now returns the text unchanged on rejection, so the
    token stays available to later handlers and passes, or to the `freeText`
    peeler in `handleRemarks`.
  - `handleCloudTypeSequential` breaks out of its inner loop when a match is
    rejected, which prevents an infinite re-match of the same token.
  - The rejection log moved from WARN with a stack trace to DEBUG. The token
    now surfaces in `freeText`, so the warning was redundant and would
    otherwise repeat on every handler pass.
  - This removes the underlying fragility behind the #105 handler-ordering bug,
    where a bare cloud-type token exposed mid-pass was eaten by the cloud-type
    handler.
  - Known behavior, unchanged and out of scope: a bare `TCU` or `CB` is claimed
    earlier by the thunderstorm-location handler as a `ThunderstormLocation`
    with no qualifier or directions, so it never reaches the cloud-type
    rejection path.
  - Latent, not filed: `CLOUD_OKTA_PATTERN` has no trailing boundary on the
    cloud code (`CIG` matches as `CI`). It is harmless now because the rejected
    token is preserved and peeled whole.

### Internal
- Tests: `testParseCloudType_InvalidFormats` now asserts the rejected text
  survives in `freeText`; new `testParseCloudType_RejectedBareCode_PreservedInFreeText`
  (`SC AC2`) and a mid-pass CB guard test;
  `testParseCloudType_BareCloudTypeStillRejected` corrected to assert that the
  thunderstorm-location handler claims the bare `TCU`. Full reactor green.

## Version 1.20.8-SNAPSHOT - October 7, 2026

### Added
- **#104: ALQDS in additional remarks grammar positions** — three live UAT
  captures left `ALQDS` orphaned in `freeText`.
  - `DirectionalWeather` now carries an `allQuadrants` flag (KTRK `HZ ALQDS`,
    KBFM `VCSH ALQDS`), mirroring `LightningRemark` from #86. `directions` and
    `allQuadrants` are mutually exclusive, enforced in the compact constructor,
    and `getSummary()` returns "<description>: all quadrants". The two-argument
    constructor is kept and defaults the flag to `false`, so existing callers
    are unchanged.
  - `RegExprConst.ALL_QUADRANTS_PATTERN`: standalone `ALQDS` token with a
    trailing boundary. `processDirectionalWeatherMatch` tries the compass-list
    pattern first, then this one.
  - `RegExprConst.TS_CLD_LOC_AND_QUALIFIER_PATTERN`: `AND <qualifier>`
    (`OHD|VC|DSNT|DSIPTD|TOP|TR|ALQDS`) with no directions (PTRO
    `CB OHD AND ALQDS`). It is tried only after a successful thunderstorm
    location match in the same handler call, and the cloud type is carried
    forward into a second `ThunderstormLocation` (`CB`/`OHD`, `CB`/`ALQDS`).
    With no preceding location, `AND ALQDS` stays visible in `freeText`.
  - `handleThunderstormLocationSequential` routes continuation matches with an
    explicit check on the two continuation patterns, so a newly added pattern
    falls through to the main parser and fails loudly instead of being
    silently misparsed as a continuation.
  - No `ThunderstormLocation` model change.
  - Known limit: `AND <qualifier>` followed by directions (`AND DSNT N`) is
    not supported; no live evidence exists for it.

### Internal
- Tests: `DirectionalWeatherTest` (flag, mutual exclusion, summary, equality,
  default), `RegExprConstTest` (both patterns, boundary and rejection cases),
  `NoaaMetarParserTest` (KTRK, KBFM, PTRO, compass-direction regression, bare
  `HZ`, `AND ALQDS` with no parent), and three recovery cases verified through
  `printRemarksParsingDiagnostics`, which now also logs `directionalWeather`.

## Version 1.20.7-SNAPSHOT - October 4, 2026

### Added
- **#106: Space-separated multi-direction thunderstorm-location continuation** —
  a location clause that omits the cloud type because it is implied by the
  preceding clause (e.g. `TCU NW DSNT N NE S SW`: the `DSNT` clause continues
  the `TCU`). Previously the second clause was left orphaned in `freeText`.
  Found via a live KATL capture during the #99 UAT round.
  - `RegExprConst.TS_CLD_LOC_CONTINUATION_PATTERN`: a required location
    qualifier (`OHD|VC|DSNT|DSIPTD|TOP|TR|ALQDS`) followed by one or more
    direction segments (single point or hyphenated range), separated by
    whitespace or `AND`, with optional `MOV <dir>`. Each point carries its own
    boundary check against the eight valid compass points, so a following
    token such as `SLP210` or `SHRAB…` is never partly consumed. Possessive
    quantifiers keep the repetition iterative (clears Sonar S5998).
  - `NoaaMetarParser.handleThunderstormLocationSequential`: tracks the last
    cloud type within one call and, only after a successful main-pattern match,
    tries the continuation pattern. The type is carried forward into a new
    `ThunderstormLocation`. With no preceding match nothing is invented and the
    text stays visible in `freeText`.
  - `AND_SEPARATOR_PATTERN` replaced by `SEGMENT_SEPARATOR_PATTERN`
    (`\s+(?:AND\s+)?`) so `parseDirectionChain` splits `N NE S SW` into
    separate segments. Output is unchanged for all existing `AND`-chains.
  - No `weather-common` changes: continuations reuse `ThunderstormLocation`
    and the existing `thunderstormLocations` list.
  - Known limits: a continuation must directly follow its parent clause (an
    intervening remark breaks the link), and a restated type with
    space-separated points (`TCU DSNT N NE S SW`) is still unsupported. No
    live evidence exists for either.

### Internal
- Tests: `RegExprConstTest` (valid forms, false-positive guards, MOV,
  rejections), `NoaaMetarParserTest` (KATL, ranges/AND, movement, multiple
  continuations, boundary, no-parent, broken-link cases), and a KATL recovery
  case in `NoaaMetarParserRemarksRecoveryTest`, diagnostically verified.
- `weths_discover-historical-metars.sh`: added continuation search patterns.
  The literal-space variant has no trailing boundary and produced 15 false
  positives on the K sweep (`LTG DSNT S SLPNO` matched via the `S` of `SLPNO`).
  Replaced with `(OHD|VC|DSNT|DSIPTD|TOP|TR|ALQDS)( [NSEW]{1,2}){2,}( |$)`.
  The sweep found no genuine multipoint continuation beyond KATL.

## Version 1.20.6-SNAPSHOT - October 3, 2026

### Added
- **#105: `XCPT`/`XCP`/`EXCP`/`EXC` (except) direction-exception remark** — a
  remark indicating a previously reported condition does not apply in a given
  direction (e.g. `CB ALQDS XCPT N` which is "CB in all quadrants, except to
  the north"). Found during the #99 UAT round via a live TTPP capture, filed
  as its own issue, and scoped to the "except" family only.
  - `RegExprConst.EXCEPT_DIRECTION_PATTERN`: new pattern recognizing
    `XCPT`/`XCP`/`EXCP`/`EXC` followed by a direction chain using the same
    grammar as `TS_CLD_LOC_PATTERN` (single point, hyphenated range, or
    AND-chain of either) and not assumed to be single-point-only
  - `ExceptDirection`: new record holding `List<DirectionSegment>`; which of
    the four "except" abbreviations appeared in the raw text is not
    preserved, since all four are equivalent in meaning
  - `NoaaMetarRemarks`: added `exceptDirections` (`List<ExceptDirection>`),
    wired through the record, compact constructor, `isEmpty()`, builder
    (`addExceptDirection`/`exceptDirections`), `build()`, and `toString()`
  - `NoaaMetarParser`: new `handleExceptDirectionSequential` handler,
    reusing the existing `parseDirectionChain(...)` helper (shared with
    `handleThunderstormLocationSequential`) rather than duplicating
    range/AND-chain splitting logic. Positioned at the **end** of
    `runRemarkHandlerPasses`'s handler list and not alongside
    `handleThunderstormLocationSequential`
  - Confirmed against the real TTPP capture that originally surfaced this
    issue: `CB ALQDS XCPT N` and `freeText` now `null` (previously held the
    orphaned `"XCPT N"` token), `exceptDirections` now populated correctly.
    Also, manually verified the range form (`XCPT N-NE`) via
    `printRemarksParsingDiagnostics`, both standalone and inserted into the
    existing dense KCLT recovery capture, before locking in assertions

### Internal
- Test coverage added at all four levels: `RegExprConstTest` (pattern match
  for single-point, range, and AND-chain forms; `EXPCD`-family rejection),
  `ExceptDirectionTest` (record-level: construction, `hasDirections()`,
  `getSummary()`, equality), `NoaaMetarParserTest` (end-to-end, including a
  regression test for the handler-ordering fix with multiple independent
  except-direction remarks in one string), `NoaaMetarParserRemarksRecoveryTest`
  (real-world TTPP recovery case)
- New exploratory tooling: `weths_discover-historical-metars.sh` — a
  standalone script (not part of the `wethuat_*` UAT toolchain) that
  searches NOAA's `tgftp.nws.noaa.gov` per-station METAR archive (every
  station's most recently received report, which may be years old) by
  country-code prefix, used to exhaustively rule out live examples of
  `EXPCD`/`EXPCTD`/`EXPTD`/`EXP` and other rare tokens across every letter
  A-Z, including the full US (K) roster, with zero matches found
- `.gitignore` updated for the new script's output directory
  (`historical-discovery/`)
- Verified across the full reactor (`./wethb.sh`, `./wetht.sh`) with zero
  behavior change elsewhere

## Version 1.20.5-SNAPSHOT - October 2, 2026

### Added
- **#89 (scope addition): `LAST STFD OBS/NEXT` trailing `VIA <station-id>` routing
  suffix** — a Canadian MANOBS observation-program-status remark can optionally
  end with `VIA <station-id>`, indicating the next observation will be relayed
  via the named station rather than issued by the reporting station itself.
  Found during the original #89 UAT round via CYZG, filed as a comment, and
  moved back to Ready for work.
  - `RegExprConst.LAST_OBS_PATTERN`: added an optional
    `(?:\s+VIA\s+(?<via>[A-Z][A-Z0-9]{2,3}))?` group after the existing
    time-zone-suffix portion, using the alphanumeric station-ID shape from
    #100 rather than a strict 4-letter-only pattern
  - `ObservationProgramStatus`: added a nullable `viaStation` field, plus
    `hasViaStation()` and an updated `getSummary()` that appends
    `" via <station>"` when present
  - `NoaaMetarParser.handleObservationProgramStatusSequential()`: extracts
    the new `via` group and passes it through to
    `ObservationProgramStatus.of(...)`
  - Confirmed against the real CYZG capture that surfaced the gap:
    `LAST STFD OBS/NEXT 021200 UTC VIA CYQB SLP755 DENSITY ALT 1700FT` —
    `freeText` now `null` (previously held the orphaned `"VIA CYQB"` token),
    `viaStation` now `"CYQB"`; verified via `printRemarksParsingDiagnostics`
    against actual parsed output, both standalone and inserted into the
    existing dense KCLT recovery capture, before locking in assertions

### Internal
- Test coverage added at all four levels: `RegExprConstTest` (pattern match
  for the `VIA` suffix, with and without it present),
  `ObservationProgramStatusTest` (new field, `hasViaStation()`, `getSummary()`
  with/without a via station, equality), `NoaaMetarParserTest` (end-to-end
  CYZG real-world case), `NoaaMetarParserRemarksRecoveryTest` (real-world
  CYZG recovery case)
- All 12 existing `ObservationProgramStatus.of(...)` call sites in
  `NoaaMetarRemarksTest.java` updated for the new 5-argument signature
  (trailing `null` where no via station applies)
- Verified across the full reactor (`./wethb.sh`, `./wetht.sh`) with zero
  behavior change elsewhere

## Version 1.20.4-SNAPSHOT - October 1, 2026

### Fixed
- **#99: `TS_CLD_LOC_PATTERN` does not recognize `ALQDS` as a location
  qualifier** — Bare thunderstorm/cloud-location remarks (`TCU ALQDS`, `CB
  ALQDS`) did not recognize `ALQDS` (all quadrants) as a location qualifier,
  even though `ALQDS` was already correctly handled for the separate `LTG`
  remark type (#86). Found during UAT for #86 via NSTU live data.
  - `RegExprConst.TS_CLD_LOC_PATTERN`: added `ALQDS` to the `loc` group's
    qualifier alternation (`OHD|VC|DSNT|DSIPTD|TOP|TR` → `...|ALQDS`)
  - No changes needed to `ThunderstormLocation` or
    `parseThunderstormLocationFromMatcher()` — `ALQDS` flows through
    `locationQualifier()` identically to every other qualifier value, by
    design decision (no dedicated `allQuadrants` flag added, unlike
    `LightningRemark`, since `ALQDS` here is just one more value in the
    same slot rather than a structurally separate grammar path)
  - Confirmed against the real NSTU capture that originally surfaced the
    gap: `TCU ALQDS SLP152 T02530204` — `freeText` now `null` (previously
    held the orphaned `"ALQDS"` token)

### Internal
- Test coverage added at all three levels: `RegExprConstTest` (pattern
  match for `TCU ALQDS` / `CB ALQDS`), `NoaaMetarParserTest` (end-to-end
  parameterized case extended), `NoaaMetarParserRemarksRecoveryTest`
  (NSTU real-world case, diagnostically verified via
  `printRemarksParsingDiagnostics` against actual parsed output before
  locking in assertions)
- Verified across the full reactor (`./wethb.sh`, `./wetht.sh`) with zero
  behavior change elsewhere

## Version 1.20.3-SNAPSHOT - October 1, 2026

### Fixed
- **#100: Station code validation rejects legitimate FAA Location Identifiers
  containing digits** — `isValidStationCode()` and `canParse()`'s bare
  station-first branch both required all-alphabetic station codes
  (`[A-Z]{3,4}`), incorrectly rejecting FAA Location Identifiers that mix
  letters and digits in positions 2-4 (a common and valid format for many
  smaller US airports). Found during UAT for #86 when ingesting K3K3 failed
  outright.
  - `NoaaAviationWeatherClient.isValidStationCode()`: `[A-Z]{3,4}` →
    `[A-Z][A-Z0-9]{2,3}` (first character alphabetic, remaining 2-3
    alphanumeric)
  - `NoaaMetarParser.canParse()`'s third branch (bare `STATION ddddddZ`
    format, no date header, no `METAR`/`SPECI` prefix) given the identical
    fix, closing the same gap for that code path
  - Confirmed against real, currently-reporting FAA stations surfaced during
    this UAT round: `K3K3`, `K2R9`, `K36K`, `KT35`, `KF46`, `KF00`, `K1KM`
  - `noakweather-legacy`'s identical all-alphabetic validation left
    untouched — separate, soon-to-be-retired module, out of scope

### Internal
- Test coverage: `NoaaAviationWeatherClientTest` additions (all seven FAA
  LIDs as valid, a new `1JFK` leading-digit rejection case, `K1FK` moved from
  invalid to valid); `NoaaMetarParserTest` additions (`K3K3` added to the
  existing valid-formats parameterized test, plus a dedicated test for the
  bare alphanumeric station-first path)
- Verified across the full reactor (`./wethb.sh`, `./wetht.sh`) with zero
  behavior change elsewhere

## Version 1.20.2-SNAPSHOT - October 1, 2026

### Added
- **#88: `AO1A`/`AO2A` manually-augmented automated station type codes** — resolved
  an undocumented suffix found on KFFO's `AO2A` remark during research, indicating
  an automated observation was manually augmented by a human observer, orthogonal
  to the existing AO1/AO2 precipitation-discriminator distinction.
  - `AutomatedStationType` enum expanded from 2 to 4 constants (`AO1`, `AO2`,
    `AO1A`, `AO2A`)
  - New `hasManualAugmentation()` query method
  - New `fromDigitAndAugmentation(int, boolean)` factory method, combining the
    existing digit-only `fromDigit(...)` with an augmentation flag; `fromCode(String)`
    extended to accept all four codes plus their `A0#`/`A0#A` OCR-fallback variants
  - `AUTO_PATTERN` in `RegExprConst.java` extended with an optional trailing
    `(?<augmented>A)?` group
  - `NoaaMetarParser.handleAutomatedStationType` now calls `RegExprConst.AUTO_PATTERN`
    directly instead of a duplicate, independently-maintained local pattern

### Fixed
- `AUTO_PATTERN`'s trailing `\s+` could never match when the automated station
  type was the last token in a remarks string (same latent-gap class as #74,
  #75, #86, #89). Replaced with a `(?=\s|$)` lookahead, confirmed via the real
  KBLV `A02A` capture used throughout this issue's development

### Internal
- Test coverage: `AutomatedStationTypeTest` additions (new constants,
  `hasManualAugmentation()`, `fromDigitAndAugmentation()`, expanded `fromCode()`
  matrix including OCR-variant cross-checks); `RegExprConstTest` additions for
  `AUTO_PATTERN`'s augmented group, including end-of-string regression cases
  and the real KBLV capture; `NoaaMetarParserTest` additions (parameterized
  augmented-type cases, dedicated AO1A/AO2A tests, the KBLV real-world case,
  an end-of-remarks regression test, and an invalid-digit-with-augmentation
  edge case); `NoaaMetarParserRemarksRecoveryTest` addition confirming KBLV's
  `A02A` no longer blocks `SLP034` from parsing
- Verified across the full reactor (`./wethb.sh`, `./wetht.sh`) with zero
  behavior change elsewhere

## Version 1.20.1-SNAPSHOT - September 30, 2026

### Added
- **#87: Predominant cloud type remark (`8/C_L C_M C_H`)** — resolved an
  unrecognized numeric remark group found at multiple stations
  (NSTU, PTYA) during UAT. Per WMO Cloud Atlas coding instructions
  (sections 2.8.3.1-2.8.3.3), this reports the predominant low, middle,
  and high cloud type as a single digit per position (0-9), or `/` if
  that layer cannot be observed due to an overcast layer below.
  - New `LowCloudType`, `MiddleCloudType`, `HighCloudType` enums in
    `weather.model.enums`, each with a full WMO digit-to-constant
    mapping via `fromCode(String)` and a `getSummary()` description
  - New `PredominantCloudTypes` record in
    `weather.model.components.remark`, wrapping the three enums with a
    combined `getSummary()`
  - `NoaaMetarRemarks` gained a `predominantCloudTypes` field (builder
    setter, `isEmpty()`, `toString()` support)
  - New `PREDOMINANT_CLOUD_TYPE_PATTERN` in `RegExprConst.java` and a
    new `handlePredominantCloudTypeSequential` handler in
    `NoaaMetarParser`, registered in the standard remark-handler
    sequence
  - `docs/CODE_STANDARDS.md`'s package hierarchy diagram updated for
    the three new enum files and the new `PredominantCloudTypes` class

### Internal
- Test coverage: `LowCloudTypeTest`, `MiddleCloudTypeTest`,
  `HighCloudTypeTest`, `PredominantCloudTypesTest` (including live-data
  cross-checks against NSTU's `8/87/` and PTYA's `8/378` captures);
  `NoaaMetarRemarksTest` additions for the new field;
  `RegExprConstTest` additions for the new pattern, including boundary
  and malformed-input cases; `NoaaMetarParserTest` end-to-end tests for
  both live captures; `NoaaMetarParserRemarksRecoveryTest` additions
  confirming the new remark coexists correctly with neighboring
  remarks in both captures without corruption
- Verified across the full reactor (`./wethb.sh`, `./wetht.sh`) with
  zero behavior change elsewhere — all `weather-common` (3,134 tests)
  and `weather-processing` (1,484 tests) tests pass unchanged

## Version 1.20.0-SNAPSHOT - September 29, 2026

### Changed
- **#94: Resolved `NoaaMetarRemarks` Monster Class (SonarCloud java:S6539)** — grouped 12
  related fields into 5 new sub-records, reducing `NoaaMetarRemarks.Builder`'s dependency
  count from 21 to under 20. Minor version bump reflects the scope of this internal
  restructuring, even though the public API is unchanged for all read access.
  - **New subpackages** under `weather.model.components.remark`, each holding its grouped
    classes plus a new sub-record type:
    - `windremarks`: `PeakWind`, `WindShift`, `WindAtLocation`, new `WindRemarks`
    - `visibilityremarks`: `VariableVisibility`, new `VisibilityRemarks`
    - `ceilingremarks`: `VariableCeiling`, `CeilingSecondSite`, new `CeilingRemarks`
    - `pressureremarks`: `PressureTendency`, `PressureRapidChange`, new `PressureRemarks`
    - `maintenanceremarks`: `AutomatedMaintenanceIndicator`, new `MaintenanceRemarks`
  - `NoaaMetarRemarks`'s record component list now holds the 5 sub-records instead of
    their 12 original flat fields; delegating accessors preserve every original field
    name and read-path behavior (e.g. `remarks.peakWind()` still works unchanged)
  - `NoaaMetarRemarks.Builder` no longer references the 12 grouped types directly — it
    holds the 5 sub-records and exposes both whole-value setters (e.g.
    `wind(WindRemarks)`) and update-style setters (e.g.
    `updateWind(UnaryOperator<WindRemarks>)`) for setting one field at a time, which
    resolved the S6539 finding
  - Each new sub-record has `with...`/`add...` copy-and-modify methods
    (`WindRemarks.withPeakWind(...)`, `MaintenanceRemarks.addAutomatedMaintenanceIndicator(...)`,
    etc.) backing the builder's update-style setters
  - `MaintenanceRemarks` preserves the original null-vs-explicit-false distinction for
    `maintenanceRequired` via a new `hasMaintenanceRequired()` method, since its own
    `maintenanceRequired()` accessor null-coalesces
  - `NoaaMetarParser`'s remark handlers migrated to the new builder API; no change to
    parsing behavior or output
  - `docs/CODE_STANDARDS.md`'s package hierarchy diagram updated to reflect the new
    subpackages, plus additional corrections (glue-jobs directory, SQL directory, missing
    resource files, missing class comments) found while reviewing it for this change

### Internal
- Test coverage: new `WindRemarksTest`, `VisibilityRemarksTest`, `CeilingRemarksTest`,
  `PressureRemarksTest`, `MaintenanceRemarksTest` (including their `with...`/`add...`
  methods); `NoaaMetarRemarksTest` raw-constructor tests updated for the new 29-argument
  signature (down from 35) and builder calls migrated to the new update-style API
- Verified across the full reactor (`./wethb.sh`, `./wetht.sh`) under both Java 17 and
  Java 25 with zero behavior change to METAR remarks parsing — all `weather-common` and
  `weather-processing` tests pass unchanged

## Version 1.19.14-SNAPSHOT - September 27, 2026

### Added
- **#86: Lightning remarks (LTG)** — frequency, discharge type(s), location qualifier, and
  direction are now parsed from lightning remarks, extending prior groundwork
  (`LIGHTNING_PATTERN`, `LightningMatcher`) that existed but was never part of a domain
  model or parser handler.
  - New `LightningRemark` record (`weather.model.components.remark`): frequency, an ordered
    list of discharge types, location qualifier, a direction segment (single point or range),
    and an all-quadrants flag
  - New `LightningFrequency` enum: `OCCASIONAL`/`FREQUENT`/`CONTINUOUS`, normalizing the two
    documented "continuous" spellings (`CONS` US/FAA convention, `CONTUS` Canadian MANOBS
    convention) to the same value
  - `LIGHTNING_PATTERN` extended: added `CONTUS` frequency, `ALQDS` (all quadrants) and
    `AT AP` (at airport) location/direction forms, made the location qualifier optional
    (MANOBS's own bare `LTGIC SW` example has none), and fixed the trailing-whitespace
    lookahead bug (`\s+` → `(?=\s|$)`) so a lightning remark at the very end of a remarks
    string still matches
  - `NoaaMetarParser.handleLightningSequential` added, using the existing `LightningMatcher`
    wrapper and a new `getTypesString()`-based extraction that preserves discharge-type
    order as reported (e.g. `LTGCCCG` → `[CC, CG]`), rather than a fixed order
  - Handler order adjusted: lightning now runs before thunderstorm-location in
    `runRemarkHandlerPasses`, so a thunderstorm-location clause exposed by lightning
    consuming an adjacent lightning clause is claimed in the same pass rather than falling
    through to the cloud-type handler
  - Confirmed via real-world captures: KELP (chained `IC+CG` types with a direction range),
    KMIA (bare `ALQDS` and frequency-qualified chained-type `OHD` remarks in one record, and
    a separate bare `DSNT W` case), KCLT (bare range plus `OCNL` chained-type remarks), and
    CYOW (`AT AP`-adjacent bare `CG` type with no location)

### Internal
- Test coverage: new `LightningFrequencyTest`, `LightningRemarkTest`, `RegExprConstTest`
  additions for the extended `LIGHTNING_PATTERN` (including a documented partial-match
  ambiguity case for an unrecognized location token), `LightningMatcherTest` updates for the
  trailing-lookahead fix, `NoaaMetarRemarksTest` builder/toString/equality coverage,
  `NoaaMetarParserTest` end-to-end parsing tests, and four `NoaaMetarParserRemarksRecoveryTest`
  cases updated (KMIA, KSAV, KCLT, CYOW) plus two new cases (KELP, KMIA multi-remark) now that
  LTG remarks parse instead of surfacing in `freeText`

### Follow-up filed
- Cloud-type handler discards rejected bare-type matches instead of leaving them
  unparsed — latent bug uncovered while resolving the lightning/thunderstorm-location
  handler-ordering interaction above, filed separately as it is independent of #86

## Version 1.19.13-SNAPSHOT - September 26, 2026

### Added
- **#89: Canadian MANOBS observation program status remark** — `LAST STFD OBS/NEXT <time>` and
  `LAST OBS/NEXT <time>` are now parsed, indicating whether the reporting station is staffed
  (24-hour program) and when the next observation will be issued.
  - New `ObservationProgramStatus` record (`weather.model.components.remark`): `staffed` flag plus
    `day`/`hour`/`minute` for the next observation, sourced from `NoaaMetarRemarks.observationProgramStatus()`
  - New `LAST_OBS_PATTERN` in `RegExprConst.java`, tolerating the format variance observed in the
    wild and in Environment Canada's *Manual of Surface Weather Observation Standards* (MANOBS, 8th
    Edition): fused (`Z`, `UTC`) and space-separated (` UTC`) time-zone suffixes, and both `OBS/NEXT`
    and `OBS / NEXT` slash spacing
  - Confirmed via real-world captures: CYZG (`LAST STFD OBS/NEXT 261200Z`, alongside PRESFR/SLP/cloud
    types in the same remarks string) and CYKG (`LAST STFD OBS / NEXT 271200 UTC`, alongside SLP/cloud
    types)

### Internal
- `NoaaMetarParser.handleObservationProgramStatusSequential` added to `runRemarkHandlerPasses`
- Test coverage: new `ObservationProgramStatusTest`, `RegExprConstTest` additions for `LAST_OBS_PATTERN`,
  `NoaaMetarRemarksTest` builder/toString/equality coverage, `NoaaMetarParserTest` end-to-end parsing
  tests against real CYZG/CYKG captures and the MANOBS documentation's own examples, and two new
  `NoaaMetarParserRemarksRecoveryTest` cases (CYZG, CYKG) confirming the new remark type composes
  cleanly with cloud types, PRESFR, and SLP in real captured remarks strings

## Version 1.19.12-SNAPSHOT - September 25, 2026

### Added
- **#78: Direct match tests for previously untested `RegExprConst` patterns** — `RegExprConstTest.java`
  now has dedicated `matcher.find()`-level coverage for patterns that had no direct assertions on their
  matching behavior, despite SonarCloud reporting 100% line coverage on `RegExprConst.java` (a static
  `Pattern.compile()` initializer executes once at class-load time regardless of whether `.matcher()`
  is ever exercised, which was masking the actual gap):
  - `WIND_AT_LOCATION_PATTERN`
  - `PRESS_Q_PATTERN`
  - `DENSITY_ALTITUDE_PATTERN`
  - `VARIABLE_CEILING_PATTERN` / `CEILING_SECOND_SITE_PATTERN`
  - `OBSCURATION_PATTERN`
  - `AUTOMATED_MAINTENANCE_PATTERN`
  - `PP_GROUP_PATTERN`
  - `PRECIP_3HR_24HR_PATTERN`
  - `TEMP_24HR_PATTERN`

### Documented
- Two real pattern-overlap/partial-match ambiguities, surfaced while writing the above tests, are now
  captured as explicit passing test cases rather than false negative-match assertions:
  - `CEILING_SECOND_SITE_PATTERN` partially matches variable-ceiling-shaped input (e.g. `CIG 005V010`),
    consuming only the height and leaving `V010` unconsumed
  - `PRECIP_3HR_24HR_PATTERN` partially matches malformed trace-slash input (e.g. `6/A/B`), consuming
    only a single leading slash

### Internal
- Test-only change — no production code modified. `CLOUD_OKTA_PATTERN` and `TS_CLD_LOC_PATTERN` were not
  revisited, as they already had substantial direct coverage from the #69 (directional arc/AND-chain) work.

## Version 1.19.11-SNAPSHOT - September 25, 2026

### Fixed
- **#69: AND-chain / directional arc in thunderstorm cloud location remarks** — `TS_CLD_LOC_PATTERN`'s
  fixed `dir`/`dir2` capacity (max one direction plus one range) has been replaced with a repeatable
  `dirchain` group, correctly parsing:
  - Multipoint directional arcs (e.g. `CB DSNT E-S-SW`)
  - `AND`-chained single directions (e.g. `TCU N AND SW`)
  - `AND`-chained directional ranges (e.g. `CB DSNT N-E AND SE-S`)
  - Confirmed via real-world captures: KDFW (three-point arc with movement), KPHX (AND-chained ranges),
    KMIA (AND-chained singles)

### Changed
- **`ThunderstormLocation`** (`weather.model.components.remark`): `direction`/`directionRange` fields
  replaced with `List<DirectionSegment> directionSegments` (breaking change to the record's public
  shape — no backward-compatible constructor retained). New `getDirectionsSummary()` and
  `hasDirections()` methods added; `hasDirectionRange()` removed.
- New `DirectionSegment` record (`weather.model.components.remark`) — represents a single directional
  point or a multipoint range/arc within a `ThunderstormLocation`'s direction chain.

### Internal
- `NoaaMetarParser.parseThunderstormLocationFromMatcher` updated to read the new `dirchain` group;
  new `parseDirectionChain(String)` helper splits on `AND` and `-` to build the `DirectionSegment` list.
- Test coverage: new `DirectionSegmentTest`, rewritten `ThunderstormLocationTest`, updated
  `NoaaMetarRemarksTest`, `NoaaMetarParserTest`, `RegExprConstTest`, and
  `NoaaMetarParserRemarksRecoveryTest` (KMIA, KPHX, KCLT recovery cases revised to reflect that
  AND-chains no longer leave orphaned tokens in `freeText`).

## Version 1.19.10-SNAPSHOT - September 24, 2026

### JDK 25 Support: CI Matrix, Local Toolchain, Dependency Compatibility

**Added:**
- **`.github/workflows/maven.yml`**: added JDK 25 to the CI test matrix
  (now `[17, 21, 25]`). Part of this year's JDK support plan: adopt 25
  now alongside the existing 17/21, sunset 17 next year to leave 21 and
  25 as the supported pair. JaCoCo/Codecov reporting remains gated on
  17 for now; will move once 17 is retired
- Local dev toolchain standardized on Eclipse Adoptium Temurin builds
  (17, 21, 25) via Homebrew casks, matching CI's `distribution: 'temurin'`
  exactly rather than Homebrew's own generic `openjdk` formulas. Homebrew
  `openjdk@17`/`openjdk@21`/`openjdk@25` formulas kept installed and
  available as a fallback

**Fixed:**
- **`weather-ingestion/pom.xml`, `weather-storage/pom.xml`**: bumped
  `mockito-core` and `mockito-junit-jupiter` from `5.14.2` to `5.23.0`.
  `5.14.2` predates JDK 25 GA and its Byte Buddy engine could not
  instrument JDK 25 classes (`MockitoException: Could not modify all
  classes`), discovered while testing the project under Temurin 25
  ahead of adding it to CI
- **`noakweather-platform/pom.xml`**: added the JUnit 5 BOM
  (`org.junit:junit-bom`) to `dependencyManagement`, bumped
  `junit.version` from `5.11.4` to `5.13.4`, and removed the now-redundant
  explicit `junit-jupiter`/`junit-jupiter-engine`/`junit-jupiter-params`
  entries. The Mockito bump exposed a second, independent issue: with no
  BOM, only `junit-jupiter-*` was pinned — `mockito-junit-jupiter:5.23.0`
  pulled `junit-platform-commons`/`junit-platform-engine` transitively at
  a newer version than the rest of the project used, producing a
  `NoClassDefFoundError` for `OutputDirectoryProvider` in the forked
  Surefire JVM. Importing the BOM keeps the whole JUnit 5 family
  (Jupiter + Platform) aligned regardless of what any individual
  dependency pulls in transitively

**Verified:**
- Full reactor build and test suite passing under both Temurin 17 and
  Temurin 25 locally, before pushing the CI matrix change

## Version 1.19.9-SNAPSHOT - September 19, 2026

### Cloud-Type Parse Failures No Longer Silently Discard Tokens (CI0, TCU/CB EMBDD)

**Fixed:**
- **`weather-processing` / `RegExprConst.java`**: `CLOUD_OKTA_PATTERN`
  - Widened Okta range `[1-8]` → `[0-8]` so zero-okta cloud types (e.g.
    `CI0`, observed in Canadian METAR conventions) are captured
  - Added `CB` to the cloud-type alternation (previously present only in
    `TS_CLD_LOC_PATTERN`)
  - Added `EMBDD` to the location/qualifier alternation, so cloud types
    embedded in other cloud layers (e.g. `TCU EMBDD`, `CB EMBDD`,
    observed at CYVR and CYOW) are captured
- **`weather-processing` / `RegExprConst.java`**: `TS_CLD_LOC_PATTERN`
  - Added a word-bounded negative lookahead (`(?!\s+EMBDD(?=\s|$))`)
    after the type group, mirroring the existing `SF(?!C\s+VIS)`
    precedent. Without it, a bare `TCU`/`CB` immediately followed by
    `EMBDD` was ambiguously claimed by this pattern first (as a
    location-less match, since this handler has no validation guard),
    leaving `EMBDD` orphaned; the exclusion defers to `CLOUD_OKTA_PATTERN`
    for this specific case while leaving every other `TCU`/`CB` qualifier
    (`OHD`, `DSNT`, `MOV`, etc.) routing exactly as before
- **`weather-common` / `CloudType.java`**: this record enforces its own
  validation independent of the parser's regex - widening the pattern
  alone was insufficient. Three separate whitelists/ranges needed
  matching updates:
  - `VALID_CLOUD_TYPES`: added `CB`
  - `VALID_LOCATIONS`: added `EMBDD`
  - `validateOktas`: lower bound relaxed from `oktas < 1` to `oktas < 0`,
    allowing zero as a valid (if not yet semantically interpreted) Okta
    value
  - `getCloudTypeDescription()`: added `"CB" -> "Cumulonimbus"`

**Verified:**
- Confirmed via `NoaaMetarParserTest` (real-world CYHZ, CYVR, and CYOW
  records) and `printRemarksParsingDiagnostics`, run directly against
  live data:
  - **CYHZ** (`CU1AS2CI0`): all three chained cloud types now parse,
    including `CI` with `oktas=0` - the previously orphaned `"0"`
    fragment in `freeText` is gone
  - **CYVR** (`CF6SC2SC1 TCU EMBDD`): all four cloud types now parse,
    including `TCU` with `location=EMBDD`; confirmed `TCU` is not
    misclaimed by the thunderstorm-location handler
  - **CYOW** (`SC5AC3 CB EMBDD LTGCG SE`): `CB EMBDD` now parses as a
    `CloudType`; only the still-unwired `LTGCG` variant remains in
    `freeText`
- Extended `CloudTypeTest`, `RegExprConstTest` (including regression
  coverage confirming existing `CB`-with-real-qualifier remarks like
  `CB OHD`/`CB DSNT W-NW MOV E` still route to `ThunderstormLocation`
  unaffected), and `NoaaMetarParserTest`
- Updated `NoaaMetarParserRemarksRecoveryTest`'s CYHZ and CYOW cases
  (previously documenting the bug as expected behavior) to assert the
  fixed parsing instead
- **`CloudTypeTest.testInvalidOktas`** previously asserted `0` should be
  rejected - correct under the old (buggy) validation rule, but now
  actively wrong given `0` is valid data. Updated its value set (`0` →
  `-5`) to preserve the test's actual intent (confirming genuinely
  out-of-range values still throw) without asserting the old bug as
  correct

**Note:** the meaning of `oktas=0` is not assumed or interpreted at this
layer (this record's job is faithful capture, not interpretation). The
downstream layers may decide how to treat it.

## Version 1.19.8-SNAPSHOT - September 18, 2026

### Chained Begin/End Weather Event Continuation Fix

**Fixed:**
- **`weather-processing` / `NoaaMetarParser.java`**: fixed `handleWeatherEventsSequential`/
  `parseWeatherEventFromExistingPattern` to correctly handle chained
  begin/end weather-event segments that omit their weather-code prefix
  (implying "same phenomenon as the previous segment"). Previously, a
  segment with begin/end times but no explicit type (e.g. `B13E46`
  following `TSE09`) produced an empty weather code, was treated as
  invalid, and caused the parsing loop to `break` losing not just that
  segment but the entire rest of the chain, including later segments that
  *did* restate their own type
  - The handler now tracks the most recently seen *explicit* weather code
    within a chain and falls back to it when a segment has no code of its
    own; the fallback only advances from explicit codes, so multiple
    consecutive bare continuations all correctly refer back to the
    original type
  - The bug was entirely in how the handler decided a match without an
    explicit type was invalid rather than an implied continuation

**Verified:**
- Confirmed via `NoaaMetarParserTest` (real-world KMIA and KARB records,
  plus synthetic cases for multi-segment carry-forward and the
  no-prior-type rejection path) and `printRemarksParsingDiagnostics`, run
  directly against live data:
  - **KMIA** (`TSE09B13E46`): now produces two `WeatherEvent`s — `TS`
    ended `:09`, and an implied-continuation `TS` begin `:13`/end `:46` —
    previously the second segment was lost to `freeText`
  - **KARB** (`UPE12B29E31RAB12SNB15E20`): now produces all four events —
    `UP` ended `:12`, implied-continuation `UP` begin `:29`/end `:31`,
    `RA` began `:12`, `SN` begin `:15`/end `:20`. Previously everything
    from `B29E31` onward, including the independently-typed `RA`/`SN`
    segments, was lost to `freeText`
- Updated `NoaaMetarParserRemarksRecoveryTest`'s KMIA and KARB cases to
  reflect the shorter/cleared `freeText` and assert the correctly
  attributed `weatherEvents`

**Note:** this fix is independent of and unrelated to the `AND`-chain/
directional-arc gap tracked on the KDFW/#61 issue — that gap remains open.

## Version 1.19.7-SNAPSHOT - September 17, 2026

### Icing (ICG) Support

**Added:**
- **`weather-common` / `Icing.java`** (new record, `weather.model.components.remark`):
  represents the ICG remark — icing observed, optionally qualified as in
  clouds (`IC`) and/or in precipitation (`IP`), with a free-form qualifier .
  `of(...)` factory method matches the project's established convention
  (`PressureTendency.of`, `CloudType.of`, etc.); `getSummary()` gives a human-readable
  description ("Icing in clouds (PAST HR)"); `hasQualifier()` for presence checks
- **`weather-common` / `NoaaMetarRemarks.java`**: added `icing` field
  (record component, builder setter, `toString()` entry), following the
  same pattern as `pressureRapidChange`
- **`weather-common` / `NoaaMetarData.java`**: added top-level `icing`
  field/getter/setter, mirroring `pressureRapidChange`/`peakWind`/`windShift`;
  included in `equals()`/`hashCode()` (left out of `toString()`, consistent
  with the same fields)
- **`weather-processing` / `NoaaMetarParser.java`**: added
  `handleIcingSequential`, wired into `runRemarkHandlerPasses`;
  `copyRemarksToTopLevel()` copies the parsed value onto `NoaaMetarData`

**Fixed:**
- **`weather-processing` / `RegExprConst.java`**: relaxed `ICING_PATTERN`'s
  trailing-whitespace requirement (`\s+` → `(?=\s|$)`), same class of fix
  already applied to `PRES_RF_RAPDLY_PATTERN` (#74), so `ICG ...` still
  matches when it's the last content in the remarks string

**Verified:**
- Confirmed via `NoaaMetarParserTest` (parameterized cases, real-world
  KCLT record) and `printRemarksParsingDiagnostics`, run directly against
  the live KCLT record that originally surfaced this issue: `ICG PAST HR`
  now parses correctly (`inClouds=false, inPrecipitation=false,
  qualifier=PAST HR`), coexisting cleanly with the still-open LTG/TS/CB/TCU
  gaps in the same remark — `freeText` now holds only the genuinely
  unrecognized tokens
- Updated `NoaaMetarParserRemarksRecoveryTest`'s KCLT case to reflect the
  now-shorter `freeText` and assert the parsed `icing` value

**New Issue Opened:**
- `RegExprConstTest.java` — many established regex patterns (`CLOUD_OKTA_PATTERN`,
  `TS_CLD_LOC_PATTERN`, `WIND_AT_LOCATION_PATTERN`, and others) lack direct
  match-level tests, relying only on parser-level integration coverage.
  Noticed while adding direct tests for `PRES_RF_RAPDLY_PATTERN` and
  `ICING_PATTERN`. Low-priority cleanup task, not blocking.

**Note:** `ICING_PATTERN` requires a qualifier — bare `ICG` alone does not
match. Confirmed intentional given the only observed real-world format
includes one; revisit if a qualifier-less `ICG` is ever observed in UAT.

## Version 1.19.6-SNAPSHOT - September 15, 2026

### Pressure Rising/Falling Rapidly (PRESRR/PRESFR) Support

**Added:**
- **`weather-common` / `PressureRapidChange.java`** (new enum,
  `weather.model.components.remark`): represents the PRESRR/PRESFR remark
  — pressure rising or falling rapidly. Binary indicator with no
  associated magnitude, distinct from `PressureTendency` (which carries a
  coded rate and change amount). `fromCode(String)`/`of(String)` parse
  the single-letter code (`R`/`F`), rejecting `null` and any other value
  with `IllegalArgumentException`; `getSummary()` returns a human-readable
  description ("Rising rapidly"/"Falling rapidly")
- **`weather-common` / `NoaaMetarRemarks.java`**: added `pressureRapidChange`
  field (record component, builder setter, `toString()` entry) following
  the same direct-copy pattern as `pressureTendency`/`secondaryAltimeter`
- **`weather-common` / `NoaaMetarData.java`**: added top-level
  `pressureRapidChange` field/getter/setter, mirroring `peakWind`/`windShift`;
  included in `equals()`/`hashCode()`
- **`weather-processing` / `NoaaMetarParser.java`**: added
  `handlePressureRapidChangeSequential`, wired into `runRemarkHandlerPasses`
  immediately after `handlePressureTendencySequential`; `copyRemarksToTopLevel()`
  copies the parsed value onto `NoaaMetarData`

**Fixed:**
- **`weather-processing` / `RegExprConst.java`**: relaxed
  `PRES_RF_RAPDLY_PATTERN`'s trailing-whitespace requirement (`\s+` →
  `(?=\s|$)`) so `PRESFR`/`PRESRR` still matches when it is the last token
  in the remarks string, consistent with the same fix already applied to
  other single-token remark patterns

**Verified:**
- Confirmed via both `NoaaMetarParserTest` (parameterized cases, real-world
  KORD and CYYZ records) and `NoaaMetarParserRemarksRecoveryTest`'s
  `printRemarksParsingDiagnostics` diagnostic tool, run directly against
  live 2026-09-15 UAT data: PRESFR/PRESRR now parses correctly with zero
  regression on downstream remarks (SLP, precise temperature, cloud types,
  maintenance indicator) that were previously confirmed unaffected by the
  remarks-recovery fix (#74)
- Updated `NoaaMetarParserRemarksRecoveryTest`'s KBUF2016 case, which
  previously asserted `PRESFR` fell into `freeText` (correct prior to this
  fix); now asserts `pressureRapidChange` parses and `freeText` is clear

## Version 1.19.5-SNAPSHOT - September 14, 2026

### Remarks Parsing Recovery Fix

**Fixed:**
- **`weather-processing` / `NoaaMetarParser.java`**: fixed a structural bug in
  `handleRemarks` where a single unrecognized remarks token would silently
  discard every token after it, including otherwise well-formed and
  correctly-parseable ones (sea level pressure, precise temperature,
  thunderstorm location, maintenance indicator, etc.). The remarks handler loop
  now advances past unrecognized tokens one at a time rather than giving up on the
  whole remainder, so later valid remarks are no longer lost alongside an earlier 
  unrecognized one.
  - Root-caused via UAT Round 2 findings (split from #53, cross-referenced
    with #61) and confirmed across 5 independently-discovered stations with
    4 different trigger types before the fix: a hyphenated direction range (KDFW),
    unstructured narrative remarks (SPJC), a lightning pattern that was never wired
    to a handler (KMIA/KAFW), and a thunderstorm-location group chained with AND (KPHX)
  - `freeText` semantics changed as an intended consequence. It is no longer
    a contiguous substring of the original remarks text, but the
    concatenation of only the tokens that remained unrecognized, in original
    order, allowing later review to identify exactly which fragments still
    need dedicated parsing support
- **`weather-processing` / `RegExprConst.java`**: fixed `GROUP_FM_PATTERN`,
  which used double-escaped regex (`\\\\d`, `\\\\s`) that could never match
  a real TAF `FM######` group; corrected to match `FM_PATTERN`'s working
  form

**Added:**
- **`NoaaMetarParserRemarksRecoveryTest.java`** (new test file,
  `weather-processing`): 23-case `@ParameterizedTest` regression suite
  covering the recovery fix, built from a mix of live UAT findings and
  independently-captured real METAR records spanning multiple years,
  hemispheres, and station conventions (including the historical `A01`/`A02`
  automated-station-type format predating the current `AO1`/`AO2`
  standard). Includes `printRemarksParsingDiagnostics`, a standing
  diagnostic tool (not a regression test — asserts nothing) for reading
  actual parsed field values off real METAR strings when tracing future
  examples, run via
  `-Dtest=NoaaMetarParserRemarksRecoveryTest#printRemarksParsingDiagnostics`

**New Issues Opened (follow-on gaps surfaced by this fix, not yet resolved):**
- Cloud-type parse failures silently discard tokens instead of surfacing
  them. That is invalid `CLOUD_OKTA_PATTERN` matches (bare `TCU`; zero-okta
  `CI0`) are caught, logged as a warning, and then lost entirely: not
  added to `cloudTypes`, not preserved in `freeText`. Distinct from the
  recovery fix, since these tokens *are* matched, just rejected as
  invalid after the fact
- Chained begin/end weather-event groups lose implied-continuation
  segments. A chain segment that omits its weather-code prefix (implying
  "same phenomenon as previous") produces an empty code, is discarded,
  and the parsing loop `break`s, losing the rest of the chain regardless
  of whether later segments restate their type (KMIA: `TSE09B13E46`;
  KARB: `UPE12B29E31RAB12SNB15E20`)
- Pressure rising/falling rapidly (`PRESRR`/`PRESFR`) pattern defined
  but never invoked by any handler (KBUF)
- Icing (`ICG`) pattern defined but never invoked by any handler
  (KCLT: `ICG PAST HR`)

## September 14, 2026 - UAT Tooling & Round 2 Findings

*(No version bump — these changes are to UAT tooling and process,
not to a versioned Maven artifact. Current artifact version remains
1.19.4-SNAPSHOT.)*

### Worldwide METAR UAT Sweep — Round 2

**Added:**
- **New Kanban column: `Reviewed / No Action`** (placed ahead of Backlog)
  - Tracks remarks/freeText findings that were reviewed and deliberately
    left unparsed — the effort to structure them doesn't justify the
    analytical value. Distinct from Backlog (intended eventually) and
    from a bug (nothing is broken); revisit only if the same pattern
    recurs at higher volume or a new use case needs it.

- **`wethuat_metar_ingest.sh`**: added stations with non-current-year
  observation dates to specifically exercise and verify the #63 fix

**Fixed:**
- **`glue-jobs/tools/analyze_bronze_station.py`**:
  - Refactored `validate_station` into focused helper functions
    (`_validate_file_presence`, `_download_text`,
    `_parse_json_with_duplicate_check`, `_validate_required_fields`,
    `_validate_raw_text_consistency`, `_validate_conditions_fields`,
    `_check_soft_warnings`) to bring Cognitive Complexity from 30 to
    under the 15 threshold (S3776)
  - Fixed inconsistent `[:20]`/`[:40]` slice in the station-code-near-start
    check (widened to `[:60]` to account for the `YYYY/MM/DD HH:MM ` header
    prepended by the #63 fix; both the membership check and warning message
    now use the same window)

**UAT Findings — Confirmed Fixed (closed):**
- #53: Remarks parsing silently corrupting downstream content after an
  unmatched token — confirmed fixed for its original trigger (`DENSITY ALT`,
  CYYZ); KDFW portion split into a new issue (see below), as it surfaced a
  broader, still-open instance of the same failure class
- #54: Missing-data placeholders (`//////`) correctly parsed as absent
  data (`null`/`[]`) rather than misclassified as present weather (MKJP)
- #56: Secondary altimeter setting (`A####`) in RMK section correctly
  parsed as a distinct field from primary QNH pressure (RPLL)
- #57: Canadian chained cloud-type-in-oktas qualifiers and trace-amount
  (`TR`) remarks correctly parsed, including unseparated multi-code
  chaining (CYUL, CYVR)
- #62: Arctic/Norway wind-at-altitude remark (`WIND ####FT ######KT`)
  correctly parsed into `windsAtLocation` (ENSB)

**UAT Findings — Reviewed / No Action:**
- #58: Mexican supplementary numeric groups and plain-language weather
  remark (`8/963 HZY PCPN N AND 3TH QUAD`, MMMX) — mixes a WMO cloud-group
  code with open-ended narrative text; narrative portion not expected to
  become practically parseable
- #59: Jamaican ceilometer remark (`CLD FROM CEILOMETER RWY 30 ...`,
  MKJP) — confirmed as a recurring station-local convention (observed with
  two different suffixes across two UAT runs); airport-specific format,
  low return relative to effort
- New: Caribbean intensity+phenomenon qualifier (`SLT HZ`, TNCM) —
  likely "slight haze"; similar qualifier/phenomenon combinations expected
  to recur across stations and are not being tracked individually

**UAT Findings — Reopened / Still Open:**
- #60: Caribbean directional vicinity-weather remark (`VCSH E SE`) —
  left in Pending UAT; live conditions at TNCM during this run did not
  include vicinity weather, so the original pattern remains untested
- #61: South American precipitation amount group (`PP###`) — reopened to
  Ready; new SPJC record shows `PP000` (the original fix target) failing
  to parse again, this time as a downstream casualty of an unrelated
  unmatched remark (`BIRD HAZARD RWY 16L/16R`), not a regression in the
  `PP###` pattern itself. Cross-referenced with the new remarks-parsing
  recovery issue (see below)
- #63: Observation year parsing — confirmed fixed and verified across
  multiple non-current years (AGGM/2024, FNSA/2025, AVMI/2023) via
  epoch-to-date conversion cross-checked against each station's header
  line. Left open (returned to Ready) as a placeholder: `observationTime`
  is correctly computed but stored as a raw epoch value in Bronze
  (appropriate for Bronze's source-fidelity role); Silver layer will need
  to convert this to a proper timestamp and derive
  `observation_year`/`month`/`day` partition columns once Bronze UAT is
  fully signed off

**New Issues Opened:**
- Remarks parsing recovery mechanism (split from #53, cross-referenced
  with #61): once the parser encounters an unmatched remarks segment, all
  subsequent tokens — including ones that parse correctly elsewhere — are
  lost to `freeText` rather than being skipped individually. Confirmed
  across five independent stations and four different trigger types:
  directional arc notation (KDFW: `E-S-SW`), narrative text (SPJC:
  `BIRD HAZARD RWY 16L/16R`), an unwired lightning pattern (KMIA: `LTG`),
  and an `AND`-chained thunderstorm-location group (KPHX: `AND SE-S`).
  Recommended as a prerequisite fix before further individual remark-token
  patterns are added
- LTG (lightning) remark pattern defined (`LIGHTNING_PATTERN`,
  `LightningMatcher.java`) but never invoked by `NoaaMetarParser.java` —
  no `LTG...` remark is parsed in any form (KMIA, KAFW). `TSE09B13E46`
  (thunderstorm-episode timing) also has no existing pattern

**Next Steps:**
- New branch `fix/remarks-parsing-recovery` (off `main`, post-merge of
  this UAT round's tooling changes) to investigate the remarks-parsing
  recovery mechanism via synthetic multi-remark test fixtures built from
  real captured METAR examples, organized by source station for
  provenance, before implementing a fix

## Version 1.19.4-SNAPSHOT - September 10, 2026

### UAT Round 1 Remediation - Observation Year Not Parsed From Header (#63)

**Fixed:**
- **Observation year derived from system clock instead of NOAA's source header
  line** (weather-processing, weather-ingestion) (#63)
  - NOAA's raw METAR/TAF response includes a date/time header line preceding
    the report body (e.g. `2026/09/08 16:00`), which is the only source for
    the observation's year and month — the report body itself only ever
    encodes day/hour/minute (`081600Z`), never year
  - Root cause was upstream of the parser: `NoaaAviationWeatherClient`'s
    `extractMetarLine()` deliberately discarded the header line, keeping only
    the line starting with the station ID, so the year/month were never
    available to the parser at all regardless of its own correctness
  - Fixed `extractMetarLine()` to preserve the header, space-joining it with
    the METAR body instead of dropping it (mirroring the method's own
    pre-existing fallback behavior for the "station line not found" case)
  - Relocated TAF's existing, already-correct `parseIssueDateTime()`
    mechanism (and its `issueTime`/`issueDateTime` fields) from
    `NoaaTafParser` to the shared `NoaaAviationWeatherParser` base class, so
    METAR and TAF consume the identical header-line format consistently
    rather than METAR growing a separate implementation
  - Wired `parseIssueDateTime()` into `NoaaMetarParser.parseMainBody()` as
    the first parsing step, matching how TAF already calls it at the start
    of `parseTafHeader()`
  - Removed `NoaaMetarParser`'s now-fully-superseded `handleIssueDateTime()`
    and its `"monthDayYear"` dispatch case — `parseIssueDateTime()` always
    consumes the header first, so the registry-driven dispatch path could
    never fire; left the `MONTH_DAY_YEAR_PATTERN` registry entry itself in
    place since removing it would require touching unrelated registry-order
    tests for a change with no functional effect
  - Fixed `canParse()`'s three validation regexes to use `DOTALL` mode
    (`(?s)` inline flag), since `String.matches()`'s `.` doesn't cross
    newlines by default — a raw two-line, `\n`-separated input (as opposed
    to the ingestion client's now-space-joined form) was being rejected by
    `canParse()` outright before this fix, independent of anything else in
    this change
  - Investigation initially assumed a dispatch-ordering bug in the existing
    `handlePattern()`/registry mechanism; a baseline test against unmodified
    `main` proved the real defect was that the two-line input was being
    rejected by `canParse()` before reaching any dispatch logic at all,
    which led to discovering the true root cause further upstream in
    `extractMetarLine()`

**Changed:**
- **De-duplicated `NoaaAviationWeatherClient`** (weather-ingestion)
  - `fetchMetarReports()`/`fetchTafReports()` consolidated into a shared
    `fetchReports()` helper parameterized by a small `FetchFunction`
    functional interface (needed since the per-station fetch methods declare
    a checked `WeatherServiceException`, which `java.util.function.Function`
    doesn't support)
  - `parseMetarResponse()`/`parseTafResponse()` consolidated into a shared
    `buildWeatherData()` helper plus an `applyCommonMetadata()` helper for
    the fields common to both the successfully-parsed and fallback paths
  - Removed leftover `System.out.println` debug statements from
    `NoaaAviationWeatherClientParserIntegrationTest`
  - Similar duplication identified in `NoaaTafParser`'s `tryParseTEMPO()`/
    `tryParseBECMG()`/`tryParsePROB()` methods was deliberately left
    unaddressed, deferred to the dedicated TAF work (see #55) rather than
    risking unrelated changes to forecast change-group parsing logic on
    this branch

**Testing:**
- Added direct unit tests for the relocated `parseIssueDateTime()` in
  `NoaaAviationWeatherParserTest` (header with/without time component, no
  header present, real-world KATL/CYYZ headers)
- Added real-world regression tests in `NoaaMetarParserTest` for SPJC, KATL,
  and CYYZ confirming correct year/month/day derivation, plus a no-header
  fallback test confirming backward compatibility
- Added tests in `NoaaAviationWeatherClientTest` confirming
  `extractMetarLine()` preserves the header, behaves unchanged with no
  header present, and falls back correctly when the station line isn't found
- Full reactor build (`wethb.sh` + `wetht.sh`) passing across all modules,
  including the `weather-ingestion` module's Mockito/WireMock-based suites

**Notes:**
- Issue #63 is marked **Pending UAT** rather than Done — verified via unit
  tests and code review, not yet confirmed against the full worldwide UAT
  station set.

## Version 1.19.3-SNAPSHOT - September 8, 2026

### UAT Round 1 Remediation - Directional Weather and PP Precipitation Group (#60, #61)

**Added:**
- **Present-weather phenomenon restated in remarks with compass direction(s)**
  (weather-common, weather-processing) (#60)
  - Caribbean-region METARs (TNCM) restate a vicinity present-weather code
    (e.g. `VCSH`) in remarks with one or more trailing compass directions
    (`VCSH E SE`)
  - Reuses the existing `PRESENT_WEATHER_PATTERN`/`PresentWeather.parse()`
    rather than duplicating weather-code grammar.
  - New `DirectionalWeather` record (`weather.model.components.remark`)
    pairs a `PresentWeather` with an optional `List<String>` of directions;
    a bare weather code with no trailing directions is still captured
    (directions stays `null`) rather than falling through to `freeText`
  - Added `DIRECTION_LIST_PATTERN` to `RegExprConst.java`
  - Added `handleDirectionalWeatherSequential()` /
    `processDirectionalWeatherMatch()` in `NoaaMetarParser`, deliberately
    ordered **last** in the `handleRemarks()` chain since
    `PRESENT_WEATHER_PATTERN` is broad/greedy and risks claiming tokens
    meant for more specific handlers
  - Fixed two real collisions surfaced by existing regression tests during
    development:
    - Bare `TS` (and `CB`/`TCU`/`ACC`/`CBMAM`/`VIRGA`) is ambiguous with
      `TS_CLD_LOC_PATTERN`'s thunderstorm-location remarks (e.g. `TS SE`);
      excluded these codes from directional-weather matching when they
      appear with no other present-weather qualifiers, deferring to the
      established thunderstorm-location handler
    - `PRESENT_WEATHER_PATTERN`'s mandatory trailing whitespace (same
      last-token-in-string bug pattern as #56/#57) meant a bare trailing
      code (`RMK VCSH`, nothing after it) wouldn't match at all; worked
      around locally in the remarks handler via a synthetic trailing-space
      pad, without modifying the shared main-body pattern

- **"PP" precipitation-amount group** (weather-common, weather-processing) (#61)
  - South American METARs (SPJC) report precipitation via a `PP` + 3-digit
    group (`PP000`), distinct from the existing US-style single-`P` hourly
    group
  - Format/unit/scale and time period could not be confirmed via available
    research; rather than guess and risk a silently-wrong conversion
    (`PrecipitationAmount`'s `periodHours` is a validated, non-nullable
    `int` restricted to `{1, 3, 6, 24}` — no honest way to represent an
    unknown period), the raw 3-digit value is captured as-is on a new
    `ppGroupValue` (`Integer`) field, named after the literal token rather
    than the region or an assumed unit, pending further research
  - Added `PP_GROUP_PATTERN` to `RegExprConst.java` and
    `handlePpGroupSequential()` in `NoaaMetarParser`, positioned between
    the existing hourly and multi-hour precipitation handlers

**Fixed:**
- **`DIRECTION_LIST_PATTERN` catastrophic-backtracking risk** (weather-processing)
  (java:S5998) — the repeating compass-direction group used an ordinary
  (backtracking) quantifier over an alternation with shared prefixes
  (`N`/`NE`/`NW`, `S`/`SE`/`SW`); changed to a possessive quantifier,
  consistent with the existing fix in `PRESENT_WEATHER_PATTERN`

**Testing:**
- Added `DirectionalWeatherTest.java` covering constructor validation,
  `hasDirections()`, `getSummary()`, and equality
- Added real-world regression tests in `NoaaMetarParserTest` for TNCM
  (with and without trailing directions) and SPJC (`PP000`, a non-zero
  value, and alongside a standard `P####` group to confirm no collision)
- Added builder-level tests in `NoaaMetarRemarksTest` for `directionalWeather`
  and `ppGroupValue`
- Full reactor build (`wethb.sh` + `wetht.sh`) passing across all modules

**Notes:**
- Issues #60 and #61 are marked **Pending UAT** rather than Done — verified
  via unit tests and code review, not yet confirmed against the full
  worldwide UAT station set.
- Issue #63 (observation year not parsed from NOAA's source header line)
  was investigated but deferred to its own branch: the fix requires
  relocating TAF's existing `parseIssueDateTime()` mechanism to the shared
  `NoaaAviationWeatherParser` base class so METAR and TAF consume the
  identical header-line format consistently, rather than METAR growing a
  separate, possibly-divergent implementation.

## Version 1.19.2-SNAPSHOT - September 6, 2026

### UAT Round 1 Remediation - Present Weather, Secondary Altimeter, and Wind at Location (#54, #56, #62)

**Fixed:**
- **Missing-data slash placeholders misclassified as present weather** (weather-processing) (#54)
  - `PRESENT_WEATHER_PATTERN`'s precipitation/other groups legitimately accept a
    bare `/` to support partial-unknown weather codes, but this also allowed a
    token consisting *entirely* of slashes (`//////`, `/////`) — the ICAO
    convention for "this whole field is unavailable" — to be parsed as if it
    were a real weather phenomenon
  - Added a guard in the shared `handlePresentWeather()` (in
    `NoaaAviationWeatherParser`, used by both METAR and TAF) to recognize and
    skip pure-slash tokens rather than constructing a bogus `PresentWeather`
    entry from the placeholder text
  - Verified against the real-world MKJP UAT record

**Changed:**
- **Relocated altimeter/pressure parsing to the shared aviation-weather base
  class** (weather-processing)
  - `handleAltimeter()`, `parsePressure()`, and their supporting helpers were
    previously METAR-only, in `NoaaMetarParser`; moved to
    `NoaaAviationWeatherParser` so `NoaaTafParser` can inherit the same logic
    (TAF-side wiring deferred to a later change)
  - `GROUP_PRESSURE_CHANGE` restored to `private static final` after the move
    temporarily widened it to a mutable field (SonarCloud java:S116)
  - Added direct unit tests for the relocated logic in
    `NoaaAviationWeatherParserTest` (A/Q/QNH/INS formats, value-based
    heuristic, missing data, OCR `O`→`0` normalization), since prior coverage
    only existed indirectly through METAR integration tests

**Added:**
- **Secondary altimeter setting repeated inside remarks** (weather-common,
  weather-processing) (#56)
  - Philippines/Taiwan-region METARs (RPLL, RCTP) repeat the altimeter inside
    `RMK` in US-style inches-of-mercury format (`A####`) as a redundant
    confirmation of the main body's ICAO hPa reading
  - Fixed `ALTIMETER_PATTERN`'s trailing mandatory whitespace (same
    last-token-in-string bug pattern as `DENSITY_ALTITUDE_PATTERN` in #57);
    replaced with a non-consuming lookahead
  - Added `secondaryAltimeter` (`Pressure`) field to `NoaaMetarRemarks`,
    reusing the now-shared `parsePressure()` rather than duplicating
    conversion logic
  - Added `handleSecondaryAltimeterSequential()` in `NoaaMetarParser`

- **Wind at a specific location (altitude or runway) reported in remarks**
  (weather-common, weather-processing) (#62)
  - Norwegian/Arctic-region METARs (ENSB, ENSD, ENSG, ENSH, ENSR) report wind
    at a specific altitude (`WIND ####FT ddd(dd)KT`) or a specific runway
    (`WIND RWY ## ddd(dd)KT`), distinct from surface wind, with multiple
    entries sometimes chained in the same remarks string
  - New `WindAtLocation` record (`weather.model.components.remark`) wraps the
    existing `Wind` value object with an altitude/runway qualifier, avoiding
    duplication of direction/speed/gust/VRB handling
  - Added `WIND_AT_LOCATION_PATTERN` to `RegExprConst.java`, matching both
    qualifier forms and supporting `VRB` direction
  - Added `List<WindAtLocation> windsAtLocation` to `NoaaMetarRemarks`
  - Added loop-based `handleWindAtLocationSequential()` /
    `processWindAtLocationMatch()` in `NoaaMetarParser`, mirroring the
    established chained-match pattern from `handleCloudTypeSequential`

**Testing:**
- Added `WindAtLocationTest.java` covering constructor validation, factory
  methods, `getSummary()`, and equality
- Added real-world regression tests in `NoaaMetarParserTest` for all five
  Norwegian UAT stations, including chained runway+altitude and `VRB`
  direction cases
- Added builder-level tests in `NoaaMetarRemarksTest` for `secondaryAltimeter`
  and `windsAtLocation` to close module-level coverage gaps (same class of
  gap identified and fixed for `densityAltitudeFeet` under #57)

**Notes:**
- Issues #54, #56, and #62 are marked **Pending UAT** rather than Done —
  verified via unit tests and code review, not yet confirmed against the full
  worldwide UAT station set.

## Version 1.19.1-SNAPSHOT - September 3, 2026

### UAT Round 1 Remediation - Cloud Type Parsing and Density Altitude (#53, #57)

**Fixed:**
- **Downstream parse corruption after unrecognized cloud type codes** (weather-common, weather-processing) (#53)
  - `CloudType`'s `VALID_CLOUD_TYPES` was missing `ACC` (Altocumulus
    Castellanus) and `ACSL` (Altocumulus Standing Lenticular Cloud), even
    though `CLOUD_OKTA_PATTERN` already matched them at the regex level
  - The mismatch caused `CloudType`'s constructor to throw
    `IllegalArgumentException` during cloud type extraction, which
    `processCloudTypeMatch()` caught and logged rather than surfaced.
    Silently dropping the cloud type from the result while still advancing
    past it in the text, corrupting parsing of everything remaining in the
    remarks string (including well-tested existing features like Sea Level
    Pressure)
  - Added `ACC` and `ACSL` to `VALID_CLOUD_TYPES` and
    `getCloudTypeDescription()` in `CloudType.java`
  - Broadened `CLOUD_OKTA_PATTERN`'s Okta lookahead
    (`(?=\s|$)` → `(?=\s|$|[A-Z])`) to correctly capture oktas digits in
    chained, no-space-separated cloud type sequences (e.g. `AC1AC1CI1`)
  - Reordered the cloud type alternation so `ACC`/`ACSL` are checked before
    the shorter `AC` prefix.

**Added:**
- **`DENSITY ALT ####FT` remark parsing** (weather-common, weather-processing) (#57)
  - `DENSITY_ALTITUDE_PATTERN` existed in `RegExprConst.java` but was
    entirely unused and contained a latent bug: a trailing mandatory `\s+`
    that would never match when the remark was the last token in the remarks
    string (the common case in real-world Canadian METARs)
  - Fixed the pattern to use a non-consuming lookahead
    (`(?=\s|$)`) instead of mandatory trailing whitespace
  - Added `densityAltitudeFeet` field to `NoaaMetarRemarks` (record,
    builder, `isEmpty()`, `toString()`)
  - Added `handleDensityAltitudeSequential()` handler in `NoaaMetarParser`,
    wired into the `handleRemarks()` multi-pass chain

**Testing:**
- Added parameterized real-world regression tests (CYYZ, CYVR, CYUL) for
  both chained cloud type parsing and density altitude extraction,
  reflecting the exact station data found during the UAT sweep
- Full reactor build (`wethb.sh` + `wetht.sh`) passing across all modules

**Notes:**
- Issues #53 and #57 are marked **Pending UAT** rather than Done — these
  fixes are verified via unit tests and code review, but not yet confirmed
  against the full worldwide UAT station corpus. Both issues will be closed
  after a UAT re-run confirms the fixes hold across all previously affected
  and unaffected stations.

## Version 1.19.0-SNAPSHOT - September 2, 2026

### Worldwide METAR UAT Sweep and Tooling

**Added:**
- **`wethuat_metar_ingest.sh`** - UAT ingestion sweep script (repository root)
  - Ingests METAR data for a curated, diverse set of worldwide stations
    (spanning unit systems, hemispheres, climates, and reporting conventions),
    then validates each station's resulting Bronze layer output
  - Tracks ingestion and validation results separately, logging a
    complete summary at the end
  - Includes an initial check confirming `python3`/`boto3` availability
    before starting, to fail fast with a clear diagnostic rather than
    discovering a missing dependency after every station

- **`glue-jobs/tools/analyze_bronze_station.py`** - Bronze layer validation tool
  - Standalone local CLI tool (not deployed to AWS Glue) verifying a single
    station/date's raw-data and speed-layer S3 output for structural
    correctness: file presence, valid JSON, **duplicate JSON keys** (a direct
    regression check against the historical Jackson serialization bug fixed
    earlier), required fields, `dataType`/`stationId` match, and raw/JSON
    content consistency
  - Flags unparsed content (`unparsedMainBody`, `remarks.freeText`) as a
    WARNING rather than a failure, since unrecognized real-world content is
    exactly the signal this UAT process exists to surface
  - Reuses `glue-jobs/requirements.txt` (boto3) rather than introducing a
    separate dependency surface

**UAT Findings:**
- First full sweep (79 stations): 66 PASS, 13 WARN, 0 FAIL
- Findings triaged into 11 GitHub issues (#53-#63), tracked via a new
  `METAR UAT Remediation` Kanban project board and `UAT Round 1` milestone,
  covering:
  - A structural bug where remarks parsing silently corrupts downstream
    content after an unmatched token, affecting even well-tested existing
    features (Sea Level Pressure, precise temperature) on both US and
    Canadian stations (#53)
  - Missing-data placeholders (`//////`) incorrectly parsed as present
    weather phenomena rather than recognized as absent data (#54)
  - METAR trend forecast groups (TEMPO/BECMG/FM/PROB) not yet parsed in
    the main body, beyond the existing NOSIG support (#55)
  - Eight country/region-specific unsupported remark formats: secondary
    altimeter repetition (Philippines/Taiwan), Canadian chained cloud-type
    qualifiers and density altitude, Mexican supplementary groups, Jamaican
    ceilometer remarks, Caribbean directional vicinity-weather remarks,
    South American precipitation groups, and Norwegian/Arctic
    wind-at-altitude remarks (#56, #57, #58-#62)
  - Observation year currently derived from system clock rather than
    parsed from NOAA's source data header line, a latent year-boundary
    risk (#63)

**Fixed:**
- `glue-jobs/README.md`: corrected the documented Silver layer output path,
  which still referenced the pre-fix double-partitioned structure
  (`silver/observations/noaa/{year}/{month}/{day}/`) rather than the actual
  Hive-style partitioned path; corrected the example Glue job creation
  command's `--role` from a generic placeholder to the actual IAM role name;
  removed leftover scratch text; documented the new `tools/` subdirectory

## Version 1.18.0-SNAPSHOT - August 29, 2026

### Build Tooling and Documentation Cleanup

**Added:**
- **`wethp.sh`** - Package script matching the style of `wethb.sh`/`wetht.sh`;
  runs `mvn clean package -DskipTests` to produce jars. Only needed when
  jars are actually required, not part of the normal build/test loop.
- **`wethv.sh`** - Version bump script automating the 10-step manual
  process used throughout the 1.17.x release cycle (`mvn versions:set`/
  `versions:commit` scoped to `noakweather-platform` and its submodules,
  root `pom.xml` update, and a hard safety check that
  `noakweather-legacy/pom.xml` is never modified). Dry-run tested against
  BSD/macOS sed specifically; required fixing two GNU-only sed extensions
  (`0,/pattern/` address range, empty-regex `s//replacement/` reuse) and
  adding post-substitution verification via `awk`, since `sed` exits 0
  even on a silent no-op match failure.

**Fixed:**
- **`docs/ATHENA_SETUP.md`** documented an earlier, superseded draft of
  the Bronze-to-Silver Glue script rather than the actual working
  implementation
  - Replaced the embedded Glue job code block wholesale with the real,
    tested `bronze_to_silver_metar.py`
  - Fixed `runwayId` → `runway` field name references
  - Fixed the Silver table's `storage.location.template` to use
    Hive-style `key=value` path segments
  - Fixed S3 script upload/`ScriptLocation`/`TempDir` paths to match
    the actual `noakweather-glue-scripts` bucket
  - Fixed the Glue job name throughout (`bronze-to-silver-metar`, not
    `noakweather-bronze-to-silver-metar`)
  - Fixed the `--target_date` argument name to `--source_date`
    throughout
  - Fixed `data_source` filter casing (`'NOAA'` → `'noaa'`) in example
    queries to match what the pipeline actually writes
  - `docs/GLUE-DEPLOYMENT-GUIDE.md` was checked against the same
    issues and found already correct; no changes needed

**Changed:**
- **`README.md`** refreshed after drifting significantly out of date
  (still referenced `v1.13.0-SNAPSHOT` and "Phase 4 Complete" with no
  mention of the Glue/Athena work)
  - Added `glue-jobs` as a documented project component, with
    Medallion Architecture (Bronze/Silver/Gold) alongside the existing
    Lambda Architecture description
  - Added AWS Glue, Athena, and PySpark to the technology stack
  - Added a Development Scripts table covering all four `weth*.sh`
    scripts
  - Added missing links to `ATHENA_SETUP.md` and
    `GLUE-DEPLOYMENT-GUIDE.md`
  - Corrected "Building the Project" instructions, which showed
    separate per-module build steps no longer reflecting actual usage
  - Replaced hardcoded version/test-count/coverage numbers with a
    pointer to `CHANGELOG.md` and the existing live SonarCloud badges
  - Added a Recent Milestones entry for the Bronze-to-Silver ETL and
    SonarCloud cleanup work
  - Updated Phase 5 status from "(Next)" to "(In Progress)" with
    sub-bullets reflecting what's actually complete

**Testing:**
- `wethb.sh`, `wetht.sh`, and `wethp.sh` all verified passing (exit 0)
  after these changes

## Version 1.17.2-SNAPSHOT - August 28, 2026

### Additional SonarCloud Fixes - Modern Java Idioms

**Fixed:**
- **Anonymous classes on functional interfaces** (weather-common) (java:S9357)
  - `WeatherValidatorTest` used anonymous inner class implementations of
    the single-method `WeatherValidator<T>` functional interface in two
    places; converted both to lambda expressions
  - Flagged by a SonarCloud rule not previously present in the rule set
    when this test file was last modified; retroactively surfaced once
    a full analysis ran again after the `SONAR_TOKEN` fix earlier in
    this cleanup effort

- **`Arrays.asList()` with a single argument** (weather-common)
  - `WeatherValidatorTest` used `Arrays.asList("...")` with a single
    string literal argument in 5 places to construct validation error
    lists
  - Replaced with `List.of("...")`, the more idiomatic Java 9+
    construct for small immutable lists; `Arrays.asList()` returns a
    fixed-size but still partially-mutable (via `set()`) list, whereas
    `List.of()` is fully immutable and disallows `null` elements,
    better matching the intended use as a fixed validation-error list

**Testing:**
- Full test suite passing (0 failures, 0 errors) after all 7 changes,
  confirming no downstream code depended on the mutable/nullable
  semantics of the original `Arrays.asList()` calls or anonymous class
  instances

## Version 1.17.1-SNAPSHOT - August 28, 2026

### SonarCloud Maintainability and Reliability Fixes

**Fixed:**
- **Implicit time zone in timestamp generation** (weather-ingestion)
  - `S3UploadService` and `SpeedLayerProcessor` used `LocalDateTime.now()`
    without specifying a zone, implicitly relying on the JVM's default
    system time zone (SonarCloud java:S8688)
  - Both now explicitly use `LocalDateTime.now(ZoneOffset.UTC)`, consistent
    with the platform's UTC-based timestamp convention

- **Duplicated null/empty validation logic** (weather-ingestion)
  - `S3UploadService` had a 9-line null/empty check pattern duplicated
    across multiple methods for `source`, `rawData`, and `stationId`
  - Extracted into a shared `requireNonEmpty(String value, String paramName)`
    helper, applied consistently across all three parameters at both
    `uploadRawData()` and `uploadRawDataWithPartitioning()`

- **Non-linear regex backtracking risk** (weather-processing)
  - `RegExprConst.PRESENT_WEATHER_PATTERN` chained multiple optional,
    alternation-based repeating groups, a pattern shape that can exhibit
    catastrophic backtracking on malformed input (SonarCloud java:S8786)
  - Rewrote repeating groups with possessive quantifiers and non-capturing
    groups to eliminate backtracking ambiguity while preserving identical
    matching behavior for valid input
  - `NoaaMetarParser`'s simple `\s+RMK\s+` split pattern was flagged by
    the same rule but assessed as a false positive (no alternation, no
    nested quantifiers); suppressed with `@SuppressWarnings("java:S8786")`

- **Dangling Javadoc comment** (weather-processing)
  - Removed an orphaned Javadoc block in `WeatherParserTest` that was not
    properly attached to the class declaration (SonarCloud java:S8491)

**Testing:**
- Full test suite passing (0 failures, 0 errors) after fixes, including
  regression coverage for the validation logic extraction (8 previously
  passing `S3UploadServiceTest` cases initially broke when the duplicate
  extraction only covered `source` and omitted `rawData`/`stationId`
  validation; corrected before commit)

## Version 1.17.0-SNAPSHOT - August 27, 2026

### AWS Glue Bronze-to-Silver ETL Pipeline - METAR Observations

**Added:**
- **Bronze-to-Silver Glue ETL job for METAR observations** (glue-jobs)
  - Verified working end-to-end: Bronze JSON → Silver Parquet → Athena queryable
  - Silver layer Athena table with partition projection (data_source, year, month, day)
  - AWS Glue deployment infrastructure and IAM setup

**Changed:**
- Updated S3UploadService to use `bronze/` prefix (medallion architecture)
  - `raw-data/` → `bronze/raw-data/`
  - `speed-layer/` → `bronze/speed-layer/`

**Fixed:**
- **Bronze layer JSON duplicate fields** (weather-common)
  - Bronze layer JSON output contained duplicate fields (`dataType`, `wind`,
    `visibility`, `temperature`, `pressure`, `skyConditions`, `presentWeather`,
    `automated`) causing AWS Glue Spark `AnalysisException: Found duplicate
      column(s) in the data schema` and blocking Bronze-to-Silver ETL processing
  - Root cause: `NoaaWeatherData`, `NoaaMetarData`, and `NoaaTafData` exposed
    convenience getters delegating to `WeatherConditions`, which Jackson
    serialized both as nested `conditions.*` fields and as flattened
    top-level properties via default bean introspection
  - `getDataType()` overrides also duplicated the `dataType` property
    already injected by `@JsonTypeInfo`'s polymorphic type discriminator
  - Added `@JsonIgnore` to all convenience getters (`getWind()`,
    `getVisibility()`, `getPresentWeather()`, `getSkyConditions()`,
    `getTemperature()`, `getPressure()`, `getCeilingFeet()`) and
    `getDataType()` overrides in `NoaaWeatherData`, `NoaaMetarData`, and
    `NoaaTafData`
  - Added `@JsonIgnore` to `isAutomated()` in `NoaaMetarData` (derived
    boolean duplicating `automatedStation` information)
  - `WeatherConditions` (via `getConditions()`) remains the single source
    of truth for serialized weather condition data

- **Bronze-to-Silver Glue ETL transformation bugs** (glue-jobs)
  - Explicit read schema replacing Spark's JSON schema inference, fixing
    `AnalysisException: need struct type but got string` for empty
    `presentWeather`/`skyConditions`/`runwayVisualRange` arrays (common in
    real METARs with clear skies or no significant weather)
  - Removed redundant `col()` wrapping around pre-defined `Column` objects
    that caused `TypeError: Column is not iterable`
  - Fixed `runwayVisualRange` field name mismatch (`runway`, not `runwayId`)
  - Fixed missing `observation_summary` column (`Column 'summary' does not exist`)
  - Fixed visibility unit conversion bug causing clear, good-visibility
    observations to be misclassified as `LIFR` (raw statute-mile values
    were compared directly against meter-based thresholds)
  - Simplified output path to resolve Athena partition projection mismatch;
    corrected `storage.location.template` TBLPROPERTIES to use Hive-style
    `key=value` path segments matching the actual S3 partition layout

## Version 1.16.0-SNAPSHOT - February 08, 2026

### Weather Model & Processing - Unparsed Main Body Token Capture

**Added:**
- **Unparsed Main Body Token Capture** - Production data preservation for unknown METAR tokens
    - `unparsedMainBody` field in NoaaWeatherData for storing unrecognized main body tokens
    - Getter/setter methods: `getUnparsedMainBody()`, `setUnparsedMainBody(String)`
    - Automatic token storage after main body parsing in NoaaMetarParser
    - Comprehensive test coverage with 7 new test cases in NoaaWeatherDataTest

**Changed:**
- **NoaaWeatherData** (weather-common)
    - Added `unparsedMainBody` String field for token preservation
    - Updated `equals()` and `hashCode()` to include unparsedMainBody field
    - Maintains null-safe handling (unparsedMainBody can be null or empty)

- **NoaaMetarParser** (weather-processing)
    - Enhanced `parse()` method to store unparsed tokens after `parseMainBody()`
    - Token storage occurs immediately after main body parsing (before remarks)
    - Preserves unparsed content for debugging and future parser enhancements
    - No override of parent class `logUnparsedTokens()` method (clean separation of concerns)

**Testing:**
- **NoaaWeatherDataTest** - 7 new comprehensive test cases
    - Basic getter/setter functionality
    - Null handling (field can be null)
    - Empty string handling (field can be empty but not null)
    - Whitespace preservation in tokens
    - Multiple token storage (space-separated)
    - Equals comparison with same unparsed content
    - Inequality when unparsed content differs
    - HashCode consistency for equal objects
    - 100% coverage achieved for new methods

**Technical Details:**
- **Token Storage Strategy:**
    - Storage occurs after `parseMainBody()` completes
    - Mirrors remarks pattern: remarks stores freeText after `parseRemarks()`
    - Logical flow: each parsing step handles its own unparsed content
    - Safer: main body unparsed stored even if remarks parsing fails

- **Architecture Benefits:**
    - Production data preservation: Unknown tokens not lost
    - Debugging support: Identifies parser gaps in production
    - Future enhancement: Stored tokens can inform parser improvements
    - Zero data loss: Raw text AND parsed structure both preserved

**Notes:**
- Phase 3 implementation complete and tested
- No changes to parent class methods (clean inheritance)
- Storage pattern consistent with existing remarks handling
- Ready for production deployment with full test coverage
- Enables data-driven parser improvement (analyze unparsed tokens in production)

## Version 1.15.0-SNAPSHOT - February 07, 2026

### Weather Ingestion Module - METAR/TAF Parser Integration & Remark Field Enhancement

**Added:**
- **Parser Integration (Phase 1)** - Complete integration of weather-processing parsers
    - weather-processing module dependency added to weather-ingestion
    - NoaaMetarParser and NoaaTafParser integrated into NoaaAviationWeatherClient
    - Parsing enabled by default for all METAR and TAF ingestion
    - Fallback mechanism preserves raw data when parsing fails

- **Remark Field Enhancement (Phase 2)** - Top-level field population
    - `copyRemarksToTopLevel()` method extracts parsed remark data to top-level fields
    - All fields now directly accessible without navigating remarks object

**Fixed:**
- **Parser Validation Bug** (NoaaMetarParser)
    - Updated `canParse()` method to accept NOAA's standard ICAO station format
    - Added pattern: `^[A-Z]{4}\\s+\\d{6}Z\\s+.*` for station-first format (KCLT 062252Z...)
    - Previously only accepted: "METAR KCLT..." or "2026/02/06 18:05 METAR..."
    - Now accepts: "KCLT 062252Z 33005KT..." (NOAA's raw station data format)
    - Fixed all 3 failing integration tests

- **Type Conversion in Remark Extraction**
    - Correctly extracts values from complex remark types to simple types:
    - Enables direct JSON serialization without nested object navigation

**Enhanced:**
- **NoaaAviationWeatherClient** (weather-ingestion)
    - Integrated parser instances (NoaaMetarParser, NoaaTafParser)
    - Enhanced `fetchMetar()` and `fetchTaf()` with parsing logic
    - Fallback handling creates correct typed data (NoaaMetarData/NoaaTafData)
    - Sets rawData, source, processingLayer on all data objects
    - Populates metadata with parsing status and version
    - Comprehensive logging for parse success/failure scenarios

**Testing:**
- **Integration Tests** (weather-ingestion)
    - NoaaAviationWeatherClientParserIntegrationTest: 9 tests (all passing)
    - Tests with real NOAA data from live TG FTP endpoints
    - Validates METAR parsing: KCLT, KJFK, KLAX, KORD, KATL, KSEA, KBOS
    - Validates TAF parsing: KCLT
    - Tests parser version tracking, wind parsing, fallback handling, raw data preservation
    - Tests remark field population (automatedStation, seaLevelPressure, peakWind)

- **Overall Test Coverage** (weather-ingestion)
    - Total: 198 tests passing (0 failures, 0 errors)
    - 9 integration tests with real NOAA data
    - 100% success rate with production METAR/TAF data

**S3 Data Examples:**
- **METAR Parsing Output** (KORD 070251Z example):
```json
    {
      "automatedStation": "AO2",
      "seaLevelPressure": 1022.1,
      "peakWind": {
        "directionDegrees": 360,
        "speedKnots": 29,
        "hour": 1,
        "minute": 54
      },
      "threeHourPressureTendency": 3.8,
      "conditions": {
        "wind": { "directionDegrees": 350, "speedValue": 11, "unit": "KT" },
        "visibility": { "distanceValue": 10.0, "unit": "SM" },
        "temperature": { "celsius": -4.0, "dewpointCelsius": -13.0 },
        "pressure": { "value": 30.16, "unit": "INCHES_HG" }
      }
    }
```

**Technical Details:**
- **Parser Integration Strategy**:
    - Parsers instantiated once per client (not per request)
    - ParseResult wrapper provides type-safe success/failure handling
    - Fallback creates correct subclass instances (NoaaMetarData vs NoaaTafData)
    - All required fields populated regardless of parse outcome

- **Remark Field Extraction Pattern**:
    - Called after `parseRemarks()` in NoaaMetarParser.parse()
    - Extracts from NoaaMetarRemarks (complex types) → NoaaMetarData (simple types)
    - Null-safe extraction with null checks before copying
    - Maintains backward compatibility (remarks object still available)

- **Validation Pattern Updates**:
    - `canParse()` now checks three patterns:
        1. Date-prefixed: `2026/02/06 18:05 METAR...`
        2. Type-prefixed: `METAR KCLT 062252Z...`
        3. **Station-first**: `KCLT 062252Z...` (NEW - fixes NOAA format)

**Build & Quality:**
- All 198 tests passing (0 failures, 0 errors, 0 skipped)
- Build time: ~3.5 seconds for weather-ingestion
- Maven build: clean 'install' successful
- Production-ready with comprehensive test coverage

**Notes:**
- S3 now receives fully parsed, queryable aviation weather data
- Rich metadata enables advanced querying and analytics

## Version 1.14.0-SNAPSHOT - February 03, 2026

### Weather Ingestion Module - Dual Storage Implementation for NOAA Data

**Added:**
- **Dual Storage System** - Simultaneous storage of raw text and JSON formats
    - Raw text files stored in `raw-data/{source}/{type}/{year}/{month}/{day}/` structure
    - JSON files stored in `speed-layer/{source}/{type}/{year}/{month}/{day}/` structure
    - Consistent date partitioning across both storage types
    - File naming: `{station}_{timestamp}.{ext}` where timestamp is `yyyyMMdd_HHmm`

- **S3UploadService Enhancements** (weather-ingestion)
    - `uploadWeatherDataDual()` - Recommended method for NOAA data ingestion with dual storage
    - `uploadRawDataWithPartitioning()` - Enhanced raw data upload with date partitioning
    - `DualStorageResult` record - Immutable result containing both S3 keys (raw text + JSON)
        - Compact constructor with validation
        - Ensures both keys are non-null and non-empty
        - Accessor methods: `rawTextKey()`, `jsonKey()`
    - Enhanced metadata tagging for both raw text and JSON uploads
    - Comprehensive parameter validation in all upload methods

- **Enhanced Metadata Tracking** (weather-ingestion)
    - `s3_raw_key` - S3 key for raw text file location
    - `s3_json_key` - S3 key for JSON file location
    - `s3_key` - Legacy field maintained for backward compatibility (points to JSON)
    - `storage_format` - Set to "dual" to indicate both formats stored
    - `processor_version` - Updated to "2.1"

- **Documentation** (weather-ingestion)
    - `S3_BUCKET_SETUP.md` - Comprehensive S3 bucket configuration guide
        - AWS CLI and Console setup instructions
        - Lifecycle policies for cost optimization
        - Bucket structure and partitioning examples
        - Security best practices
        - Troubleshooting guide
    - `SINGLE_STATION_INTEGRATION_TEST.md` - Step-by-step integration testing procedures
        - Pre-flight checklist
        - Test execution instructions
        - Validation commands
        - Success criteria
        - Troubleshooting scenarios

**Changed:**
- **S3UploadService** (weather-ingestion)
    - `uploadWeatherDataDual()` now the recommended method for NOAA data ingestion
    - Enhanced partitioning structure matches between raw-data and speed-layer paths
    - Improved metadata tagging with source, station-id, data-type, and ingestion-time
    - Added comprehensive validation in `uploadRawDataWithPartitioning()` for all parameters
    - Updated S3 content types: `text/plain` for raw text, `application/json` for JSON

- **SpeedLayerProcessor** (weather-ingestion)
    - Updated to use dual storage by default via `uploadWeatherDataDual()`
    - Processor version incremented from "2.0" to "2.1"
    - Enhanced metadata enrichment with `storage_format` field
    - Both S3 keys now stored in processed WeatherData metadata
    - Updated statistics output to indicate dual storage enabled
    - Improved logging with both raw and JSON file paths

- **S3 Bucket Structure** (weather-ingestion)
    - Standardized date partitioning: `{year}/{month}/{day}/` for both storage types
    - File naming convention: `{station}_{timestamp}.{ext}`
    - Timestamp format: `yyyyMMdd_HHmm` (UTC timezone)
    - Consistent metadata across both raw and JSON uploads
    - Example raw path: `raw-data/noaa/metar/2026/02/03/KCLT_20260203_1430.txt`
    - Example JSON path: `speed-layer/noaa/metar/2026/02/03/KCLT_20260203_1430.json`

**Technical Details:**
- **Dual Storage Benefits:**
    - Raw text enables long-term archival and reprocessing
    - JSON enables fast querying and analysis
    - Both formats stored simultaneously in single transaction
    - Date partitioning optimizes query performance and cost

- **File Format Specifications:**
    - Raw text files: `.txt` extension with `text/plain` content type
    - JSON files: `.json` extension with `application/json` content type
    - Both include comprehensive S3 metadata for tracking and filtering

- **Time Handling:**
    - All timestamps in UTC for consistency
    - Date partitioning uses ingestion time (not observation time)
    - Supports month/year boundary transitions correctly

- **Backward Compatibility:**
    - Existing single-storage deployments continue to work
    - Legacy `s3_key` metadata field maintained (points to JSON)
    - New deployments should use `uploadWeatherDataDual()` method
    - Graceful handling of missing dual storage fields

**Migration Notes:**
- New deployments should use `uploadWeatherDataDual()` for NOAA data
- Existing code using `uploadWeatherData()` (JSON-only) continues to work
- Legacy `s3_key` field maintained for backward compatibility
- Update lifecycle policies to handle both `raw-data/` and `speed-layer/` prefixes
- Recommended lifecycle:
    - Speed layer JSON: Delete after 30 days (recent data only)
    - Raw data text: Archive to Glacier after 90 days (long-term storage)

**Build & Quality:**
- All existing tests passing (0 failures, 0 errors)
- No breaking changes to public APIs
- Requires Java 16+ for record types (`DualStorageResult`)
- AWS SDK S3 client configuration unchanged

**Notes:**
- Dual storage implementation complete and production-ready
- Comprehensive documentation enables smooth deployment
- Integration test guide validates end-to-end functionality
- Ready for production deployment with monitoring and lifecycle policies

## Version 1.13.0-SNAPSHOT - January 28, 2026

### Weather Storage Module - Phase 4 GSI Implementation & DynamoDB Integration Testing

**Added:**
- **DynamoDB Time-Bucket GSI Implementation** (Phase 4 - Production Ready)
    - `time-bucket-index` GSI for 50x performance improvement on time-range queries
    - Hourly time buckets (PK: "YYYY-MM-DD-HH", SK: observation_time)
    - Backward-compatible table scan fallback when GSI doesn't exist
    - Zero-downtime deployment support (deploy code first, then add GSI)
    - Multi-level exception handling prevents ResourceNotFoundException wrapping
    - Graceful degradation with performance warning logs

- **DynamoDB Deployment Tools** (weather-storage)
    - `AddGSIsToAwsTable` - Production GSI deployment tool
    - Automated GSI creation with status monitoring
    - Waits for ACTIVE status with LockSupport
    - Supports both on-demand and provisioned billing
    - Verification checks before and after deployment
    - Detailed logging and progress reporting

- **DynamoDB Integration Test Infrastructure** (weather-storage)
    - `BaseDynamoDbIntegrationTest` - Base class for all DynamoDB integration tests
    - `DynamoDbTestHelper` - Test utility methods for table/GSI management
    - `MetarTestDataBuilder` and `TafTestDataBuilder` - Fluent test data builders
    - `DynamoDbRepositoryTableScanFallbackTest` - 13 tests for scan fallback path
    - LocalStack integration for local DynamoDB testing
    - Proper cleanup with table deletion after each test

- **Test Helper Methods** (DynamoDbTestHelper)
    - `createTableWithGSI()` - Creates table with time-bucket-index GSI
    - `createTableWithoutGSI()` - Creates table without GSI (for fallback testing)
    - `deleteTableIfExists()` - Safe table deletion with waiter
    - `verifyTimeBucketGSIExists()` - GSI existence validation
    - `verifyTableHasNoGSI()` - No-GSI validation
    - Uses AWS SDK waiters and LockSupport

- **Documentation** (New files in /docs directory)
    - `AWS_IAM_User_Setup_DynamoDB.md` - Complete AWS IAM setup guide
        - IAM user creation with step-by-step instructions
        - DynamoDB permission policies
        - Access key generation and secure storage
        - AWS credentials file configuration
        - Security best practices and troubleshooting
    - `Logging_Configuration_Setup.md` - Centralized logging configuration
        - Log4j2 master configuration setup
        - Maven resources plugin configuration
        - Environment variable setup (NOAKWEATHER_LOG_DIR)
        - Multi-module log consolidation
        - Log rotation and retention policies
    - `Phase_4_GSI_Deployment_Guide.md` - Zero-downtime GSI deployment
        - Pre-deployment checklist
        - Step-by-step deployment instructions
        - Rollback procedures
        - Performance comparison (before/after GSI)
    - Builder warnings resolution documentation
    - Test coverage improvement documentation

**Changed:**
- **DynamoDB Configuration** (Phase 4 Alignment)
    - `DynamoDbTableConfig.java` - Updated to single GSI (time-bucket-index)
        - Removed Phase 3 GSIs (TimeIndex, StationIndex)
        - Fixed AWS SDK v2 builder warnings (hybrid approach)
        - Zero warnings with explicit builders + consumer builders
        - Updated GSI request methods for time-bucket-index
        - Private constructor added
        - Deprecated methods removed
    - `DynamoDbTableConfigTest.java` - 13 tests updated for Phase 4
        - Updated to test time-bucket-index GSI only
        - Removed tests for old Phase 3 GSIs
        - Added tests for private constructor
        - 100% coverage maintained

- **DynamoDB Repository Enhancements** (weather-storage)
    - `DynamoDbRepository.java` - Enhanced with GSI queries and graceful fallback
        - `findByTimeRange()` - Now uses time-bucket-index GSI (50x faster)
        - `findBySourceAndTimeRange()` - GSI with source filtering
        - `findByTimeRangeUsingGSI()` - New GSI-based query method
        - `findByTimeRangeUsingScan()` - Table scan fallback method
        - Multi-level exception handling (no ResourceNotFoundException wrapping)
        - Graceful degradation with warning logs
        - Time bucket generation for query optimization
        - Pagination support for large result sets

- **Test Infrastructure Improvements** (weather-storage)
    - `DynamoDbTestHelper.java` - Production-quality test utilities
        - Removed all 'Thread.sleep' calls (replaced with SDK waiters)
        - Uses LockSupport.parkNanos for waits (better than 'Thread.sleep')
        - Proper table/GSI status checking with waiters
        - Clean exception handling and logging
        - Private constructor added
    - `BaseDynamoDbIntegrationTest.java` - Enhanced base test class
        - Now requires one-line change: createTableWithGSIs() → createTableWithGSI()
        - Improved LocalStack container management
        - Better cleanup in @AfterEach
        - Proper logging throughout lifecycle

- **DynamoDB Mapper Enhancements** (weather-storage)
    - `DynamoDbMapper.java` - Fixed Jackson polymorphic deserialization
        - Added @JsonTypeInfo to WeatherData for type discrimination
        - Added @JsonSubTypes for NoaaMetarData and NoaaTafData
        - Added @JsonTypeName annotations to concrete classes
        - Fixed "dataType" discriminator handling
        - Enhanced error messages with context
        - Proper null handling for optional fields

**Fixed:**
- **AWS SDK v2 Builder Warnings** (DynamoDbTableConfig)
    - Hybrid approach eliminates all warnings
    - Explicit builders for keySchema (avoids varargs warning)
    - Consumer builders for nested objects (avoids inspection warning)
    - Zero warnings in DynamoDbTableConfig.java
    - Clean compilation with no inspections

- **Code Quality Issues** (weather-storage)
    - Deprecated methods removed from DynamoDbTableConfig
    - Unused variables eliminated (pollCount in AddGSIsToAwsTable)
    - Private constructors added to utility classes
    - All SonarQube quality rules satisfied

- **Test Infrastructure Issues** (weather-storage)
    - Fixed import errors (weather.model vs weather.storage.model)
    - Corrected package structure in test classes
    - Enhanced test data builders with explicit source setting
    - Fixed test failures in fallback tests (source field handling)

**Performance:**
- **Query Performance Improvements** (50x faster with GSI)
    - `findByTimeRange()`: O(n) table scan → O(m) GSI query
        - Table scan: ~200ms for 10,000 items
        - GSI query: ~4ms for same result (50x faster)
    - `findBySourceAndTimeRange()`: Same 50x improvement with source filtering
    - Hourly time buckets minimize number of GSI queries
    - Reduced consumed capacity units (0.5 RCU vs 10+ RCU)
    - Optimal query performance for time-based searches

**Testing:**
- **Test Count**: 208 → 221 tests (+13 new fallback tests)
- **Coverage Improvement**: DynamoDbRepository 77% → ~90%+

- **Test Infrastructure**:
    - BaseDynamoDbIntegrationTest: Base class for all integration tests
    - DynamoDbTestHelper: 8 utility methods for table/GSI management
    - LocalStack: Containerized DynamoDB for testing
    - All tests pass with 0 failures, 0 errors

- **Test Coverage by Class**:
    - DynamoDbRepository: 77% → ~90% (scan fallback now covered)
    - DynamoDbTableConfig: 100% coverage
    - DynamoDbTestHelper: 100% coverage
    - DynamoDbMapper: 95% coverage
    - AddGSIsToAwsTable: 85% coverage

**Build & Quality:**
- All 221 tests passing (0 failures, 0 errors, 0 skipped)
- Build time: ~21 seconds for weather-storage module
- Maven build: clean 'install' successful
- Zero SonarQube warnings in updated code
- JaCoCo coverage reports generated

**Technical Details:**
- **GSI Schema**:
    - Index name: `time-bucket-index`
    - Partition key: `time_bucket` (String, format: "YYYY-MM-DD-HH")
    - Sort key: `observation_time` (Number, epoch seconds)
    - Projection: ALL
    - Billing: On-demand (matches table)
    - Query pattern: Query by time bucket, filter by time range

- **Fallback Behavior**:
    - Catches ResourceNotFoundException when GSI missing
    - Falls back to table scan with FilterExpression
    - Logs warning: "GSI not found, falling back to table scan"
    - Returns identical results (just slower)
    - Enables zero-downtime deployment
    - No code changes needed when GSI is added

- **Time Bucket Strategy**:
    - Hourly buckets for optimal query performance
    - Format: "2026-01-28-22" (YYYY-MM-DD-HH)
    - Handles month/year boundaries correctly
    - Minimizes number of GSI queries needed
    - Typical queries span 1-24 buckets
    - ~50x faster than full table scans

- **Deployment Strategy**:
    1. Deploy code with GSI support + fallback
    2. Code runs using table scan (slower but works)
    3. Add GSI to production table
    4. Wait for GSI to become ACTIVE (~5 minutes)
    5. Queries automatically switch to GSI (faster)
    6. Zero downtime throughout deployment

**Migration Notes:**
- GSI deployment is backward compatible (code works without GSI)
- Deploy code update first, then add GSI to production
- Use `AddGSIsToAwsTable` tool for production GSI creation
- Table scan fallback ensures no downtime during migration
- Phase 3 GSIs (TimeIndex, StationIndex) removed - no longer needed
- Existing tests need one-line change: createTableWithGSIs() → createTableWithGSI()

**Documentation Updates:**
- AWS setup guide with IAM user creation
- Logging configuration for multi-module projects
- Phase 4 deployment guide with zero-downtime steps
- Test infrastructure documentation
- GSI performance benchmarks

**Notes:**
- Phase 4 GSI implementation complete and production-ready
- Backward-compatible fallback ensures deployment safety
- Comprehensive test coverage validates all scenarios (GSI + fallback)
- Documentation updated for production deployment
- Ready for production GSI migration with zero downtime

## Version 1.12.0-SNAPSHOT - January 21, 2026

### Weather Storage Module - Complete Implementation & Unit Testing

**Added:**
- **DynamoDB Repository Implementation** (weather-storage)
    - `DynamoDbRepository` - Complete CRUD operations for real-time data storage
    - `DynamoDbMapper` - Bidirectional conversion between domain models and DynamoDB AttributeValue format
    - `DynamoDbConfig` - AWS SDK configuration with region and endpoint support
    - Single item operations: `save()`, `findByStationAndTime()`, `delete()`
    - Batch operations: `saveBatch()`, `findByStationsAndTime()` with automatic chunking (25-item limit)
    - Query operations: `findByStationAndTimeRange()`, `findLatestByStation()`, `findBySource()`
    - Time-based queries: `findRecordsLast24Hours()`, `findRecordsLast7Days()`
    - Scan operations: `findAll()` with pagination support
    - Statistics and monitoring: `getStats()`, `isHealthy()`

- **Jackson Polymorphic Serialization Support** (weather-common)
    - `@JsonTypeInfo` annotation on `WeatherData` base class for type discrimination
    - `@JsonSubTypes` registration for all WeatherData subclasses
    - `@JsonTypeName` annotations on concrete classes (NoaaWeatherData, NoaaMetarData, NoaaTafData)
    - Enables proper deserialization of polymorphic weather data from DynamoDB
    - Type discriminator field "dataType" for identifying concrete types during deserialization

- **Repository Pattern Implementation** (weather-storage)
    - `UniversalWeatherRepository` interface - Source-agnostic repository contract
    - `RepositoryStats` record - Immutable statistics model for monitoring
    - `SnowflakeRepository` stub - Placeholder for batch layer implementation
    - `AbstractStubRepository` - Base class for stub implementations

- **Batch Processing Layer** (weather-storage)
    - `BatchLayerProcessor` - Orchestrates bulk data operations
    - `BatchProcessingResult` - Immutable result with success/failure tracking
    - `BatchProcessingStats` - Aggregated statistics for batch operations
    - Builder patterns for flexible result construction

- **Exception Handling** (weather-storage)
    - `WeatherDataMappingException` - JSON serialization/deserialization errors
    - `WeatherDataPersistenceException` - Repository operation failures
    - Comprehensive error context preservation

**Fixed:**
- **WeatherConditions Jackson Deserialization** (weather-common)
    - Added `@JsonIgnoreProperties(ignoreUnknown = true)` annotation to handle unknown fields
    - Added `@JsonIgnore` annotation to `getSummary()` method to prevent serialization
    - Resolved `UnrecognizedPropertyException` for "summary" field in DynamoDbMapperTest
    - Improved resilience to API changes and data format variations

- **DynamoDbMapper Null Handling**
    - Changed `fromAttributeMap()` to return `null` for empty/null maps instead of throwing exceptions
    - Enables proper `Optional.empty()` returns from repository methods
    - Graceful handling of "not found" scenarios without exceptions

**Changed:**
- **JaCoCo Coverage Configuration** (weather-storage)
    - Excluded `**/weather/storage/examples/**` package from coverage metrics
    - Removed `QuickDynamoDbTest` utility code from coverage reports
    - Improved accuracy of coverage metrics (86% → 96% instruction coverage)
    - Total measured lines reduced from 1,995 to 1,793 (excluded 202 example lines)

- **WeatherData Type Hierarchy** (weather-common)
    - Added `@JsonTypeName("METAR")` to NoaaMetarData
    - Added `@JsonTypeName("TAF")` to NoaaTafData
    - Added `@JsonTypeName("TEST")` to TestWeatherData
    - Updated `@JsonSubTypes` on WeatherData to register all concrete subclasses
    - Consistent type discrimination across entire hierarchy

**Testing:**
- **Weather Storage Unit Tests** - Comprehensive coverage achieved
    - Overall Coverage: 96% instruction coverage, 90% branch coverage
    - Total: 177 tests passing (0 failures, 0 errors)

- **Coverage by Package:**
    - weather.storage.repository.dynamodb: 95% instruction, 90% branch
    - weather.storage.service: 96% instruction, 90% branch
    - weather.storage.repository: 100% coverage
    - weather.storage.config: 100% coverage
    - weather.storage.exception: 100% coverage
    - weather.storage.repository.snowflake: 100% coverage

**Technical Details:**
- **DynamoDB Schema Design:**
    - Table name: `noakweather-data`
    - Partition key: `station_id` (String)
    - Sort key: `observation_time` (Number - epoch seconds)
    - Attributes: Keys as native types, complex objects as JSON
    - Strategy: Query-optimized keys with flexible JSON payloads

- **Jackson Configuration:**
    - JavaTimeModule registered for Instant/LocalDateTime support
    - `FAIL_ON_UNKNOWN_PROPERTIES` disabled for API resilience
    - Polymorphic type handling with discriminator field

- **AWS SDK v2 Integration:**
    - DynamoDbClient with configurable region/endpoint
    - Batch operations with automatic 25-item chunking
    - Exponential backoff for throttling scenarios
    - Proper exception handling and logging

- **Domain Model Alignment:**
    - Uses `Instant` for timestamps (not `LocalDateTime`)
    - Works with polymorphic `WeatherData` base class
    - Supports `NoaaWeatherData`, `NoaaMetarData`, `NoaaTafData` subclasses
    - Type-safe deserialization with Jackson annotations

**Build & Quality:**
- All 177 tests passing across weather-storage module
- Build time: ~4.9 seconds

**Documentation:**
- AWS IAM DynamoDB user setup documentation
- DynamoDB table schema and design patterns documented

**Notes:**
- Weather-storage module foundation complete with excellent test coverage
- DynamoDB repository fully functional with mocked integration tests
- Jackson polymorphic serialization properly configured
- Unit testing phase complete (96% coverage)

## Version 1.11.0-SNAPSHOT - January 15, 2026

### Weather Common Package Structure Refactoring & Code Quality Improvements

**Changed:**
- **Package Structure Reorganization** (weather-common)
    - Moved `WeatherParseException` from `weather.service` to `weather.exception` package
    - Improved package organization and discoverability
    - Consistent exception placement with `ErrorType` and `WeatherServiceException`

- **Code Quality Improvements** (weather-common)
    - **Visibility.java**:
        - Replaced `default` branches in conversion methods with `IllegalStateException` for unknown units
        - Collapsed redundant `if` block in `isIFR()` method
        - Improved conversion methods: `toMeters()`, `toStatuteMiles()`, `toKilometers()`
    - **NoaaTafData.java**:
        - Removed redundant field initialization for `forecastPeriods` (handled by constructors)
        - Added `@Serial` annotation to `serialVersionUID`
    - **IndexedLinkedHashMap.java**:
        - Added `@Serial` annotations to serialization-related members
        - Replaced iteration loop with `addAll()` in `readObject()` method (more efficient)
        - Enhanced Javadoc with comprehensive `@param` descriptions for class and methods
    - **Exception Handling**:
        - Updated imports across affected classes after package reorganization

- **Test Improvements** (weather-common)
    - **VisibilityTest.java**:
        - Added tests for unknown unit handling (coverage for defensive code)
        - Improved test clarity and conciseness
    - **NoaaTafDataTest.java**:
        - Added `testSetIssueTime()` to improve coverage (0% → 100%)
        - Added null handling and overwrite scenarios

**Technical Improvements:**
- **Java 17+ Best Practices**:
    - Improved serialization documentation and tool support
- **Code Efficiency**:
    - Bulk collection operations over iteration loops
    - Eliminated redundant object creation
- **Documentation**:
    - Comprehensive Javadoc additions for `IndexedLinkedHashMap`
    - Better exception documentation with `@throws` tags

**Fixed:**
- Package structure inconsistency (exception in wrong package)

**Testing:**
- All tests passing in weather-common module
- Maintained high test coverage (97%+ instruction coverage)
- No breaking changes to public APIs

**Notes:**
- Refactoring focused on code quality and maintainability
- All changes are internal improvements with no API changes
- Prepares codebase for upcoming weather-storage integration
- **SonarCloud Coverage Note**: New code coverage shows 25% due to 3 unreachable
  defensive default branches in Visibility.java conversion methods. These branches
  cannot be tested as the constructor validates all units. Overall project coverage
  remains at 91%. This metric will reset with the next release.

## Version 1.10.0-SNAPSHOT - January 13, 2026

### NOAA Aviation Weather Ingestion System - Complete Implementation

**Added:**
- **NOAA Aviation Weather Ingestion System**
    - Abstract base classes (`AbstractNoaaIngestionOrchestrator`, `AbstractNoaaIngestionApp`) to eliminate code duplication
    - `NoaaConfiguration` for TG FTP endpoint management and URL building
    - `NoaaAviationWeatherClient` for fetching METAR and TAF data from NOAA TG FTP service
    - `MetarIngestionApp` and `TafIngestionApp` command-line applications
    - Three execution modes: batch (one-time), scheduled (periodic), and interactive (command-line interface)
    - Scheduled periodic ingestion with configurable intervals using `ScheduledExecutorService`
    - Comprehensive test suite with 139 tests (100% pass rate)
    - Station code validation (3-4 alphabetic characters)
    - Retry logic with exponential backoff for NOAA API calls
    - Batch processing support for multiple stations

**Changed:**
- **Refactored `SpeedLayerProcessor`** to be source-agnostic
    - Now works with any `WeatherData` source, not just NOAA
    - Generic processing pipeline for future data sources
- Improved async testing patterns using Mockito's `timeout()` instead of `Thread.sleep()`

**Fixed:**
- Non-deterministic parallel processing test in `SpeedLayerProcessorTest`
- 404 handling in NOAA client (returns null instead of throwing exception)

**Technical Improvements:**
- **Design Patterns**: Template Method, Strategy, Builder, Dependency Injection

**Testing:**
- Added 9 comprehensive test suites for NOAA components
- Total of 139 passing tests (0 failures, 0 errors)
- Coverage improvements:
    - `schedulePeriodicIngestion`: 0% → ~90%
    - Overall orchestrator: 78% instruction coverage

**Documentation:**
- Added comprehensive Javadoc for all public APIs
- Inline comments explaining complex logic
- Test documentation with clear arrange/act/assert structure

## Version 1.9.0-SNAPSHOT - January 10, 2026

### TAF Parser Implementation & Architecture Refactoring

**Added:**
- **TAF Parser Components** (Complete Terminal Aerodrome Forecast parsing)
    - `NoaaTafParser` - Full TAF report parser with change group support
    - Header parsing: station ID, issue time, validity period, modifiers (AMD/COR)
    - Base forecast: Initial conditions for validity period
    - Change groups: FM (From), TEMPO (Temporary), BECMG (Becoming), PROB (Probability)
    - Temperature forecasts: TX/TN with time specifications
    - Multi-pass parsing for order-independent processing
    - Pattern Infrastructure

- **Wind Enhancements** (weather-common)
    - Distinguishes between VRB (unpredictable) and variability range (180V240)
    - Comprehensive test suite for variable direction detection

**Enhanced:**
- **Architecture Refactoring** (weather-common)
    - **NoaaWeatherData hierarchy refactored**:
        - Moved `WeatherConditions` from subclasses → `NoaaWeatherData` (single source of truth)
        - Fixed architectural flaw: `getSkyConditions()` now delegates to `conditions.skyConditions()`
        - Eliminated duplicate storage of sky conditions and present weather
        - `NoaaMetarData` and `NoaaTafData` now extend consistent parent
    - **equals/hashCode improvements**:
        - Now use business fields only (exclude auto-generated IDs and timestamps)
        - Proper `super.equals()` calls in subclasses
        - Consistent with domain-driven design principles
    - **Stream API modernization**:
        - Updated to Java 16+ `.toList()` (replaces `.collect(Collectors.toList())`)
        - Cleaner, more concise code
    - **Temperature component**:
        - Fixed `dewpointCelsius()` accessor (was incorrectly named `dewPointCelsius()`)
    - **Wind factory methods**:
        - Improved naming consistency across factory methods
        - Added proper support for calm and variable wind

- **Pattern Registry Refactoring** (weather-processing)
    - **Renamed classes** for clarity:
        - `MetarPatternRegistry` → `NoaaAviationWeatherPatternRegistry`
        - `MetarPatternHandler` → `NoaaAviationWeatherPatternHandler`
    - Rationale: Both METAR and TAF are aviation weather reports sharing common patterns
    - Registered weather element patterns (wind, visibility, sky conditions)
    - TAF change group patterns handled separately (not in registry)

- **NoaaAviationWeatherParser Base Class** (weather-processing)
    - **handleWind()** refactored for reduced cognitive complexity:
        - Extracted parsing methods: `parseWindDirection()`, `parseWindSpeed()`, `parseWindGust()`, `parseWindUnit()`
        - Extracted creation method: `createWind()` with clear decision logic
        - Extracted logging method: `logWindData()`
        - Improved from ~15 complexity → ~3-4 per method
    - **Calm wind detection**: `00000KT` correctly creates `Wind.calm()`
    - **Variable wind support**: `VRB05KT` correctly creates `Wind.variable(speed, unit)`
    - **Null safety**: Uses `"VRB".equals(directionStr)` pattern (prevents NPE)

- **NoaaTafParser** (weather-processing)
    - **Validity period parsing**:
        - Fixed month/year wrap-around logic (removed `&& hour == 24` restriction)
        - Now correctly handles periods crossing month boundaries (Dec 31 → Jan 1)
        - Supports 24:00 notation as next day 00:00
    - **Forecast period parsing**:
        - Multi-pass loop structure for change groups
        - Proper handling of PROB periods (fixed validity period consumption issue)
        - Each change group creates separate `ForecastPeriod` object
    - **Temperature forecast parsing**:
        - Fixed pattern to use `\\s*` instead of `\\s+` (handles end-of-string)
        - Correctly parses both TX and TN in sequence

- **RegExprConst Pattern Updates** (weather-processing)
    - Split monolithic pattern into focused patterns:
        - `STATION_DAY_TIME_VALTMPER_PATTERN` split into `STATION_AND_ISSUE_TIME_PATTERN` + `VALIDITY_PERIOD_PATTERN`
        - Improved single responsibility and reusability

**Testing:**
- **weather-common**: 1,792 tests (maintained from v1.7.0)
    - NoaaWeatherData refactored tests: 100% coverage
    - NoaaMetarData refactored tests: 100% coverage
    - NoaaTafData refactored tests: 100% coverage
    - Wind variable direction tests: 6 new tests (100% coverage)
    - CAVOK visibility tests: 3 new tests (100% coverage)
    - Overall coverage: **97% instruction, 91% branch**

- **weather-processing**: 1,097 tests (+484 new TAF tests)
    - NoaaTafParser: 70+ comprehensive tests
        - Header parsing (station, issue time, validity, modifiers)
        - Base forecast parsing (wind, visibility, sky conditions)
        - Change group parsing (FM, TEMPO, BECMG, PROB)
        - Temperature forecast parsing (TX/TN)
        - Month/year wrap-around scenarios
        - Real-world TAF examples
    - NoaaMetarParser: All existing tests passing + 3 fixes
    - Pattern registry tests: Updated for renamed classes
    - Overall coverage: **87% instruction, 77% branch**
    - Missing coverage is defensive code (null checks, exception handlers)

**TAF Components Now Supported:**
1. **Header**:
    - Report type (TAF)
    - Modifiers (AMD, COR)
    - Station ID
    - Issue time (with date/time prefix support)
    - Validity period (with month/year wrap-around)

2. **Base Forecast**:
    - Wind (including calm and variable)
    - Visibility
    - Present weather
    - Sky conditions
    - All inherited from NoaaAviationWeatherParser

3. **Change Groups**:
    - FM (From) - Permanent change at exact time
    - TEMPO - Temporary fluctuations
    - BECMG - Gradual change
    - PROB30/PROB40 - Probabilistic conditions

4. **Temperature Forecasts**:
    - TX (Maximum temperature)
    - TN (Minimum temperature)
    - With date/time specifications

**Technical Details:**
- Parametric polymorphism: `NoaaAviationWeatherParser<T extends NoaaWeatherData>`
- Generics ensure type safety between parser and data model
- Multi-pass parsing ensures order-independent processing
- Comprehensive validation with meaningful error messages
- Real-world TAF examples validated in tests
- Defensive coding with extensive null checks

**Architecture Benefits:**
- **DRY Principle**: Weather parsing logic shared between METAR and TAF
- **Single Source of Truth**: WeatherConditions stored once in parent class
- **Type Safety**: Generics prevent type errors at compile time
- **Extensibility**: Easy to add new NOAA report types (SPECI, PIREP, etc.)
- **Maintainability**: Clear separation of concerns, consistent patterns

**Migration Notes:**
- NoaaWeatherData hierarchy changed (WeatherConditions moved to parent)
- Pattern registry classes renamed (Metar → NoaaAviationWeather)
- Wind class has new `hasVariableDirection()` method
- Temperature accessor renamed (`dewPointCelsius()` → `dewpointCelsius()`)
- Tests updated to use `hasVariableDirection()` instead of checking nulls

**Notes:**
- TAF parser implementation complete and production-ready
- Architecture refactoring improves code quality and maintainability
- Both METAR and TAF parsers achieve >85% test coverage
- Ready for integration with weather-ingestion pipeline

## Version 1.8.0-SNAPSHOT - December 29, 2025

### Enhanced METAR Remarks Parser - Phase 2 Complete

**Added:**
- **METAR Remarks Parser Components** (9 additional remark types implemented)
    - Weather Events Begin/End Times (RAB, SNE, FZRAB, etc. with timestamps)
    - Thunderstorm/Cloud Locations (TS, CB, TCU with direction and movement)
    - Pressure Tendency (3-hour tendency with WMO codes)
    - 6-Hour Max/Min Temperature (1sTTT, 2sTTT formats)
    - 24-Hour Max/Min Temperature (4sTTTsTTT format)
    - Variable Ceiling (CIG minVmax)
    - Ceiling at Second Site (CIG height with location)
    - Obscuration Layers (FEW FG, SCT FU, etc.)
    - Cloud Type in Oktas (SC1, AC2, CI with intensity/movement)
    - Automated Maintenance Indicators (RVRNO, PWINO, PNO, FZRANO, TSNO, VISNO, CHINO, $)

- **METAR Main Body Component**
    - NOSIG (No Significant Change) indicator parsing

- **Value Object Components** (weather-common)
    - `WeatherEvent` record - Weather phenomenon begin/end times
        - Weather code with optional intensity
        - Begin time (hour/minute, optional hour)
        - End time (hour/minute, optional hour)
        - Query methods (`hasBeginTime()`, `hasEndTime()`, `getDuration()`)
        - Human-readable summaries and descriptions
        - Support for chained events (RAB15E30SNB30)

    - `ThunderstormLocation` record - Thunderstorm and cloud locations
        - Cloud type (TS, CB, TCU, ACC, CBMAM, VIRGA)
        - Location qualifier (OHD, VC, DSNT, DSIPTD, TOP, TR)
        - Direction (N, NE, E, SE, S, SW, W, NW)
        - Direction range (N-NE, SW-W, etc.)
        - Movement direction
        - Query methods (`isOverhead()`, `isDistant()`, `isMoving()`)
        - Comprehensive descriptions

    - `PressureTendency` record - 3-hour pressure change data
        - WMO Code 0200 tendency codes (0-8)
        - Pressure change in hPa (tenths precision)
        - Tendency descriptions (Increasing, Decreasing, Steady, etc.)
        - Query methods (`isIncreasing()`, `isDecreasing()`, `isSteady()`)
        - Factory method `fromMetar()` with validation

    - `VariableCeiling` record - Ceiling height variations
        - Minimum and maximum heights in feet
        - Spread calculation
        - Factory method `fromHundreds()` for METAR format
        - Validation (min ≤ max, positive values)

    - `CeilingSecondSite` record - Ceiling at alternate location
        - Height in feet
        - Optional location (RWY designator)
        - Factory method `fromHundreds()` for METAR format
        - Query methods (`hasLocation()`)

    - `ObscurationLayer` record - Atmospheric obscuration
        - Coverage (FEW, SCT, BKN, OVC)
        - Phenomenon (FG, FU, HZ, DU, SA, VA, PY)
        - Height in feet
        - Factory method `fromHundreds()` for METAR format
        - Validation and descriptions

    - `CloudType` record - Cloud type observations in oktas
        - Cloud type code (CI, CC, CS, AC, AS, NS, SC, ST, CU, CB)
        - Optional oktas (0-8)
        - Optional intensity (FEW, BKN, LYR, etc.)
        - Optional location (OHD, DSNT, VC)
        - Optional movement direction
        - Query methods (`hasOktas()`, `hasIntensity()`, `isMoving()`)
        - Comprehensive validation

    - `AutomatedMaintenanceIndicator` record - Station maintenance status
        - 7 indicator types (RVRNO, PWINO, PNO, FZRANO, TSNO, VISNO, CHINO)
        - Maintenance check indicator ($)
        - Optional location qualifier (runway or direction)
        - Static factories for each type
        - Query methods for each indicator type
        - Location handling (runway designators, cardinal directions)

**Enhanced:**
- **NoaaMetarRemarks Model** (weather-common)
    - Added 14 new fields to record:
        - `List<WeatherEvent> weatherEvents`
        - `List<ThunderstormLocation> thunderstormLocations`
        - `PressureTendency pressureTendency`
        - `Temperature sixHourMaxTemperature`
        - `Temperature sixHourMinTemperature`
        - `Temperature twentyFourHourMaxTemperature`
        - `Temperature twentyFourHourMinTemperature`
        - `VariableCeiling variableCeiling`
        - `CeilingSecondSite ceilingSecondSite`
        - `List<ObscurationLayer> obscurationLayers`
        - `List<CloudType> cloudTypes`
        - `Boolean maintenanceRequired`
        - `List<AutomatedMaintenanceIndicator> automatedMaintenanceIndicators`
        - `String freeText` (unparsed remarks)
    - Total parameters: 28 (up from 14)
    - Builder pattern with collection adders (`addWeatherEvent()`, etc.)
    - Custom `maintenanceRequired()` getter (returns `false` for `null`)
    - Enhanced `isEmpty()` checks all 28 fields
    - Maintained 99% test coverage (2,526 tests)

- **NoaaMetarData Model** (weather-common)
    - Added `noSignificantChange` boolean field for NOSIG indicator
    - Included in `equals()` and `hashCode()`
    - Getter: `isNoSignificantChange()`

- **NoaaMetarParser** (weather-processing)
    - Added 9 sequential handler methods:
        - `handleWeatherEventsSequential()` - Parses weather begin/end times
        - `handleThunderstormLocationSequential()` - Parses cloud locations
        - `handlePressureTendencySequential()` - Parses 3-hour pressure tendency
        - `handle6HourMaxMinTemperatureSequential()` - Parses 1/2 groups
        - `handle24HourMaxMinTemperatureSequential()` - Parses 4 group
        - `handleVariableCeilingSequential()` - Parses CIG minVmax
        - `handleCeilingSecondSiteSequential()` - Parses CIG with location
        - `handleObscurationSequential()` - Parses obscuration layers
        - `handleCloudTypeSequential()` - Parses cloud types in oktas
        - `handleAutomatedMaintenanceSequential()` - Parses maintenance indicators
    - Added main body handler:
        - `handleNoSigChange()` - Parses NOSIG indicator
    - Helper methods:
        - `parseWeatherEventFromExistingPattern()` - Weather event extraction
        - `parseThunderstormLocationFromMatcher()` - Cloud location extraction
        - `parsePressureTendencyFromMatcher()` - Pressure tendency extraction
        - `parse6HourTemperatureFromMatcher()` - 6-hour temp extraction
        - `parse24HourMaxTemperatureFromMatcher()` - 24-hour max temp
        - `parse24HourMinTemperatureFromMatcher()` - 24-hour min temp
        - `extractCloudTypeFromMatcher()` - Cloud type extraction
        - `processAutomatedMaintenance()` - Maintenance indicator processing
        - `parseTimeDigits()` - Time parsing (2 or 4 digits)
        - `buildWeatherCodeFromExistingGroups()` - Weather code construction
    - Updated `handleRemarks()` multi-pass loop with all new handlers
    - Updated `handlePattern()` switch with `"noSigChange"` case

- **RegExprConst** (weather-processing)
    - Updated `AUTOMATED_MAINTENANCE_PATTERN`:
        - Now matches all 7 types plus $ indicator
        - Supports runway designators (RWY06, RY11)
        - Supports cardinal directions (N, SE, NW)
        - Optional location handling
        - Word boundary handling for $ indicator

**Testing:**
- **weather-common**: 2,526 tests (+734 new tests from Phase 1)
    - WeatherEvent: 75 tests (100% instruction coverage)
    - ThunderstormLocation: 15 tests (100% coverage)
    - PressureTendency: 89 tests (100% coverage)
    - VariableCeiling: 14 tests (100% coverage)
    - CeilingSecondSite: 15 tests (100% coverage)
    - ObscurationLayer: 18 tests (100% coverage)
    - CloudType: 136 tests (100% coverage)
    - AutomatedMaintenanceIndicator: 34 tests (99% instruction, 96% branch)
    - NoaaMetarRemarks: Enhanced tests for all new fields (99% coverage)
    - All value objects achieve 99-100% coverage

- **weather-processing**: 929 tests (+316 new tests from Phase 1)
    - Weather Events parsing: 9 tests with chained events
    - Thunderstorm/Cloud locations: 8 tests with movement
    - Pressure Tendency: 5 tests (all WMO codes)
    - 6-Hour Max/Min Temperature: 6 tests
    - 24-Hour Max/Min Temperature: 4 tests
    - Variable Ceiling: 3 tests
    - Ceiling Second Site: 4 tests
    - Obscuration Layers: 7 tests (repeating pattern)
    - Cloud Types: 12 tests (oktas, intensity, movement)
    - Automated Maintenance: 14 tests (all types, locations, $)
    - NOSIG: 4 tests (main body parsing)
    - Integration tests covering complex real-world METARs
    - Parser coverage: 82% instruction, 73% branch

**METAR Components Now Supported:**

*Main Body:*
1. Station ID & observation time
2. Report type & modifiers
3. Wind (direction, speed, gusts, variability)
4. Visibility (statute miles, meters, special conditions)
5. Runway Visual Range with CLRD flag
6. Present Weather (intensity, descriptor, precipitation, obscuration)
7. Sky Conditions (FEW/SCT/BKN/OVC/VV with heights and cloud types)
8. Temperature/Dewpoint
9. Altimeter (multiple formats: A/Q/QNH/INS)
10. **NOSIG (No Significant Change)** (NEW)

*Remarks Section (21 types):*
1. Automated Station Type (AO1/AO2)
2. Sea Level Pressure (SLP)
3. Hourly Temperature/Dewpoint (T-group)
4. Peak Wind (PK WND)
5. Wind Shift (WSHFT/FROPA)
6. Variable Visibility (VIS minVmax)
7. Tower Visibility (TWR VIS)
8. Surface Visibility (SFC VIS)
9. Hourly Precipitation (Prrrr)
10. 6-Hour Precipitation (6RRRR)
11. 24-Hour Precipitation (7RRRR)
12. Hail Size (GR size)
13. **Weather Events Begin/End (RAB, SNE, etc.)** (NEW)
14. **Thunderstorm/Cloud Locations (TS, CB, TCU)** (NEW)
15. **3-Hour Pressure Tendency (5TCCC)** (NEW)
16. **6-Hour Max/Min Temperature (1/2sTTT)** (NEW)
17. **24-Hour Max/Min Temperature (4sTTTsTTT)** (NEW)
18. **Variable Ceiling (CIG minVmax)** (NEW)
19. **Ceiling Second Site (CIG height \[LOC\])** (NEW)
20. **Obscuration Layers (FEW FG, etc.)** (NEW)
21. **Cloud Types in Oktas (SC1, CI, etc.)** (NEW)
22. **Automated Maintenance Indicators (RVRNO, $, etc.)** (NEW)
23. **Free Text (unparsed remarks)** (NEW)

**Technical Details:**
- Multi-pass parsing ensures order-independent remark processing
- Comprehensive validation in all value objects
- Reused existing patterns from `RegExprConst` where possible
- Complex regex patterns for weather events and cloud locations
- Real-world METAR examples validated in tests
- Defensive coding with extensive null checks and exception handling

**Notes:**
- **Phase 2 of remarks parsing complete** (21 total remark types)
- **Main body parsing complete** with NOSIG support
- Strong architectural foundation
- All implementations follow consistent patterns established in Phase 1

## Version 1.7.0-SNAPSHOT - December 18, 2025

### Enhanced METAR Remarks Parser - Phase 1 Complete

**Added:**
- **METAR Remarks Parser Components** (4 major remark types implemented)
    - Variable Visibility (`VIS min V max` with optional direction/location)
    - Tower/Surface Visibility (`TWR VIS` / `SFC VIS`)
    - Precipitation Amount (Hourly `P`, 6-hour `6`, 24-hour `7`)
    - Hail Size (`GR` followed by size in inches)

- **Value Object Components** (weather-common)
    - `VariableVisibility` record - Variable visibility range representation
        - Minimum and maximum visibility values
        - Optional direction (N, NE, E, SE, S, SW, W, NW)
        - Optional location qualifier (RWY, TWR, VC)
        - Query methods (`hasDirection()`, `hasLocation()`, `getSpread()`)
        - Human-readable descriptions and summaries
        - Comprehensive validation (min ≤ max, valid ranges)

    - `PrecipitationAmount` record - Precipitation accumulation data
        - Support for 1-hour, 3-hour, 6-hour, and 24-hour periods
        - Inches measurement with metric conversion
        - Trace precipitation handling (`////` format)
        - Severity classification (measurable vs trace)
        - Period identification methods (`isHourly()`, `isSixHour()`, etc.)
        - Human-readable descriptions

    - `HailSize` record - Hail stone size measurements
        - Size in inches with cm/mm conversions
        - NWS-standard size categories (pea, marble, quarter, golf ball, etc.)
        - Severe weather thresholds (≥1.0" severe, ≥2.0" significantly severe)
        - Validation (positive values, reasonable upper limit of 10")
        - Category-based descriptions and summaries

**Enhanced:**
- **NoaaMetarRemarks Model** (weather-common)
    - Added 7 new fields to record:
        - `VariableVisibility variableVisibility`
        - `Visibility towerVisibility`
        - `Visibility surfaceVisibility`
        - `PrecipitationAmount hourlyPrecipitation`
        - `PrecipitationAmount sixHourPrecipitation`
        - `PrecipitationAmount twentyFourHourPrecipitation`
        - `HailSize hailSize`
    - Total parameters: 14 (up from 7)
    - Builder pattern updated with new field methods
    - `isEmpty()` checks all 14 fields
    - `toString()` includes all new fields with summaries
    - Maintained 100% test coverage

- **NoaaMetarParser** (weather-processing)
    - Added 6 sequential handler methods:
        - `handleVariableVisibilitySequential()` - Parses VIS min V max patterns
        - `handleTowerSurfaceVisibilitySequential()` - Parses TWR/SFC VIS
        - `handleHourlyPrecipitationSequential()` - Parses P group
        - `handleMultiHourPrecipitationSequential()` - Parses 6/7 groups
        - `handleHailSizeSequential()` - Parses GR group
        - Reuses `parseVisibilityDistance()` helper (fractions, mixed, whole numbers)
    - Updated `handleRemarks()` multi-pass loop with new handlers
    - Updated `handlePattern()` switch with new cases

- **MetarPatternRegistry** (weather-processing)
    - Registered 4 new remark patterns:
        - `VPV_SV_VSL_PATTERN` → "variableVis"
        - `TWR_SFC_VIS_PATTERN` → "towerSurfaceVis"
        - `PRECIP_1HR_PATTERN` → "precip1Hour"
        - `PRECIP_3HR_24HR_PATTERN` → "precip3Hr24Hr"
        - `HAIL_SIZE_PATTERN` → "hailSize"

- **RegExprConst** (weather-processing)
    - Added new regex pattern:
        - `HAIL_SIZE_PATTERN` - Matches GR followed by size (fractions, mixed, whole)

**Testing:**
- **weather-common**: 1,792 tests (+167 new tests)
    - VariableVisibility: 45 tests (99% instruction, 90% branch coverage)
    - PrecipitationAmount: 52 tests (100% coverage)
    - HailSize: 72 tests (100% coverage)
    - NoaaMetarRemarks: +36 tests for new fields (100% coverage maintained)
    - All value objects achieve 99-100% coverage

- **weather-processing**: 613 tests (+95 new tests)
    - Variable Visibility parsing: 16 tests (36 executions)
    - Tower/Surface Visibility parsing: 9 tests (24 executions)
    - Precipitation Amount parsing: 11 tests (35 executions)
    - Hail Size parsing: 14 tests (26 executions)
    - MetarPatternRegistry: +2 tests for new patterns
    - Parser methods: 64-75% coverage (production quality)
        - Missing coverage is defensive code (null checks, exception handlers)

**METAR Remarks Now Supported:**
1. Automated Station Type (AO1/AO2)
2. Sea Level Pressure (SLP)
3. Hourly Temperature/Dewpoint (T-group)
4. Peak Wind (PK WND)
5. Wind Shift (WSHFT/FROPA)
6. Variable Visibility (VIS minVmax)
7. Tower Visibility (TWR VIS)
8. Surface Visibility (SFC VIS)
9. Hourly Precipitation (Prrrr)
10. 6-Hour Precipitation (6RRRR)
11. 24-Hour Precipitation (7RRRR)
12. Hail Size (GR size)

**Technical Details:**
- Comprehensive validation in all components
- Reused existing helpers where possible (parseVisibilityDistance)
- Multi-pass parsing ensures order-independent remark processing
- Real-world METAR examples validated in tests

**Notes:**
- Phase 1 of remarks parsing complete (7 remark types)
- Strong foundation established for future remark types
- All implementations follow consistent architectural patterns

## Version 1.6.0-SNAPSHOT - December 13, 2025

### Enhanced METAR Parser Implementation - Main Body Components Complete

**Added:**
- **METAR Parser Components** (5 major handlers implemented)
    - `handlePresentWeather()` - Complete present weather parsing
    - `handleSkyCondition()` - Cloud layer parsing
    - `handleTempDewpoint()` - Temperature and dewpoint parsing
    - `handleAltimeter()` - Pressure/altimeter parsing
    - `RunwayVisualRange` - Enhanced parsing support

- **Value Object Components** (weather-common)
    - `PresentWeather` record - Immutable weather phenomenon representation
        - Parse from METAR code (e.g., "-SHRA", "BCFG")
        - Comprehensive query methods (isPrecipitation, isObscuration, etc.)
        - Human-readable descriptions
        - Primary phenomenon identification

    - `SkyCondition` record - Immutable cloud layer representation
        - Coverage types with descriptions
        - Height in feet above ground level
        - Optional cloud type (CB/TCU)
        - Ceiling identification
        - Query methods (isCeiling, isCumulonimbus, etc.)

**Enhanced:**
- **Architecture Refactoring** (improved inheritance hierarchy)
    - Moved `Temperature` from `NoaaMetarData` → `WeatherData` (universal)
    - Moved `Pressure` from `NoaaMetarData` → `WeatherData` (universal)
    - Moved `SkyCondition` list from `NoaaMetarData` → `NoaaWeatherData` (NOAA-specific)
    - Fixed duplicate `presentWeather` field bug in `NoaaMetarData`
    - Consistent pattern: universal components in `WeatherData`, NOAA-specific in `NoaaWeatherData`

- **Pressure Component** (weather-common)
    - Fixed null pointer dereference in `getHeatIndex()` method
    - Improved type safety (Double vs double for conversions)
    - Added explicit null checks for safety

- **Temperature Component** (weather-common)
    - Heat index calculation with NOAA's official algorithm
    - Relative humidity using August-Roche-Magnus approximation
    - Icing condition detection
    - Fog likelihood assessment
    - Comprehensive aviation and meteorological query methods

**Testing:**
- **weather-common**: 1,625 tests (+21 tests for Pressure, +16 for Temperature)
    - 100% instruction coverage for new components
    - All architectural changes validated

- **weather-processing**: 186 tests (+23 new METAR component tests)
    - PresentWeather: 20 parameterized scenarios + edge cases
    - SkyCondition: 15 parameterized scenarios + OCR errors
    - Temperature: 14 parameterized scenarios + conversions + query methods
    - Altimeter: 13 parameterized scenarios + edge cases
    - Overall parser coverage: 84% instruction / 73% branch
    - All missing coverage is defensive code (null checks, exception handlers)

**METAR Components Now Supported:**
1. Station ID & observation time (existing)
2. Report type & modifiers (existing)
3. Wind (direction, speed, gusts, variability) (existing)
4. Visibility (statute miles, meters, special conditions) (existing)
5. Runway Visual Range with CLRD flag (enhanced)
6. **Present Weather** - intensity, descriptor, precipitation, obscuration (NEW)
7. **Sky Conditions** - FEW/SCT/BKN/OVC/VV with heights and cloud types (NEW)
8. **Temperature/Dewpoint** - with negative sign handling (NEW)
9. **Altimeter** - multiple formats (A/Q/QNH/INS) (NEW)

**Technical Details:**
- Real-world METAR parsing validated with production examples
- All handlers follow consistent architecture pattern

**Notes:**
- Main METAR body parsing complete and production-ready
- Remarks section parsing deferred to next iteration
- Build time: ~3 seconds for weather-common, ~2.5 seconds for weather-processing
- Zero test failures across all modules

## Version 1.5.0-SNAPSHOT - November 21, 2025

### Domain Model Refinement & Test Coverage Excellence

**Enhanced:**
- **NoaaMetarData Domain Model**
  - Migrated from `LocalDateTime` to `Instant` for observation timestamps
  - Improved immutability with `List.copyOf()` for collection getters
  - Enhanced utility methods: `getCeilingFeet()`, `getMinimumRvrFeet()`, `getRvrForRunway()`
  - Added flight category support with `hasFlightCategoryData()`
  - Comprehensive `equals()` and `hashCode()` implementations
  - Business-focused equality (excludes auto-generated fields)

- **RunwayVisualRange Value Object**
  - Converted to immutable record with factory methods
  - Static factories: `of()`, `variable()`, `lessThan()`, `greaterThan()`
  - Support for variable range (low/high), prefix indicators (M/P), trend information
  - Helper methods: `isVariable()`, `isLessThan()`, `isGreaterThan()`
  - Comprehensive trend descriptions (Upward, Downward, No Change)
  - Full test coverage with edge case handling

- **NoaaWeatherData Base Class**
  - Abstract base with sealed class hierarchy
  - Added `getSummary()` and `getDataType()` abstract methods
  - Improved field organization and documentation
  - Quality control flags support
  - Report modifier tracking (AUTO, COR, etc.)

**Testing:**
- **Comprehensive Test Suite** (99% instruction coverage, 82% branch coverage)
  - NoaaMetarDataTest: 95 tests covering all functionality
  
**Build & Quality:**
- All 95+ tests passing (0 failures, 0 errors, 0 skipped)
- Build time: ~8 seconds for weather-common module
- Maven build: clean 'install' successful
- Ready for Day 7: Enhanced METAR Parser Implementation

## Version 1.4.0-SNAPSHOT Additional - November 8, 2025

### Domain Model Foundation

**Added:**
**New Domain Model Components**
- **Value Objects (Records)**
  - `Wind` - Wind data with direction, speed, gusts, variability
  - `Visibility` - Visibility measurements with prevailing and runway visual range support
  - `Temperature` - Temperature and dewpoint data
  - `Pressure` - Pressure readings with multiple unit support (in/Hg, hPa, mb)
  - `SkyCondition` - Sky coverage layers with ceiling heights
  - `PeakWind` - Peak wind data from remarks section
  - `WindShift` - Wind shift timing and frontal passage indicators
  - `GeoLocation` - Geographic coordinates with elevation

**Core Data Classes**
- **`WeatherData`** (sealed abstract base)
  - Universal base for all weather data sources
  - Lambda architecture layer tracking
  - Immutable ID and ingestion timestamps
  - Source-agnostic design (NOAA, OpenWeatherMap, etc.)
  
- **`NoaaWeatherData`** (extends WeatherData)
  - NOAA Aviation Weather Center specific implementation
  - Report type support (METAR, TAF, PIREP)
  - Station metadata (coordinates, elevation)
  - Quality control flags

- **`NoaaMetarData`** (extends NoaaWeatherData)
  - Complete METAR observation support
  - Main body: wind, visibility, weather, sky conditions, temperature, pressure
  - Remarks: peak wind, wind shift, automated station, sea level pressure
  - Precipitation and temperature extremes
  - Flight category data support

- **`Enums`**
  - SkyCoverage - CLR, FEW, SCT, BKN, OVC, VV with descriptions
  - PressureUnit - INCHES_HG, HECTOPASCAL, MILLIBAR with conversions
  - WeatherDataSource - NOAA, OPENWEATHERMAP, WEATHERAPI, INTERNAL
  - ProcessingLayer - SPEED_LAYER, BATCH_LAYER, SERVING_LAYER

**Notes**
- Domain model is complete and tested, ready for parser integration
- Parser implementation deferred to next iteration

## Version 1.4.0-SNAPSHOT - Date: October 29, 2025

### weather-storage Module - Weather Storage & Lambda Architecture Foundation

**Added:**
**Weather Storage**
- **Created weather-storage module** implementing Lambda Architecture patterns
- **Repository Pattern**: 
  - `UniversalWeatherRepository` - Unified interface for multiple storage backends
  - `DynamoDbRepository` - Stub for real-time Speed Layer storage
  - `SnowflakeRepository` - Stub for historical Batch Layer storage
  - `RepositoryStats` - Storage metrics and monitoring
- **Batch Layer Processing**:
  - `BatchLayerProcessor` - Batch processing orchestration
  - `BatchProcessingResult` - Processing results with builder pattern
  - `BatchProcessingStats` - Aggregated batch statistics
- **Test Coverage**: 69 comprehensive unit tests achieving 98% instruction, 97% branch coverage

**Weather Common Improvements**
- **TestWeatherData** - Test utility class for WeatherData testing
- Added to sealed class permits for testing purposes
- **Enhanced GeoLocation tests**: 100% instruction and branch coverage
- **Enhanced WeatherData tests**: 100% instruction and branch coverage using reflection
- Added WeatherDataTest.java with 10 comprehensive tests

**Weather Ingestion Improvements**
- **Enhanced S3UploadService tests**: 
  - Added validation tests for null/empty parameters
  - Added batch upload failure scenarios
  - Improved to 82% instruction, 91% branch coverage (+16% branch)
- **Enhanced SpeedLayerProcessor tests**:
  - Added custom concurrency constructor tests
  - Added validation failure tests (missing stationId, missing source)
  - Added continuous ingestion tests
  - Improved to 85% instruction, 86% branch coverage (+14% branch)

**Build & Quality**
- **JaCoCo Configuration**: Added TestWeatherData exclusion to parent POM
- **Overall Coverage**: weather-storage (98%/97%), weather-common (99%/97%), weather-ingestion (83%/89%)
- All 69+ new tests passing across modules
- Build time: ~40 seconds for full project

**Changed**
- Updated sealed class `WeatherData` to permit `TestWeatherData` for testing
- Improved test quality across modules with better edge case coverage
- Enhanced error handling and validation in S3UploadService

**Technical Debt Addressed**
- Improved branch coverage from 73% to 89% in weather-ingestion

## Version 1.3.0-SNAPSHOT - Date: October 26, 2025

### weather-ingestion Module - Comprehensive Unit Test Coverage

**Added:**
- **NoaaConfiguration Test Suite** (21 tests, 94% coverage)
  - Configuration loading and defaults testing
  - URL building for single/multiple stations
  - Bounding box URL generation
  - Custom properties override validation
  - Edge case handling (invalid timeout, empty arrays, partial overrides)

- **S3UploadService Test Suite** (11 tests) using Mockito
  - Weather data upload validation
  - Batch upload functionality
  - Null data and missing station ID handling
  - S3 exception handling and wrapping
  - S3 key format generation
  - Metadata attachment validation

- **SpeedLayerProcessor Test Suite** (14 tests) using Mockito
  - Single station processing with validation
  - Batch station processing
  - Regional (bounding box) processing
  - Error handling (no data, network errors, S3 failures)
  - Metadata enrichment verification
  - Statistics and shutdown functionality

**weather-common Module - Exception Test Coverage**
- **ErrorType Test Suite** (11 tests, 100% coverage)
  - Enum value validation
  - Severity level checks
  - HTTP status code mapping
  - String representation
  - Invalid valueOf handling

- **WeatherServiceException Test Suite** (10 tests, 100% coverage)
  - Constructor variations
  - Error type association
  - Cause chain handling
  - Context preservation
  - getMessage formatting

**Testing:**
- Total Tests: 169 comprehensive tests (+63 from Day 3)
- weather-common Coverage: 100% (up from ~85%)
- weather-ingestion Coverage: 75% (up from 35%)
- Build Status: All tests passing (0 failures, 0 errors, 0 skipped)
- Test Framework: JUnit 5 with Mockito for mocking
- Integration Tests: 7 skipped (require AWS credentials)

**Technical Details:**
- Mockito 5.14.2 added for unit testing
- All Sonar quality rules satisfied (no unused imports, proper exception handling)
- Test methods properly declare checked exceptions

## Version 1.2.0-SNAPSHOT - Date: October 23, 2025

### weather-processing Module - Weather Processing Module

**Added:**
- **Parser Infrastructure** - Multi-source weather data parsing framework
  - `WeatherParser<T>` interface - Universal parser contract for any weather source
  - `ParseResult<T>` - Type-safe result wrapper with explicit success/failure handling
  - `ParserException` - Custom exception with parsing context
  - `NoaaMetarParser` - METAR report parser adapted from legacy code
  - `UniversalWeatherParserService` - Parser routing and auto-detection service
  - `ParserConfiguration` - Feature flags and configuration management
  - `parser.properties` - Configuration file with feature flag defaults

- **Comprehensive Test Suite** (124 tests, 98% coverage)
  - `ParseResultTest` (24 tests) - Result wrapper functionality
  - `ParserExceptionTest` (10 tests) - Exception handling
  - `NoaaMetarParserTest` (23 tests) - METAR parsing with real examples
  - `UniversalWeatherParserServiceTest` (22 tests) - Service routing
  - `ParserConfigurationTest` (29 tests) - Configuration loading
  - `WeatherParserTest` (16 tests) - Interface contract

**Testing:**
- Total Tests: 124 comprehensive tests
- Overall Coverage: 98%
- Build Status**: All tests passing (0 failures, 0 errors, 0 skipped)
- ParseResultTest (24 tests)
- ParserExceptionTest (10 tests)
- NoaaMetarParserTest (23 tests)
- UniversalWeatherParserServiceTest (22 tests)
- ParserConfigurationTest (29 tests)
- WeatherParserTest (16 tests)

## Version 1.1.0-SNAPSHOT - Date: October 21, 2025

### weather-common Module - Universal Weather Data Models

**Added:**
- **Universal Weather Data Model** (Java 17 sealed classes):
  - `WeatherData`: Abstract base class for all weather data sources
  - `NoaaWeatherData`: NOAA-specific implementation
  - `WeatherDataSource`: Enum for supported data sources (NOAA, OpenWeatherMap, WeatherAPI, etc.)
  - `ProcessingLayer`: Enum for Lambda Architecture layers (Speed, Batch, Serving, Raw)
  - `GeoLocation`: Immutable record for geographic coordinates with distance calculations
  
- **Service Interfaces** (Strategy and Validator patterns):
  - `WeatherParser<T>`: Universal interface for parsing weather data from any source
  - `WeatherParseException`: Exception for parse failures with raw data preservation
  - `WeatherValidator<T>`: Interface for data quality validation
  - `ValidationResult`: Immutable result object for validation outcomes
  - `ValidationResultBuilder`: Fluent builder for constructing validation results
  - `WeatherService<T>`: Facade interface for unified weather data access

**Testing:**
- Model tests: 48 tests covering all domain objects
- Service tests: 33 tests covering interfaces and supporting classes
- All tests use JUnit 5 with descriptive display names
- Mock implementations for interface testing

## Version 1.0.0-SNAPSHOT - Date: October 15, 2025

### Major Architecture Rewrite - Multi-Module Platform Structure

**Breaking Changes:**
- Restructured entire project into multi-module Maven architecture
- Moved original codebase to `noakweather-legacy` module
- Created new `noakweather-platform` with Lambda Architecture design
- Upgraded from Java 11 to Java 17

**Added:**
- **noakweather-platform** parent module with 6 submodules:
  - `weather-common`: Source-agnostic shared models and interfaces
  - `weather-ingestion`: Universal data collection (Speed Layer)
  - `weather-processing`: Stream and batch processing (Batch Layer)
  - `weather-storage`: Multi-backend storage layer (Snowflake, DynamoDB, S3)
  - `weather-analytics`: Analytics and reporting (Serving Layer)
  - `weather-infrastructure`: AWS CDK infrastructure as code
- Centralized dependency management in parent POM
- Multi-module build scripts (`wethb.sh`, `wetht.sh`)
- Support for Java 17 features and performance improvements
- Lambda Architecture foundation for real-time and batch processing

**Changed:**
- Project name: `noakweather-java` → `noakweather-engineering-pipeline`
- Build system: Single module → Multi-module Maven reactor
- Architecture: NOAA-specific → Source-agnostic platform
- Java version: 11 → 17
- Packaging strategy: Now uses maven-shade-plugin for uber JARs

**Technical Details:**
- Maven Reactor build with proper module dependencies
- Dependency versions centralized in platform parent POM:
  - AWS SDK: 2.28.11
  - Jackson: 2.18.2
  - Snowflake JDBC: 3.23.1
  - JUnit 5: 5.11.4
  - Log4j2: 2.25.2
- JaCoCo code coverage configured for all modules
- SonarQube integration updated for multi-module analysis

**Migration Notes:**
- Legacy NOAA decoder remains in `noakweather-legacy`
- Platform modules are currently empty scaffolding (Day 1)
- Gradual migration path planned from legacy to platform
- Both modules can be built and tested independently

---

## Legacy Versions

## Version 0.0.5 - Date: October 1, 2025
- Added classes for noaa_api/model
- Renamed project locally and remotely

## Version 0.0.4 - Date: July 17, 2025
- Created comprehensive code standards document
- Created weather format references document

## Version 0.0.3 - Date: July 15, 2025
- Changes to the project to implement a more domain based architecture
- Added classes for services
- Fixed weth.sh shell script to allow all necessary arguments to be passed correctly
- SonarCloud maintainability issues corrected in Test classes

## Version 0.0.2 - Date: July 13, 2025
- Implementation of configuration items

## Version 0.0.1 - Date: July 12, 2025
- Initial release for NOAA weather data (METAR and TAF)

---

## Planned Future Roadmap

### Phase 5: Analytics & Serving Layer (Next)
- Query interface for combined views
- Analytics dashboard
- API endpoints for weather data access
- Real-time + batch view reconciliation

### Phase 6: Additional Data Sources (Planned)
- OpenWeatherMap integration
- WeatherAPI integration
- Multi-source data harmonization

### Phase 7: Advanced Features (Planned)
- Machine learning predictions
- Weather pattern analysis
- Alerting and notifications
- Historical data analysis

### Phase 8: Legacy Deprecation (Planned)
- Complete feature parity with legacy
- Migration guide for users
- Archive legacy module
