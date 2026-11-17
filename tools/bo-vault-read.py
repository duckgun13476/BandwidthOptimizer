"""Read BO publication credentials on NAS111 for the invoking Gradle process."""
import json
import sys
import urllib.request
from pathlib import Path


def main():
    token = (Path.home() / '.config' / 'vault-bo' / 'bo-read-token').read_text(encoding='utf-8').strip()
    request = urllib.request.Request(
        'http://127.0.0.1:18200/v1/secret/data/mc/project/bo',
        headers={'X-Vault-Token': token},
    )
    with urllib.request.urlopen(request, timeout=8) as response:
        data = json.load(response)['data']['data']
    if not all(isinstance(data.get(k), str) and data[k].strip() for k in ('cf', 'mr')):
        raise ValueError('missing fields')
    json.dump({'cf': data['cf'], 'mr': data['mr']}, sys.stdout)


if __name__ == '__main__':
    try:
        main()
    except Exception:
        print('BO Vault read failed', file=sys.stderr)
        sys.exit(1)
