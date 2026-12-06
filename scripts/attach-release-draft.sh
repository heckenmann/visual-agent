#!/usr/bin/env bash
# Attach verified files after the required release jobs pass.
# Reuse a matching draft or published release, or create a draft if none exists.
# Never publish a release or rewrite its metadata.
set -euo pipefail
assets_dir="${1:?Expected recipient asset directory}"
source scripts/upload-missing-release-assets.sh

verify_ref() {
  bash scripts/verify-release-ref.sh
}

find_release() {
  local releases
  # API failures are not equivalent to a missing release.
  releases="$(gh api --paginate "repos/$GH_REPO/releases?per_page=100" --jq '.[] | {id,tag_name}')" || return
  jq -sr --arg tag "$RELEASE_TAG" '
    [.[] | select(.tag_name == $tag)] |
    if length > 1 then error("Duplicate releases for tag") else .[0].id // empty end
  ' <<< "$releases"
}

bash scripts/release-tools.sh verify-assets --assets "$assets_dir"
verify_ref
prerelease=false
[[ "${RELEASE_TAG%%+*}" != *-* ]] || prerelease=true
release_id="$(find_release)"
if [[ -z "$release_id" ]]; then
  # If a maintainer publishes between lookup and draft creation, reuse that release.
  if ! gh release create "$RELEASE_TAG" --repo "$GH_REPO" --verify-tag --draft \
    --prerelease="$prerelease" --title "$RELEASE_TAG" --generate-notes; then
    echo 'Could not create a draft; checking whether the matching release appeared.' >&2
  fi
  release_id="$(find_release)"
  [[ -n "$release_id" ]] || { echo 'No matching release exists after draft creation.' >&2; exit 1; }
fi
release="$(gh api "repos/$GH_REPO/releases/$release_id")"
jq -e --arg tag "$RELEASE_TAG" --argjson prerelease "$prerelease" \
  '.tag_name == $tag and (.draft | type == "boolean") and .prerelease == $prerelease' <<< "$release" >/dev/null || {
  echo 'Release tag or stable/prerelease classification does not match the verified build.' >&2
  exit 1
}
upload_missing_release_assets "$assets_dir" "$release_id" verify_ref "$(jq -r '.immutable // false' <<< "$release")"
printf 'Release %s has all twelve verified assets.\n' "$RELEASE_TAG"
