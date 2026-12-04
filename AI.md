# AI Session Guide for Termux Kotlin App

> **CRITICAL FOR ALL AI SESSIONS**: Read this document first. Always use deep/extended thinking (UltraThink) for complex problems. Document everything you do and discover.

---

## 📚 Required Reading - START EVERY SESSION HERE

**At the start of each session, read ALL of these files to understand the full context:**

### Termux Kotlin App (Primary Project)
| File | Purpose |
|------|---------|
| `/root/termux-kotlin-app/README.md` | Project overview, features, build commands |
| `/root/termux-kotlin-app/ARCHITECTURE.md` | Module structure, data flow, environment variables |
| `/root/termux-kotlin-app/CHANGELOG.md` | Version history, recent fixes and features |
| `/root/termux-kotlin-app/ROADMAP.md` | Development priorities and progress tracking |
| `/root/termux-kotlin-app/CONTRIBUTING.md` | Build commands, CI/CD, code style rules |
| `/root/termux-kotlin-app/docs/AI_SESSION_GUIDE.md` | This file - session rules and context |
| `/root/termux-kotlin-app/docs/CUSTOM_BOOTSTRAP_BUILD.md` | Docker package rebuild instructions |
| `/root/termux-kotlin-app/docs/plugin-sdk/README.md` | Plugin API v1.0.0 documentation |
| `/root/termux-kotlin-app/error.md` | Troubleshooting history and solutions |

### Related Projects
| File | Purpose |
|------|---------|
| `/root/termux-kotlin-api/README.md` | Termux API Kotlin fork |
| `/root/obsidian-build/README.md` | Obsidian OS security-hardened Linux |
| `/root/obsidian-build/docs/USB-SSD-GUIDE.md` | USB installation guide |
| `/root/obsidian-build/docs/CHANGELOG.md` | Obsidian version history |
| `/root/MediaWriter/README.md` | Obsidian Media Writer tool |
| `/root/termux-packages/README.md` | Upstream Termux package scripts |
| `/root/iso-optimization-tools.md` | ISO build optimization tips |
| `/root/recommended-tools.md` | Tool installation status |

### Quick Read Command
```bash
# Read all essential docs in one command:
cat /root/termux-kotlin-app/README.md /root/termux-kotlin-app/ARCHITECTURE.md /root/termux-kotlin-app/CHANGELOG.md /root/termux-kotlin-app/docs/AI_SESSION_GUIDE.md
```

---

## 🧠 Session Rules

### 1. Always Use UltraThink
- For **any non-trivial problem**, use extended/deep thinking mode
- Don't make assumptions - investigate thoroughly
- Check hardcoded paths in binaries with `strings` command
- Trace issues to root cause before proposing solutions

### 2. Always Document
- Update this guide with new discoveries
- Add to CHANGELOG.md for code changes
- Update error.md with troubleshooting history
- Create session notes in docs/ if needed

### 3. Ask Before Acting
- Get user approval before making significant changes
- Present options and recommendations
- Explain trade-offs clearly

---

## 📦 Project Overview

**Termux Kotlin App** is a complete Kotlin conversion of the official Termux Android terminal emulator.

### Key Difference from Original Termux
| Aspect | Original Termux | Termux Kotlin |
|--------|-----------------|---------------|
| Package name | `com.termux` | `com.termux` |
| Data path | `/data/data/com.termux/files/usr` | `/data/data/com.termux/files/usr` |
| Language | Java | 100% Kotlin |
| Termux:Boot | Separate APK | ✅ Built-in (v2.0.5+) |
| Termux:Styling | Separate APK | ✅ Built-in (v2.0.5+) |
| Termux:Widget | Separate APK | ✅ Built-in (v2.0.5+) |
| Termux:API | Separate APK | ✅ Built-in (v2.0.5+) |

### The Path Solution (v2.0.0+)

Starting with v2.0.0, we use the same package name as upstream Termux (`com.termux`). This means:

- ✅ All upstream packages work unchanged
- ✅ Uses official Termux bootstrap unchanged
- ✅ No path rewriting or dpkg wrappers needed
- ✅ Python, pip, and all packages install perfectly

**Trade-off:** Cannot coexist with official Termux app (same package name, different signing key). Inspired by ZeroTermux which uses the same approach.

### Current Version: v2.0.6

| Feature | Status |
|---------|--------|
| Termux:Boot | ✅ Built-in |
| Termux:Styling | ✅ 11 color schemes |
| Termux:Widget | ✅ 3 widget sizes |
| Termux:API | ✅ 20+ hardware APIs |

---

## 🔧 Build Environment

### Docker Setup (Already Available)
```bash
# Location: Docker container with termux-packages
docker run -d --name termux-package-builder \
    -v ~/termux-packages:/home/builder/termux-packages \
    termux/package-builder tail -f /dev/null

# Configure for com.termux
docker exec termux-package-builder bash -c '
cd /home/builder/termux-packages
sed -i "s/TERMUX_APP__PACKAGE_NAME=\"com.termux\"/TERMUX_APP__PACKAGE_NAME=\"com.termux\"/" scripts/properties.sh
'
```

### Building Packages
```bash
# Build a package for all architectures
for arch in aarch64 arm x86_64 i686; do
    docker exec termux-package-builder bash -c "
        cd /home/builder/termux-packages
        ./build-package.sh -a $arch <package-name>
    "
done
```

### Package Output Location
Built packages appear in:
```
/home/builder/termux-packages/output/
```

### Integrating into Bootstrap
1. Extract .deb packages
2. Copy files to bootstrap directory
3. Update bootstrap zip files in `app/src/main/cpp/`
4. Add to custom repo in `repo/`

---

## 📊 Package Status

### ✅ v1.0.40 - Full Native Path Support Complete!

As of v1.0.40, **ALL 66 packages** with hardcoded paths have been rebuilt with native `com.termux` paths. This includes **716+ binaries** across all 4 architectures.

#### Complete Rebuilt Package List (66 packages):

**Core System:**
- apt, bash, coreutils, curl, dash, debianutils, dpkg, grep, sed, tar, gzip, xz-utils, zstd, bzip2

**Utilities:**
- diffutils, dos2unix, ed, findutils, gawk, less, lsof, nano, patch, procps, psmisc, unzip, util-linux, xxhash

**Network:**
- inetutils, net-tools, openssl, libcurl, libssh2, libgnutls, libnghttp2, libnghttp3, libunbound

**Compression:**
- liblz4, liblzma, libbz2, zlib

**Libraries:**
- libacl, libandroid-glob, libandroid-posix-semaphore, libandroid-selinux, libandroid-support
- libassuan, libcap-ng, libevent, libgcrypt, libgmp, libgpg-error
- libiconv, libidn2, libmd, libmpfr, libnettle, libnpth
- libsmartcols, libtirpc, libunistring, ncurses, pcre2, readline

**Termux-specific:**
- termux-am-socket, termux-exec, termux-tools, termux-api

### ❌ Need Rebuilding (Have Hardcoded com.termux Paths)
| Package | Hardcoded Path | Impact |
|---------|----------------|--------|
| *(None - all packages rebuilt!)* | - | - |

### How to Check for Hardcoded Paths
```bash
# Check a library in the bootstrap
cd app/src/main/cpp
unzip -p bootstrap-aarch64.zip lib/libgnutls.so | strings | grep "com.termux"

# Check all libraries
unzip -l bootstrap-aarch64.zip | grep "\.so" | awk '{print $4}' | while read lib; do
  result=$(unzip -p bootstrap-aarch64.zip "$lib" 2>/dev/null | strings 2>/dev/null | grep "com\.termux/files")
  if [ -n "$result" ]; then
    echo "=== $lib ===" 
    echo "$result" | head -5
  fi
done
```

---

## 🐛 Known Issues & Solutions

### Issue: "Certificate verification failed" / "No system certificates available"
**Symptom:**
```
W: https://mirrors.../InRelease: No system certificates available. Try installing ca-certificates.
Certificate verification failed: The certificate is NOT trusted.
```

**Root Cause:** `libgnutls.so` has hardcoded path to `/data/data/com.termux/files/usr/etc/tls/cert.pem`

**Solution:** Rebuild `gnutls` package with `TERMUX_APP__PACKAGE_NAME="com.termux"`

**Note:** GnuTLS does NOT support `SSL_CERT_FILE` environment variable (unlike OpenSSL)

### Issue: "Error #12" / APT methods error
**Symptom:** `pkg update` fails with method-related errors

**Root Cause:** `libapt-pkg.so` has hardcoded APT methods path

**Solution:** Already fixed - apt is rebuilt with native paths

### Issue: `clear` command fails / "terminals database is inaccessible"
**Symptom:** Terminal commands like `clear`, `tput` fail

**Root Cause:** Missing `TERMINFO` environment variable

