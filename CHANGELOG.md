# Changelog

All notable changes to this project will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/)
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## Unreleased

### Changed
- `central-publishing-maven-plugin` is 0.12.0, which builds a bundle that Central accepts under Maven 3.10.

## [0.2.0] - 2026-12-23

### Added
- Every error case of the built-in corpora names the RER error class a correct engine reports (overlay key `expected-error`). An engine file can pass `{report_file}`, and for an engine that writes an RER report there, the report records whether it reported that class, without changing the outcome; `report --md` lists the mismatches.
- The `proposed` corpus holds five rml-cc cases (a named head from a reference with `rml:termType rml:IRI`, members as IRIs and typed literals, a gather map as graph map, a Cartesian product with an empty set and empty lists allowed, the lists of a gather subject map in the graph of its graph map), five rml-lv cases (a view join without join condition, a join condition on a field of another join, a function-valued field, the IRIs of a view under the base IRI of the triples map that refers to it, and an error for a view whose IRIs triples maps with different base IRIs refer to). `RMLTC0008d-JSON`, a referencing object map without join condition over another logical source, is an error case. Six cases on the base IRI:
  - `RMLTC0026e-JSON`: without any base IRI, a relative IRI takes `http://example.org/`.
  - `RMLTC0026f-JSON`: the relative subject of a joined parent triples map takes the parent's base IRI.
  - `RMLFNMLTC0013-CSV`: a relative IRI output of a function takes the triples map's base IRI.
  - `RMLLVTC0012c`: the IRIs of the parent view of a view join take the base IRI of the triples map that reads the child view.
  - `RMLLVTC0012d`: the IRIs of an inner view take the base IRI of the triples map that reads the outer view.
  - `RMLLVTC0012e`: the IRIs of the view of a parent triples map take the parent's base IRI.

