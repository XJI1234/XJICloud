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
python3 - <<'PY'
import socket
for port in (15432, 16379, 18080, 18081):
    with socket.socket() as sock:
        try:
            sock.bind(('127.0.0.1', port))
        except OSError as exc:
            raise SystemExit(f'Smoke test port {port} is unavailable: {exc}')
PY
cleanup() {
  docker compose -f "$ROOT/deploy/docker-compose.prod.yml" down >/dev/null 2>&1 || true
  docker rm -f "$PG" "$REDIS" >/dev/null 2>&1 || true
  rm -rf -- "$TEST_ROOT"
}
trap cleanup EXIT
mkdir -p "$CONFIG_DIR" "$DATA_DIR/eci-manager"

docker run -d --name "$PG" --network host -e POSTGRES_USER=xji_smoke -e POSTGRES_DB=xji_smoke \
  -e POSTGRES_PASSWORD=xji-smoke-password docker.1ms.run/library/postgres:16-alpine \
  -p 15432 >/dev/null
docker run -d --name "$REDIS" --network host docker.m.daocloud.io/library/redis:7-alpine \
  redis-server --port 16379 --save '' --appendonly no >/dev/null
for i in {1..60}; do
  if docker exec "$PG" pg_isready -h 127.0.0.1 -p 15432 -U xji_smoke >/dev/null 2>&1 && \
     docker exec "$REDIS" redis-cli -p 16379 ping 2>/dev/null | grep -qx PONG; then break; fi
  sleep 1
done

cd "$ROOT"
python3 - <<'PY'
import importlib.util, os, pathlib, yaml
spec = importlib.util.spec_from_file_location('cfg', 'deploy/backend_config.py')
cfg = importlib.util.module_from_spec(spec); spec.loader.exec_module(cfg)
d = cfg.load_yaml(cfg.TEMPLATE)
values = {'spring.datasource.url': 'jdbc:postgresql://127.0.0.1:15432/xji_smoke',
          'spring.datasource.username': 'xji_smoke', 'spring.datasource.password': 'xji-smoke-password',
          'spring.data.redis.port': 16379, 'server.port': 18080,
          'xjicloud.eci-manager.base-url': 'http://127.0.0.1:18081',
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
docker compose -f deploy/docker-compose.prod.yml up -d
for i in {1..120}; do
  if curl -fsS --max-time 2 http://127.0.0.1:18080/actuator/health >/dev/null 2>&1 && \
     curl -fsS --max-time 2 http://127.0.0.1:18081/actuator/health >/dev/null 2>&1; then break; fi
  if ! docker compose -f deploy/docker-compose.prod.yml ps --status running -q | grep -q .; then
    docker compose -f deploy/docker-compose.prod.yml logs --tail=300
    exit 1
  fi
  sleep 1
done
curl -fsS http://127.0.0.1:18080/actuator/health
curl -fsS http://127.0.0.1:18081/actuator/health
curl -fsS -H 'X-Api-Key: smoke-test-manager-key-at-least-32-bytes' http://127.0.0.1:18081/api/v1/eci/meta | \
  python3 -c 'import json,sys; d=json.load(sys.stdin)["data"]; assert d["mock"] and d["regionId"] == "cn-shanghai" and d["ossConfigured"]'
TOKEN="$(curl -fsS -H 'Content-Type: application/json' -d '{"username":"admin","password":"smoke-admin-password"}' http://127.0.0.1:18080/api/v1/admin/auth/login | python3 -c 'import json,sys; print(json.load(sys.stdin)["data"]["token"])')"
curl -fsS -H "Authorization: Bearer $TOKEN" http://127.0.0.1:18080/api/v1/admin/autodl/diagnostics | \
  python3 -c 'import json,sys; assert json.load(sys.stdin)["data"]["eciManagerReachable"]'
curl -fsS -X PUT -H 'Content-Type: application/json' -H 'X-Api-Key: smoke-test-manager-key-at-least-32-bytes' \
  -d '{"ECI_REGION_ID":"cn-beijing"}' http://127.0.0.1:18081/api/v1/eci/runtime-config/network >/dev/null
test -f "$DATA_DIR/eci-manager/eci-manager.mv.db"
docker compose -f deploy/docker-compose.prod.yml restart
for i in {1..120}; do
  if curl -fsS --max-time 2 http://127.0.0.1:18080/actuator/health >/dev/null 2>&1 && \
     curl -fsS --max-time 2 http://127.0.0.1:18081/actuator/health >/dev/null 2>&1; then break; fi
  sleep 1
done
curl -fsS http://127.0.0.1:18080/actuator/health >/dev/null
curl -fsS http://127.0.0.1:18081/actuator/health >/dev/null
curl -fsS -H 'X-Api-Key: smoke-test-manager-key-at-least-32-bytes' http://127.0.0.1:18081/api/v1/eci/meta | \
  python3 -c 'import json,sys; assert json.load(sys.stdin)["data"]["regionId"] == "cn-beijing"'
echo 'Combined backend startup and restart smoke test passed.'
