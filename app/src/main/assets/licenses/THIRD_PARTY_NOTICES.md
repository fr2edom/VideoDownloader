# Third-Party Notices

VideoDownloader is licensed under the
GNU General Public License v3.0.

Third-party components retain their
respective licenses and copyright notices.

## Third-party components

| Component | Version | License |
|---|---|---|
| Chaquopy | 17.2.0 | MIT |
| CPython | 3.12.15 | PSF and bundled licenses |
| yt-dlp | 2026.12.12 | Unlicense |
| OpenSSL | 3.5.9 | Apache-2.0 |
| SQLite | 3.53.4 | Public Domain |
| bzip2 | 1.0.8 | bzip2 license |
| libffi | 3.4.4 | MIT |
| liblzma (XZ Utils) | 5.4.6 | Public Domain |
| pyelftools | 0.26 | Public Domain |
| Construct | Bundled | MIT |
| setuptools | 68.2.2 | MIT |
| Certifi CA Bundle | 2026.10.23 | MPL-2.0 |

## Upstream projects

- Chaquopy: https://github.com/chaquo/chaquopy
- CPython: https://github.com/python/cpython
- yt-dlp: https://github.com/yt-dlp/yt-dlp
- OpenSSL: https://github.com/openssl/openssl
- SQLite: https://github.com/sqlite/sqlite
- bzip2: https://sourceware.org/bzip2/
- libffi: https://github.com/libffi/libffi
- XZ Utils: https://github.com/tukaani-project/xz
- pyelftools: https://github.com/eliben/pyelftools
- Construct: https://github.com/eliben/pyelftools/tree/v0.26/elftools/construct
- setuptools: https://github.com/pypa/setuptools
- Certifi: https://github.com/certifi/python-certifi

## License texts

Collected license texts are available in:

docs/audit/v0.18/licenses/

## Audit status

This inventory is preliminary.

The audited APK was produced by GitHub
Actions run 49464120879.

Its SHA-256 checksum is recorded in:

docs/audit/v0.18/APK-SHA256.txt

Complete corresponding source availability,
additional bundled notices and final
distribution compliance remain under review.

## Lucide / Feather icons

- License: ISC / MIT (Feather-derived icons).
- Source: https://github.com/lucide-icons/lucide
- License text: https://github.com/lucide-icons/lucide/blob/main/LICENSE
- Used in Android vector drawable resources.

## Local encoding (VidLode 1.2.0-alpha08)
- AndroidX Media3 Transformer and Effect 1.6.1, Android Open Source Project, Apache License 2.0: https://github.com/androidx/media/tree/1.6.1 . AndroidX and transitive dependencies retain their respective notices; the exact Maven coordinates are in app/build.gradle.
- LAME 3.100 MP3 encoder, LAME project, LGPL-2.0-or-later: https://lame.sourceforge.io/ . Built from the official unmodified upstream tar archive, SHA-256 ddfe36cab873794038ae2c1210557ad34857a4b6bdc515785d1da9e175b1da1e. The upstream COPYING file is packaged as lame-LGPL.txt. The native library is dynamically linked through an independently built JNI bridge; corresponding source, wrapper and build recipe accompany the APK artifact in encoding-source/. To rebuild/replace, use Android NDK 28.2.13676358 and scripts/build-mp3.sh, then rebuild/sign the app with your own key. No restriction on reverse engineering for debugging modifications to LAME is imposed by VidLode. The MP3 encoder processes only locally selected audio.