### Changed
- **Breaking:** the Maven artifact is the plain jar, with its dependencies in the pom; the runnable jar is `mapping-test-runner-<version>-all.jar`, a GitHub release asset.
- `bump-version.sh` stops on a `-SNAPSHOT` dependency.
- rml-io-registry's eight SQL double cases (`RMLIOREGTC0004o`, `0004t`, `0004w`, `0005o`, `0005t`, `0005w`, `0006t`, `0006w`) are adapted to the canonical `xsd:double` forms that RML-Core says an engine SHOULD give, such as `2.0E1` and `1.65E0`.
- `RMLTC0030c-JSON`'s and `RMLTC0030e-JSON`'s join constants are adapted to the number `100`, since join values compare as SPARQL's `=` does and the JSON number 100 never equals the string `"100"`.
- rml-core, rml-io, rml-io-registry and rml-star are pinned at their upstream `main` as of 2026-12-23. rml-core adds `RMLTC0027c-JSON`, `0027d-JSON`, `0032a`-`0032d` and `0033a-JSON`, and takes over `RMLTC0012g-JSON`, `0034d-JSON` and `0035a-JSON` from the `proposed` corpus; rml-io takes over `RMLSTC0004d`, `RMLTTC0003b` and `RMLTTC0004h`; rml-star's eight `RMLSTARTC00xb` cases read a `data2.csv` without the stray `**Input 1**` line. The adaptations of `RMLTC0027b-JSON`, `RMLSTC0006a` and `RMLIOREGTC0012i` are removed, since upstream fixed them.
- `RMLSTC0003`'s expected output is adapted to end its five `foaf:age` lines with ` .`, which upstream dropped.
- The adaptations that remain name their open upstream pull request or issue (rml-core#294, rml-io-registry#70, #72, #77, #78 and #80, rml-io#186 and #191).
- The `proposed` corpus follows the ids of the upstream pull requests: `RMLTC0034a-JSON` to `0034d-JSON`, `RMLTC0033b-JSON` and `0033c-JSON` (before `RMLTC0032a-JSON` to `0032f-JSON`), and no longer holds the triples map without logical source, which upstream `RMLTC0032a` covers.
- rml-cc's cases run with the base IRI `http://example.com/base/`, which their expected outputs resolve the relative templates against.
- `RMLIOREGTC0008a`'s output types its JSON integers as `xsd:integer`, as `RMLIOREGTC0007a`'s does for the same data.
- Maven Central deployments are named after the artifact and its version, such as `mapping-test-runner 0.1.5`.
- The POM's `<scm>` section names the public GitHub repository in valid SCM URLs.
- HANDBOOK: the agent request contract follows the software-handbook contract of 2026-11-30.
- `bump-version.sh` also moves `main` to the release (RELEASE.md).

## [0.1.4] - 2026-10-26

### Added
- The `proposed` corpus holds the cases proposed for rml-core, rml-io, rml-fnml and rml-lv: multi-valued references, joins, blank nodes, a triples map without logical source, an empty CSV value, logical targets of joins and of named graphs, multi-valued function parameters, and logical-view indexes and joins.

### Changed
- rml-fnml, rml-io, rml-io-registry and rml-lv are pinned at upstream `main` of 2026-10-23; the adaptations and deferrals fixed there are removed.
- `RMLIOREGTC0001b`, `0002b` and `0003b` are adapted to positive cases with an empty output: the io-registry texts make a reference without value NULL.
- `RMLTC0027b-JSON`'s adaptation names rml-core#276.

### Fixed
- A Docker that answers but starts no container also stops the run within 60 s when Testcontainers' own Ryuk container is the one that hangs.

## [0.1.3] - 2026-10-19

### Added
- Stream cases run: a Kafka broker in Docker or a WebSocket server in the runner publishes the case's messages, and the engine is stopped once its output stays unchanged for `--stream-quiet` (default 5 s).
- The `proposed` corpus, in the jar: cases proposed upstream, starting with the WebSocket case `RMLIOREGTC0013a` for rml-io-registry.

### Changed
- `RMLTTC0005a`, `b` and `RMLTTC0006b`–`e` are adapted with `rml:encoding` and `rml:compression` on the Target, as the spec has them since rml-io#44.
- `RMLTC0027b-JSON` is adapted to an error case: the term generation rules make an invalid `rml:UnsafeIRI` a data error.
- The adaptations and deferrals name the upstream pull requests opened for them.
- The overlay's `stream` entry is a topic and a list of message files, one message each.
- MappingWeaver's engine file lives in the MappingWeaver repository; `engines/` keeps rmlmapper's.
- A stopped engine (a timeout, an interrupted run, a stream case) and the processes it started get 5 s to end before they are killed.
- HANDBOOK: the agent request contract follows the software-handbook contract of 2026-10-14.
- SQL Server driver 13.6.1, SpotBugs 4.10.5.

### Fixed
- A Docker that answers but starts no container stops the run with a message within 60 s: the runner first runs `alpine:3 echo hello`.

## [0.1.2] - 2026-10-14

### Fixed
- A cache path with `..` through a folder that does not exist yet works on Linux too.

## [0.1.1] - 2026-10-13

### Changed
- `RMLSTC0009a` is adapted to a positive case; `RMLTC0027b-JSON`, `RMLIOREGTC0004l`, `0005l`, `0006l` and `0006h` are deferred until upstream fixes them.
- `bump-version.sh` links each release in `CHANGELOG.md` to its changes since the previous release.

### Fixed
- RDF/XML in UTF-16 is read by the XML parser itself, and malformed UTF-16 is a read error; tests, help and README match the grouping by corpus.

## [0.1.0] - 2026-10-13

### Added
- The `mtr` command line with a case model that reads the kg-construct `metadata.csv` and a YAML overlay per corpus, a command adapter for engines (a YAML file with a command template, variables, variants and a version that is a literal or a command), and `mtr run`, which runs corpora in parallel and writes `report.json`.
- The seven kg-construct suites as built-in corpora, each pinned at a commit and fetched into a cache (`mtr fetch`, or on first use), with the services each case needs derived from its mapping.
- Services for the cases: MySQL, PostgreSQL and SQL Server in Docker, seeded per case from `resource.sql`, with their placeholders filled in the mapping; `--offline` skips the cases that need the internet.
- Engine files for MappingWeaver and rmlmapper in `engines/`.
- A dataset comparator (Jena `IsoMatcher`, with blank nodes inside triple terms) that follows the RML comparison rules, reads N-Quads, N-Triples, Turtle, TriG, JSON-LD, RDF/XML, RDF/JSON, N3 and compressed files, and reports a diff; `mtr compare-output` compares two RDF files.
- Outcomes (`passed`, `failed`, `error`, `no-error`, `timeout`, `skipped`, `inapplicable`), error cases, expectations in `expected-results.csv` with regressions and unexpected passes, and the renderings of a report: `mtr report --md` and `--junit`, `mtr diff`, `mtr compare` and `mtr export` (implementation-report CSV).
- Release tooling and CI: a runnable jar on Maven Central through the `release` profile, `RELEASE.md`, `bump-version.sh`, and a GitLab pipeline with the changelog and Javadoc checks and the test job.

[0.2.0]: https://github.com/RMLio/mapping-test-runner/compare/v0.1.4...v0.2.0
[0.1.4]: https://github.com/RMLio/mapping-test-runner/compare/v0.1.3...v0.1.4
[0.1.3]: https://github.com/RMLio/mapping-test-runner/compare/v0.1.2...v0.1.3
[0.1.2]: https://github.com/RMLio/mapping-test-runner/compare/v0.1.1...v0.1.2
[0.1.1]: https://github.com/RMLio/mapping-test-runner/compare/v0.1.0...v0.1.1
[0.1.0]: https://github.com/RMLio/mapping-test-runner/releases/tag/v0.1.0
