"""Opt-in desktop audit of resolved Maven coordinates using OSV. No app data is read."""
import argparse
import json
from pathlib import Path
import sys
import urllib.request


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('inventory', type=Path)
    args = parser.parse_args()
    records = json.loads(args.inventory.read_text(encoding='utf-8'))
    if not isinstance(records, list) or not records:
        raise ValueError('Empty or invalid inventory')
    findings = 0
    for start in range(0, len(records), 100):
        batch = records[start:start + 100]
        if any(set(q) != {'package', 'version'} or set(q['package']) != {'name', 'ecosystem'} or q['package']['ecosystem'] != 'Maven' for q in batch):
            raise ValueError('Expected Maven dependency coordinates only')
        request = urllib.request.Request('https://api.osv.dev/v1/querybatch', data=json.dumps({'queries': batch}).encode(), headers={'Content-Type': 'application/json'}, method='POST')
        with urllib.request.urlopen(request, timeout=60) as response:
            results = json.load(response)['results']
        if len(results) != len(batch):
            raise RuntimeError('Incomplete OSV response')
        for query, result in zip(batch, results):
            if result.get('next_page_token'):
                raise RuntimeError('Paginated response: review this package manually')
            for vuln in result.get('vulns', []):
                findings += 1
                print(f"{query['package']['name']}:{query['version']}  {vuln['id']}")
    print(f'Checked {len(records)} runtime coordinates; {findings} advisory matches. No match is not a security guarantee.')
    return 1 if findings else 0


if __name__ == '__main__':
    try:
        sys.exit(main())
    except Exception as exc:
        print(f'Audit incomplete: {exc}', file=sys.stderr)
        sys.exit(2)
