# UC 0000155: Prepare Verified Release Files

## Goal

Attach all twelve verified recipient files after creation of a version tag.
Maintainers can publish after draft preparation, or publish a mutable release
while creating its new tag in GitHub and let the build attach the files.

## Preconditions

- The original push creates the exact `v`-prefixed SemVer tag without force or deletion, and its commit is contained in `master`.
- Every required job in the same release workflow run has succeeded.

## Main Flow

1. The attachment job checks that the remote tag still resolves to the exact build commit.
2. It downloads the ten packages and two recipient archives from this same run.
3. It rejects missing, empty, extra, linked, corrupt or review-only recipient files.
4. It creates a draft if no release exists, or reuses the matching draft or published release without changing the existing title or notes. Prerelease flags must match the SemVer prerelease suffix; build metadata alone does not indicate a prerelease.
5. It adds only missing verified files and preserves matching existing files and unrelated assets. Conflicting files stop attachment without being replaced.
6. It reads all pages of uploaded asset metadata and compares the twelve files' states, sizes, and SHA-256 digests with the build. Missing, partial, duplicate or changed uploads fail the job.
7. For a draft, the maintainer inspects the files and clicks **Publish release**. A mutable release may already be public. An immutable release needs all assets before publication. Automation never publishes.

## Failure Flow

Failed required jobs prevent attachment. Tag movement, a commit outside
master, invalid assets, API failures, or conflicting release classification
stop attachment. If an older run failed only at the former draft-only guard,
the maintainer may dispatch **Recover verified assets for published release** with
the source run ID. That Action accepts only a completed tag-push run where source,
quality, packaging, legal/source-material and smoke jobs all succeeded and the
draft attachment step failed for the published-state guard. It revalidates the tag,
downloads only that run's assets, appends missing verified files without replacing
mismatched public assets, and verifies the final remote files. It never changes the
release's published status, notes or unrelated assets. No local upload is used.

A partial upload can be retried through the same recovery Action while its source
artifacts remain available. The tag must still point to the verified commit in
`master`. These technical checks do not determine legal clearance; see open issue
#410.

## Tool Calls

- None.

## Code Entry Points

- `.github/workflows/release.yml`
- `.github/workflows/recover-published-release-assets.yml`
- `scripts/verify-release-ref.sh`
- `scripts/attach-release-draft.sh`
- `scripts/attach-published-release-assets.sh`
- `scripts/upload-missing-release-assets.sh`
- `scripts/release-tools.sh` (`verify-assets`, built by `:release-tools:installDist`)
