# mapping-test-runner Handbook

Written for a CS student who wants to understand mapping-test-runner as code.

## Contents

- [mapping-test-runner Handbook](#mapping-test-runner-handbook)
  - [Contents](#contents)
  - [Preface](#preface)
  - [Agent request contract (for AI agents/LLMs)](#agent-request-contract-for-ai-agentsllms)
  - [Architecture and package layout](#architecture-and-package-layout)
  - [Build and test](#build-and-test)
  - [Corpora](#corpora)
  - [Services](#services)
  - [Running a case](#running-a-case)
  - [Output comparison](#output-comparison)
  - [Outcomes and expectations](#outcomes-and-expectations)
  - [Reports](#reports)
  - [Continuous integration](#continuous-integration)
  - [Release process](#release-process)

## Preface

mapping-test-runner (`be.ugent.idlab.knows:mapping-test-runner`, command `mtr`) is a Java 21 command line tool that
checks RML mapping engines for conformance. It runs an engine's own command line on test cases in the kg-construct
format (a folder per case, a `metadata.csv` with the case list), judges the output as an RDF dataset, and renders the
result for people (markdown), for GitLab (JUnit XML) and for the RML implementation report (CSV).

The runner treats every engine as a black box: it needs a command line that takes a mapping and writes RDF. It runs the
engine as it is released, one process per case, and it contains no engine code. It runs when conformance is the
question: before a release, at the end of a phase, and for a change that targets conformance. Fast feedback while
developing comes from the engine's own tests.

Where things live:

- `README.md`: user-facing description of the commands and the file formats (engine file, overlay, expectations).
- `CHANGELOG.md`: Keep a Changelog format, Semantic Versioning.
- `pom.xml`: the Maven build; the `release` profile publishes the runnable jar to Maven Central.
- `src/main/java/be/ugent/idlab/knows/mtr/`: the source.
- `src/main/resources/corpora/`: the built-in corpora, an overlay per kg-construct suite, and their adaptation files;
  `proposed.yaml` and `proposed/` hold the cases the runner proposes upstream.
- `engines/`: the engine file of rmlmapper, a frozen engine. An engine that is developed keeps its engine file in its own
  repository (MappingWeaver: `conformance/mappingweaver.yaml`), so a change of its command line and of its expectations
  goes in one merge request.
- `src/test/java/be/ugent/idlab/knows/mtr/`: JUnit 5 tests, with a fake engine (`FakeEngine`) and corpus builders (`Fixture`).
- `spotbugs-exclude.xml`: the SpotBugs patterns that are accepted, with the reason.
- `.gitlab-ci.yml`: GitLab CI (CHANGELOG check, Javadoc check, tests, Maven Central deploy).
- `bump-version.sh`, `RELEASE.md`: the release helper and the release steps.

## Agent request contract (for AI agents/LLMs)

<!-- software-handbook contract: 2026-11-30 -->

Every implementation request handled by an AI agent/LLM follows these constraints:

- If the request is a feature or bugfix:
  - fix the specific failing case or issue named in the request;
  - preserve existing passing behavior unless explicitly asked not to;
  - cover the change with a test: extend an existing test where one fits, add one only where none does, and remove the tests of removed or deprecated behavior.
- Leave staging and committing to the maintainer. Edit staged files freely: the maintainer stages what they reviewed, so the unstaged diff shows the new changes.
- Make one coherent patch per request: everything the request needs (code, tests, docs, changelog) and nothing unrelated. A documentation error found along the way is fixed in the same patch.
- Leave the code leaner after every request: remove what the change makes redundant (duplicate tests, parameters and options that no longer do anything, helpers that duplicate each other, comments that only repeat the code), and reuse shared functionality instead of adding a local variant. Use compiler warnings (`mvn compile`), SpotBugs (`mvn compile spotbugs:check`, see Build and test) and IDE inspection to find unused code, and keep Javadoc valid, because CI runs a Javadoc check.
- Fix a transient environment problem (a stale PATH, a shell or editor that needs a restart) in the environment, by restarting or reconfiguring it; add no code that works around it.
- **Push back** when a request would violate an established principle (e.g. breaking test hermeticity). Explain the principle and suggest a documentation-only fix instead of silently implementing the harmful change.
- Keep necessary internal implementation guidance and rationale in the handbook; put end-user and developer-facing setup, usage and workflows in the README. Give each fact one home in the repo and cross-reference rather than duplicate it. Code and docs stand on their own: they reference published sources (such as specifications) and no planning notes or files outside the repo.
  - Update only the documentation affected by the change, integrated into the relevant existing section.
  - This contract holds only general rules for handling a request; project-specific guidance goes in the chapter on that topic.
- Do not stop at making tests green; align the implementation with the specification or intended design, and document necessary semantic rationale in the handbook.
- Update existing tests (code or fixtures) in the same patch when the change requires it, and list each update with its reason in the hand-over. Never weaken a test only to make it pass.
- Update `CHANGELOG.md` for every change when the project keeps one, internal ones included (tests, CI, refactoring, removed code): keep `## Unreleased` a short summary of what changed since the last release. A feature that is new since the last release is one Added line, which later fixes update instead of getting lines of their own. Each line covers one concern; changes of the same concern share a line (such as editorial changes, or updated dependency versions). A line states what is true now, without the old behavior; a fix that only removes a divergence that should not have existed (one part behaving unlike the rest) gets a few words in the line of its concern at most.
- Before handing over, review the patch as the maintainer would (correctness, leaner code and docs, changelog) and fix what you find, so the maintainer's review is the last round.
- Before a release, review everything changed since the previous release (the code for correctness, the documentation and changelog for accuracy and brevity), check the dependencies (undeclared, outdated, vulnerable, unreleased), and list the open items that change the released artifact, so they ship in this release.
- Hand over in one short message: what is ready (with a commit message), what needs the maintainer's judgement (each non-obvious removal or changed test, with its evidence), what was verified (commands and results), and the maintainer's next actions in order. Details belong in the changelog and docs.
- Check whether `README.md` needs updates for user-visible behavior or workflow changes, and update it when needed.
- Write documentation (this handbook, READMEs, `TODO.md`, `CHANGELOG.md`, code comments) as plain positive statements: say what is true and leave out the contrast ("X, not Y"). Keep a negative only when it is the point itself, such as a prohibition, a warning, or a known limitation. Break the lines of code comments and Markdown at sentence and clause boundaries; a line is as long as its clause.
- If there are difficulties during fulfillment, document them in the most appropriate existing handbook location (create a new chapter only when truly necessary) so future requests start with better context.
- A preference or principle that the maintainer states while handling a request is documented so that every later request follows it: a general one in this contract (and in the software-handbook skill it comes from), a project-specific one in the handbook chapter it belongs to. When it is unclear which, ask.
- When a request is a list of feedback (such as a `TODO.md`), clean up after handling it: remove the items that are done, keep every open item as a clear task (an open question or an offered follow-up is an open item), and remove temporary files created along the way.

## Architecture and package layout

All source is under `be.ugent.idlab.knows.mtr`. A run flows from `corpus` through `engine` and `compare` to `run`, and the
`report` package renders what `run` wrote.

| Package | Role |
| --- | --- |
| (root) | `Main` (the picocli root command `mtr`, exit status 2 for `MtrException`), `MtrException` (a usage or infrastructure error), `Version` (the build version, filtered into `mtr.properties`), `YamlConfig` (reads YAML and rejects unknown keys and duplicate keys), `CsvFiles` (opens the CSV files of `metadata.csv` and the expectations file), `Rer` (the error classes of the RER vocabulary and the errors of a report). |
| `cli` | One class per subcommand: `FetchCommand`, `RunCommand`, `ReportCommand`, `DiffCommand`, `CompareCommand`, `CompareOutputCommand`, `ExportCommand`. They parse options and call the other packages. |
| `corpus` | The case model: `Case` (a record built from a `metadata.csv` row and the overlay), `ExpectedOutput`, `CaseInput`, `Adaptation`, `StreamFeed` (the messages of a stream case), `Source`. `MetadataReader` and `OverlayReader` read the files; `Requirements` derives the services a mapping needs; `Corpus` loads a folder, selects cases by glob and checks that case folders and mappings exist; `Corpora` knows the built-in corpora, the cache, and fetches them. |
| `service` | `Service` (one service, reserved per case as a `Session` with placeholders and a feed), `ReservedService` (a service that serves one case at a time, its resource started at the first case), `Database` (MySQL, PostgreSQL or SQL Server in Docker through Testcontainers), `Kafka` (a broker in Docker), `WebSocket` (a server in the runner's JVM), `Services` (the services of a run by name, the internet among them). |
| `engine` | `EngineAdapter` (`name()`, `version()`, `run(RunRequest)` for a static case, `start(RunRequest)` for a stream case), `StreamRun` (a running engine: `ended()`, `stop()`), `RunRequest`, `RunResult` (`COMPLETED`, `FAILED`, `TIMEOUT`) and `CommandAdapter`, the only implementation: it runs a command template. |
| `compare` | `RdfFiles` (reads files and archives into a Jena dataset), `RdfFormats` (media types and extensions to syntaxes), `DatasetComparator` and `Comparison`. |
| `run` | `CaseRunner` (runs and judges one case, with its services reserved), `Runner` (several cases in parallel), `Outcome`, `Verdict`, `Expectation`, `Expectations`, `CaseResult`, `ErrorCheck`, `Report` and `ReportFiles` (`report.json`). |
| `report` | `MarkdownReport`, `JUnitReport`, `ReportDiff` (also behind `compare`), `ImplementationReport`. |

Design choices:

- **The case runner decides when a stream job is done.** `EngineAdapter.start` only starts the engine, and `StreamRun` only reports whether it ended and stops it, so every adapter gets the same stopping rule ([Running a case](#running-a-case)).
- **A service gets a stream's messages before the engine starts** (`Session.feed`), so no service has to know when an engine is ready to read ([Services](#services)).
- **One way to load a corpus.** `Corpus.load(dir, overlay)` loads a folder; `Corpora.load(name, cache, offline)` resolves a built-in name into its cache folder and overlay and then calls it.
- **Files are strict about their shape.** The YAML readers reject unknown and duplicate keys, the engine file rejects unknown placeholders, and `--set` rejects names the engine file does not define, so a typo fails at load time and never silently changes a run.
- **Records everywhere.** The model types are immutable records of immutable lists, so the SpotBugs `EI_EXPOSE_REP` patterns are excluded.
- **`report.json` is plain data** (Jackson on records): omitted fields read back as empty, and unknown fields are rejected, so a report from an incompatible runner fails loudly.

## Build and test

- `mvn verify` compiles, runs the unit and end-to-end tests and builds the runnable jar. The tests need no network and no Docker. They run in about half a minute, mostly in the end-to-end tests that start a JVM per case.
- `mvn test -Dtest=DatabaseTest,KafkaTest -Dmtr.docker=true` also starts the three databases and the Kafka broker in Docker, seeds the databases the way the io-registry cases do, and feeds Kafka the way a stream case does. It pulls about 2.5 GB of images the first time, so it runs only on request: after a change to `Database` or `Kafka`, and before a release.
- `mvn compile spotbugs:check` runs SpotBugs with `spotbugs-exclude.xml`. The excluded patterns are `EI_EXPOSE_REP` and `EI_EXPOSE_REP2` (records of immutable values) and `URF_UNREAD_FIELD` in `RunCommand` (picocli fills the option fields that start with a collection). No formatter is configured.
- `mvn -Prelease verify -DskipTests -Dgpg.skip` builds what a release deploys: the jar, the sources jar and the Javadoc jar. `mvn -Prelease javadoc:javadoc` is the Javadoc check of CI.
- The shade plugin replaces the main artifact by the shaded jar (`Main-Class` is `be.ugent.idlab.knows.mtr.Main`, `Multi-Release: true`, service files merged). A leftover `target/*-shaded.jar` is a build copy, which is not deployed. The deployed `pom.xml` is the dependency-reduced pom.
- Tests: `DatasetComparatorTest` (one test per comparison rule) and `RdfFilesTest` (every syntax, media types, compression) cover `compare`; `CorpusTest` covers the readers, including the upstream mistakes; `RequirementsTest` the derivation of services; `CorporaTest` the built-in overlays and `fetch`, against an HTTP server in the test that serves a GitHub-style archive; `CaseRunnerServicesTest` the reservation, seeding and placeholders with a stand-in database; `StreamCaseTest` the stream cases against the WebSocket server, with the fake engine as the stream job; `CommandAdapterTest`, `ExpectationsTest` and `ReportRenderingTest` cover their packages; `CommandLineTest` covers the exit statuses of the small commands; `RunCommandTest` runs `mtr run` on a corpus built in a temporary folder, with `FakeEngine`.
- `FakeEngine` (test sources) is an engine whose mapping is a script of directives (and `#` comments) (copy a file to the default output, write logical targets, fail, sleep, leave an `.inprogress` file, listen to a WebSocket server). The tests launch it through a command adapter file, with the JVM and the class folder of the running test as variables. `Fixture` writes small corpora.
- The build runs on Windows and Linux. `.gitattributes` keeps LF line endings in the repository.

## Corpora

The kg-construct suites are built in: `src/main/resources/corpora/<name>.yaml` is the overlay of each, and its `source`
pins the repository at a full commit (40 hexadecimal digits). The overlays are packaged in the jar, so a runner version
pins its corpora, and a pin bump is a one-line change whose coverage diff shows in the merge request. `Corpora` reads
them through the class path; inside the jar it opens the jar as a zip file system, so overlays and adaptation files are
ordinary `Path`s there too (the case runner copies adaptation files from it into the working copy).

`Corpora.fetch` downloads `<repo>/archive/<commit>.tar.gz` (GitHub's archive of a commit, whose entries start with one
top folder), unpacks the files under `source.path` into a temporary folder in the cache, and renames that folder to
`<cache>/<repository>@<commit>`. The cache therefore never holds a partial corpus, a folder that exists is complete,
and two runs that fetch at the same time both end with one complete folder. An archive entry that points outside its
folder fails the fetch. `Corpora.folder` normalizes the cache path first, because Linux resolves `..` on disk and fails
when the folder before it does not exist yet, while Windows removes `..` from the text of the path. The cache is `--cache`, else `$MTR_CACHE`, else `~/.cache/mapping-test-runner`; CI sets
`MTR_CACHE` inside the project, because GitLab caches only paths there. A built-in name on `--corpus` takes precedence
over a folder of that name.

`proposed` is the corpus of the cases the runner proposes upstream, while upstream lacks them. Its overlay has no
`source`, and its cases are in the jar (`corpora/proposed/`, with a `metadata.csv` in the format of the suite they are
proposed for), so `Corpora.load` reads them there and `fetch` has nothing to download. A case moves out once upstream
has it and the pin of its suite includes it. Its `metadata.csv` has rml-core's columns, `base_iri` included, and each
row gives the `specification` of its suite. It holds:

- the WebSocket case `RMLIOREGTC0013a` for rml-io-registry, in the form of its Kafka case `RMLIOREGTC0009a`, with two
  messages and an `@base` for its relative IRIs;
- the cases that update-plan's algebra and IR docs propose for rml-core, rml-io, rml-fnml and rml-lv, each with an id
  that upstream does not use yet, in the group of the cases it extends. They share one setup: the base IRI
  `http://example.com/`, one logical source per triples map (so triples maps over the same file and iterator have
  effectively equal logical sources), and the input file names that the suite's `make-metadata.py` recognizes (the
  rml-fnml proposal teaches it `data.json`), so a case moves upstream unchanged.

Choices per corpus (the overlays say what upstream lacks; everything else is derived):

- `rml-io` `RMLSTC0006a` names `$CONNECTIONDSN`, `$USERNAME` and `$PASSWORD` but no database and no `resource.sql`. Its adaptation adds a `resource.sql` that loads its `Friends.csv` into MySQL (`id` and `age` as `INTEGER`, so `age` maps to `xsd:integer` as the expected output says), and the overlay requires `mysql`. The engine infers the driver from the DSN.
- `rml-cc` resolves its relative templates against `http://example.com/base/` (rmlmapper's default) in its expected outputs, and names no base IRI in `metadata.csv`, so its overlay sets `defaults: {base-iri: …}`.
- `rml-io-registry` `RMLIOREGTC0011a` queries the live DBpedia endpoint, whose answers change, so it is deferred. `RMLIOREGTC0009a` (Kafka) and `RMLIOREGTC0010a` (MQTT) name their feed: `student.json` as one message on `topic`; the runner has no MQTT broker, so `0010a` is skipped. `RMLIOREGTC0005d` and `RMLIOREGTC0006d` have the mapping and data of MySQL's NULL case `RMLIOREGTC0004c`, but are flagged as error cases without an output (their titles are swapped with those of `0005c` and `0006c`, which read an invalid table); their adaptations make them positive cases with `0004c`'s output. `RMLIOREGTC0005e` ships MySQL's seed for PostgreSQL; its adaptation replaces the seed.
- `rml-io-registry` `RMLIOREGTC0001b`, `0002b` and `0003b` expect an error for a reference to a CSV column, JSON key or XML path that the record lacks, which the reference formulation texts of io-registry make NULL (2025-10; the error flags date from 2025-02). Each mapping's only object map reads that reference, so their adaptations make them positive cases with an empty output.
- `rml-core` `RMLTC0027b-JSON` expects IRIs with a space from an `rml:UnsafeIRI` template. `rml:UnsafeIRI` only skips the percent-encoding, and the term generation rules raise a data error for an invalid IRI as they do for `rml:IRI` (since rml-core `c0be2aa`, 2026-01; the case's output dates from 2025-10), so its adaptation makes it an error case.
- Expected outputs take canonical lexical forms (XML Schema 1.1), which RML-Core says an engine SHOULD give and the SQL section of rml-io-registry refers to.
  `rml-io-registry` `RMLIOREGTC0004o`, `0004t`, `0004w`, `0005o`, `0005t`, `0005w`, `0006t` and `0006w` expect SQL doubles in non-canonical forms, such as `20.0` and `1.65`,
  since rml-io-registry#37 moved them away from the canonical form;
  their adaptations give the canonical forms, such as `2.0E1` and `1.65E0`.
  A single-precision column (MySQL's `FLOAT`, PostgreSQL's and SQL Server's `REAL`) takes the canonical form of the decimal text its driver gives, such as `1.65E0` for MySQL's `Height`.
  An engine that keeps one non-canonical form per value fails these eight cases.
- Join values compare as SPARQL's `=` does, by their natural datatypes.
  `rml-core` `RMLTC0030c-JSON` and `RMLTC0030e-JSON` join the JSON number 100 to the string constant `"100"`, which are not equal,
  so their adaptations make the constant the number `100`; the expected outputs stay.
- `rml-io-registry` `RMLIOREGTC0012i` reads the columns `ID` and `Name` into `http://example.com/{ID}/{Name}`, with a class and `ex:id`, while its data has the columns `'id'`, `'name'` and `'age'` and its output has `http://example.org/{id}` with `foaf:name` and `foaf:age`;
  its adaptation gives the mapping that output, keeping the quote character it tests.
- `rml-io-registry` `RMLIOREGTC0008a` expects the JSON integers of `Friends.json` as plain literals, where the natural mapping gives `xsd:integer`, as `RMLIOREGTC0007a`'s output does for the same data;
  its adaptation types them.
- `rml-io-registry` `RMLIOREGTC0006h` is deferred, because no engine can pass it: it expects an error that SQL Server's case-insensitive default collation does not raise.
- An adaptation names its upstream pull request or issue (`issue`) once it is opened, and is deleted once the pin moves past the fix; a deferral names it in its reason.
- The upstream mistakes that need no overlay entry, because the runner tolerates them: `RMLIOREGTC0006c` is an error case that also names an output (judged by the error flag); rml-cc's remote `input1` describes an input, which the runner copies without reading its metadata.
- `report-module` is the `module_id` of the implementation report's `modules.csv` for the five suites listed there, else `null`.

## Services

`Requirements.derive` parses the mapping as Turtle (a mapping that does not parse needs nothing) and adds a service per
value: a `d2rq:jdbcDriver` or `d2rq:jdbcDSN` that starts with a MySQL, PostgreSQL or SQL Server driver class or JDBC
prefix, and a `dcat:downloadURL`, `dcat:accessURL`, `hctl:hasTarget`, `csvw:url` or `sd:endpoint` with an `http`,
`https`, `kafka`, `mqtt`, `ws` or `wss` scheme. RDF parsing keeps the derivation to the properties that describe access,
so an IRI template or a vocabulary IRI is never mistaken for a download. The overlay's `requires` adds to the derived
set; the case's list is sorted.

`Services.standard` holds one `Service` per name. `unavailable()` says why a service cannot be used (no Docker,
`--offline`, MQTT, which is out of scope), and the case is skipped with that reason. The Docker check (README:
Services) runs Testcontainers' own check, which starts its Ryuk container, and a probe container under one timeout,
because Testcontainers waits without a timeout on a Docker that answers its API but starts no container. `open(workDir)` reserves the service for
one case and returns a `Session` with the placeholders of the mapping; `Services.open` reserves a case's services in name
order, so cases that need several never wait for each other in a cycle. The session is held while the engine runs and
released before judging. A stream case hands its messages to the sessions (`Lease.feed`, one message per file of the
feed, read from the working copy) after the placeholders are filled in and before the engine starts.

`Database` starts its container through Testcontainers at the first case that needs it and stops it at the end of the
run. One case at a time holds it: the upstream seeds create tables with fixed names, so cases that share a database
cannot overlap. Before each case `Database` recreates the database (MySQL: drop and create `test`; PostgreSQL: drop and
create the `public` schema; SQL Server: drop and create `TestDB`, after closing other connections), then runs
`resource.sql`: Testcontainers' `ScriptUtils.splitSqlScript` splits it at `;` (outside quotes and comments), and the
statements run on the runner's own connection. (`ScriptUtils.executeDatabaseScript` with a `ContainerLessJdbcDelegate`
logs a `NullPointerException` at ERROR for every script, when it closes the delegate.) SQL Server's seeds put several
statements in one batch without `;` (the `EXEC sp_msforeachtable` lines), which T-SQL accepts. A seed that fails is a
`ServiceException`, and the case `failed`: the fault is in the case, and an overlay adaptation fixes it.

The stream services serve one case at a time, like a database: the upstream mappings name `localhost` and the
default port (`kafka://localhost/<topic>`), and the next case must not read the previous one's messages. The session's
placeholder is that prefix, `kafka://localhost/` or `ws://localhost/`, and its value is the address of the running
service, so a mapping reaches it on any port and host. `Database`, `Kafka` and `WebSocket` share this lifecycle through
`ReservedService`: the resource starts at the first case that needs it, a session holds the reservation, and the
resource stops at the end of the run.

- **`Kafka`** runs `apache/kafka` through Testcontainers, in the version of the Kafka client (`kafka.version`). A
  session deletes every topic; the feed creates the case's topic with one partition, so the messages keep their order
  (retrying while the broker still removes the previous case's topic of that name), and publishes them, waiting for
  each acknowledgement. The feed is on the topic before the engine starts. The runner cannot
  see when an engine has subscribed: Flink's `KafkaSource` assigns itself the partitions without joining a consumer
  group. Publishing first leaves no race, and the topic holds the whole stream of the case, which an engine reads from
  its start. The jar leaves out the Kafka client's compression codecs (zstd, lz4, snappy), since the feed is
  uncompressed.
- **`WebSocket`** is a plain `ws` Java-WebSocket server in the runner's JVM, so it needs no Docker. It listens on a
  free port of the loopback address, and the mapping names that address (`ws://127.0.0.1:<port>/`): `localhost` may
  resolve to IPv6 first. Every client that connects, on any path, gets the messages of the current feed as text frames,
  in order; the connection stays open. Closing the session closes the connections. A `wss` case would need TLS; no
  case has one.

Database facts the setup depends on:

- **Credentials.** The upstream mappings log in as `root` with an empty password (MySQL), `postgres` with an empty password or `password` (PostgreSQL; `RMLIOREGTC0005d` uses `password`), and `sa` with `YourSTRONG!Passw0rd;` (SQL Server; the `;` is part of the password). PostgreSQL uses trust authentication, so every password works; its container still gets a password, because the image refuses to start without one unless trust is set, and Testcontainers checks the connection with it.
- **SQL Server's database.** The seeds start with `USE TestDB`, and the engine must land in it too, so the engine's URL is the container URL plus `;databaseName=TestDB`. The container accepts the SQL Server Developer license (`acceptLicense()`), as rmlmapper's own tests do; the README says so.
- **Images** are pinned by major version (`mysql:8.4`, `postgres:17`, SQL Server `2022-latest`), so a new major version is a deliberate change.
- **JDBC drivers.** The runner seeds through JDBC and Testcontainers checks readiness through JDBC, so the jar contains the MySQL, PostgreSQL and SQL Server drivers. MySQL Connector/J is GPL with the Universal FOSS Exception, which allows its distribution with this MIT-licensed jar.
- `simplelogger.properties` sets the Testcontainers, docker-java, Kafka client and Java-WebSocket loggers to `warn`, so a run's stderr shows the progress lines.

## Running a case

`CaseRunner` runs one case; `Runner` runs a list of them on a thread pool (`--jobs`).

1. **Decide whether to run.** A case that the expectations mark `inapplicable` is not run. A case that the overlay defers, or whose service is unavailable, is skipped with the reason.
2. **Prepare the working copy** in `<run-dir>/<id>/work`: the case folder without any expected output file (the upstream ones and the adapted ones), then the adaptation files. An engine can never pass by leaving the expected file in place. The default output goes to `<run-dir>/<id>/out`, outside the working directory, so it cannot clash with the files of the case. Then **reserve the services** ([Services](#services)) and replace their placeholders in the working copy of the mapping, the longest name first (`$CONNECTIONDSN` before `CONNECTIONDSN`).
3. **Call the adapter** with the working directory as the current directory; a stream case first gets its feed, and then runs as described below. The serialization is `ntriples` for a case that expects an N-Triples default output and `nquads` otherwise; the default output file is `default.nt` or `default.nq` accordingly.
4. **Collect the output.** The default output is a file, or a folder whose regular files are concatenated recursively in sorted order, with a newline added after a part that lacks one (MappingWeaver's `toFile -o out` writes `out/<date-bucket>/part-…`). One engine run is one RDF document, so the concatenation is read as one document and a blank node label is shared across part files. Hidden and marker files (a name or folder starting with `.` or `_`, such as `_SUCCESS` or `.part-0.crc`) hold no output and are skipped, after the check for incomplete part files. An expected logical target is read from the working directory at its relative path. Files the engine wrote beyond these are listed in the report (at most 50), and are not judged.
5. **Judge** ([Outcomes and expectations](#outcomes-and-expectations)).

A **stream case** (a `stream` entry in the overlay) reads an unbounded source, so its engine runs until it is stopped.
The case runner starts it (`EngineAdapter.start`) and checks every 200 ms whether it ended and what it wrote: the size
of every file in the default output folder and of every expected logical target, read through an open channel (Windows
updates the size in a file's directory entry late while another process writes to it). Once output exists and stays
unchanged for the quiet period (`--stream-quiet`, 5 s by default), the engine is stopped and the output judged. A scan
that fails because the engine renamed a file meanwhile counts as no reading. An engine that ends by itself is judged by
its exit status, as a static run. Without output, or with output that still changes, the run ends at the timeout.

The runner judges only quiet output: output that matches early can still gain wrong or duplicate triples, which a stop
at the first match would never see. The quiet period starts once there is output, because a JVM engine such as
MappingWeaver needs seconds to start before it writes anything; a stream case that expected empty output would
therefore always reach the timeout, and no case does.

Stopping an engine (a stream case, a timeout, an interrupted run) asks the process to end and kills it, with its child
processes, after 5 s. The grace lets shutdown hooks complete the output, such as a file sink that commits its part
files on close; on Windows `Process.destroy` ends the process at once. A part file left unfinished makes the case
`error`, as for any case.

Rationale and details:

- A case id is also a folder name: the reader accepts letters, digits, `_`, `-` and `.` (not as the first character) and rejects any other id with a message that names the row.
- The command adapter runs the command without a shell, so no quoting rules apply. A `--set` value that names an existing file relative to the current directory becomes absolute: the command runs in the case's working copy, where `--set jar=engines/x.jar` would name nothing, and every error case would then pass on the engine's failure to start. Stdout and stderr go to `stdout.log` and `stderr.log` in the case folder; the failure message is the last 20 lines of stderr (at most 2000 characters).
- A run that is interrupted (the run stops because another case failed) also stops the engine and its child processes, then ends with an infrastructure error.
- The version command of an engine file must exit 0 within 30 s; its version is the first non-blank line of stdout (stderr is discarded). Otherwise loading the engine file fails with exit status 2.
- A run that exceeds the timeout is killed together with its child processes and reported as `timeout`, also for error cases: a missing failure report within the time is not an error report.
- A case folder or mapping that does not exist, a command that cannot start and an unreadable `metadata.csv` are infrastructure problems: the run stops with exit status 2.
- A leftover part file (`.inprogress` anywhere in the name, or `.pending` as the end) in the output folder or the working directory makes the case `error`. The engine reported success but did not leave complete output. The check applies to cases that expect output.
- An expected output file that is missing (upstream's `RMLIOREGTC0006c` names an `output.nq` that does not exist) or unreadable makes the case `failed` with a message that names the file. The fix is an overlay adaptation.
- An error case that also names an output (upstream's `RMLIOREGTC0006c`) is judged by the error flag; the named output is ignored.
- The duration in the report is the time of the engine run. Judging is not included.
- The upstream `metadata.csv` titles can arrive wrapped in a doubled pair of quotes; the reader removes one pair.

## Output comparison

`DatasetComparator` compares two Jena `DatasetGraph`s; `RdfFiles` produces them.

**Reading.** A file is read by its media type when that is an RDF syntax, else by its extension. `.gz`, `.zip`, `.tar.gz` (`.tgz`) and `.tar.xz` are unpacked first, and each entry is a document of its own, so blank nodes of different entries stay apart. An unknown syntax, a syntax error or a damaged archive (any `IOException` while unpacking) is an `RdfParseException`: only that case is `failed` in a run, and `compare-output` exits with status 2. A document is UTF-8, unless it starts with a UTF-16 byte order mark (rml-io's `RMLTTC0005b` expects a UTF-16 target): it is re-encoded as UTF-8 for the RDF parser, and malformed UTF-16 is an `RdfParseException`. RDF/XML goes to the XML parser as it is, since that parser reads the byte order mark and the encoding declaration itself. An empty or blank document is an empty dataset in every syntax. Blank node labels are not kept and nothing is skolemised. Relative IRIs resolve against `urn:x-mtr:base:`; syntax warnings are ignored and errors fail the read.

**Comparing.** The datasets are isomorphic when:

- named graphs match by name and the default graph only with the default graph;
- one blank node mapping holds across all graphs, blank graph names included;
- a blank node never matches an IRI or a literal;
- triple terms match structurally, blank nodes inside them included;
- literals match on lexical form and datatype exactly, language tags case-insensitively, base direction exactly;
- order and duplicates do not matter (a dataset is a set of quads); the number of repeated statements is reported per case, as input for deduplication work;
- an expected empty file matches an empty or missing actual file.

**How.** Quads without a blank node (also inside a triple term) are compared as sets, which gives the exact diff. The quads with blank nodes go to Jena's `IsoMatcher.isomorphicTuples`. The two parts are independent, because a blank node mapping sends a quad with blank nodes to another quad with blank nodes.

A failure carries a diff of at most 4000 characters: the missing and extra ground quads (at most 20 each, sorted, with a count), and for blank-node quads the counts per graph on each side plus up to three sample quads per side, with blank nodes renamed `b0`, `b1`, … in order of appearance.

What was found about Jena 6.2 (the version of the build), which the rules depend on. The tests of `compare` pin each of these, so a Jena upgrade that changes one fails them:

- **No canonicalisation on parse.** `"01"^^xsd:integer` keeps its lexical form, and an ill-typed literal parses. Literal equality is term equality, as the rules require. A plain literal and the same literal typed `xsd:string` are one term (RDF 1.1).
- **Language tags** are stored in canonical case, so tags that differ only in case are equal. A base direction (`"x"@ar--rtl`) parses and takes part in equality.
- **Triple terms.** Jena 6.2 follows RDF 1.2 (a triple term is a node with `isTripleTerm()`). N-Triples and N-Quads read `<<( s p o )>>` as an object only. The RDF-star form `<< s p o >>` is read by Turtle and TriG, where Jena creates a fresh blank node (the reifier) and the triple `reifier rdf:reifies <<( s p o )>>` (the quoted triple itself is asserted only when the data asserts it). Both sides of a comparison go through the same parser, so the encodings match.
- **`<< >>` in an `.nt` file.** The expected output of the rml-star suite is `.nt` with `<< s p o >>`, which Jena's N-Triples parser rejects. `RdfFiles` retries a failed N-Triples document as Turtle (N-Triples is a subset of Turtle) only when the document contains `<<`, and reports the N-Triples error when Turtle fails too. A Turtle file named `.nt` fails. N-Quads has no such fallback.
- **`IsoMatcher` treats a triple term as one node**, so it does not map blank nodes inside it: two datasets that differ only in the labels of such blank nodes come out different. `DatasetComparator` therefore encodes a triple term that holds a blank node as a fresh blank node plus one quad per component, in a marker graph; the matcher then maps the inner blank nodes together with the outer ones. Triple terms without blank nodes are compared as ordinary nodes.
- **N3.** `Lang.N3` uses the Turtle parser. Formulas (`{ … }`) and `=>` are errors, reported with the note that N3 is read as Turtle.
- **Speed.** `IsoMatcher` is simple and slow by its own description, which is why only the quads with blank nodes reach it. A very large output with many blank nodes can take long to compare.
- An upstream expected output that is not valid RDF fails the case with the parse error.

## Outcomes and expectations

| Outcome | When |
| --- | --- |
| `passed` | the outputs match, or an error case where the engine failed within the timeout |
| `failed` | the outputs differ, or an expected file is missing or unreadable, or the output is unreadable |
| `error` | not an error case, and the engine failed or crashed, or left an incomplete part file |
| `no-error` | an error case where the engine completed (empty output counts as completed) |
| `timeout` | the engine did not finish in time; for a stream case: no output, or output that still changed |
| `skipped` | a requirement is unavailable, or the overlay defers the case |
| `inapplicable` | the expectations declare the case out of scope; it is not run |

An error case passes when the engine reports a failure, whatever it wrote and whatever the failure was: the
specifications define no error kinds. The report keeps the failure message, so a reviewer can tell a mapping error from a
crash.

The overlays give every error case its expected error class of [RER](https://w3id.org/dre/rer) (`expected-error`), the
class a correct engine reports. `Rer` reads the vocabulary from its copy in the jar
(`src/main/resources/vocabularies/rer.ttl`, CC-BY 4.0), and an overlay that names no class below `rer:Error`, or names
one for a case that expects no error, is rejected. When an error case passes and the engine wrote a report at
`{report_file}`, `ErrorCheck` records the RER classes of the nodes the report links with `rer:hasError`, and whether
one of them is the expected class or a subclass of it. A reported superclass is a mismatch, since it names less than the case
expects, and an unreadable report counts as one without errors. The check is informative, so an engine without RER is
judged as before: the outcome and the verdict ignore it.

`expected-results.csv` (`testcase_id,status,notes`) lists known failures; an unlisted case is expected to pass. Only
`failed` and `inapplicable` are valid statuses, ids must be unique, and a listed id that is no case of the corpus gives a
warning (a stale entry).

`Expectation.verdict(outcome)` compares an outcome with the expectation:

| Expected | Outcome | Verdict |
| --- | --- | --- |
| `passed` | `passed` | met |
| `passed` | `failed`, `error`, `no-error`, `timeout` | regression |
| `failed` | `failed`, `error`, `no-error`, `timeout` | met |
| `failed` | `passed` | unexpected pass |
| any | `skipped`, `inapplicable` | met |

`mtr run` exits 1 on a regression, and on an unexpected pass unless `--unexpected-pass warn` is given. The default keeps
the expectations file true: a fix shows as a deleted line in the change that makes it. Jobs that cannot edit the file of
the engine they run use `warn`. Every case result records its expectation, notes, verdict, and whether an adaptation
changed the case.

## Reports

`report.json` holds the runner version, the engine (name, version, variant), the corpora (name, source with the pinned
commit, report module), the `--case` patterns of a partial run, and per case: outcome, expected status, notes, verdict,
adapted, deferred, engine duration, message, duplicate count, diff, extra files and the error check.

- **`report --md`** (`MarkdownReport`): passed out of total per corpus, then the cases that did not pass with their notes (the expectation notes, the reason of a skip, `adapted`, `regression`), then the checked error classes (how many match, and the mismatches), then the unexpected passes and the adapted cases. It is the text of a coverage document.
- **`report --junit`** (`JUnitReport`): one test suite per corpus. A passing case is a plain test case. A failure that its expectation lists is reported as skipped with the note, so the counts of GitLab match reality. A regression is a failure (an `error` outcome is an error), an unexpected pass is a failure, skips and inapplicable cases are skipped. Invalid XML characters in messages are dropped.
- **`diff a b --md`** (`ReportDiff`): the cases whose outcome changed, matched by corpus and id, with the cases only one report has. It is the coverage diff for a merge request description.
- **`compare a b`**: the same comparison, as an exit status: 0 when every case has the same outcome in both reports (two variants of an engine, for an optimizer rule switched on and off), 1 otherwise.
- **`export`** (`ImplementationReport`): the CSV for the implementation report, for the corpora whose overlay names a `report-module`. `passed` stays `passed`, `inapplicable` stays `inapplicable`, and `failed`, `error`, `no-error` and `timeout` become `failed`. Deferred cases are left out. The export refuses a partial run (`--case`), a report without a reported corpus, and a run with skips other than deferred cases, because the report would claim results that were never measured.

## Continuous integration

`.gitlab-ci.yml` has stages `lint`, `unittests` and `deploy`. The lint stage comes from the shared `rml/util/ci-templates`
project: a check that `CHANGELOG.md` changed, and a Javadoc check (`mvn javadoc:javadoc -Prelease`). The `Tests` job runs
`mvn verify` on `maven:3-eclipse-temurin-21` on every branch except `main`. The `Maven Central Deployment` job of the
templates runs on tags. `.m2/settings.xml` takes the Maven Central credentials from the CI variables
`MAVEN_REPO_USER` and `MAVEN_REPO_PASS`; the job imports the signing key from `GPG_SECRET_KEY`.

A conformance job in an engine's repository downloads the runner jar of a released version from Maven Central and runs
`mtr run` on the engine's own jar with `--set`, then `mtr report --junit` for GitLab's test report. It sets `MTR_CACHE`
to a cached folder in the project, and runs with Docker-in-Docker (`DOCKER_HOST`) for the database cases.

## Release process

Step-by-step instructions are in [RELEASE.md](RELEASE.md); this section explains the tooling.

The release is the runnable jar. The `release` profile in `pom.xml` adds the `central-publishing-maven-plugin`
(publishing id `central`, automatic publication), the sources jar, the Javadoc jar and GPG signing with the maintainers'
key. The project artifact is the shaded jar, so the file on Maven Central, `mapping-test-runner-<version>.jar`, runs with
`java -jar`.

`bump-version.sh` accepts a version `X.Y.Z` or `testrelease-*` and stops on any other format. It sets the version in
`pom.xml`, rewrites the `<version>…</version>` line of the Maven snippet in `README.md` (which therefore holds exactly one
such line), runs `changefrog` to turn `## Unreleased` into the version section, commits, pushes and tags `v<version>`
(a `testrelease-*` version gets a tag with that bare name), and then sets the next patch as `-SNAPSHOT` in a second commit.

`changefrog` also adds a link line for the new version at the end of `CHANGELOG.md`, a copy of the first link line it
finds there. `bump-version.sh` then rewrites that line to the changes since the previous release tag
(`…/compare/v<previous>...v<version>`), so the copied URL does not matter. `changefrog` fails with `Cannot read properties
of undefined (reading 'split')` when there is no link line yet, which is why the section and link of 0.1.0, the first
release, were written by hand.

A pushed tag runs the `Maven Central Deployment` job of the shared CI template, which runs
`mvn clean deploy -P release -DskipTests=true`.

The script needs the executable bit in Git (`git add --chmod=+x bump-version.sh`); `.gitattributes` keeps `*.sh` files on LF.