**Solution:** Already fixed in v1.0.38 - `TERMINFO` is set in TermuxShellEnvironment.kt

---

## 📁 Key Files

### CI/CD Pipeline
```
.github/workflows/ci.yml              # Comprehensive CI/CD workflow (11 jobs)
scripts/validate-prefix.sh            # Prefix validation (com.termux required)
scripts/detect-package-changes.sh     # Git-based package change detection
scripts/bootstrap-diff.sh             # Bootstrap comparison report generator
scripts/emulator-smoke-test.sh        # Automated emulator testing
scripts/collect-failure-logs.sh       # Failure artifact collection for Copilot
```

### Environment Variables
```
termux-shared/src/main/kotlin/com/termux/shared/termux/shell/command/environment/TermuxShellEnvironment.kt
```
Sets: HOME, PREFIX, PATH, LD_LIBRARY_PATH, TMPDIR, TERMINFO, DPKG_ADMINDIR, DPKG_DATADIR, SSL_CERT_FILE, CURL_CA_BUNDLE

### Bootstrap Installation
```
app/src/main/kotlin/com/termux/app/TermuxInstaller.kt
```
Handles: Bootstrap extraction, symlink creation, wrapper scripts, path fixing

### Bootstrap Files
```
app/src/main/cpp/bootstrap-aarch64.zip
app/src/main/cpp/bootstrap-arm.zip
app/src/main/cpp/bootstrap-x86_64.zip
app/src/main/cpp/bootstrap-i686.zip
```

### Custom Package Repository
```
repo/
├── aarch64/     # ARM64 packages
├── arm/         # ARMv7 packages
├── x86_64/      # Intel/AMD 64-bit packages
├── i686/        # Intel/AMD 32-bit packages
├── all/         # Architecture-independent packages
└── Release      # Repository metadata
```

---

## 🔄 Typical Workflow for Fixing Hardcoded Paths

1. **Identify the issue** - User reports error
2. **Trace to root cause** - Use `strings` to find hardcoded paths in binaries
3. **Check if package is already rebuilt** - Look in `repo/`
4. **Rebuild package** - Use Docker termux-packages builder
5. **Extract and integrate** - Add to bootstrap zips and repo
6. **Update documentation** - CHANGELOG, this guide, error.md
7. **Test** - Build APK, install, verify fix

---

## 📝 Documentation Files

| File | Purpose |
|------|---------|
| `README.md` | Public-facing project documentation |
| `ARCHITECTURE.md` | Technical architecture details |
| `CHANGELOG.md` | Version history and changes |
| `ROADMAP.md` | Development priorities and progress |
| `CONTRIBUTING.md` | How to contribute |
| `error.md` | Troubleshooting history and solutions |
| `docs/CUSTOM_BOOTSTRAP_BUILD.md` | Package rebuild instructions |
| `docs/AI_SESSION_GUIDE.md` | **This file** - AI session continuity |

---

## 🚨 Important Reminders

1. **Binary paths cannot be environment-overridden** - Must rebuild from source
2. **GnuTLS ≠ OpenSSL** - Different cert path mechanisms, no env var override
3. **LD_LIBRARY_PATH overrides RUNPATH** - This is why most libs work despite wrong RUNPATH
4. **Test on real device** - Emulators may behave differently
5. **All 4 architectures** - aarch64, arm, x86_64, i686 must be updated together

---

## 📅 Session History

### 2026-01-20: Plugin Integration (v2.0.5)
- **Task:** Integrate Termux:Boot/Styling/Widget

#### Termux:Boot Integration (4 files)
- `BootPreferences.kt` - DataStore preferences
- `BootScriptExecutor.kt` - Runs `~/.termux/boot/` scripts
- `BootService.kt` - Foreground service with wake lock
- `BootModule.kt` - Hilt DI module
- Integrated with `SystemEventReceiver` for `BOOT_COMPLETED`

#### Termux:Styling Integration (5 files)
- `ColorScheme.kt` - 11 built-in schemes (Dracula, Monokai, Nord, etc.) and their `colors.properties` form
- `TerminalFonts.kt` - The one font catalogue: what ships, what the user installed, and how a font is
  installed by writing `~/.termux/font.ttf`
- `StylingManager.kt` - The two catalogues, read-only; every write belongs to `TerminalSettingsStore`
- `StylingModule.kt` - Hilt DI

The standalone styling screen is gone: colours and fonts are part of the one settings screen, under
`ui/settings/SettingsSectionsAppearance.kt`. A second screen with its own copies of the same controls is how
the two ended up with different font-size ranges.

#### Termux:Widget Integration (6 files + layouts)
- `ShortcutScanner.kt` - Scans `~/.shortcuts/`
- `TermuxWidgetProvider.kt` - AppWidgetProvider for 3 sizes
- `WidgetRemoteViewsService.kt` - List widget adapter
- `WidgetConfigureActivity.kt` - Compose UI
- `WidgetPreferences.kt` - DataStore settings
- Widget layouts: 1x1, 2x1 (label), 4x1 (list)

#### Build Results
- All 5 workflows: ✅ success
- Release: **v2.0.5** with 5 APK variants
- Commit: `52a27af`

---

### 2026-01-18: CI/CD Fixes & Debug APK Testing
- **Task:** Fix version numbering in releases and change workflow to debug builds
- **Issues Found & Fixed:**
  1. **Version Format Bug:** `grep -oP` failed on CI (not portable), falling back to date-based version (`v1.0.20260118-build.158`). Fixed by using `sed` instead.
  2. **.md Files in Releases:** Workflow copied all `*.md` files to release assets. Removed from upload steps.
  3. **Auto-releases:** Changed workflow to build debug APKs by default; releases now require manual `workflow_dispatch` with `create_release=true`.
  
- **CI Changes Made:**
  | Change | Details |
  |--------|---------|
  | Version extraction | Changed from `grep -oP` to `sed -n 's/.*versionName\s*"\([^"]*\)".*/\1/p'` |
  | Release assets | Removed `*.md` from both prep and upload steps |
  | Build mode | Default to debug APKs; release builds only on manual trigger |
  | Debug retention | Increased from 14 to 30 days |
  
- **Testing Results (v1.0.60 Debug APK):**
  | Test | Status | Notes |
  |------|--------|-------|
  | App Launch | ✅ | Starts correctly |
  | Bootstrap Install | ✅ | All wrapper scripts created |
  | `pkg update` | ✅ | Mirror selected, packages fetched |
  | `pkg install vim` | ✅ | dpkg wrapper rewriting paths |
  | `pkg install python` | ✅ | 20 packages (114MB) installed |
  | `python --version` | ✅ | Python 3.12.12 |
  | `pip --version` | ✅ | pip 25.3 (correct com.termux path) |
  | `python -c "print(42)"` | ✅ | Executes correctly |

- **Status:** ✅ Complete - All core functionality working, ready for release when desired

### 2026-01-18: Complete CI/CD Pipeline Implementation
- **Task:** Create fully automated CI/CD pipeline for Termux-Kotlin OS project
- **Created Scripts:**
  | Script | Purpose |
  |--------|---------|
  | `scripts/validate-prefix.sh` | POSIX-compliant validator ensuring `com.termux` prefix. Intelligently skips Java package declarations/imports while catching real violations in runtime paths |
  | `scripts/detect-package-changes.sh` | Detects which packages need rebuilding based on git diff against last successful build |
  | `scripts/bootstrap-diff.sh` | Generates Markdown diff reports comparing bootstrap versions (added/removed/changed files, size analysis) |
  | `scripts/emulator-smoke-test.sh` | Automated headless Android emulator tests (pkg update, install coreutils, termux-info, etc.) |
  | `scripts/collect-failure-logs.sh` | Collects failure artifacts with `SUMMARY.md` structured for Copilot debugging |

- **Created Workflow:** `.github/workflows/ci.yml` with 11 jobs:
  1. `validate_prefix` - Runs prefix validation
  2. `detect_package_changes` - Identifies packages needing rebuild
  3. `build_packages` - Docker-based package building (4 architectures)
  4. `build_bootstrap` - Bootstrap regeneration with diff analysis
  5. `build_apk` - Android APK build
  6. `emulator_test` - Headless emulator smoke tests
  7. `publish_repo` - Publishes packages to gh-pages at `repo/<arch>/`
  8. `release` - Creates GitHub releases with APK, bootstraps, diff reports
  9. `update_docs` - Updates CHANGELOG.md and error.md automatically
  10. `pr_comment` - Adds build status summary to PRs
  11. `cleanup` - Removes old workflow runs

- **Prefix Validation Rules:**
  - **FORBIDDEN:** `com.termux` (exact match, no suffix)
  - **ALLOWED:** `com.termux` (has .kotlin suffix)
  - **ALLOWED:** Java package declarations like `package com.termux.app` (namespace, not application ID)
  - **FORBIDDEN:** Runtime paths like `/data/data/com.termux/files/usr/bin/bash`

