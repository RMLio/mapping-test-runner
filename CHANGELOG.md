# Changelog

All notable changes to this project will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/)
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## Unreleased

### Added
- The `mtr` command line with a case model that reads the kg-construct `metadata.csv` and a YAML overlay per corpus, a command adapter for engines (a YAML file with a command template, variables and variants), and `mtr run`, which runs a corpus folder in parallel and writes `report.json`.
- A dataset comparator (Jena `IsoMatcher`, with blank nodes inside triple terms) that follows the RML comparison rules, reads N-Quads, N-Triples, Turtle, TriG, JSON-LD, RDF/XML, RDF/JSON, N3 and compressed files, and reports a diff; `mtr compare-output` compares two RDF files.
- Outcomes (`passed`, `failed`, `error`, `no-error`, `timeout`, `skipped`, `inapplicable`), error cases, expectations in `expected-results.csv` with regressions and unexpected passes, and the renderings of a report: `mtr report --md` and `--junit`, `mtr diff`, `mtr compare` and `mtr export` (implementation-report CSV).
- Release tooling and CI: a runnable jar on Maven Central through the `release` profile, `RELEASE.md`, `bump-version.sh`, and a GitLab pipeline with the changelog and Javadoc checks and the test job.
