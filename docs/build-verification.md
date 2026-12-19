# Build verification

Run `./gradlew check` for the canonical project quality gate. The named groups
below are entry points for targeted checks, not replacements for the full gate.
Individual failed tasks keep their file, module, or rule-specific diagnostics.

| Domain | Entry point | Existing rules retained |
| --- | --- | --- |
| Architecture | `architectureCheck` | Explicit project dependencies, Reactor isolation and autonomous Reactor contracts, application desktop API boundary |
| Kotlin source | `sourceQualityCheck` | KtLint formatting, KDoc, effective lines per file, unused declarations, production suppression policy |
| Build consistency | `buildConsistencyCheck` | Generated branding, centralized versions, JDK/toolchain and KtLint/compiler compatibility |
| Documentation | `documentationCheck` | Use-case consistency |
| Behavioral and coverage | `check`, `test` | All existing module checks and tests, release integration checks, 80% aggregate line coverage |
| Packaging | `verifyPackages`, platform and release workflow | Executable JAR and platform-specific launcher/package checks, with the existing platform restrictions |

The authoritative dependency allowlist is in `verifyModuleDependencies` in
the root build. In particular, UI depends on the protocol rather than
application implementation, and desktop is the composition layer. Add or
update a focused verification task, then attach it to the relevant domain;
keep module-local entry points in module `check` when needed. Add a regression
test before replacing an enforcement mechanism.

Platform-specific packaging stays separate; the ordinary module checks retain
their existing distribution metadata checks. The current source-based
architecture and Kotlin policy implementations are unchanged by this wiring.

## Kotlin file headers

Start each handwritten Kotlin source (`.kt`) with this ordinary block comment,
before file annotations, the package declaration or imports:

```kotlin
/*
 * SPDX-FileCopyrightText: 2026 heckenmann
 * SPDX-License-Identifier: MIT
 * Repository: https://github.com/heckenmann/danny
 */
```

This records the repository's MIT terms and provenance without duplicating
declaration KDoc. Keep purpose, behavior and regression explanations next to the
declarations they describe. Do not overwrite an existing third-party notice;
keep third-party and generated sources in their designated directories.

Run `./gradlew verifyKotlinFileHeaders` directly or through `check`. The
task scans all first-party Kotlin sources, including tests and build logic,
not only files changed in the current branch. It skips build output, generated,
vendor, vendored, and third-party directories and Gradle/IDE metadata. It does
not enforce prose or inspect KDoc.

## Kotlin complexity (Detekt)

The root `check` runs one Detekt analysis. Use `./gradlew :detekt` to run it on its own.
KtLint still checks formatting. The Detekt configuration is in
[`config/detekt/complexity.yml`](../config/detekt/complexity.yml).

- Scope: handwritten `.kt` files in the main and test Kotlin source sets of the application
  and Gradle subprojects. Build outputs, included build tooling and directories named
  `generated` are outside this source scan.
- Limits: cyclomatic complexity **14**, nested block depth **4**, and method length **60**.
  Compose uses the same limits; review of the inventory found substantive nesting and
  branching as well as long composables, so there is no blanket UI exemption.
- The Checkstyle report is at `build/reports/detekt/complexity.xml`. GitHub retains it as
  `detekt-complexity-report` when available. It includes the path, line and rule for new findings.

The [checked-in baseline](../config/detekt/complexity-baseline.xml) records only existing
findings: 96 cyclomatic complexity, 8 nested block depth, and 168 long methods on
the initial JDK 27 run. No manual suppressions were introduced. When fixing a finding,
remove its matching entry from the baseline and run `./gradlew check`. Do not regenerate the
baseline to make an unrelated change pass. If a deliberately reviewed rollout or rule
change needs a new baseline, use `./gradlew :detektBaseline` locally and inspect the XML
diff against the report before committing. CI does not regenerate the baseline.

## Public Kotlin KDoc (Detekt)

Detekt checks public classes, interfaces, objects, and functions in handwritten production
Kotlin, including default-public and nested declarations. It reads declaration visibility,
so private constructor properties do not hide public classes. Non-public declarations,
function overrides, test sources, and generated files are excluded from these KDoc rules.
Add KDoc to the declaration rather than adding a suppression or a baseline entry. Run
`./gradlew :detekt` to check locally. KtLint still handles formatting.

## Data-class KDoc (Detekt)

Detekt checks every handwritten Kotlin `data class` declaration and every property it
declares directly in production and test source sets. Each class needs a non-blank English
KDoc summary, including internal data classes. Each property needs its own non-blank English
description, either as a matching `@property` entry in the class KDoc or as KDoc directly
above the property. Class summaries do not document properties, and property tags do not
replace the class summary. Ordinary comments, empty tags, and tags for other properties do
not satisfy the rule. Generated sources are excluded from the Detekt source set. The rule
is blocking in `./gradlew check`. Run `./gradlew :detekt` locally to inspect findings.
