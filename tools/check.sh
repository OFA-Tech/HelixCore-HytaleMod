#!/usr/bin/env bash
# Builds with every check on, counts the tests, and boots the dev server with the test pack.
# Exits non-zero if the build, a test or the boot fails, so `bash tools/check.sh && git commit` is safe.
# Usage: bash tools/check.sh [noboot]
cd "$(dirname "$0")/.." || exit 1
mkdir -p build
./gradlew spotlessApply build -Pstrict > build/check-gradle.log 2>&1
built=$?
grep -E "error:|warning:|BUILD|FAILED" -A6 build/check-gradle.log | head -60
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
[ $built -eq 0 ] || { echo "CHECK FAILED: build"; exit 1; }
[ "$1" = "noboot" ] && exit 0
bash tools/boot_check.sh 80 || { echo "CHECK FAILED: boot"; exit 1; }
