#!/usr/bin/env bash
cd "$(dirname "$0")" || exit 1
echo 'This deletes the local Ship Risk Radar database and, if you use it, everything saved in Metabase. Then it starts again.'
printf 'Type y to continue: '
read -r answer
case $answer in
  y|Y) docker compose --profile bi down -v && exec ./start.sh ;;
  *) echo 'Cancelled. Nothing was changed.' ;;
esac
