# mapping-test-runner

A conformance test runner for RML mapping engines. It runs an engine's command line on test cases in the
[kg-construct](https://github.com/kg-construct) format (a folder per case, a `metadata.csv` with the case list), judges
the output as an RDF dataset, and renders the result as markdown, JUnit XML or the CSV of the
[RML implementation report](https://w3id.org/kg-construct/rml-implementation-report).

- The engine is a black box: a YAML file describes its command line.
- Output is compared by dataset isomorphism: graphs by name, one blank node mapping across all graphs, literals as terms.
- Known failures live in a CSV file next to the engine. A run fails on any change from that file, in either direction.
- `mtr compare-output` compares any two RDF files with the same rules.

## Build and run

Java 17 or later and Maven are required.

    mvn verify

The build produces one runnable jar, `target/mapping-test-runner-<version>.jar`, which contains all dependencies:

    java -jar target/mapping-test-runner-<version>.jar --help

Released versions are on Maven Central. The jar of a release is
`https://repo1.maven.org/maven2/be/ugent/idlab/knows/mapping-test-runner/$MTR_VERSION/mapping-test-runner-$MTR_VERSION.jar`:

    curl -fLO https://repo1.maven.org/maven2/be/ugent/idlab/knows/mapping-test-runner/$MTR_VERSION/mapping-test-runner-$MTR_VERSION.jar
    java -jar mapping-test-runner-$MTR_VERSION.jar run --engine engine.yaml --corpus test-cases

The Maven coordinates of the runner are:

```xml
<dependency>
    <groupId>be.ugent.idlab.knows</groupId>
    <artifactId>mapping-test-runner</artifactId>
    <version>0.1.0-SNAPSHOT</version>
</dependency>
```

## Commands

The examples write `mtr` for `java -jar mapping-test-runner-<version>.jar`.

```sh
mtr run --engine engine.yaml --corpus test-cases [--overlay corpus.yaml] [--case 'RMLTC00*'] \
        [--variant name] [--set jar=engine.jar] [--expectations expected-results.csv] \
        [--unexpected-pass fail|warn] [--jobs 4] [--timeout 120s] [--out report.json] [--run-dir mtr-run]
mtr report report.json --md | --junit
mtr diff before.json after.json --md
mtr compare a.json b.json
mtr compare-output expected.nq actual.nq
mtr export report.json
```

| Command | What it does | Exit status |
|---|---|---|
| `run` | Runs the engine on the cases of a corpus folder and writes `report.json`. | 0: every case meets its expectation; 1: a regression, or an unexpected pass (unless `--unexpected-pass warn`); 2: a usage or infrastructure error |
| `report` | Renders a report as markdown (passed out of total per module, then the cases that did not pass with their notes) or as JUnit XML. | 0 |
| `diff` | Lists the cases whose outcome changed between two reports, as markdown for a merge request description. | 0 |
| `compare` | Checks that two reports, such as two variants of an engine, have the same outcome on every case. | 0: identical; 1: different |
| `compare-output` | Compares two RDF files as datasets. | 0: equal; 1: different, with the diff on stdout; 2: a usage or parse error |
| `export` | Writes `testcase_id,status,notes` for the implementation report. | 0; 2 when the run cannot be exported |

`run` options:

- `--corpus <dir>`: a folder with the case folders and a `metadata.csv`. `--overlay <file.yaml>` adds the [overlay](#overlay).
- `--case <glob>`: runs only the cases whose id matches (`*` and `?`); repeat the option or separate patterns with commas. A pattern that matches no case is an error. A partial run cannot be exported.
- `--jobs <n>`: the number of cases that run at the same time (default 1).
- `--timeout <n>[ms|s|m]`: the time the engine gets per case, a positive number (default 120 s).
- `--variant`, `--set`: see [the engine file](#engine-file).
- `--out`: the report file (default `report.json`). `--run-dir`: where each case gets its folder (default `mtr-run`).

Each case gets `<run-dir>/<case id>/` with `work/` (the working copy the engine runs in), `out/` (the default output) and
`stdout.log` and `stderr.log` of the engine. The folder of a case is emptied when the case runs again.

## Cases

A corpus is a folder of case folders plus a `metadata.csv` in the kg-construct format:

    ID,title,description,specification,[base_iri,]mapping,input_format1..3,output_format1..3,input1..3,output1..3,error

Per case, the runner:

1. copies the case folder into a fresh working directory, leaving out the expected output files, and applies the case's adaptation files;
2. runs the engine in that directory with the mapping, the base IRI (`base_iri` column, else the overlay default, else `http://example.com/`), the path for the default output and the timeout;
3. collects the default output: a file, or a folder whose regular files are concatenated recursively in sorted order (as MappingWeaver writes with `toFile -o out`), without hidden and marker files such as `_SUCCESS` or `.part-0.crc`; and every expected logical target from the working directory, at its relative path;
4. judges the outcome.

A case id is its folder name: letters, digits, `_`, `-` and `.` (not as the first character).
`default.*` and `output.*` are the default output of a case; any other expected file is a logical target. A case marked
`error=true` expects the engine to fail. A leftover `.inprogress` or `.pending` part file is an `error`, never output.
Files that the engine writes beyond the expected ones are listed in the report.

A case that needs a service (the overlay's `requires`), that is `deferred`, or that is a `stream` case is skipped for now,
with a reason: `requirement unavailable: <service>` or `deferred: <reason>`.

### Outcomes

| Outcome | Meaning | In the implementation report |
|---|---|---|
| `passed` | The outputs match; or an error case where the engine failed. | `passed` |
| `failed` | The outputs differ. | `failed` |
| `error` | Not an error case, and the engine failed or crashed (or left an incomplete part file). | `failed` |
| `no-error` | An error case where the engine completed. | `failed` |
| `timeout` | The engine did not finish in time. | `failed` |
| `skipped` | A requirement is unavailable, or the overlay defers the case. | not exported |
| `inapplicable` | Out of scope, as the expectations file declares; the case is not run. | `inapplicable` |

An error case passes when the engine reports a failure within the timeout, whatever it wrote. Empty output is not an error.

## Engine file

A YAML file describes how to call an engine. Each argument of `command` is one list item, run without a shell, in the
working directory of the case:

```yaml
name: mappingweaver
version: {command: [java, -jar, "{jar}", --version]}   # a literal such as "0.4.0", or a command (exit 0 within 30 s) whose first non-blank stdout line is the version
vars:                                                    # named values; null requires --set name=value
  jar: null
command: [java, -jar, "{jar}", -m, "{mapping_file}", -i, "{base_iri}", toFile, -o, "{output_file}", "{variant}"]
variants:                                                # argument lists inserted at "{variant}"
  optimizer-off: [--optimizer, R5=off]
```

- Placeholders: `{mapping_file}`, `{output_file}`, `{serialization}` (`nquads`, or `ntriples` for a case that expects N-Triples) and `{base_iri}`, plus the names under `vars`. Quote an argument that contains a placeholder, since YAML reads `{` as the start of a mapping.
- `--set jar=target/engine.jar` overrides a variable; a name that `vars` does not define is an error.
- `--variant optimizer-off` selects a variant. The argument `"{variant}"` stands alone and is replaced by the variant's arguments, or by nothing when no variant is selected. The report records the variant.
- Exit status 0 is a completed run, any other status a failure; the message of a failure is the tail of stderr. A run that exceeds the timeout is killed.
- An engine must exit non-zero on every failure, and leave complete files.

## Overlay

An overlay adds what the upstream metadata lacks. Unknown keys are errors, so a typo fails.

```yaml
name: rml-io-registry
source: {repo: https://github.com/kg-construct/rml-io-registry, commit: 3fc5e764, path: test-cases}
report-module: null                  # the module name in the implementation report, or null
defaults: {base-iri: "http://example.com/"}
cases:
  RMLIOREGTC0004a: {requires: [mysql]}          # mysql, postgresql, sqlserver, kafka, websocket, mqtt, internet
  RMLIOREGTC0009a: {requires: [kafka], stream: {topic: topic, messages: student.json, split: json-array}}
  RMLIOREGTC0011a: {deferred: "live DBpedia endpoint"}
  RMLIOREGTC0006c:
    adaptation:
      error: true                    # replaces the error flag of metadata.csv
      outputs: []                    # replaces the expected output files (optional)
      files: adaptations/RMLIOREGTC0006c   # a folder (relative to this file) whose files replace or add to the case folder
      reason: "the named output does not exist"
      issue: https://github.com/kg-construct/rml-io-registry/issues/1
```

- `source` and `stream` are read and kept; later versions of the runner use them to fetch corpora and to run stream cases.
- An adapted case is marked in the report. An adaptation needs a `reason` and at least one of `error`, `outputs` and `files`.

## Expectations

`expected-results.csv` lists the known failures of an engine, with the columns of the implementation report:

```csv
testcase_id,status,notes
RMLTC0027b-JSON,failed,awaiting rml-core#72
RMLIOREGTC0010a,inapplicable,MQTT deferred
```

Unlisted cases are expected to pass. The status is `failed` or `inapplicable`; an inapplicable case is not run.
A run compares each outcome with its expectation:

- a case that does worse than expected is a **regression** and fails the run;
- a case that does better is an **unexpected pass** and fails the run by default, so the file stays true. `--unexpected-pass warn` makes it a warning, for a job that cannot edit the file.

The JUnit report shows an expected failure as skipped, with its note.

## Output comparison

`compare-output` and `run` read RDF as N-Quads, N-Triples, Turtle, TriG, JSON-LD, RDF/XML or RDF/JSON (N3 as far as it is Turtle),
by media type or file extension, also when compressed as `.gz`, `.zip`, `.tar.gz` or `.tar.xz`. They compare the datasets by isomorphism:

- named graphs are matched by name, and the default graph only with the default graph;
- one blank node mapping holds across all graphs, blank graph names and triple terms included; a blank node never matches an IRI or a literal;
- literals match on lexical form and datatype exactly (`"01"^^xsd:integer` and `"1"^^xsd:integer` differ), language tags ignore case, base direction must be equal;
- order and duplicates do not matter; an expected empty file matches an empty or missing actual file.

A difference is reported as the ground quads that are missing or extra, and as counts per graph plus a few samples for quads with blank nodes.

## Releases

A version tag runs a CI job that deploys the runnable jar to Maven Central. See [RELEASE.md](RELEASE.md); [HANDBOOK.md](HANDBOOK.md)
explains the code and the process.

## License

[MIT](LICENSE)
