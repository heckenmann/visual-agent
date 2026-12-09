#!/usr/bin/env bash
# Shared helper for normal release attachment and manual recovery.
# Upload only missing files and verify their size and SHA-256 on GitHub.
# Never overwrite an uploaded file.
upload_missing_release_assets() {
  local assets_dir="$1" release_id="$2" verify_ref="$3" immutable="$4"
  local remote_assets file name records count id size digest
  local -a missing placeholders
  remote_assets="$(gh api --paginate --slurp "repos/$GH_REPO/releases/$release_id/assets?per_page=100")"
  missing=()
  placeholders=()
  while IFS= read -r file; do
    name="$(basename "$file")"
    records="$(jq -c --arg name "$name" '[.[][] | select(.name == $name)]' <<< "$remote_assets")"
    count="$(jq length <<< "$records")"
    if [[ "$count" == 0 ]]; then
      missing+=("$file")
      continue
    fi
    [[ "$count" == 1 ]] || { echo "Duplicate release asset: $name" >&2; exit 1; }
    if id="$(jq -er '.[0] | select(.state == "starter" and .size == 0) | .id' <<< "$records")"; then
      placeholders+=("$id")
      missing+=("$file")
      continue
    fi
    size="$(stat -c '%s' "$file" 2>/dev/null || stat -f '%z' "$file")"
    digest="sha256:$(sha256sum "$file" | cut -d ' ' -f 1)"
    jq -e --argjson size "$size" --arg digest "$digest" \
      '.[0].state == "uploaded" and .[0].size == $size and .[0].digest == $digest' <<< "$records" >/dev/null || {
      echo "Release asset differs from this verified build; refusing to replace it: $name" >&2
      exit 1
    }
  done < <(find "$assets_dir" -maxdepth 1 -type f -print | sort)

  if ((${#missing[@]})); then
    "$verify_ref"
    if [[ "$immutable" == true ]]; then
      echo 'Immutable releases must have all verified assets before publication.' >&2
      return 1
    fi
    # macOS Bash 3.2 treats expansion of an empty array as unset under nounset.
    if ((${#placeholders[@]})); then
      for id in "${placeholders[@]}"; do
        gh api -X DELETE "repos/$GH_REPO/releases/assets/$id"
      done
    fi
    gh release upload "$RELEASE_TAG" "${missing[@]}" --repo "$GH_REPO"
  fi
  gh api --paginate --slurp "repos/$GH_REPO/releases/$release_id/assets?per_page=100" | bash scripts/release-tools.sh verify-assets --assets "$assets_dir" --uploaded
}
