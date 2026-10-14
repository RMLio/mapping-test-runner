# Changelog

All notable changes to this project will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/)
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## Unreleased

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

[0.1.2]: https://github.com/RMLio/mapping-test-runner/compare/v0.1.1...v0.1.2
[0.1.1]: https://github.com/RMLio/mapping-test-runner/compare/v0.1.0...v0.1.1
[0.1.0]: https://github.com/RMLio/mapping-test-runner/releases/tag/v0.1.0
