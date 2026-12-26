#!/usr/bin/env python3
import base64, json, os, pathlib, re, subprocess, sys, tempfile, time, urllib.error, urllib.parse, urllib.request
STATE = pathlib.Path(__file__).with_name('state.json')
RELEASE = re.compile('^(1\\.\\d+(\\.\\d+)?|\\d{2}\\.\\d+(\\.\\d+)?)$')

def http(url, data=None, headers=None):
    req = urllib.request.Request(url, data=data, headers={'User-Agent': 'ModForge-push/1.0', **(headers or {})})
    with urllib.request.urlopen(req, timeout=30) as r:
        return r.read().decode('utf-8')

def key(v):
    return tuple((int(x) for x in v.split('.')))

def releases(versions, lowest='1.20.1'):
    return {v for v in versions if RELEASE.match(v) and key(v) >= key(lowest)}

def stable(url):
    return {g['version'] for g in json.loads(http(url)) if g.get('stable')}

def fabric():
    xml = http('https://maven.fabricmc.net/net/fabricmc/fabric-api/fabric-api/maven-metadata.xml')
    api = {v.split('+', 1)[1] for v in re.findall('<version>([^<]+)</version>', xml) if '+' in v}
    return releases(api & stable('https://meta.fabricmc.net/v2/versions/game'))

def forge():
    promos = json.loads(http('https://files.minecraftforge.net/net/minecraftforge/forge/promotions_slim.json'))['promos']
    return releases((k.rsplit('-', 1)[0] for k in promos))

def neo_to_mc(v):
    try:
        p = [int(x) for x in re.split('[-+]', v)[0].split('.')]
    except ValueError:
        return None
    if len(p) < 2:
        return None
    if 26 <= p[0] <= 39:
        patch = p[2] if len(p) > 2 else 0
        return f'{p[0]}.{p[1]}.{patch}' if patch else f'{p[0]}.{p[1]}'
    if 20 <= p[0] <= 25:
        return f'1.{p[0]}.{p[1]}' if p[1] else f'1.{p[0]}'
    return None

def neoforge():
    data = json.loads(http('https://maven.neoforged.net/api/maven/versions/releases/net/neoforged/neoforge'))
    return releases(filter(None, map(neo_to_mc, data['versions'])), '1.20.2')

def quilt():
    qsl = json.loads(http('https://api.modrinth.com/v2/project/qsl/version?loaders=%5B%22quilt%22%5D'))
    games = {g for e in qsl for g in e.get('game_versions', [])}
    return releases(games & stable('https://meta.quiltmc.org/v3/versions/game'))
SOURCES = {'fabric': fabric, 'forge': forge, 'neoforge': neoforge, 'quilt': quilt}

def b64(raw):
    return base64.urlsafe_b64encode(raw).rstrip(b'=')

def access_token(account):
    now = int(time.time())
    claims = {'iss': account['client_email'], 'scope': 'https://www.googleapis.com/auth/firebase.messaging', 'aud': account['token_uri'], 'iat': now, 'exp': now + 3600}
    head = b64(json.dumps({'alg': 'RS256', 'typ': 'JWT'}).encode()) + b'.' + b64(json.dumps(claims).encode())
    with tempfile.NamedTemporaryFile('w') as pem:
        pem.write(account['private_key'])
        pem.flush()
        sign = subprocess.run(['openssl', 'dgst', '-sha256', '-sign', pem.name], input=head, capture_output=True, check=True).stdout
    body = urllib.parse.urlencode({'grant_type': 'urn:ietf:params:oauth:grant-type:jwt-bearer', 'assertion': (head + b'.' + b64(sign)).decode()}).encode()
    return json.loads(http(account['token_uri'], body))['access_token']

def sender():
    account = json.loads(os.environ['FIREBASE_SERVICE_ACCOUNT'])
    token = None

    def push(topic, data):
        nonlocal token
        token = token or access_token(account)
        message = {'message': {'topic': topic, 'data': data, 'android': {'priority': 'HIGH'}}}
        http(f"https://fcm.googleapis.com/v1/projects/{account['project_id']}/messages:send", json.dumps(message).encode(), {'Authorization': f'Bearer {token}', 'Content-Type': 'application/json'})
    return push

def versions_sender(push):
    return lambda loader, versions: push(f'mc_{loader}', {'loader': loader, 'versions': ','.join(versions)})

def check_app(state, push):
    url = 'https://api.github.com/repos/xtogreed-afk/modforge-releases/releases/latest'
    auth = {'Authorization': f"Bearer {os.environ['GITHUB_TOKEN']}"} if os.environ.get('GITHUB_TOKEN') else {}
    try:
        try:
            version = json.loads(http(url, headers=auth))['tag_name'].removeprefix('v')
        except urllib.error.HTTPError as e:
            if e.code != 404:
                raise
            version = ''
        if 'app' in state and version and (version != state['app']):
            push('app_update', {'app': version})
        state['app'] = version or state.get('app', '')
        return False
    except Exception as e:
        print(f'app: {type(e).__name__}: {e}', file=sys.stderr)
        return True

def check(state, sources, send):
    failed = False
    for loader, source in sources.items():
        try:
            now = source()
            if not now:
                raise ValueError('пустой список')
            old = state.get(loader)
            if old is not None:
                new = sorted(now - set(old), key=key, reverse=True)
                if new:
                    send(loader, new)
                    print(f'{loader}: отправлено {new}')
            state[loader] = sorted(now | set(old or []), key=key)
        except Exception as e:
            failed = True
            print(f'{loader}: {type(e).__name__}: {e}', file=sys.stderr)
    return failed

def main():
    push = sender()
    send = versions_sender(push)
    if '--test' in sys.argv:
        send('test', ['пробная'])
        print('пробный пуш отправлен')
        return 0
    state = json.loads(STATE.read_text()) if STATE.exists() else {}
    failed = check(state, SOURCES, send)
    failed = check_app(state, push) or failed
    STATE.write_text(json.dumps(state, indent=1) + '\n')
    return 1 if failed else 0
if __name__ == '__main__':
    sys.exit(main())
