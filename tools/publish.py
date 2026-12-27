#!/usr/bin/env python3
import ast, pathlib, re, shutil, subprocess, sys, tempfile
REPO = 'xtogreed-afk/modforge-releases'
ROOT = pathlib.Path(__file__).resolve().parent.parent
INCLUDE = ['app/src', 'app/build.gradle.kts', 'app/proguard-rules.pro', 'build.gradle.kts', 'settings.gradle.kts', 'gradle.properties', 'gradle/wrapper/gradle-wrapper.properties', 'push-server', 'tools/publish.py', 'LICENSE']
BLANK = {'app/src/main/res/values/firebase.xml': '(<string [^>]*>)[^<]*(</string>)', 'app/src/main/java/dev/modforge/support/SupportConfig.kt': '((?:WALLET|PUBLIC_KEY_HEX) = ")[^"]*(")', 'app/src/main/java/dev/modforge/build/GitHubAuth.kt': '(CLIENT_ID = ")[^"]*(")'}
SECRET = re.compile('AIza[0-9A-Za-z_-]{35}|gh[pousr]_[0-9A-Za-z]{36}|BEGIN [A-Z ]*PRIVATE KEY-----|\\b\\d{8,10}:AA[0-9A-Za-z_-]{33}')

def run(*cmd):
    subprocess.run(cmd, check=True)

def ok(*cmd):
    return subprocess.run(cmd, capture_output=True).returncode == 0

def strip_kotlin(s):
    out, i, stack, mode, depth = ([], 0, [], 'code', 0)
    while i < len(s):
        two, three = (s[i:i + 2], s[i:i + 3])
        if mode == 'code':
            if two == '//':
                end = s.find('\n', i)
                i = len(s) if end < 0 else end
                continue
            if two == '/*':
                level, i = (1, i + 2)
                while i < len(s) and level:
                    if s[i:i + 2] == '/*':
                        level, i = (level + 1, i + 2)
                    elif s[i:i + 2] == '*/':
                        level, i = (level - 1, i + 2)
                    else:
                        i += 1
                out.append(' ')
                continue
            if three == '"""':
                mode = 'raw'
                out.append(three)
                i += 3
                continue
            if s[i] == '"':
                mode = 'str'
            elif s[i] in "'`":
                q, j = (s[i], i + 1)
                while s[j] != q:
                    j += 2 if s[j] == '\\' else 1
                out.append(s[i:j + 1])
                i = j + 1
                continue
            elif s[i] == '{':
                depth += 1
            elif s[i] == '}':
                if depth == 0 and stack:
                    mode, depth = stack.pop()
                else:
                    depth -= 1
        else:
            if two == '${':
                stack.append((mode, depth))
                mode, depth = ('code', 0)
                out.append(two)
                i += 2
                continue
            if mode == 'str' and s[i] == '\\':
                out.append(two)
                i += 2
                continue
            if mode == 'str' and s[i] == '"':
                mode = 'code'
            if mode == 'raw' and three == '"""' and (s[i + 3:i + 4] != '"'):
                mode = 'code'
                out.append(three)
                i += 3
                continue
        out.append(s[i])
        i += 1
    return ''.join(out)

def strip_python(source):
    shebang = source.split('\n', 1)[0] + '\n' if source.startswith('#!') else ''
    tree = ast.parse(source)
    for node in ast.walk(tree):
        body = getattr(node, 'body', None)
        if isinstance(body, list) and body and isinstance(body[0], ast.Expr) and isinstance(body[0].value, ast.Constant) and isinstance(body[0].value.value, str):
            node.body = body[1:] or [ast.Pass()]
    return shebang + ast.unparse(tree) + '\n'

def clean(path, text):
    if path.suffix in ('.kt', '.kts', '.java'):
        text = strip_kotlin(text)
    elif path.suffix == '.xml':
        text = re.sub('<!--.*?-->', '', text, flags=re.S)
    elif path.suffix in ('.pro', '.properties'):
        text = re.sub('(?m)^\\s*#.*\\n?', '', text)
    elif path.suffix == '.py':
        text = strip_python(text)
    elif path.suffix == '.yml':
        text = re.sub('(?m)(^|[ \\t])#[^"\'\\n]*$', '', text)
    rel = path.as_posix()
    if rel in BLANK:
        text = re.sub(BLANK[rel], '\\1\\2', text)
    text = re.sub('(?m)[ \\t]+$', '', text)
    return re.sub('\\n{3,}', '\n\n', text)
