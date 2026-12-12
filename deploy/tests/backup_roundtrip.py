"""Only against the disposable combined-image smoke environment."""
import base64
import json
import urllib.error
import urllib.request

url = 'http://127.0.0.1:38080/api/v1/admin/'
headers = {'Content-Type': 'application/json'}


def call(path, data=None, method=None, reject=False):
    req = urllib.request.Request(url + path, None if data is None else json.dumps(data).encode(), headers, method=method)
    try:
        with urllib.request.urlopen(req, timeout=20) as res:
            result = json.load(res)
            assert result['success'] and not reject, path
            return result['data']
    except urllib.error.HTTPError as e:
        if not reject or not 400 <= e.code < 500:
            raise


backup = 'config-backup/'
password = {'password': 'smoke-only-123456'}
call(backup + 'export', password, reject=True)
headers['Authorization'] = 'Bearer ' + call('auth/login', {'username': 'admin', 'password': 'smoke-admin-password'})['token']
for name in ['first', 'second']:
    item = call('autodl/tokens', {'name': name, 'token': 'smoke-test-only-token-' + name})
    call('autodl/tokens/' + item['id'] + '/select', {})
    if name == 'first':
        first = item['id']
        file = call(backup + 'export', password)
        assert b'smoke-test-' not in base64.b64decode(file)
        body = dict(password, file=file)
        call(backup + 'preview', dict(body, password='invalid-password'), reject=True)
        ticket = call(backup + 'preview', body)['ticket']
call(backup + 'restore', dict(body, ticket=ticket), reject=True)
preview = call(backup + 'preview', body)
assert preview['changes'] and 'smoke-test-' not in str(preview)
assert call('autodl/tokens')['currentId'] == item['id']
confirm = dict(body, ticket=preview['ticket'])
call(backup + 'restore', confirm)
assert call('autodl/tokens')['currentId'] == first
call(backup + 'restore', confirm, reject=True)
print('Backup roundtrip passed')
