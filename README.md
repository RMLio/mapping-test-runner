# mapping-test-runner

A conformance test runner for RML mapping engines. It runs an engine's command line on test cases in the
[kg-construct](https://github.com/kg-construct) format (a folder per case, a `metadata.csv` with the case list), judges
the output as an RDF dataset, and renders the result as markdown, JUnit XML or the CSV of the
[RML implementation report](https://w3id.org/kg-construct/rml-implementation-report).

- The engine is a black box: a YAML file describes its command line. [engines/](engines) has the file for rmlmapper; MappingWeaver keeps its own in its repository ([conformance/mappingweaver.yaml](https://github.com/RMLio/MappingWeaver-java/blob/development/conformance/mappingweaver.yaml)).
- The seven kg-construct suites are built in, each pinned at a commit, and fetched on first use, next to the cases the runner proposes upstream.
- Cases that need a database get one in Docker, seeded from the case's `resource.sql`.
- Stream cases get a Kafka broker in Docker or a WebSocket server in the runner, which feed the case's messages; the engine is stopped once its output stays unchanged.
- Output is compared by dataset isomorphism: graphs by name, one blank node mapping across all graphs, literals as terms.
- Known failures live in a CSV file next to the engine. A run fails on any change from that file, in either direction.
- `mtr compare-output` compares any two RDF files with the same rules.

## Build and run

Java 21 or later and Maven are required.

    mvn verify

The build produces one runnable jar, `target/mapping-test-runner-<version>-all.jar`, which contains all dependencies:

    java -jar target/mapping-test-runner-<version>-all.jar --help

The runnable jar of a release is a GitHub release asset,
`https://github.com/RMLio/mapping-test-runner/releases/download/v$MTR_VERSION/mapping-test-runner-$MTR_VERSION-all.jar`:

    curl -fLO https://github.com/RMLio/mapping-test-runner/releases/download/v$MTR_VERSION/mapping-test-runner-$MTR_VERSION-all.jar
    java -jar mapping-test-runner-$MTR_VERSION-all.jar run --engine engines/rmlmapper.yaml --set jar=rmlmapper.jar --corpus rml-core

Up to version 0.1.4, the jar on Maven Central is the runnable one: `https://repo1.maven.org/maven2/be/ugent/idlab/knows/mapping-test-runner/$MTR_VERSION/mapping-test-runner-$MTR_VERSION.jar`.
From then on, the jar on Maven Central is the plain one, with its dependencies in the pom.
The Maven coordinates of the runner are:

```xml
<dependency>
    <groupId>be.ugent.idlab.knows</groupId>
    <artifactId>mapping-test-runner</artifactId>
    <version>0.1.4</version>
</dependency>
```

## Commands

The examples write `mtr` for `java -jar mapping-test-runner-<version>-all.jar`.

```sh
mtr fetch [rml-core ...] [--cache dir]
mtr run --engine engine.yaml --corpus rml-core,rml-io | --corpus test-cases [--overlay corpus.yaml] \
        [--case 'RMLTC00*'] [--variant name] [--set jar=engine.jar] [--expectations expected-results.csv] \
        [--unexpected-pass fail|warn] [--jobs 4] [--timeout 120s] [--stream-quiet 5s] [--offline] [--cache dir] \
        [--out report.json] [--run-dir mtr-run]
mtr report report.json --md | --junit
mtr diff before.json after.json --md
mtr compare a.json b.json
mtr compare-output expected.nq actual.nq
mtr export report.json
```

| Command | What it does | Exit status |
|---|---|---|
| `fetch` | Downloads the [built-in corpora](#corpora) (all, or the ones named) into the cache. | 0; 2 when a corpus cannot be fetched |
| `run` | Runs the engine on the cases of a corpus folder and writes `report.json`. | 0: every case meets its expectation; 1: a regression, or an unexpected pass (unless `--unexpected-pass warn`); 2: a usage or infrastructure error |
| `report` | Renders a report as markdown (passed out of total per corpus, the cases that did not pass with their notes, and the error cases whose engine reported another error class) or as JUnit XML. | 0 |
| `diff` | Lists the cases whose outcome changed between two reports, as markdown for a merge request description. | 0 |
| `compare` | Checks that two reports, such as two variants of an engine, have the same outcome on every case. | 0: identical; 1: different |
| `compare-output` | Compares two RDF files as datasets. | 0: equal; 1: different, with the diff on stdout; 2: a usage or parse error |
| `export` | Writes `testcase_id,status,notes` for the implementation report. | 0; 2 when the run cannot be exported |

`run` options:

- `--corpus <name|dir>`: a [built-in corpus](#corpora), fetched when it is not in the cache yet, or a folder with the case folders and a `metadata.csv`; repeat the option or separate corpora with commas. `--overlay <file.yaml>` adds the [overlay](#overlay) to a single corpus folder. A folder named like a built-in corpus is written with a path, such as `./rml-core`.
- `--case <glob>`: runs only the cases whose id matches (`*` and `?`); repeat the option or separate patterns with commas. A pattern that matches no case of any corpus is an error. A partial run cannot be exported.
- `--jobs <n>`: the number of cases that run at the same time (default 1).
- `--timeout <n>[ms|s|m]`: the time the engine gets per case, a positive number (default 120 s).
- `--stream-quiet <n>[ms|s|m]`: how long the output of a [stream case](#stream-cases) stays unchanged before the engine is stopped (default 5 s), shorter than `--timeout`.
- `--variant`, `--set`: see [the engine file](#engine-file).
- `--offline`: skips the cases that need the internet, and fetches no corpus. `--cache <dir>`: the cache of the built-in corpora (default `$MTR_CACHE`, else `~/.cache/mapping-test-runner`).
- `--out`: the report file (default `report.json`). `--run-dir`: where each case gets its folder (default `mtr-run`).

Each case gets `<run-dir>/<case id>/` with `work/` (the working copy the engine runs in), `out/` (the default output) and
`stdout.log` and `stderr.log` of the engine. The folder of a case is emptied when the case runs again.

## Cases

A corpus is a folder of case folders plus a `metadata.csv` in the kg-construct format:

    ID,title,description,specification,[base_iri,]mapping,input_format1..3,output_format1..3,input1..3,output1..3,error

Per case, the runner:

1. copies the case folder into a fresh working directory, leaving out the expected output files, and applies the case's adaptation files;
2. prepares the [services](#services) the case requires, and fills in their placeholders in the working copy of the mapping;
3. runs the engine in that directory with the mapping, the base IRI (`base_iri` column, else the overlay default, else `http://example.com/`), the path for the default output and the timeout;
4. collects the default output: a file, or a folder whose regular files are concatenated recursively in sorted order (as MappingWeaver writes with `toFile -o out`), without hidden and marker files such as `_SUCCESS` or `.part-0.crc`; and every expected logical target from the working directory, at its relative path;
5. judges the outcome.

A case id is its folder name: letters, digits, `_`, `-` and `.` (not as the first character).
`default.*` and `output.*` are the default output of a case; any other expected file is a logical target. A case marked
`error=true` expects the engine to fail. A leftover `.inprogress` or `.pending` part file is an `error`, never output.
Files that the engine writes beyond the expected ones are listed in the report.

A case whose service is unavailable or that is `deferred` is skipped with a reason, such as
`requirement unavailable: mysql (Docker is not available)` or `deferred: <reason>`.

### Stream cases

A case with a `stream` entry in its [overlay](#overlay) reads an unbounded source, so its engine never ends by itself.
Its service gets the messages first, one per file of the feed, in order: Kafka holds them on the topic before the engine
starts, and the WebSocket server sends them to every client that connects. The runner then watches the default output
and the expected logical targets, and once they hold output that stays unchanged for `--stream-quiet`, it stops the
engine (with everything it started) and judges the output as for any case. An engine that ends by itself is judged by
its exit status; one that writes nothing, or whose output still changes, gets a `timeout`.

### Outcomes

| Outcome | Meaning | In the implementation report |
|---|---|---|
| `passed` | The outputs match; or an error case where the engine failed. | `passed` |
| `failed` | The outputs differ. | `failed` |
| `error` | Not an error case, and the engine failed or crashed (or left an incomplete part file). | `failed` |
| `no-error` | An error case where the engine completed. | `failed` |
| `timeout` | The engine did not finish in time. | `failed` |
| `skipped` | A service is unavailable, or the overlay defers the case. | not exported |
| `inapplicable` | Out of scope, as the expectations file declares; the case is not run. | `inapplicable` |

An error case passes when the engine reports a failure within the timeout, whatever it wrote. Empty output is not an error.
When the overlay names the case's [RER](https://w3id.org/dre/rer) error class and the engine writes an RER report, the report records whether the engine reported that class or a subclass of it; this check leaves the outcome as it is.

## Corpora

| Corpus | Suite | In the implementation report |
|---|---|---|
| `rml-core` | [kg-construct/rml-core](https://github.com/kg-construct/rml-core) | RML-Core |
| `rml-io` | [kg-construct/rml-io](https://github.com/kg-construct/rml-io) | RML-IO |
| `rml-io-registry` | [kg-construct/rml-io-registry](https://github.com/kg-construct/rml-io-registry) | no |
| `rml-fnml` | [kg-construct/rml-fnml](https://github.com/kg-construct/rml-fnml) | RML-FNML |
| `rml-cc` | [kg-construct/rml-cc](https://github.com/kg-construct/rml-cc) | RML-CC |
| `rml-lv` | [kg-construct/rml-lv](https://github.com/kg-construct/rml-lv) | RML-LV |
| `rml-star` | [kg-construct/rml-star](https://github.com/kg-construct/rml-star) | no |
| `proposed` | cases proposed upstream, in the runner's jar, for rml-core, rml-io-registry, rml-fnml, rml-lv and rml-cc | no |

Each kg-construct corpus is an [overlay](#overlay) in the runner's jar whose `source` pins the suite at a commit, so a runner
version pins its corpora. `mtr fetch` downloads the suite's archive at that commit and keeps its `test-cases` folder in
the cache as `<cache>/<repository>@<commit>`; `mtr run` does the same for a corpus that is not there yet. A CI job keeps
the cache between pipelines with `MTR_CACHE` set to a folder inside the project.

## Services

The services a case requires are derived from its mapping, and the overlay adds what cannot be derived (`requires`):

| Service | Derived from | Provided by |
|---|---|---|
| `mysql`, `postgresql`, `sqlserver` | the `d2rq:jdbcDriver` or `d2rq:jdbcDSN` of a D2RQ source | a container in Docker, started at the first case that needs it |
| `internet` | an `http(s)` URL in a DCAT, Web of Things, CSVW or SPARQL access description | the network; `--offline` skips these cases |
| `kafka` | a `kafka` URL in a Web of Things form | `apache/kafka` in Docker, in the version of the runner's Kafka client, started at the first case that needs it |
| `websocket` | a `ws` or `wss` URL in a Web of Things form | a plain `ws` server in the runner, on a free port of 127.0.0.1 |
| `mqtt` | an `mqtt` URL in a Web of Things form | none: these cases are skipped |

A database serves one case at a time. Before each case it is recreated empty and seeded from the case's
`resource.sql`, and `CONNECTIONDSN` (also written `$CONNECTIONDSN`), `$USERNAME` and `$PASSWORD` in the working copy of
the mapping become its JDBC URL and credentials. The databases have the names and credentials that the upstream
mappings use:

| Service | Image | Database | User | Password |
|---|---|---|---|---|
| `mysql` | `mysql:8.4` | `test` | `root` | empty |
| `postgresql` | `postgres:17` | `test` | `postgres` | any (trust authentication) |
| `sqlserver` | `mcr.microsoft.com/mssql/server:2022-latest` | `TestDB` | `sa` | `YourSTRONG!Passw0rd;` |

The Kafka broker and the WebSocket server also serve one case at a time. The mappings name them at `localhost` on the
default port, `kafka://localhost/<topic>` and `ws://localhost/<path>`; that prefix becomes the address of the running
service in the working copy of the mapping. Before each case Kafka deletes its topics, then creates the case's topic with
one partition and publishes the feed on it.

Running the `sqlserver` cases accepts the [SQL Server Developer license](https://go.microsoft.com/fwlink/?linkid=857698)
for the container. A seed script that fails makes the case `failed` with the database's message. Without Docker the
database and Kafka cases are skipped. Before the first of them, the runner connects to Docker and runs
`alpine:3 echo hello`: when that fails, Docker counts as unavailable, and when it does not end within 60 s, the run stops
with exit status 2, since Docker then needs a restart.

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

- Placeholders: `{mapping_file}`, `{output_file}`, `{report_file}` (where the engine may write an [RER](https://w3id.org/dre/rer) report, as Turtle), `{serialization}` (`nquads`, or `ntriples` for a case that expects N-Triples) and `{base_iri}`, plus the names under `vars`. Quote an argument that contains a placeholder, since YAML reads `{` as the start of a mapping. A literal `version` can use the names under `vars`, such as `version: "{release}"`.
- `--set jar=target/engine.jar` overrides a variable; a name that `vars` does not define is an error. The engine runs in the working copy of each case, so a value that names an existing file or folder relative to the current directory is made absolute.
- `--variant optimizer-off` selects a variant. The argument `"{variant}"` stands alone and is replaced by the variant's arguments, or by nothing when no variant is selected. The report records the variant.
- Exit status 0 is a completed run, any other status a failure; the message of a failure is the tail of stderr. A run that exceeds the timeout is killed. A stream case uses the same command, and the runner stops it.
- An engine must exit non-zero on every failure, and leave complete files. On a stream case it is asked to end first and killed 5 s later, so it can complete its files then; it reads a Kafka topic from its start.

## Overlay

An overlay adds what the upstream metadata lacks. Unknown keys are errors, so a typo fails.

```yaml
name: rml-io-registry
source: {repo: https://github.com/kg-construct/rml-io-registry, commit: 3fc5e764, path: test-cases}
report-module: null                  # the module name in the implementation report, or null
defaults: {base-iri: "http://example.com/"}
cases:
  RMLSTC0006a: {requires: [mysql]}              # added to the derived services: mysql, postgresql, sqlserver, kafka, websocket, mqtt, internet
  RMLIOREGTC0009a: {stream: {topic: topic, messages: [student.json]}}   # the messages, one per file, and the Kafka topic
  RMLIOREGTC0011a: {deferred: "live DBpedia endpoint"}
  RMLIOREGTC0004d: {expected-error: "rer:LogicalSourceError"}   # the RER error class a correct engine reports, for an error case
  RMLIOREGTC0006c:
    adaptation:
      error: true                    # replaces the error flag of metadata.csv
      outputs: []                    # replaces the expected output files (optional)
      files: adaptations/RMLIOREGTC0006c   # a folder (relative to this file) whose files replace or add to the case folder
      reason: "the named output does not exist"
      issue: https://github.com/kg-construct/rml-io-registry/issues/1
```

- `source` pins the suite of a [built-in corpus](#corpora); a built-in overlay without a `source` has its cases in the jar. `stream` makes a case a [stream case](#stream-cases).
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
by media type or file extension, also when compressed as `.gz`, `.zip`, `.tar.gz` or `.tar.xz`, in UTF-8 or, after a byte order mark, UTF-16. They compare the datasets by isomorphism:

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