STUB = {'app/src/main/java/dev/modforge/owner/OwnerTestPush.kt': 'package dev.modforge.owner\n\nimport android.content.Context\nimport androidx.compose.runtime.Composable\n\n@Composable\nfun OwnerTestPush() {}\n\nfun pushRelease(context: Context, version: String) = false\n'}
STUB['app/src/main/java/dev/modforge/owner/OwnerStats.kt'] = 'package dev.modforge.owner\n\nimport androidx.compose.runtime.Composable\n\n@Composable\nfun OwnerStats() {}\n'

def export(out):
    for item in INCLUDE:
        src = ROOT / item
        for f in [src] if src.is_file() else sorted((p for p in src.rglob('*') if p.is_file())):
            rel = f.relative_to(ROOT)
            if f.suffix in ('.keystore', '.jks', '.pyc') or f.name in ('google-services.json', 'source.zip'):
                continue
            dst = out / rel
            dst.parent.mkdir(parents=True, exist_ok=True)
            if rel.as_posix() in STUB:
                dst.write_text(STUB[rel.as_posix()], encoding='utf-8')
                continue
            if 'assets' not in rel.parts and f.suffix in ('.kt', '.kts', '.java', '.xml', '.pro', '.properties', '.py', '.yml', '.md', '.json'):
                text = clean(rel, f.read_text(encoding='utf-8'))
                if SECRET.search(text):
                    sys.exit(f'Похоже на секрет в {rel}, публикация остановлена')
                dst.write_text(text, encoding='utf-8')
            else:
                shutil.copy(f, dst)
    shutil.copy(ROOT / 'PUBLIC_README.md', out / 'README.md')

def main():
    version = re.search('versionName = "([^"]+)"', (ROOT / 'app/build.gradle.kts').read_text()).group(1)
    apk = next((ROOT / 'app/build/outputs/apk/release').glob('*.apk'))
    log = (ROOT / 'CHANGELOG.md').read_text(encoding='utf-8')
    found = re.search(f'(?ms)^## {re.escape(version)}[ \\t]*$(.*?)(?=^## |\\Z)', log)
    notes = found.group(1).strip() if found else ''
    if not notes:
        sys.exit(f'В CHANGELOG.md нет раздела «## {version}»')
    if not ok('gh', 'repo', 'view', REPO):
        run('gh', 'repo', 'create', REPO, '--public', '--add-readme')
    released = ok('gh', 'release', 'view', f'v{version}', '-R', REPO)
    if released and ok('gh', 'api', f'repos/{REPO}/contents/LICENSE'):
        return print(f'Релиз v{version} уже есть. Для нового поднимите versionName и versionCode')
    with tempfile.TemporaryDirectory() as tmp:
        work = pathlib.Path(tmp) / 'repo'
        run('gh', 'auth', 'setup-git')
        run('gh', 'repo', 'clone', REPO, str(work))
        for old in work.iterdir():
            if old.name != '.git':
                shutil.rmtree(old) if old.is_dir() else old.unlink()
        export(work)
        git = ('git', '-C', str(work), '-c', 'user.name=ModForge', '-c', 'user.email=modforge@users.noreply.github.com')
        run(*git, 'add', '-A')
        if not ok(*git, 'diff', '--cached', '--quiet'):
            run(*git, 'commit', '-m', f'ModForge {version}')
            run(*git, 'push', 'origin', 'HEAD')
        if released:
            return
        named = pathlib.Path(tmp) / f'ModForge-{version}.apk'
        shutil.copy(apk, named)
        run('gh', 'release', 'create', f'v{version}', str(named), '-R', REPO, '--title', f'ModForge {version}', '--notes', notes)
if __name__ == '__main__':
    main()
