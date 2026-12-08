#!/usr/bin/env bash
set -euo pipefail

# A later commit at the same version must never replace an existing release.
tag_commit="$(git rev-parse -q --verify "refs/tags/$VERSION^{commit}" || true)"
if [[ -n "$tag_commit" && "$tag_commit" != "$GITHUB_SHA" ]]; then
  if gh release view "$VERSION" >/dev/null 2>&1; then
    echo "Release $VERSION already exists; bump version in gradle.properties to publish again."
    exit 0
  fi
  echo "::error::Tag $VERSION points to another commit. Bump version before releasing."
  exit 1
fi

assets=("build/libs/LiteLib-$VERSION.jar"
        "build/libs/LiteLib-$VERSION-sources.jar"
        "build/libs/LiteLib-$VERSION-javadoc.jar"
        build/libs/SHA256SUMS)
for asset in "${assets[@]}"; do
  if [[ ! -f "$asset" ]]; then
    echo "::error::Missing release artifact: $asset"
    exit 1
  fi
done

if release_state="$(gh release view "$VERSION" --json isDraft,targetCommitish \
    --jq '[.isDraft, .targetCommitish] | @tsv' 2>/dev/null)"; then
  IFS=$'\t' read -r release_draft release_target <<< "$release_state"
  if [[ "$release_draft" == "false" ]]; then
    echo "Release $VERSION is already published."
    exit 0
  fi
  if [[ "$release_draft" != "true" ||
        ( "$tag_commit" != "$GITHUB_SHA" && "$release_target" != "$GITHUB_SHA" ) ]]; then
    echo "::error::Cannot verify that the existing release belongs to this commit."
    exit 1
  fi
  # A draft may not have a tag yet; its explicit target must still be this commit.
  gh release upload "$VERSION" "${assets[@]}" --clobber
else
  flags=()
  if [[ "$PRERELEASE" == "true" ]]; then flags+=(--prerelease); fi
  gh release create "$VERSION" "${assets[@]}" --target "$GITHUB_SHA" \
    --title "LiteLib $VERSION" --generate-notes --draft "${flags[@]}"
fi
gh release edit "$VERSION" --draft=false
