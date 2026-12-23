#!/usr/bin/env bash
# Checks only what this branch changed, instead of the whole suite: the changed modules' JVM tests,
# lint and ktlint, plus detekt, the architecture guards and the repo-wide guards in :core:testing and
# :core:analytics.
# CI still runs everything on the pull request.
#
#   scripts/check-changed.sh                 changes since origin/master, uncommitted ones included
#   scripts/check-changed.sh --users         also run the tests of modules that use a changed module directly
#   scripts/check-changed.sh --base <ref>    compare with another branch or commit
#   scripts/check-changed.sh --print         only show the Gradle command
#
# GRADLE_CMD replaces ./gradlew, for example with a wrapper that queues builds.
set -euo pipefail

cd "$(git rev-parse --show-toplevel)"
base=origin/master users=false print=false
while [ $# -gt 0 ]; do
  case "$1" in
    --users) users=true ;;
    --print) print=true ;;
    --base) base="${2:?--base needs a branch or commit}"; shift ;;
    -h | --help) sed -n '2,/^set -/p' "$0" | sed -e '/^set -/d' -e 's/^# \{0,1\}//'; exit 0 ;;
    *) echo "Unknown option: $1 (try --help)" >&2; exit 2 ;;
  esac
  shift
done

fork="$(git merge-base "$base" HEAD)"
# A moved file counts for the module it left too.
files="$({ git -c core.quotePath=false diff --no-renames --name-only "$fork"
  git -c core.quotePath=false ls-files --others --exclude-standard; } | sort -u)"
modules="$(grep -oE 'include\("[^"]+"\)' settings.gradle.kts | sed -E 's/include\("(.*)"\)/\1/')"

# A module's folder is its path: :core:model lives in core/model.
folder() { local path="${1#:}"; echo "${path//://}"; }

changed=()
for module in $modules; do
  if grep -qE "^$(folder "$module")/(src/|schemas/|build\.gradle\.kts$)" <<< "$files"; then changed+=("$module"); fi
done

tests=(":core:testing" ":core:analytics")
for module in ${changed[@]+"${changed[@]}"}; do
  tests+=("$module")
  if $users; then
    accessor="projects${module//:/.}"
    for user in $modules; do
      if grep -qF -e "($accessor)" -e "(\"$module\")" "$(folder "$user")/build.gradle.kts"; then tests+=("$user"); fi
    done
  fi
done

tasks=(detekt)
while read -r module; do tasks+=("$module:testDebugUnitTest"); done < <(printf '%s\n' "${tests[@]}" | sort -u)
for module in ${changed[@]+"${changed[@]}"}; do tasks+=("$module:lintDebug" "$module:ktlintCheck"); done

if grep -qE '^(build\.gradle\.kts|settings\.gradle\.kts|gradle\.properties|gradle/)' <<< "$files"; then
  echo "Shared build files changed: this checks the changed modules only; CI covers the rest."
fi
echo "Changed modules: ${changed[*]:-none}"
echo "${GRADLE_CMD:-./gradlew} ${tasks[*]} --continue"
if $print; then exit 0; fi

bash scripts/ci/check-feature-no-boxlore-database.sh
bash scripts/ci/check-feature-no-posthog.sh
# GRADLE_CMD may carry its own arguments, so it is split into words.
# shellcheck disable=SC2086
exec ${GRADLE_CMD:-./gradlew} "${tasks[@]}" --continue
