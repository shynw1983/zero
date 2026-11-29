"""Require a web implementation, regression test or platform decision for Android changes."""
import subprocess
import sys

base, head = sys.argv[1:3]
if not base or set(base) == {'0'}:
    sys.exit(0)
files = subprocess.check_output(['git', 'diff', '--name-only', base, head], text=True).splitlines()
native = any(path.startswith('app/src/main/') and not
             (path.startswith('app/src/main/res/values') and path.endswith('/strings.xml')) for path in files)
counterpart = any(path.startswith(('web/src/', 'web/tests/')) or path == 'web/platform.md' for path in files)
if native and not counterpart:
    sys.exit('Port the Android change to web/src, cover existing parity in web/tests, or record its platform-specific behavior in web/platform.md.')
