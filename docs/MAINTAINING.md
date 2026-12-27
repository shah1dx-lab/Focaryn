# Maintaining Focaryn

Notes for the person who publishes releases. The main rule: **an update must install over the old
version and keep everything the user set.**

## 1. Sign every release with the same key

Android only installs an update over an installed app when both are signed with the **same key** and
the new `versionCode` is **higher**.

- The key lives in two repository secrets: `KEYSTORE_B64` (the keystore, base64) and
  `KEYSTORE_PASSWORD`. The key alias is `selflock` (kept from an earlier name, do not change it).
- A tag that starts with `v` stops with an error when the secrets are missing, when the tag does
  not match `versionName`, or when `versionCode` is not higher than the one in the latest release.
- **Keep a private copy of the keystore and its password outside GitHub** (a password manager, an
  encrypted drive). If the key is lost, nobody can update an installed copy that has a permanent
  lock without a factory reset.
- Never commit a keystore. `*.jks` and `*.keystore` are in `.gitignore`.
- Only the **signing-key** workflow handles a key, and it refuses to run on a public repository.

### First-time key setup (do this while the repository is still private)

1. Run the **signing-key** workflow by hand (Actions tab, or `gh workflow run signing-key.yml`). It
   makes the key and gives it to you as a private download that disappears after one day. It
   refuses to run on a public repository.
2. Download the artifact `focaryn-signing-key-KEEP-PRIVATE`. Save `selflock.jks.b64` as the secret
   `KEYSTORE_B64` and the password from `selflock-keystore-info.txt` as `KEYSTORE_PASSWORD`
   (Settings, Secrets and variables, Actions, or `gh secret set`).
3. Make a private backup of `selflock.jks` and the password outside GitHub.
4. Delete that run and every other old workflow run, then make the repository public.

The normal `build` workflow never makes or uploads a key. Without the secrets it builds with a
throwaway key (fine for a check, never for a release).

## 2. Release steps

1. Raise `versionCode` (always) and `versionName` in `app/build.gradle.kts`.
2. Commit and push to `main`. Wait for the build to go green.
3. `git tag v<versionName>` and `git push origin v<versionName>`. The workflow builds the APK and
   creates the GitHub Release with `Focaryn-<versionName>.apk` and `SHA256SUMS.txt`.

## 3. Rules that keep updates safe

Stored data must stay readable by every later version.

- **Never rename or remove** a SharedPreferences key, a SQLite column or table, or a JSON field in an
  item row. Add new ones, and read every new one with a default.
- Read stored enums with a fallback (`AppSettings.enumOf` does). A new theme is a new enum value;
  old values keep working.
- A new SQLite column goes in `Db.onUpgrade` with `ALTER TABLE ... ADD COLUMN`, and `Db.VERSION`
  goes up. Never drop a table.
- Items live as JSON in one column on purpose. New fields are optional there.
- If a release must change stored data, add a one-time step to `Upgrade.STEPS` with that release's
  `versionCode`. A step must be safe on a fresh install and safe to run twice.
- Do not change `AgreementText.VERSION` unless the text really changed: raising it shows the
  agreement again to everybody.
- `UpgradeFormatPureTest` holds rows exactly as version 2.2.0 stores them. Never edit those strings to
  make a test pass: change the code so they still decode. When a release adds a new field, add a new
  row for it.
- Keep `applicationId` (`dev.focaryn`) and the admin receiver class name (`dev.focaryn.AdminReceiver`):
  Device Owner is stored by that component name.
- Do not add a user restriction that blocks installing apps or APK files: that would stop the update itself.

## 4. Before a release, on a phone

Install the new APK over the old one and run the update checks in [TESTING.md](TESTING.md).
