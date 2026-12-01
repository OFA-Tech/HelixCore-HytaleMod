#!/usr/bin/env bash
# Builds with every check on, counts the tests, and boots the dev server with the test pack.
# Usage: bash tools/check.sh [noboot]
cd "$(dirname "$0")/.." || exit 1
./gradlew spotlessApply build -Pstrict 2>&1 | grep -E "error:|warning:|BUILD|FAILED" -A6 | head -60
python - <<"EOF"
import glob, re
t = f = 0
for p in glob.glob('build/test-results/test/*.xml'):
    s = open(p, encoding='utf-8').read()
    m = re.search(r'tests="(\d+)".*?failures="(\d+)" errors="(\d+)"', s)
    t += int(m.group(1)); f += int(m.group(2)) + int(m.group(3))
    for n in re.findall(r'<testcase name="([^"]+)"[^>]*>\s*<(?:failure|error) message="([^"]{0,600})', s):
        print(p.split('TEST-')[-1], n)
print('tests', t, 'failed', f)
EOF
[ "$1" = "noboot" ] || bash tools/boot_check.sh 80
