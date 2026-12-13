"""Extract boot settings from an administrator backup into a new private directory."""
import argparse
import getpass
import hashlib
import json
import os
from pathlib import Path

import yaml
from cryptography.exceptions import InvalidTag
from cryptography.hazmat.primitives.ciphers.aead import AESGCM
from backend_config import validate_config, ConfigError


def restore(source, output, password):
    with source.open('rb') as stream:
        data = stream.read(8388661)
    if not 52 <= len(data) <= 8388660 or data[:8] != b'XJICFG01':
        raise ValueError('invalid format')
    key = hashlib.pbkdf2_hmac('sha256', password.encode(), data[8:24], 310000, 32)
    archive = json.loads(AESGCM(key).decrypt(data[24:36], data[36:], data[:36]))
    if archive['version'] != 1:
        raise ValueError('unsupported version')
    config = archive['deployment']
    files = ('application-prod.yml', 'eci-manager.yml')
    validate_config(yaml.safe_load(config[files[0]]))
    if not isinstance(yaml.safe_load(config[files[1]]), dict):
        raise ValueError('invalid manager config')
    output.mkdir(mode=0o700)
    for name in files:
        with os.fdopen(os.open(output / name, os.O_CREAT | os.O_WRONLY | os.O_EXCL, 0o600), 'w', encoding='utf8') as stream:
            stream.write(config[name])
    with os.fdopen(os.open(output / 'effective.json', os.O_CREAT | os.O_WRONLY | os.O_EXCL, 0o600), 'w', encoding='utf8') as stream:
        json.dump({k: v for k, v in config.items() if k not in files}, stream, ensure_ascii=False, indent=2)


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('backup', type=Path)
    parser.add_argument('new_directory', type=Path)
    args = parser.parse_args()
    try:
        restore(args.backup, args.new_directory, getpass.getpass('备份密码: '))
    except (OSError, InvalidTag, ValueError, KeyError, TypeError, ConfigError, yaml.YAMLError):
        parser.error('恢复失败，请检查密码、版本、配置和目标目录（必须不存在）')
    print('已生成含凭据的启动文件。核对主机和环境覆盖，替换挂载源后重建容器。')
