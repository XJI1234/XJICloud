#!/usr/bin/env bash
set -euo pipefail
# Only the two co-located processes share this per-start backup capability.
export XJI_BACKUP_CHANNEL="$(cat /proc/sys/kernel/random/uuid)"

# H2 automatic server mode otherwise requires the container hostname to resolve.
java -Dh2.bindAddress=127.0.0.1 -jar /app/manager.jar --spring.profiles.active=cloud \
  --spring.config.additional-location=file:/etc/xjicloud/eci-manager.yml &
manager_pid=$!
java -jar /app/backend.jar --spring.profiles.active=prod \
  --spring.config.additional-location=file:/etc/xjicloud/application-prod.yml &
backend_pid=$!

shutdown() {
  trap - TERM INT
  kill -TERM "$manager_pid" "$backend_pid" 2>/dev/null || true
  wait "$manager_pid" 2>/dev/null || true
  wait "$backend_pid" 2>/dev/null || true
}
trap 'shutdown; exit 143' TERM INT
set +e
wait -n "$manager_pid" "$backend_pid"
status=$?
set -e
shutdown
# A normally exited child is still a container failure: both services are required.
if [[ "$status" -eq 0 ]]; then exit 1; fi
exit "$status"
