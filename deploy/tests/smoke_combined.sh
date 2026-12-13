#!/usr/bin/env bash
# Isolated Docker smoke test. Uses throwaway credentials, ports and data only.
set -euo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
TEST_ROOT="$(mktemp -d /tmp/xji-combined-smoke.XXXXXX)"
SUFFIX="$$"
PG="xji-smoke-pg-$SUFFIX"
REDIS="xji-smoke-redis-$SUFFIX"
PROJECT="xji-smoke-$SUFFIX"
export CONFIG_DIR="$TEST_ROOT/config" DATA_DIR="$TEST_ROOT/data"
export BACKEND_IMAGE="${BACKEND_IMAGE:-xjicloud-backend:local-test}"
export COMPOSE_PROJECT_NAME="$PROJECT"
# Reproduce hosts whose hostname has no DNS or /etc/hosts entry. H2 must still
# start its automatic server on loopback, including after a container restart.
printf '127.0.0.1 localhost\n' > "$TEST_ROOT/hosts"
printf 'nameserver 127.0.0.1\noptions timeout:1 attempts:1\n' > "$TEST_ROOT/resolv.conf"
cat > "$TEST_ROOT/hostname-override.yml" <<EOF
services:
  backend:
    volumes:
      - $TEST_ROOT/hosts:/etc/hosts:ro
      - $TEST_ROOT/resolv.conf:/etc/resolv.conf:ro
EOF
COMPOSE=(docker compose -f "$ROOT/deploy/docker-compose.prod.yml" -f "$TEST_ROOT/hostname-override.yml")
python3 - <<'PY'
import socket
for port in (35432, 36379, 38080, 38081):
    with socket.socket() as sock:
        try:
            sock.bind(('127.0.0.1', port))
        except OSError as exc:
            raise SystemExit(f'Smoke test port {port} is unavailable: {exc}')
PY
cleanup() {
  "${COMPOSE[@]}" down >/dev/null 2>&1 || true
  docker rm -f "$PG" "$REDIS" >/dev/null 2>&1 || true
  rm -rf -- "$TEST_ROOT"
}
trap cleanup EXIT
mkdir -p "$CONFIG_DIR" "$DATA_DIR/eci-manager"

docker run -d --name "$PG" --network host -e POSTGRES_USER=xji_smoke -e POSTGRES_DB=xji_smoke \
  -e POSTGRES_PASSWORD=xji-smoke-password docker.1ms.run/library/postgres:16-alpine \
  -c listen_addresses=127.0.0.1 -p 35432 >/dev/null
docker run -d --name "$REDIS" --network host docker.m.daocloud.io/library/redis:7-alpine \
  redis-server --bind 127.0.0.1 --port 36379 --save '' --appendonly no >/dev/null
for i in {1..60}; do
  if docker exec "$PG" pg_isready -h 127.0.0.1 -p 35432 -U xji_smoke >/dev/null 2>&1 && \
     docker exec "$REDIS" redis-cli -p 36379 ping 2>/dev/null | grep -qx PONG; then break; fi
  sleep 1
done

cd "$ROOT"
python3 - <<'PY'
import importlib.util, os, pathlib, yaml
spec = importlib.util.spec_from_file_location('cfg', 'deploy/backend_config.py')
cfg = importlib.util.module_from_spec(spec); spec.loader.exec_module(cfg)
d = cfg.load_yaml(cfg.TEMPLATE)
values = {'spring.datasource.url': 'jdbc:postgresql://127.0.0.1:35432/xji_smoke',
          'spring.datasource.username': 'xji_smoke', 'spring.datasource.password': 'xji-smoke-password',
          'spring.data.redis.port': 36379, 'server.port': 38080,
          'xjicloud.eci-manager.base-url': 'http://127.0.0.1:38081',
          'xjicloud.eci-manager.api-key': 'smoke-test-manager-key-at-least-32-bytes',
          'xjicloud.deployment.manager.region-id': 'cn-shanghai',
          'xjicloud.jwt.secret': 'smoke-test-jwt-secret-at-least-32-bytes',
          'xjicloud.worker.shared-secret': 'smoke-test-worker-secret-at-least-24-bytes',
          'xjicloud.admin.default-password': 'smoke-admin-password',
          'xjicloud.storage.root': os.environ['DATA_DIR']}
