#!/usr/bin/env bash
# PR의 출발 브랜치와 도착 브랜치가 .github/BRANCH_WORKFLOW.md 규칙에 맞는지 확인한다.
set -euo pipefail

base="${1:?base branch is required}"
head="${2:?head branch is required}"
name='[0-9]+/[a-z0-9][a-z0-9-]*'

case "$base" in
  main) allowed="^(dev|hotfix/${name})$" ;;
  dev) allowed="^(feat|fix|refactor|perf|test|docs|chore)/${name}$" ;;
  *) echo "ERROR: PR은 dev 또는 main으로만 엽니다: ${base}"; exit 1 ;;
esac

if [[ "$head" =~ $allowed ]]; then
  echo "OK: ${head} -> ${base}"
else
  echo "ERROR: ${head} -> ${base} 는 허용하지 않습니다. .github/BRANCH_WORKFLOW.md를 확인하세요."
  exit 1
fi
