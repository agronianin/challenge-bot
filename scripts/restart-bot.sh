#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "${SCRIPT_DIR}/.." && pwd)"

cd "${REPO_ROOT}"
if [[ "${1:-}" == --no-build && "$#" -eq 1 ]]; then
  build_option=--no-build
elif [[ "$#" -eq 0 ]]; then
  build_option=--build
else
  echo "Использование: ./scripts/restart-bot.sh [--no-build]" >&2
  exit 1
fi

umask 077
mkdir -p .local/data .local/logs

if [[ ! -s .local/data/challenge.sqlite && "${ALLOW_EMPTY_SQLITE:-0}" != 1 ]]; then
  project="$(./scripts/compose.sh config --format json | python3 -c 'import json, sys; print(json.load(sys.stdin)["name"])')"
  legacy_volumes="$(docker volume ls -q --filter "label=com.docker.compose.project=${project}" --filter label=com.docker.compose.volume=pgdata)"
  if [[ -n "${legacy_volumes}" ]]; then
    echo "Найден volume PostgreSQL этого проекта. Сначала перенесите данные или подтвердите чистый запуск после проверки." >&2
    exit 1
  fi
fi

./scripts/compose.sh up -d "${build_option}" bot