- **Fixed Hardcoded Paths:**
  | File | Change |
  |------|--------|
  | `ProfileRepository.kt:42` | Changed `/data/data/com.termux/files/usr/bin/bash` → `TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH + "/bash"` |
  | `TermuxCtl.kt:422` | Changed `/data/data/com.termux/files/home/...` → `TermuxConstants.TERMUX_HOME_DIR_PATH + "/..."` |
  | `PackageDoctor.kt:39` | Changed hardcoded path → `TermuxConstants.TERMUX_PREFIX_DIR_PATH` |
  | `PackageBackupManager.kt:46-47` | Changed hardcoded paths → `TermuxConstants.TERMUX_PREFIX_DIR_PATH` and `TERMUX_HOME_DIR_PATH` |

- **Failure Log Collection:** On any CI failure, structured logs are collected to `artifacts/failures/<job-name>/SUMMARY.md` for easy Copilot debugging

- **Status:** ✅ Complete - All scripts created, workflow configured, prefix validator passing

### 2026-01-18: APK/ISO Debug Toolkit Installation (COMPLETED)
- **Goal:** Set up complete APK and ISO debugging toolkit in VM
- **APK Tools Installed (16 tools):**
  - jadx, jadx-gui (Java decompiler)
  - apktool (APK unpacking/repacking)
  - smali/baksmali (DEX assembler/disassembler)
  - dex2jar (DEX to JAR conversion)
  - uber-apk-signer (APK signing)
  - bytecode-viewer (multi-format viewer)
  - androguard (Python APK analysis)
  - frida, objection (dynamic instrumentation)
  - quark-engine (malware analysis)
  - apkleaks (API/secret leakage detection)
  - ghidra (NSA reverse engineering)
  - aapt2, apkanalyzer (Android SDK tools)
- **ISO Tools Installed (18+ tools):**
  - xorriso, isoinfo, genisoimage (ISO manipulation)
  - 7z/p7zip (archive extraction)
  - binwalk (firmware analysis)
  - sleuthkit (fls, mmls - forensics)
  - squashfs-tools (SquashFS handling)
  - qemu-img (disk image conversion)
  - testdisk, foremost (recovery)
  - fdisk, gdisk, parted (partition tools)
  - Custom helpers: iso-mount, iso-extract, iso-info, squashfs-extract, img-info
- **Scripts Created:**
  - `scripts/install-apk-tools.sh` - APK tools installer
  - `scripts/install-iso-tools.sh` - ISO tools installer
  - `scripts/validate-debug-env.sh` - Environment validator
  - `debug.sh` - Interactive launcher menu
  - `tools/registry.md` - Tool documentation
- **Validation:** 49/49 tools passing ✅
- **Status:** ✅ Complete - VM is fully equipped debugging workstation

### 2026-01-17: SSL Certificate Issue (RESOLVED)
- **Problem:** `pkg update` fails with certificate verification error
- **Discovery:** libgnutls.so has hardcoded `/data/data/com.termux/files/usr/etc/tls/cert.pem`
- **Solution:** Rebuilt libgnutls, libcurl, libgpg-error with native com.termux paths
- **Status:** ✅ Fixed in v1.0.39

### 2026-01-17: Upstream Package Compatibility (RESOLVED)
- **Problem:** `pkg install python` fails with "Permission denied" on `./data/data/com.termux`
- **Discovery:** Upstream .deb packages contain files with absolute paths inside archives
- **Solution:** Enhanced dpkg wrapper to rewrite package paths on-the-fly during installation
- **Status:** ✅ Fixed in v1.0.42

---

## 🧠 Quick Reference - Key Facts

**Commit these to memory at session start:**

### Build Commands
```bash
./gradlew assembleDebug          # Build debug APK
./gradlew assembleRelease        # Build release APK
./gradlew testDebugUnitTest      # Run tests
./gradlew detekt                 # Kotlin static analysis
./gradlew lint                   # Android lint
```

### Package Identity
- **Package Name:** `com.termux`
- **Data Path:** `/data/data/com.termux/files/usr`
- **Can coexist with original Termux**

### Critical Environment Variables (TermuxShellEnvironment.kt)
| Variable | Value |
|----------|-------|
| `HOME` | `/data/data/com.termux/files/home` |
| `PREFIX` | `/data/data/com.termux/files/usr` |
| `LD_LIBRARY_PATH` | `$PREFIX/lib` (overrides RUNPATH!) |
| `TERMINFO` | `$PREFIX/share/terminfo` |
| `SSL_CERT_FILE` | `$PREFIX/etc/tls/cert.pem` |
| `DPKG_ADMINDIR` | `$PREFIX/var/lib/dpkg` |

### Architecture Stack
```
Compose UI → ViewModels + StateFlow → Repositories → DataStore/Room
Core: Hilt DI, Coroutines, Flow, Sealed Result<T,E> types
Modules: app, terminal-emulator, terminal-view, termux-shared
```

### Docker Package Rebuild
```bash
docker exec termux-package-builder bash -c '
  cd /home/builder/termux-packages
  sed -i "s/com.termux/com.termux/" scripts/properties.sh
  ./build-package.sh -a aarch64 <package-name>
'
```

### Code Style (Detekt enforced)
- Max 200 chars/line, 100 lines/method, 600 lines/class
- Prefer `val` over `var`, use `?.` safe calls
- Add KDoc for public APIs
- Follow Kotlin coding conventions

### GitHub
- **Owner:** `reapercanuk39`
- **Main Repos:** termux-kotlin-app, termux-kotlin-api, Obsidian, MediaWriter

### Obsidian OS
- **Default Login:** `obsidian` / `toor`
- **Build:** `./scripts/rebuild-iso.sh`
- **Faster compression:** Use `zstd` instead of `xz` (3-4x faster)

---

### 2026-01-18: v1.0.48-v1.0.50 - Complete dpkg Wrapper Fix

**Session Summary:** Fixed 3 errors blocking `pkg install vim` from working.

| Version | Error | Problem | Fix |
|---------|-------|---------|-----|
| v1.0.48 | #18 | postinst has bad permissions 644 | chmod 0755 DEBIAN scripts |
| v1.0.49 | #19 | conffile path doesn't exist in package | sed DEBIAN/conffiles paths |
| v1.0.50 | #20 | dpkg-deb stdout mixed with return value | redirect stdout to log file |

**Testing Results (v1.0.50):**
| Test | Result |
|------|--------|
| Bootstrap completion | ✅ All paths use com.termux |
| `pkg update` | ✅ Mirrors detected, packages fetched |
| `pkg install vim` | ✅ **WORKS!** |
| update-alternatives | ✅ All paths correct |

**Key Technical Insight:** The dpkg wrapper's `rewrite_deb()` function was correctly rewriting package paths, but had 3 issues:
1. DEBIAN scripts lost executable permissions during extraction
2. DEBIAN/conffiles still referenced old paths
3. dpkg-deb --build stdout was captured by caller, corrupting return path

**Files Modified:**
- `app/src/main/kotlin/com/termux/app/TermuxInstaller.kt` - All 3 fixes
- `CHANGELOG.md` - v1.0.48, v1.0.49, v1.0.50
- `error.md` - Errors #18, #19, #20

---

*Last updated: 2026-01-18 (v1.0.50 - pkg install vim SUCCESS)*

### 2026-01-18: v1.0.51-v1.0.53 - dpkg --recursive Fix

**Session Summary:** Fixed critical bug where apt's `dpkg --recursive` mode wasn't handled.

| Version | Error | Problem | Fix |
|---------|-------|---------|-----|
| v1.0.51 | #21 | tar detection assumes no rewrite | Assume rewrite needed if check fails |
| v1.0.52 | #22 debug | No logging = couldn't debug | Add global LOG_FILE at script start |
| v1.0.53 | #22 | dpkg --recursive not handled | Detect recursive mode, rewrite all debs in directory |

**Root Cause Discovery (via v1.0.52 debug logs):**
apt calls dpkg with: `dpkg --recursive /path/to/apt-dpkg-install-xxx/`
Wrapper checked: `if [ -f "$arg" ] && [[ "$arg" == *.deb ]]`
Result: Directory doesn't match → no rewrites → packages fail with "Permission denied"

**Fix Applied (v1.0.53):**
1. Detect `--recursive` or `-R` flag
2. When directory arg found + recursive_mode=1:
   - Loop through `*.deb` files in directory
   - Rewrite each with rewrite_deb()
   - Move rewritten deb back to original location
3. Pass original directory to dpkg.real

