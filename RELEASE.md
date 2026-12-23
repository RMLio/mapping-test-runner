# Releasing mapping-test-runner

Step-by-step instructions for publishing a release. [HANDBOOK.md](HANDBOOK.md) (Release process) explains how the tooling works.

## Before you start

- Everything changed since the previous release is reviewed: the code for correctness, and the documentation and changelog for accuracy and brevity.
- bash (Git Bash on Windows), Maven, Java 21 or later, and `changefrog` (`npm install -g changefrog`), which writes the version section of `CHANGELOG.md`.
- Push access to `origin` (https://gitlab.ilabt.imec.be/rml/util/mapping-test-runner).
- You are on `development`, up to date with `origin/development`, with a clean working tree.
- The dependencies are releases, not `-SNAPSHOT`s: `bump-version.sh` stops otherwise.
- The tests pass: `mvn verify` (see HANDBOOK, Build and test).
- `## Unreleased` in `CHANGELOG.md` lists everything since the last release.
- Pick the version (`X.Y.Z`) with [Semantic Versioning](https://semver.org/). `pom.xml` holds the next patch as `<version>-SNAPSHOT`: release that patch, or a higher minor or major version when the changelog has new features or breaking changes.

## Release

1. Run `./bump-version.sh <version>` and answer `y` to both questions. The script
   - sets the version in `pom.xml` and the version in `README.md`, and stops on a `-SNAPSHOT` dependency;
   - turns `## Unreleased` into the version section of `CHANGELOG.md`;
   - commits "Update version to <version>", pushes `development`, and creates and pushes the tag `v<version>`;
   - moves `pom.xml` to the next patch `-SNAPSHOT`, and commits and pushes "Prepare for next development cycle";
   - moves `main` to the release, as a fast-forward: `main` always points at the latest release.
2. The tag pipeline (https://gitlab.ilabt.imec.be/rml/util/mapping-test-runner/-/pipelines) runs the `Maven Central Deployment` job, which builds the release with the `release` Maven profile, signs it and deploys it to Maven Central. The plain jar appears at https://repo1.maven.org/maven2/be/ugent/idlab/knows/mapping-test-runner/<version>/ (this can take up to an hour). The `Github Release` job builds the runnable jar and attaches it to the GitHub release: https://github.com/RMLio/mapping-test-runner/releases/download/v<version>/mapping-test-runner-<version>-all.jar.

## After the release

- GitLab mirrors the branches and tags to GitHub (https://github.com/RMLio/mapping-test-runner); check that the tag is there.
- Download the runnable jar from the GitHub release and check it: `java -jar mapping-test-runner-<version>-all.jar --version` prints `mtr <version>`.
- Update the consumers: the conformance job of each engine names the runner version it downloads. Set it to the new release, one MR per repo.

## When something goes wrong

- The script stops at the first failing command. When it stops before pushing, fix the cause, discard its changes (`git reset --hard origin/development`) and run it again. When it stops between pushing `development` and pushing the tag, finish by hand: create and push the tag on the version commit, then set the next `-SNAPSHOT` (`mvn versions:set -DnewVersion=<next>-SNAPSHOT -DgenerateBackupPoms=false`), commit and push, and move `main` as below.
- When the tag exists locally but was not pushed, push it (`git push origin v<version>`), then set the next `-SNAPSHOT` by hand as above, and move `main` as below.
- When only moving `main` failed, move it by hand: `git push origin v<version>^{commit}:main`. It fails when `main` has commits that are not in the release.
- Once the tag is pushed, keep it: fix the cause and retry the failed pipeline job. When the released code itself is broken, release the next patch version.
