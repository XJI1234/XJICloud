"""Contracts for the combined backend deployment configuration."""
import copy
import unittest
from pathlib import Path

from test_backend_config import config


class CombinedDeploymentTest(unittest.TestCase):
    def test_backend_ignore_is_scoped_to_backend_dockerfile(self):
        root = Path(__file__).resolve().parents[2]
        self.assertFalse((root / '.dockerignore').exists())
        self.assertTrue((root / 'deploy/Dockerfile.backend.dockerignore').exists())

    def test_container_upgrade_recreates_and_checks_both_native_services(self):
        script = (Path(__file__).resolve().parents[1] / 'deploy-backend.sh').read_text()
        self.assertIn('up -d --force-recreate', script)
        self.assertIn('systemctl is-active --quiet "${SERVICE_NAME}-manager"', script)
        self.assertIn('docker compose -f "$SCRIPT_DIR/docker-compose.prod.yml" ps', script)
        self.assertIn('systemctl is-enabled --quiet "$SERVICE_NAME"', script)
        self.assertIn('chmod 0640 "$CONFIG_DIR/application-prod.yml"', script)

    def setUp(self):
        self.data = config.load_yaml(config.TEMPLATE)
        config.set_value(self.data, "spring.datasource.password", "test-db-password")
        config.set_value(self.data, "xjicloud.admin.default-password", "test-admin-password")
        config.set_value(self.data, "xjicloud.jwt.secret", "test-jwt-secret-at-least-32-characters")
        config.set_value(self.data, "xjicloud.worker.shared-secret", "test-worker-secret-at-least-24-characters")
        config.set_value(self.data, "xjicloud.eci-manager.api-key", "test-manager-key-at-least-32-characters")

    def test_manager_config_reuses_backend_key_and_persistent_database(self):
        manager = config.manager_config(config.validate_config(self.data))
        self.assertEqual(self.data["xjicloud"]["eci-manager"]["api-key"], manager["eci"]["api-key"])
        self.assertFalse(manager["eci"]["console"]["open-browser"])
        self.assertIn("/data/xjicloud/eci-manager/", manager["spring"]["datasource"]["url"])
        self.assertEqual(self.data["xjicloud"]["oss"]["bucket"], manager["eci"]["oss"]["bucket"])
        self.assertEqual(self.data["xjicloud"]["oss"]["bucket"], manager["ECI_OSS_BUCKET"])
        self.assertEqual(self.data["xjicloud"]["deployment"]["manager"]["region-id"], manager["ECI_REGION_ID"])

    def test_rejects_missing_manager_key_and_non_loopback_manager_url(self):
        for path, value in (("xjicloud.eci-manager.api-key", ""),
                            ("xjicloud.eci-manager.base-url", "http://example.com:8081")):
            with self.subTest(path=path):
                bad = copy.deepcopy(self.data)
                config.set_value(bad, path, value)
                with self.assertRaises(config.ConfigError):
                    config.manager_config(config.validate_config(bad))