**Testing Results (v1.0.53):**
| Test | Result |
|------|--------|
| Bootstrap completion | ✅ All paths use com.termux |
| `pkg update` | ✅ Mirrors work |
| `pkg install vim` | ✅ Works |
| `pkg install python` | ✅ **Python 3.12.12 WORKS!** |
| pip | ⚠️ Shebang issue (Error #23, minor) |

**Packages Successfully Installed:**
- python, python-pip, python-ensurepip-wheels
- libllvm (33.5 MB!), llvm, lld, clang, libcompiler-rt
- libicu, libxml2, libffi, libexpat, libsqlite, glib
- make, pkg-config, ndk-sysroot, ncurses-ui-libs, gdbm, libcrypt

**Files Modified:**
- `TermuxInstaller.kt` - Handle dpkg --recursive mode
- `error.md` - Errors #21, #22, #23
- `CHANGELOG.md` - v1.0.51-v1.0.53

---

*Last updated: 2026-01-18 (v1.0.53 - pkg install python SUCCESS)*

### 2026-01-18: v1.0.54-v1.0.56 - pip Shebang Fix

**Session Summary:** Fixed pip shebang issue (Error #23/24) requiring multiple attempts.

| Version | Error | Problem | Fix | Result |
|---------|-------|---------|-----|--------|
| v1.0.54 | #23 | Extension matching missed `pip` | Use `file` command | ❌ `file` not in bootstrap |
| v1.0.55 | #24 | grep matched binary files | grep all files | ❌ Corrupted binaries |
| v1.0.56 | #24 | Binary files corrupted by sed | Use `grep -I` | 🔄 Testing |

**Root Cause Analysis:**
1. `pip` script has no file extension (not `.py` or `.sh`)
2. Old code only checked files by extension: `-name "*.py" -o -name "*.sh"`
3. First fix attempt used `file` command - not available in bootstrap
4. Second fix grepped ALL files - corrupted binaries (407 files modified!)
5. Final fix: `grep -qI` flag skips binary files (checks for null bytes)

**Final Fix (v1.0.56):**
```bash
# grep -I skips binary files (treats them as non-matching)
while IFS= read -r -d '' file; do
    if grep -qI "$OLD_PREFIX" "$file" 2>/dev/null; then
        sed -i "s|$OLD_PREFIX|$NEW_PREFIX|g" "$file"
    fi
done < <(find pkg_root -type f -print0)
```

**Key Changes to rewrite_deb():**
1. Removed early-skip logic (always process all packages)
2. Use `grep -qI` to skip binary files
3. Use `find -print0 | read -d ''` for safe filename handling

**Files Modified:**
- `TermuxInstaller.kt` - Updated rewrite_deb() function
- `error.md` - Errors #23, #24 documented
- `CHANGELOG.md` - v1.0.54-v1.0.56

---

*Last updated: 2026-01-18 (v1.0.56 - testing pip fix)*

### 2026-01-18: v1.0.57-v1.0.59 - Double Replacement Fix 🎉

**Session Summary:** Fixed the final critical bug - double sed replacement causing `com.termux.kotlin`.

| Version | Error | Problem | Fix | Result |
|---------|-------|---------|-----|--------|
| v1.0.57 | #25 | rewrite_deb exit kills wrapper | `\|\| fallback` pattern | ❌ Still failing |
| v1.0.58 | #26 | `set -e` causes silent exit | Remove `set -e` | ❌ Still failing |
| v1.0.59 | #27 | Double sed replacement | Trailing slash fix | ✅ **ALL TESTS PASS!** |

**Root Cause Analysis (Error #27):**
The sed pattern `s|/data/data/com.termux|/data/data/com.termux|g` was applied TWICE:
1. First pass: `/data/data/com.termux/` → `/data/data/com.termux/`
2. Second pass: `com.termux` still matched as substring of `com.termux`!
3. Result: `/data/data/com.termux.kotlin/` (DOUBLE!)

**Critical Fix (v1.0.59):**
```bash
# Before (matches com.termux as substring):
OLD_PREFIX="/data/data/com.termux"

# After (trailing slash prevents substring match):
OLD_PREFIX="/data/data/com.termux/"
NEW_PREFIX="/data/data/com.termux/"
```

**v1.0.59 Test Results - ALL PASSED! ✅**
| Test | Result |
|------|--------|
| Bootstrap | ✅ com.termux paths |
| pkg update | ✅ Mirrors work |
| pkg install vim | ✅ Works |
| pkg install python | ✅ Python 3.12.12 |
| pip --version | ✅ pip 25.3 |
| pip shebang | ✅ `#!/data/data/com.termux/files/usr/bin/python3.12` (SINGLE .kotlin!) |

**Key Files Modified:**
- `TermuxInstaller.kt` - Lines 703-705: Added trailing slash to OLD_PREFIX/NEW_PREFIX
- `error.md` - Errors #25, #26, #27 documented
- `CHANGELOG.md` - v1.0.57-v1.0.59

**Screenshots:**
- v1059_python.png - Python install success
- v1059_pip.png - pip --version works
- v1059_shebang2.png - Correct shebang with single .kotlin

---

*Last updated: 2026-01-18 (v1.0.59 - ALL CORE FUNCTIONALITY WORKING!)*

### 2026-01-18: v1.1.0 - First Stable Release 🎉

**Session Summary:** After extensive testing and 27+ bug fixes, releasing first stable version.

**All Errors Resolved:**
| Error # | Issue | Fix Version |
|---------|-------|-------------|
| #1-#17 | Bootstrap, path, permission issues | v1.0.17-v1.0.47 |
| #18 | postinst permissions | v1.0.48 |
| #19 | conffiles path mismatch | v1.0.49 |
| #20 | dpkg-deb stdout mixing | v1.0.50 |
| #21 | tar detection failures | v1.0.51 |
| #22 | dpkg --recursive not handled | v1.0.53 |
| #23-#24 | pip shebang binary corruption | v1.0.56 |
| #25-#26 | set -e / exit handling | v1.0.58 |
| #27 | Double sed replacement (.kotlin.kotlin) | v1.0.59 |

**v1.1.0 Release Features:**
- ✅ Complete Kotlin conversion (100% Kotlin)
- ✅ 66 packages rebuilt with native `com.termux` paths
- ✅ 716+ binaries with correct compiled paths
- ✅ Full upstream package compatibility (3000+ packages)
- ✅ On-the-fly dpkg path rewriting
- ✅ SSL/TLS certificate verification working
- ✅ Python 3.12.12, pip 25.3 working
- ✅ vim, nano, git, nodejs all installable
- ✅ All 4 architectures: aarch64, arm, x86_64, i686

**Release Process:**
1. Version bumped to 1.1.0 (versionCode 110)
2. Tag v1.1.0 triggers release.yml workflow
3. Builds signed release APKs for all architectures
4. Creates GitHub Release with changelog

---

### 2026-01-18: v1.1.2 - MOTD Welcome Message Fix 🎉

**Session Summary:** Fixed the MOTD (Message of the Day) display issue - the app now shows a clean welcome message instead of verbose bootstrap logs.

**Problem:**
After bootstrap installation, users saw:
```
Starting fallback run of termux bootstrap second stage
[*] Running termux bootstrap second stage
[*] Running postinst maintainer scripts
[*] Running 'coreutils' package postinst
update-alternatives: using /data/data/com.termux/files/usr/libexec/coreutils/cat to provide...
...
-bash-5.3$
```

**Expected (like original Termux):**
```
Welcome to Termux!

Docs:       https://termux.dev/docs
Donate:     https://termux.dev/donate
Community:  https://termux.dev/community

Working with packages:
  Search:  pkg search <query>
  Install: pkg install <package>
  Upgrade: pkg upgrade
...
$
```

**Root Cause Analysis:**
1. Previous commit (4f5afa10) claimed to fix MOTD but only modified `build.gradle` hash
2. The actual bootstrap files were **never updated**
3. The fallback script `/etc/profile.d/01-termux-bootstrap-second-stage-fallback.sh` runs during shell startup
4. It echoes "Starting fallback run..." and runs second stage with all verbose output going to terminal
5. The MOTD from `/etc/motd` is supposed to show AFTER this script deletes itself

**Fix Applied:**
1. Modified all 4 bootstrap zips (aarch64, arm, i686, x86_64)
2. Changed the fallback script to run silently:
   ```bash
   # Before:
   echo "Starting fallback run of termux bootstrap second stage"
   "/path/to/termux-bootstrap-second-stage.sh" || exit $?
   
   # After:
   # Run silently - redirect output to /dev/null so MOTD welcome message shows cleanly
   "/path/to/termux-bootstrap-second-stage.sh" > /dev/null 2>&1 || exit $?
   ```
3. Updated build.gradle with new bootstrap hashes

**Files Modified:**
| File | Change |
|------|--------|
| `app/src/main/cpp/bootstrap-aarch64.zip` | Fixed fallback script to run silently |
| `app/src/main/cpp/bootstrap-arm.zip` | Fixed fallback script to run silently |
| `app/src/main/cpp/bootstrap-i686.zip` | Fixed fallback script to run silently |
| `app/src/main/cpp/bootstrap-x86_64.zip` | Fixed fallback script to run silently |
| `app/build.gradle` | Updated SHA256 hashes for all 4 bootstraps |

**New Bootstrap Hashes:**
```
aarch64: bc1026bd179931f62cc0a0a1c76600ac238aae1068edcc562de5531b1d03d0a7
arm:     f54dcd02ee7b90034ee91c1b95adfbb3462d1ded7724ef9c5bad74e8ae2d09c0
i686:    3688035a6433c5da6ffc91b5a5f31e771442c97257bf49e84630a132912bd224
x86_64:  a9b227aa5acdc3194044e3844dd7e5ab153c3fa049779f0d221eaa3b4b533bd2
```

**CI/CD Results:**
- CI Pipeline #166: ✅ All jobs passed
- Build APK: ✅ Debug APK built successfully
- Artifacts: Available for download

**Expected Behavior After Fix:**
- Second stage bootstrap still runs (configures packages)
- Output redirected to `/dev/null` (logs to Android logcat if needed)
- User sees clean MOTD welcome message
- First-run experience matches original Termux app

---

### 2026-01-18: v1.1.3 - dpkg Wrapper Performance Fix 🚀

**Session Summary:** Fixed critical performance issue where `pkg install` would freeze on large packages.

**Problem:**
- User reported `pkg install python` and `pkg install termux-*` would freeze after downloading
- App would hang indefinitely during the dpkg installation phase
- Same issue affected any installation with large packages (llvm, clang, etc.)

**Root Cause Analysis:**
1. dpkg wrapper rewrites paths in .deb packages on-the-fly
2. Used `find pkg_root -type f -print0 | while read file; do grep -qI...` pattern
3. For llvm package: **1,701 files** = 1,701 separate grep processes!
4. Each process has shell startup overhead
5. Total time: minutes (or forever on slow devices)

**Fix Applied:**
```bash
# Before (O(n) grep processes):
while IFS= read -r -d '' file; do
    if grep -qI "$OLD_PREFIX" "$file"; then
        sed -i "s|$OLD_PREFIX|$NEW_PREFIX|g" "$file"
    fi
done < <(find pkg_root -type f -print0)

# After (single recursive grep):
while IFS= read -r file; do
    sed -i "s|$OLD_PREFIX|$NEW_PREFIX|g" "$file"
done < <(grep -rIl "$OLD_PREFIX" pkg_root || true)
```

**Key Insight:**
- `grep -rIl` does recursive search in ONE process
- `-r` = recursive, `-I` = skip binary, `-l` = list filenames only
- Same functionality, orders of magnitude faster

**Test Results (v1.1.3):**
| Test | Before | After |
|------|--------|-------|
| pkg install python (20 packages, 117MB) | ∞ (freeze) | ~3 minutes ✅ |
| llvm package (1701 files) | ∞ (hang) | ~30 seconds ✅ |
| pip --version | N/A | pip 25.3 ✅ |

**Files Modified:**
- `app/src/main/kotlin/com/termux/app/TermuxInstaller.kt` - Optimized grep pattern
- `error.md` - Error #28 documented

---

*Last updated: 2026-01-18 (v1.1.3 - dpkg WRAPPER PERFORMANCE FIX!)*

---

## 📱 Official Termux APK Analysis (v0.118.3)

> This section documents a complete reverse-engineering analysis of the official Termux app (v0.118.3) using jadx, apktool, and standard Linux tools. Use this as a reference for understanding the upstream structure.

### APK Overview

| Property | Value |
|----------|-------|
| **Version** | v0.118.3 |
| **Package** | `com.termux` |
| **APK Size** | 113 MB (universal) |
| **Extracted Size** | 212 MB |
| **Total Files** | 9,102 |
| **Total Directories** | 726 |
| **DEX Files** | 29 (classes.dex through classes29.dex) |
| **Smali Classes** | 9,102 .smali files |

### APK Top-Level Structure

```
termux-app-v0.118.3/
├── AndroidManifest.xml          # App manifest (permissions, components)
├── apktool.yml                  # Apktool metadata
├── lib/                         # Native libraries (4 architectures)
│   ├── arm64-v8a/
│   │   ├── libtermux-bootstrap.so    # 28 MB - Bootstrap filesystem (ELF+ZIP hybrid)
│   │   └── libtermux.so              # 9 KB - JNI bridge
│   ├── armeabi-v7a/
│   ├── x86/
│   └── x86_64/
├── res/                         # Android resources (144 subdirs)
│   ├── layout/                  # 141 XML layouts
│   ├── drawable*/               # Icons, images (119 base + density variants)
│   ├── color*/                  # Color definitions (94 files)
│   ├── values*/                 # Strings, styles, dimensions
│   └── ...
├── smali/                       # Decompiled DEX (29 directories)
│   ├── smali/                   # classes.dex
│   ├── smali_classes2/          # classes2.dex
│   └── ... (through smali_classes29/)
├── original/                    # Original META-INF, manifest
└── unknown/                     # Kotlin metadata, version files
    ├── META-INF/                # Library versions, kotlin modules
    └── kotlin/                  # Kotlin builtins
```

### Android Components (from AndroidManifest.xml)

| Type | Component | Purpose |
|------|-----------|---------|
| **Activity** | `TermuxActivity` | Main terminal UI (launcher) |
| **Activity** | `SettingsActivity` | App settings |
| **Activity** | `ReportActivity` | Error reporting |
| **Activity** | `TermuxFileReceiverActivity` | Share-to-Termux handler |
| **Service** | `TermuxService` | Background terminal sessions |
| **Service** | `RunCommandService` | External command execution |
| **Provider** | `TermuxDocumentsProvider` | SAF file access |
| **Provider** | `TermuxOpenReceiver$ContentProvider` | termux-open handler |
| **Receiver** | `TermuxOpenReceiver` | Intent receiver |

### Permissions

```
android.permission.INTERNET                    # Network access
android.permission.ACCESS_NETWORK_STATE        # Network state
android.permission.WRITE_EXTERNAL_STORAGE      # Legacy storage
android.permission.MANAGE_EXTERNAL_STORAGE     # Scoped storage
android.permission.WAKE_LOCK                   # Keep CPU awake
android.permission.FOREGROUND_SERVICE          # Background execution
android.permission.SYSTEM_ALERT_WINDOW         # Floating windows
android.permission.REQUEST_INSTALL_PACKAGES    # APK installation
android.permission.READ_LOGS                   # Logcat access
com.termux.permission.RUN_COMMAND              # Custom permission
```

---

## 📦 Bootstrap Filesystem Analysis

> The bootstrap is stored as a **hybrid ELF+ZIP** file (`libtermux-bootstrap.so`). Android loads it as a native library, but it's actually a ZIP archive embedded after a minimal ELF stub. This clever trick allows shipping the entire Linux filesystem inside the APK.

### Bootstrap Overview

| Property | Value |
|----------|-------|
| **Compressed Size** | ~28 MB (inside APK) |
| **Uncompressed Size** | 77 MB |
| **Total Files** | 3,226 |
| **Symlinks** | 1,000+ (defined in SYMLINKS.txt) |

### Bootstrap Directory Tree

```
usr/                                 # PREFIX ($PREFIX = /data/data/com.termux/files/usr)
├── bin/                             # 252 executables
│   ├── [173 ELF binaries]           # Compiled programs
│   └── [82 shell scripts]           # Wrapper scripts
├── lib/                             # 59 shared libraries + subdirs
│   ├── *.so                         # Main libraries (libcurl, libssl, etc.)
│   ├── apt/methods/                 # APT transport methods
│   ├── bash/                        # Bash loadable builtins
│   ├── cmake/                       # CMake modules
│   ├── engines-3/                   # OpenSSL engines
│   ├── gawk/                        # Gawk extensions
│   ├── ossl-modules/                # OpenSSL modules
│   └── pkgconfig/                   # pkg-config files
├── libexec/                         # Helper executables
│   ├── awk/                         # gawk helpers
│   ├── coreutils/                   # coreutils helpers
│   ├── dpkg/                        # dpkg helpers
│   ├── termux/                      # Termux commands
│   ├── termux-am/am.apk             # Activity Manager bridge
│   └── installed-tests/             # Package tests
├── etc/                             # Configuration files
│   ├── apt/sources.list             # Package sources
│   ├── bash.bashrc                  # Bash config
│   ├── profile                      # Login profile
│   ├── profile.d/                   # Profile scripts
│   ├── tls/cert.pem                 # CA certificates
│   ├── termux/                      # Termux config
│   │   ├── bootstrap/               # Bootstrap scripts
│   │   └── mirrors/                 # Mirror lists (asia, europe, etc.)
│   ├── motd                         # Message of the day
│   └── nanorc                       # Nano config
├── include/                         # C/C++ headers (22 subdirs)
├── share/                           # Shared data
│   ├── bash-completion/             # Bash completions
│   ├── doc/                         # Package documentation
│   ├── info/                        # Info pages
│   ├── man/                         # Man pages
│   ├── terminfo/                    # Terminal definitions
│   ├── LICENSES/                    # License files
│   └── ...
├── var/                             # Variable data
│   └── lib/dpkg/                    # DPKG database
│       ├── available                # Available packages
│       ├── info/                    # Package info (*.list, *.md5sums, etc.)
│       └── status                   # Installed package status
├── tmp/                             # Temporary directory
└── SYMLINKS.txt                     # Symlink definitions (62KB)
```

---

## 🔧 bin/ Directory - Complete Breakdown

### ELF Binaries (173 files)

| Category | Binaries |
|----------|----------|
| **Core Utils** | `coreutils` (multicall), `bash`, `dash`, `sed`, `grep`, `gawk`, `find`, `xargs` |
| **Package Mgmt** | `apt`, `apt-get`, `apt-cache`, `apt-config`, `apt-mark`, `dpkg`, `dpkg-deb`, `dpkg-query`, `dpkg-divert`, `dpkg-split`, `dpkg-trigger` |
| **Compression** | `gzip`, `bzip2`, `xz`, `zstd`, `tar`, `unzip` |
| **Text/Editor** | `nano`, `ed`, `less`, `more`, `diff`, `diff3`, `sdiff`, `cmp`, `patch` |
| **Network** | `curl`, `telnet`, `tftp`, `ftp`, `hostname`, `dnsdomainname`, `ifconfig`, `netstat`, `route`, `arp` |
| **Process Mgmt** | `ps`, `pgrep`, `pkill`, `killall`, `pstree`, `fuser`, `uptime`, `watch`, `free`, `vmstat`, `lsof` |
| **Filesystem** | `losetup`, `blockdev`, `mkfs.*`, `fsck.*`, `hardlink` |
| **System Info** | `lscpu`, `lsipc`, `lsfd`, `lsirq`, `lsclocks`, `dmesg`, `sysctl` |
| **Security** | `gpgv`, `dumpsexp`, `hmac256`, `mpicalc` |
| **Terminal** | `clear`, `tset`, `setterm`, `dialog` |
| **Text Tools** | `col`, `colcrt`, `colrm`, `column`, `rev`, `ul`, `look`, `hexdump` |
| **Misc Utils** | `cal`, `mcookie`, `rename`, `script`, `scriptreplay`, `ionice`, `taskset`, `chrt`, `renice`, `flock`, `nsenter`, `unshare` |
| **Termux** | `termux-am-socket` |

### Shell Scripts (82 files)

| Category | Scripts |
|----------|---------|
| **Android Bridge** | `am`, `pm`, `cmd`, `settings`, `dalvikvm`, `getprop`, `logcat` |
| **Network** | `ping`, `ping6` |
| **Auth** | `su`, `login` |
| **Pkg Config** | `curl-config`, `pcre2-config`, `ncursesw6-config`, `gpg-error-config`, `gpgrt-config`, `libassuan-config`, `libgcrypt-config`, `npth-config` |
| **Compression** | `gunzip`, `gzexe`, `uncompress`, `zcat`, `zcmp`, `zdiff`, `zegrep`, `zfgrep`, `zforce`, `zgrep`, `zmore`, `znew`, `bzdiff`, `bzgrep`, `bzmore`, `xzdiff`, `xzgrep`, `xzless`, `xzmore`, `zstdgrep`, `zstdless` |
| **Grep Wrappers** | `egrep`, `fgrep`, `zipgrep` |
| **Termux Tools** | `pkg`, `termux-am`, `termux-backup`, `termux-restore`, `termux-change-repo`, `termux-fix-shebang`, `termux-info`, `termux-open`, `termux-open-url`, `termux-reload-settings`, `termux-reset`, `termux-setup-package-manager`, `termux-setup-storage`, `termux-wake-lock`, `termux-wake-unlock`, `termux-exec-ld-preload-lib`, `termux-exec-system-linker-exec`, `termux-apps-info-*`, `termux-scoped-env-variable*` |
| **Misc** | `df` (wrapper), `top` (wrapper), `chsh`, `savelog`, `run-parts`, `red` (ed alias) |
| **dpkg Perl** | `dpkg-buildapi`, `dpkg-buildtree`, `dpkg-fsys-usrunmess` |

---

## 📚 lib/ Directory - Shared Libraries

### Core Libraries (59 .so files)

| Library | Size | Purpose |
|---------|------|---------|
| `libcrypto.so.3` | 4.6 MB | OpenSSL cryptography |
| `libunistring.so` | 2.0 MB | Unicode string handling |
| `libapt-pkg.so` | 1.9 MB | APT package management |
| `libgnutls.so` | 1.8 MB | GnuTLS SSL/TLS |
| `libc++_shared.so` | 1.3 MB | C++ standard library |
| `libiconv.so` | 1.1 MB | Character encoding conversion |
| `libgcrypt.so` | 995 KB | GNU cryptography |
| `libunbound.so` | 971 KB | DNS resolution |
| `libssl.so.3` | 849 KB | OpenSSL SSL/TLS |
| `libcurl.so` | 829 KB | HTTP/network client |
| `libzstd.so` | 820 KB | Zstd compression |
| `libapt-private.so` | 436 KB | APT internals |
| `libmpfr.so` | 428 KB | Multi-precision floats |
| `libgmp.so` | 402 KB | Multi-precision math |
| `libncursesw.so` | 384 KB | Terminal UI |
| `libnettle.so` | 312 KB | Cryptographic primitives |
| `libreadline.so` | 310 KB | Line editing |
| `libevent-2.1.so` | 300 KB | Event notification |
| `libhogweed.so` | 291 KB | Nettle public key |
| `libsmartcols.so` | 257 KB | Column-formatted output |
| `libssh2.so` | 248 KB | SSH2 protocol |
| `libidn2.so` | 193 KB | Internationalized DNS |
| `libandroid-selinux.so` | 179 KB | SELinux for Android |
| `liblz4.so` | 171 KB | LZ4 compression |
| `liblzma.so` | 160 KB | LZMA compression |
| `libnghttp2.so` | 159 KB | HTTP/2 protocol |
| `libnghttp3.so` | 148 KB | HTTP/3 protocol |
| `libtirpc.so` | 145 KB | RPC library |
| `libgpg-error.so` | 133 KB | GPG error handling |
| `liblsof.so` | 103 KB | List open files |
| `libgnutlsxx.so` | 80 KB | GnuTLS C++ bindings |
| `libassuan.so` | 71 KB | GPG IPC |
| `libbz2.so` | 71 KB | Bzip2 compression |
| `libz.so` | 72 KB | Zlib compression |
| `libandroid-glob.so` | 67 KB | Glob patterns |
| `libgnutls-dane.so` | 53 KB | DANE support |
| `libtermux-exec*.so` | ~53 KB each | Termux exec helpers |
| `libtermux-core*.so` | ~52 KB each | Termux core helpers |
| `libpcre2-*.so` | ~450 KB total | Regex (8/16/32-bit) |
| ... | ... | ... |

### APT Methods (lib/apt/methods/)

| Method | Purpose |
|--------|---------|
| `copy` | Local file copy |
| `file` | Local file:// URLs |
| `gpgv` | GPG signature verification |
| `http` | HTTP/HTTPS downloads |
| `rsh` | Remote shell |
| `store` | Local storage |

---

## 📂 etc/ Directory - Configuration

```
etc/
├── apt/
│   └── sources.list              # deb https://packages.termux.dev/apt/termux-main stable main
├── alternatives/
│   └── README
├── bash.bashrc                    # System-wide bash config
├── hosts                          # Static hostname mappings
├── inputrc                        # Readline config
├── motd                           # Welcome message
├── motd-playstore                 # Play Store variant
├── motd.sh                        # Dynamic MOTD script
├── nanorc                         # Nano editor config
├── netconfig                      # Network configuration
├── profile                        # Login shell profile
├── profile.d/
│   ├── 01-termux-bootstrap-second-stage-fallback.sh  # First-run bootstrap
│   ├── gawk.sh                    # Gawk environment
│   ├── gawk.csh                   # Gawk for csh
│   └── init-termux-properties.sh  # Property initialization
├── termux/
│   ├── bootstrap/
│   │   └── termux-bootstrap-second-stage.sh  # Main bootstrap script
│   └── mirrors/
│       ├── default                # Default mirror
│       ├── asia/                  # 18 Asian mirrors
│       ├── europe/                # 12 European mirrors
│       └── ...
├── termux-login.sh                # Login hook
└── tls/
    ├── cert.pem                   # CA certificates (256KB)
    └── openssl.cnf                # OpenSSL config
```

---

## 🔍 Smali/Java Class Structure

### Main Termux Packages

| Package | Classes | Purpose |
|---------|---------|---------|
| `com.termux.app` | ~30 | Main app (TermuxActivity, TermuxService, etc.) |
| `com.termux.terminal` | ~15 | Terminal emulation (TerminalEmulator, TerminalSession) |
| `com.termux.view` | ~10 | Terminal view (TerminalView, GestureRecognizer) |
| `com.termux.shared` | ~100 | Shared utilities (file, shell, settings, etc.) |
| `com.termux.filepicker` | ~5 | File picker activities |

### Third-Party Libraries

| Package | Classes | Library |
|---------|---------|---------|
| `com.google.common.*` | ~2000 | Guava (collections, concurrency, I/O) |
| `androidx.*` | ~1500 | AndroidX (appcompat, fragment, recyclerview, etc.) |
| `kotlinx.coroutines.*` | ~700 | Kotlin Coroutines |
| `kotlin.*` | ~500 | Kotlin stdlib |
| `io.noties.markwon.*` | ~50 | Markdown rendering |
| `org.lsposed.hiddenapibypass` | ~5 | Hidden API access |

---

## 🔗 SYMLINKS.txt Structure

The `SYMLINKS.txt` file (62KB) defines all symlinks to be created during bootstrap extraction. Format:
```
target←./path/to/symlink
```

### Examples:
```
../../LICENSES/GPL-3.0.txt←./share/doc/bash/copyright
xz←./bin/lzma
xz←./bin/xzcat
xz←./bin/unxz
coreutils←./bin/ls
coreutils←./bin/cat
coreutils←./bin/cp
...
```

Most symlinks point to:
- **License files** - Shared license texts
- **Man pages** - Alternate names for same manual
- **Multicall binaries** - `coreutils`, `xz`, `busybox`-style

---

## 🛠️ Key Termux Scripts Analysis

### `pkg` (Package Manager Frontend)
```bash
#!/data/data/com.termux/files/usr/bin/bash
# Wrapper around apt with Termux-specific features
# - Mirror selection
# - Update prompts
# - install/remove/search commands
```

### `termux-change-repo` (Mirror Selector)
```bash
#!/data/data/com.termux/files/usr/bin/bash
# Interactive dialog for selecting package mirrors
# Uses dialog command for TUI
# Updates /data/data/com.termux/files/usr/etc/apt/sources.list
```

### `termux-setup-storage` (Storage Permission)
```bash
#!/data/data/com.termux/files/usr/bin/bash
# Requests MANAGE_EXTERNAL_STORAGE permission
# Creates symlinks in ~/storage/
```

### `termux-fix-shebang` (Path Fixer)
```bash
#!/data/data/com.termux/files/usr/bin/sh
# Rewrites shebang lines from /usr/bin to Termux prefix
# sed -i "s|^#!/usr/|#!$PREFIX/|" "$file"
```

---

## 📊 Summary Statistics

| Category | Count |
|----------|-------|
| **APK Files** | 9,102 |
| **Bootstrap Files** | 3,226 |
| **ELF Binaries (bin/)** | 173 |
| **Shell Scripts (bin/)** | 82 |
| **Shared Libraries** | 59 |
| **Android Activities** | 6 |
| **Android Services** | 2 |
| **DEX Files** | 29 |
| **Supported Architectures** | 4 (arm64, arm, x86_64, x86) |
| **Symlinks Defined** | ~1,000 |

---

*Analysis performed: 2026-01-19 using apktool 2.x, jadx, and standard Linux tools*

---

## Implementation Notes (Session 2026-01-19 Continued)

### Fixes Applied This Session

1. **strings.xml Path Fix** (`termux-shared/src/main/res/values/strings.xml:12`)
   - Changed: `TERMUX_PREFIX_DIR_PATH` entity from `/data/data/com.termux/files/usr` → `/data/data/com.termux/files/usr`
   - This ensures error messages display the correct path for Termux-Kotlin app

2. **TermuxTools.kt Refactor** (`termux-shared/src/main/kotlin/com/termux/shared/tools/TermuxTools.kt`)
   - Already refactored to use `TermuxConstants` instead of hardcoded paths (confirmed working)

3. **Build Verification**
   - All 5 APK variants built successfully:
     - `termux-app_apt-android-7-debug_arm64-v8a.apk` (54.9 MB)
     - `termux-app_apt-android-7-debug_armeabi-v7a.apk` (51.6 MB)
     - `termux-app_apt-android-7-debug_universal.apk` (140.9 MB)
     - `termux-app_apt-android-7-debug_x86_64.apk` (54.8 MB)
     - `termux-app_apt-android-7-debug_x86.apk` (53.9 MB)
   - Verified APK contains correct path: `/data/data/com.termux/files/usr`

### Architecture Summary: How termux-kotlin-app Achieves Path Independence

The core challenge: **ELF binaries contain hardcoded paths to `/data/data/com.termux/...`** that cannot be modified without corrupting the binaries.

**Solution Strategy (already implemented):**

| Layer | Solution | Location |
|-------|----------|----------|
| **Bootstrap** | Packages rebuilt with com.termux paths (66 packages) | `app/src/main/cpp/bootstrap-*.zip` |
| **Text Files** | Path rewriting during bootstrap extraction | `TermuxInstaller.kt:417-615` |
| **dpkg** | Wrapper script rewrites .deb files on-the-fly | `TermuxInstaller.kt:623-820` |
| **apt** | Wrapper scripts pass `-o Dir::*` overrides | `TermuxInstaller.kt:984-1070` |
| **update-alternatives** | Wrapper passes `--altdir/--admindir` | `TermuxInstaller.kt:972-983` |
| **login** | Wrapper uses bash --noprofile + manual source | `TermuxInstaller.kt:899-970` |
| **Environment** | LD_LIBRARY_PATH overrides RUNPATH | `TermuxShellEnvironment.kt` |

### Known Limitation

When both official Termux (`com.termux`) and Termux-Kotlin (`com.termux`) are installed:
- Upstream ELF binaries may still find `/data/data/com.termux/files/...` in filesystem
- Can cause "Permission denied" errors if paths resolve to wrong app
- **Recommendation**: Uninstall official Termux before using Termux-Kotlin

### Path Verification Checklist

| Check | Status |
|-------|--------|
| `TermuxConstants.TERMUX_PACKAGE_NAME` = `com.termux` | ✅ |
| `TermuxConstants.TERMUX_UPSTREAM_PACKAGE_NAME` = `com.termux` | ✅ |
| strings.xml `TERMUX_PREFIX_DIR_PATH` entity | ✅ Fixed |
| TermuxInstaller dpkg wrapper OLD_PREFIX | ✅ (intentionally com.termux for replacement) |
| Bootstrap zips have kotlin-native paths | ✅ |
| Build compiles without path errors | ✅ |

---

*Session completed: 2026-01-19*

---

## Session: 2026-01-20 - dpkg Wrapper Optimization

### Problem Analysis

The original `com.termux` app had a critical issue: **upstream Termux packages have `/data/data/com.termux/` paths hardcoded**, but our app installs to `/data/data/com.termux/`. This causes:

1. **Installation failures** - dpkg tries to extract files to paths we don't have permission to write
2. **Shebang errors** - Scripts like `#!/data/data/com.termux/files/usr/bin/python` fail with "bad interpreter"
3. **Config errors** - Python's `sys.prefix` and pip's config point to wrong paths

### Solution: dpkg Wrapper Evolution

#### v1.1.7 - Bootstrap Staging Fix
- Fixed critical bug where bootstrap directories were created in the final path instead of staging
- Fixed release workflow to checkout `main` for `workflow_dispatch` events

#### v1.1.8 - Initial Wrapper Optimization
- Added fast path check using `dpkg-deb --contents` to list paths without extraction
- Skip packages with `com.termux` paths (our bootstrap - already correct)
- Skip packages with no `com.termux` paths at all
- Use `-Zgzip -z1` for fast rebuild instead of slow xz compression
- **Regression**: Removed text file scanning, breaking Python/pip

#### v1.1.9 - Shebang Fix Attempt
- Added shebang detection for `bin/`, `libexec/`, `share/` directories
- Check `#!` magic bytes before reading to avoid binary files
- **Issue**: Still didn't fix paths inside Python library files

#### v1.1.10 - Comprehensive Path Rewriting
- **STEP 4 (NEW)**: Scan ALL text files with `grep -rIl` and fix paths
- Catches Python's `_sysconfigdata_*.py`, pip's configuration, etc.
- Binary detection using `head -c 2` to check for `#!` magic
- Reordered steps: text files → shebangs → DEBIAN scripts → rebuild

### dpkg Wrapper Architecture (v1.1.10)

```
┌─────────────────────────────────────────────────────────────────┐
│                     dpkg Wrapper Flow                            │
├─────────────────────────────────────────────────────────────────┤
│                                                                  │
│  1. FAST CHECK (< 1 second)                                     │
│     ├── dpkg-deb --contents → list paths                        │
│     ├── Has com.termux? → SKIP (already correct)         │
│     ├── Has com.termux? → NEEDS REWRITE                         │
│     └── Neither? → Check DEBIAN scripts, maybe skip             │
│                                                                  │
│  2. EXTRACT                                                      │
│     ├── dpkg-deb --control → DEBIAN/                            │
│     └── dpkg-deb --extract → data files                         │
│                                                                  │
│  3. FIX DIRECTORY STRUCTURE                                      │
│     └── mv pkg_root/data/data/com.termux/*                      │
│            pkg_root/data/data/com.termux/                 │
│                                                                  │
│  4. FIX ALL TEXT FILES (NEW in v1.1.10)                         │
│     └── grep -rIl + sed -i on all text files                    │
│                                                                  │
│  5. FIX SHEBANGS                                                 │
│     ├── Check #! magic before reading                           │
│     └── Fix line 1 only (fast)                                  │
│                                                                  │
│  6. FIX DEBIAN SCRIPTS                                           │
│     └── Full sed replacement in postinst/prerm/etc              │
│                                                                  │
│  7. REBUILD                                                      │
│     └── dpkg-deb -Zgzip -z1 --build (fast compression)          │
│                                                                  │
└─────────────────────────────────────────────────────────────────┘
```

### Key Files Modified

| File | Changes |
|------|---------|
| `TermuxInstaller.kt` | dpkg wrapper v2.0 with comprehensive path rewriting |
| `.github/workflows/release.yml` | Fixed checkout ref for workflow_dispatch |

### Why Official Termux Doesn't Need This

Official Termux uses `applicationId = "com.termux"`, so:
- App installs to `/data/data/com.termux/files/usr/`
- Packages have paths to `/data/data/com.termux/files/usr/`
- Paths match exactly → **NO wrapper needed**

We use `applicationId = "com.termux"` to allow coexistence, which requires the wrapper.

### Alternative Approaches Considered

1. **Change applicationId to `com.termux`** - Simplest, but conflicts with official Termux
2. **Symlink `/data/data/com.termux` → `com.termux`** - Requires root, won't work
3. **Build custom package repository** - Huge maintenance burden
4. **Recompile bootstrap with new paths** - Already done, but upstream packages still need fixing

### Performance Characteristics

| Package Type | Handling |
|--------------|----------|
| Our bootstrap packages | SKIP (already have correct paths) |
| Binary-only packages | Fast check, minimal processing |
| Packages with text configs | Full grep + sed (necessary) |
| Large packages (llvm, clang) | ~30s each due to extraction |

### Testing Results

After v1.1.10:
- `pkg install python` - ✓ Works (20 packages, ~106MB)
- `python --version` - ✓ Works
- `pip --version` - ✓ Works
- `pip install requests` - ✓ Works

### Releases Created

| Version | Changes |
|---------|---------|
| v1.1.7 | Bootstrap staging fix, CI workflow fix |
| v1.1.8 | Fast wrapper (had regression) |
| v1.1.9 | Shebang fix (incomplete) |
| v1.1.10 | Comprehensive path rewriting |

---

## Session 25: Hybrid Compatibility Layer v1.2.0 (2026-01-20)

### Problem
User wanted a better approach than rewriting entire packages at install time.

### Solution: Hybrid Compatibility Layer

Combines install-time and runtime path interception:

#### 1. dpkg-wrapper v3.0 (Install-time)
- Simplified to only rewrite DEBIAN scripts and shebangs
- Much faster than v2.0 (no full text file scanning)
- Fixes directory structure (com.termux → com.termux)

#### 2. LD_PRELOAD Shim (Runtime)
- New `libtermux_compat.c` intercepts filesystem syscalls
- Redirects `/data/data/com.termux/` → `/data/data/com.termux/`
- Zero overhead when not accessing old paths

### Auto-Compilation Feature
User requested automation so users don't have to manually compile.

**Two triggers for auto-compilation:**

1. **Profile hook** - On shell startup, if clang exists but shim doesn't, auto-compile
2. **dpkg-wrapper hook** - After any package install, check if clang was just installed

### User Experience
```bash
# Fresh install - everything is automatic!
pkg update            # Works immediately
pkg install clang     # Shim auto-compiles!
# "[termux-compat] Clang detected, auto-compiling..."
# "[termux-compat] Success! Restart your shell..."

# After shell restart
echo $LD_PRELOAD      # Shows the shim path
pkg install python    # Full compatibility
```

### Files Modified
| File | Purpose |
|------|---------|
| `TermuxInstaller.kt` | dpkg-wrapper v3.0 with auto-compile hook, profile with auto-compile |
| `CHANGELOG.md` | v1.2.0 release notes |
| `README.md` | Hybrid compatibility layer section |
| `ARCHITECTURE.md` | LD_PRELOAD environment variable |

---

## Session 28: Auto-Release Workflow Fix (2026-01-20)

### User Request
Fix auto-release workflow to create new tag and GitHub release on every push to main.

### Problem
Auto-release was skipping because:
1. Original condition only triggered on PR merge commits
2. Even when tag was pushed, `release.yml` didn't trigger (GitHub limitation: workflows can't trigger other workflows from same token)

### Solution: Self-Contained Auto-Release
Updated `.github/workflows/auto-release.yml` to:

1. **Removed PR merge condition** - Now runs on every push to main
2. **Waits for CI** - Uses `lewagon/wait-on-check-action` to ensure CI passes first
3. **Calculates next version** - Increments patch version (v1.2.1 → v1.2.2)
4. **Creates and pushes tag** - Uses github-actions[bot]
5. **Builds APK directly** - No longer relies on separate release.yml
6. **Generates changelog** - From commits since last tag
7. **Creates GitHub Release** - Uses `softprops/action-gh-release@v2`

### New Workflow Steps
```
1. Checkout code
2. Wait for CI to complete
3. Get latest tag
4. Calculate next version (patch bump)
5. Check if tag exists
6. Create and push tag
7. Set up JDK 17
8. Build Debug APK
9. Generate changelog
10. Create GitHub Release with APK
```

### Result
- **v1.2.2** auto-released successfully
- All 5 APK variants attached (arm64, armeabi, universal, x86, x86_64)

---

*Updated: 2026-01-20*

---

## Session 29: dpkg Wrapper v4.0 Critical Fix (2026-01-20)

### Problem
User reported `pkg install python` failing with "Permission denied" errors on v1.2.2:
```
dpkg: error processing archive ... (--unpack):
 unable to stat './data/data/com.termux' (which was about to be installed): Permission denied
```

### Root Cause Analysis
The v3.0 dpkg wrapper (introduced in v1.2.0) had a critical flaw:

1. **Hybrid Approach Design**: v3.0 only rewrote DEBIAN scripts at install time, relying on an LD_PRELOAD shim for runtime path interception
2. **Shim Compilation**: The shim (`libtermux_compat.so`) requires `clang` to compile
3. **Chicken-and-Egg**: But `clang` can't install because packages have `./data/data/com.termux/` paths that aren't being rewritten
4. **Missing Text File Rewriting**: The grep -rIl comprehensive text file scan was removed in v3.0

### Fix Applied (v1.2.3)
Restored comprehensive install-time path rewriting in dpkg wrapper v4.0:

| Step | Action | Purpose |
|------|--------|---------|
| 1 | Directory rename | Move `com.termux/` → `com.termux/` |
| 2 | grep -rIl + sed | Fix ALL text files containing old paths |
| 3 | DEBIAN script fix | Rewrite postinst/prerm + set permissions |
| 4 | Fast rebuild | dpkg-deb -Zgzip -z1 |

### Key Code Changes
```kotlin
// TermuxInstaller.kt - dpkg wrapper v4.0
// Uses grep -rIl to find ALL text files (skips binaries)
text_files=$(grep -rIl "$OLD_PKG_BASE" pkg_root 2>/dev/null || true)
echo "$text_files" | while read -r file; do
    sed -i "s|$OLD_PREFIX|$NEW_PREFIX|g" "$file"
done
```

### Files Modified
| File | Change |
|------|--------|
| `TermuxInstaller.kt` | dpkg wrapper v4.0 with comprehensive rewriting |
| `app/build.gradle` | Version 1.2.3 |
| `CHANGELOG.md` | v1.2.3 release notes |
| `error.md` | Error #29 documentation |

### Why v1.0.59/v1.1.3 Worked
Those versions had the comprehensive `grep -rIl` text file rewriting. The v3.0 "optimization" removed it, creating the regression.

---

*Updated: 2026-01-20*
