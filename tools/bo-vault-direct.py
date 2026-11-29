"""Read project release credentials directly from the pinned local Vault endpoint."""
import json
import ssl
import sys
import urllib.request
from pathlib import Path

BASE_URL = 'https://192.168.147.111:8200'
PRIVATE_DIR = Path.home() / '.ssh'
AUTH_FILE = PRIVATE_DIR / 'bo-vault-approle.json'
CA_FILE = PRIVATE_DIR / 'nas111-vault-ca.pem'


def request(path, context, payload=None, token=None):
    headers = {'Accept': 'application/json'}
    if token:
        headers['X-Vault-Token'] = token
    body = None
    if payload is not None:
        body = json.dumps(payload).encode('utf-8')
        headers['Content-Type'] = 'application/json'
    req = urllib.request.Request(BASE_URL + path, data=body, headers=headers)
    with urllib.request.urlopen(req, context=context, timeout=8) as response:
        return json.load(response)


def main():
    auth = json.loads(AUTH_FILE.read_text(encoding='utf-8'))
    if not all(isinstance(auth.get(k), str) and auth[k].strip() for k in ('role_id', 'secret_id')):
        raise ValueError('invalid local Vault credentials')
    context = ssl.create_default_context(cafile=str(CA_FILE))
    login = request('/v1/auth/approle/login', context,
                    {'role_id': auth['role_id'], 'secret_id': auth['secret_id']})
    token = login['auth']['client_token']
    data = request('/v1/secret/data/mc/project/bo', context, token=token)['data']['data']
    if not all(isinstance(data.get(k), str) and data[k].strip() for k in ('cf', 'mr')):
        raise ValueError('missing release credentials')
    json.dump({'cf': data['cf'], 'mr': data['mr']}, sys.stdout)


if __name__ == '__main__':
    try:
        main()
    except Exception:
        print('bo Vault read failed', file=sys.stderr)
        sys.exit(1)

