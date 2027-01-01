#!/usr/bin/env bash
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
PIN=db870fd4619bf8c659cf85dd092101ea2a1a8a07
WORK="$(mktemp -d)"
trap 'rm -rf "$WORK"' EXIT
git init -q "$WORK/source"
git -C "$WORK/source" remote add origin https://github.com/quickjs-ng/quickjs.git
git -C "$WORK/source" fetch --quiet --depth=1 origin "$PIN"
git -C "$WORK/source" checkout --quiet --detach FETCH_HEAD
test "$(git -C "$WORK/source" rev-parse HEAD)" = "$PIN"
# GCC 15/16 headers preserve const on strrchr. Keep the mutable pointer for
# filename normalization, and use a separate const pointer for base_name.
python - "$WORK/source/quickjs.c" <<'PY_PATCH'
from pathlib import Path
import sys
p = Path(sys.argv[1])
s = p.read_text()
old = "    p = strrchr(base_name, '/');\n    if (p)\n        len = p - base_name;"
new = "    const char *base_slash = strrchr(base_name, '/');\n    if (base_slash)\n        len = base_slash - base_name;"
assert s.count(old) == 1, "Pinned QuickJS const fix no longer matches"
p.write_text(s.replace(old, new))
PY_PATCH
cmake -S "$ROOT/scripts/quickjs-runner" -B "$WORK/host" -G Ninja -DCMAKE_BUILD_TYPE=Release -DQJS_SOURCE="$WORK/source"
cmake --build "$WORK/host" --target vidlode_qjs
HOST="$WORK/host/vidlode_qjs"
"$HOST" --help | grep -F 'QuickJS-ng version 0.12.0'
printf '%s\n' 'console.log(JSON.stringify({ok: true,n: 2+3}));' > "$WORK/test.js"
test "$("$HOST" --script "$WORK/test.js")" = '{"ok":true,"n":5}'
printf '%s\n' 'import * as os from "qjs:os"; console.log(os);' > "$WORK/blocked.js"
if "$HOST" --script "$WORK/blocked.js"; then echo "Unexpected OS module access"; exit 1; fi
# Verify actual pinned yt-dlp runtime discovery and locally packaged EJS scripts.
PYTHONPATH="$ROOT/app/src/main/python" QJS="$HOST" python - <<'PY'
import os, subprocess, tempfile, pathlib, importlib.metadata, shutil
from yt_dlp import YoutubeDL
import yt_dlp_ejs
import yt_dlp_ejs.yt.solver as solver
with YoutubeDL({'quiet': True, 'js_runtimes': {'quickjs': {'path': os.environ['QJS']}}, 'remote_components': []}) as ydl:
    info = ydl._js_runtimes['quickjs'].info
    assert info and info.supported and info.version_tuple == (0, 12, 0), info
assert str(yt_dlp_ejs.version) == '0.9.0'
from youtube_policy import runtime_selftest
assert runtime_selftest(os.environ['QJS']) == 'pass', 'Application offline runtime probe failed'
assert len(solver.core()) > 100 and len(solver.lib()) > 100
with tempfile.NamedTemporaryFile(mode='w', suffix='.js') as script:
    script.write(solver.lib() + '''
function require(name) {
    const result = (lib?.lib ?? lib)[name];
    if (!result) throw new Error('Missing library');
    return result;
}
if (typeof structuredClone !== 'function') {
    function structuredClone(x) { return JSON.parse(JSON.stringify(x)); }
}
''' + solver.core() + '\nconsole.log(typeof jsc.default);\n')
    script.flush()
    proc = subprocess.run([os.environ['QJS'], '--script', script.name], capture_output=True, text=True, timeout=20)
    assert proc.returncode == 0 and proc.stdout.strip() == 'function' and not proc.stderr, (proc.returncode, proc.stderr)
# Include package license files with the release's existing third-party source notices.
dist = importlib.metadata.distribution('yt-dlp-ejs')
dest = pathlib.Path('release-source')
dest.mkdir(exist_ok=True)
for f in dist.files or []:
    if 'licenses' in f.parts and f.name.lower().startswith(('license', 'copying', 'notice')):
        shutil.copyfile(dist.locate_file(f), dest / ('EJS-' + '-'.join(f.parts[f.parts.index('licenses')+1:])))
print('QuickJS restricted runner, yt-dlp runtime discovery, and EJS script initialization: PASS')
PY
NDK="${ANDROID_HOME:?}/ndk/28.2.13676358"
cmake -S "$ROOT/scripts/quickjs-runner" -B "$WORK/android" -G Ninja \
  -DCMAKE_TOOLCHAIN_FILE="$NDK/build/cmake/android.toolchain.cmake" \
  -DANDROID_ABI=arm64-v8a -DANDROID_PLATFORM=android-29 -DCMAKE_BUILD_TYPE=Release \
  -DQJS_SOURCE="$WORK/source"
cmake --build "$WORK/android" --target vidlode_qjs
DEST="$ROOT/app/src/main/jniLibs/arm64-v8a/libvidlode_qjs.so"
mkdir -p "$(dirname "$DEST")"
cp "$WORK/android/vidlode_qjs" "$DEST"
READELF="$NDK/toolchains/llvm/prebuilt/linux-x86_64/bin/llvm-readelf"
"$READELF" -h "$DEST" | grep -F 'AArch64'
"$READELF" -l "$DEST" | grep -F '/system/bin/linker64'
mkdir -p "$ROOT/release-source"
cp "$WORK/source/LICENSE" "$ROOT/release-source/QuickJS-NG-LICENSE.txt"
printf '%s\n' "QuickJS-NG MIT license; source: https://github.com/quickjs-ng/quickjs/tree/$PIN" "EJS 0.9.0: https://github.com/yt-dlp/ejs" > "$ROOT/release-source/QuickJS-NG-SOURCE.txt"

# Licenses are available both in the artifact archive and inside VidLode Settings.
ASSET="$ROOT/app/src/main/assets/licenses"
mkdir -p "$ASSET"
cp "$ROOT/release-source/QuickJS-NG-LICENSE.txt" "$ASSET/QuickJS-NG.txt"
for license in "$ROOT"/release-source/EJS-*; do
  if [[ -f "$license" ]]; then cp "$license" "$ASSET/$(basename "$license").txt"; fi
done
