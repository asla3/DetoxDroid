# Automated fork updates

The **Fork upstream sync and APK** workflow runs on the default branch (`master`) at 00:17, 06:17, 12:17 and 18:17 UTC (20:17, 02:17, 08:17 and 14:17 in Santo Domingo). It merges upstream master into a temporary branch based on `fix/extra-dim-shizuku-fallback`, runs the FOSS unit tests, verifies the three fork-specific regression tests actually passed, and compiles the FOSS release APK. It uses normal Git merges without automatic conflict resolution. Only a successful build and signing step can advance the custom branch. The original upstream publishing workflow is separate; use the fork workflow for this fork.

## One-time setup

1. Enable repository Issues (Settings > General > Features > Issues) and Actions if disabled on this fork.
2. Open Settings > Secrets and variables > Actions. Configure these repository secrets, reusing the signing key of your current installation if available:
   - `SIGNING_KEY` — base64 of the binary Android keystore.
   - `KEY_ALIAS` — key alias.
   - `KEY_STORE_PASSWORD` — keystore password.
   - `KEY_PASSWORD` — key password.
3. Optionally create the Actions variable `FORK_SIGNING_CERT_SHA256` with the signing certificate SHA-256 fingerprint from your previous APK (`apksigner verify --print-certs previous.apk`). This rejects the wrong signing key.
4. In Actions, select **Fork upstream sync and APK**, enable the workflow if prompted, then run it manually on `master`. Uncheck **Sign and publish after tests** to validate without signing secrets; the unsigned artifact is for CI verification only.

If you do not already have a suitable key, generate a private keystore locally (Java keytool), keep an offline backup, and add its secrets in the GitHub UI. For example:

```sh
keytool -genkeypair -keystore detoxdroid-fork.p12 -storetype PKCS12 -alias detoxdroid -keyalg RSA -keysize 4096 -validity 10000
base64 -w0 detoxdroid-fork.p12
```

On Windows PowerShell, the equivalent Base64 command is `[Convert]::ToBase64String([IO.File]::ReadAllBytes((Resolve-Path .\detoxdroid-fork.p12)))`. The keystore and its Base64 representation are private. Never commit them or paste them in an issue or chat. If the old APK has a different signing certificate, Android will require uninstalling it before installing the first newly signed build; export your settings before uninstalling.

## Updates and failures

Each successful candidate gets a release tag `fork-v<upstream version>-<commit prefix>` and a signed `DetoxDroid-foss.apk`. Existing successful releases are skipped. The previous release remains available. If conflicts or test failures occur, the candidate is discarded and an issue is opened (one open incident at a time); fix the custom branch manually before retrying. A release API failure after the tested branch advances can be retried on the next run. A change to upstream workflow files may require a manual merge with appropriate GitHub workflow permissions.

Unit tests simulate Android refusing writes, authorized Shizuku, color restoration, and an asynchronous enable followed by an exit. Actual One UI / Shizuku behavior still needs device testing. GitHub may disable scheduled workflows on public forks after 60 days without repository activity. Re-enable the workflow manually in Actions if that happens.

The build job receives no signing secrets or write token. The publish job signs the compiled APK with Android SDK tools without running the merged application's build scripts, checks the certificate (if configured), and only then pushes the tested candidate.