for key, value in values.items(): cfg.set_value(d, key, value)
cfg.validate_config(d)
manager = cfg.manager_config(d); manager['eci']['mock'] = True
p = pathlib.Path(os.environ['CONFIG_DIR'])
(p / 'application-prod.yml').write_text(yaml.safe_dump(d, allow_unicode=True))
(p / 'eci-manager.yml').write_text(yaml.safe_dump(manager, allow_unicode=True))
PY
"${COMPOSE[@]}" up -d
"${COMPOSE[@]}" exec -T backend sh -c 'command -v getent >/dev/null && command -v hostname >/dev/null'
if "${COMPOSE[@]}" exec -T backend sh -c 'getent hosts "$(hostname)" >/dev/null 2>&1'; then
  echo 'Smoke test requires the container hostname to be unresolvable' >&2
  exit 1
fi
for i in {1..120}; do
  if curl -fsS --max-time 2 http://127.0.0.1:38080/actuator/health >/dev/null 2>&1 && \
     curl -fsS --max-time 2 http://127.0.0.1:38081/actuator/health >/dev/null 2>&1; then break; fi
  if ! "${COMPOSE[@]}" ps --status running -q | grep -q .; then
    "${COMPOSE[@]}" logs --tail=300
    exit 1
  fi
  sleep 1
done
curl -fsS http://127.0.0.1:38080/actuator/health
curl -fsS http://127.0.0.1:38081/actuator/health
curl -fsS -H 'X-Api-Key: smoke-test-manager-key-at-least-32-bytes' http://127.0.0.1:38081/api/v1/eci/meta | \
  python3 -c 'import json,sys; d=json.load(sys.stdin)["data"]; assert d["mock"] and d["regionId"] == "cn-shanghai" and d["ossConfigured"]'
TOKEN="$(curl --retry 5 --retry-all-errors --retry-delay 1 -fsS -H 'Content-Type: application/json' -d '{"username":"admin","password":"smoke-admin-password"}' http://127.0.0.1:38080/api/v1/admin/auth/login | python3 -c 'import json,sys; print(json.load(sys.stdin)["data"]["token"])')"
curl -fsS -H "Authorization: Bearer $TOKEN" http://127.0.0.1:38080/api/v1/admin/autodl/diagnostics | \
  python3 -c 'import json,sys; assert json.load(sys.stdin)["data"]["eciManagerReachable"]'
curl -fsS -X PUT -H 'Content-Type: application/json' -H 'X-Api-Key: smoke-test-manager-key-at-least-32-bytes' \
  -d '{"ECI_REGION_ID":"cn-beijing"}' http://127.0.0.1:38081/api/v1/eci/runtime-config/network >/dev/null
python3 deploy/tests/backup_roundtrip.py
test -f "$DATA_DIR/eci-manager/eci-manager.mv.db"
"${COMPOSE[@]}" restart
for i in {1..120}; do
  if curl -fsS --max-time 2 http://127.0.0.1:38080/actuator/health >/dev/null 2>&1 && \
     curl -fsS --max-time 2 http://127.0.0.1:38081/actuator/health >/dev/null 2>&1; then break; fi
  sleep 1
done
curl -fsS http://127.0.0.1:38080/actuator/health >/dev/null
curl -fsS http://127.0.0.1:38081/actuator/health >/dev/null
curl -fsS -H 'X-Api-Key: smoke-test-manager-key-at-least-32-bytes' http://127.0.0.1:38081/api/v1/eci/meta | \
  python3 -c 'import json,sys; assert json.load(sys.stdin)["data"]["regionId"] == "cn-beijing"'
echo 'Combined backend startup and restart smoke test passed.'
