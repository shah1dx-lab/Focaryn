# Getting Focaryn into F-Droid

Nothing is submitted by itself. Do these after the stable 3.2.0 release.

## Before you submit

1. Get the fingerprint of the signing certificate (Termux):

   ```sh
   pkg install apksigner
   apksigner verify --print-certs Focaryn-3.2.0.apk
   ```

   Use the `SHA-256 digest` line, in small letters without colons.
2. Fix the JavaScript versions: add `tlock-bundle/package-lock.json` (`npm install
   --package-lock-only` inside `tlock-bundle/`), so every build gets the same files.
3. Add phone screenshots to `fastlane/metadata/android/en-US/images/phoneScreenshots/`.

## Draft recipe (`metadata/dev.focaryn.yml` in fdroiddata)

```yaml
Categories:
  - System
License: GPL-3.0-only
AuthorName: shah1dx-lab
WebSite: https://focaryn.shah1dx.workers.dev/
SourceCode: https://github.com/shah1dx-lab/Focaryn
IssueTracker: https://github.com/shah1dx-lab/Focaryn/issues
Donate: https://ko-fi.com/shah1dx

AutoName: Focaryn

RepoType: git
Repo: https://github.com/shah1dx-lab/Focaryn.git
Binaries: https://github.com/shah1dx-lab/Focaryn/releases/download/v%v/Focaryn-%v.apk

Builds:
  - versionName: 3.2.0
    versionCode: 11
    commit: v3.2.0
    subdir: app
    sudo:
      - apt-get update
      - apt-get install -y npm
    gradle:
      - yes
    prebuild: cd ../tlock-bundle && npm install && npm run build

AllowedAPKSigningKeys: PUT_THE_FINGERPRINT_HERE

AutoUpdateMode: Version
UpdateCheckMode: Tags ^v[0-9.]+$
CurrentVersion: 3.2.0
CurrentVersionCode: 11
```

## About the signing key

`Binaries` with `AllowedAPKSigningKeys` asks F-Droid to publish your own signed APK, after its
build of the same source matches it (a reproducible build). Then F-Droid users and GitHub users can
update each other's installs. If the builds do not match, F-Droid does not publish that version.
This has not been tried yet.

## Say these things in the request

- The app contacts non-free services to find names and logos (Aptoide, Google Play), so the
  reviewers may add the "NonFreeNet" anti-feature.
- `app/src/main/assets/psl.dat` is the Public Suffix List (MPL-2.0), copied unchanged.
