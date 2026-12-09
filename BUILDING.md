# Building WingRDP

Developer setup and build notes. For installation and app usage, see [README.md](README.md) or [README.ja.md](README.ja.md).

## Toolchain

- JDK 17
- Android SDK platform 34 and build-tools 34.0.0
- Android NDK 29.0.14206865
- CMake 3.22.1 and Ninja
- FreeRDP 3.34.2 Android arm64 libraries, built with OpenSSL 1.1.1w

Set `sdk.dir` in `local.properties`. Set `FREERDP_INSTALL_ROOT` to the FreeRDP install prefix containing `include/` and `lib/`:

```powershell
./gradlew.bat "-PFREERDP_INSTALL_ROOT=H:/path/to/freerdp-install" assembleRelease
```

The independent protocol sample app has no FreeRDP dependency and can be built on its own:

```powershell
./gradlew.bat :input-sample:assembleDebug
```

The equivalent environment variable is also supported. The default is `freerdp-media-install` under the repository root.

Required native libraries in `main-client/src/main/jniLibs/arm64-v8a/`:

```text
libfreerdp-client3.so
libfreerdp3.so
libwinpr3.so
```

The application builds `libwingrdp.so` through CMake. Its FreeRDP CMake targets use the same `FREERDP_INSTALL_ROOT` property.

## Release signing

There are two signing modes. Both Display and Input must use the same one.

### Bridge release (v1.1.1, old debug key)

Users on v1.0.x / v1.1.0 must first receive a build signed with **the same `~/.android/debug.keystore` they already have**, so that they can update in place and export a backup. Set the flag and build:

```powershell
./gradlew.bat "-PWINGRDP_USE_DEBUG_SIGNING=true" assembleRelease
```

Alternatively add `WINGRDP_USE_DEBUG_SIGNING=true` to `local.properties`. Do not regenerate the debug keystore.

### Release key (v1.2.0 and later)

Generate a dedicated key once, then keep the keystore and passwords safe:

```powershell
keytool -genkeypair -v -storetype JKS -keystore keystore/wingrdp-release.jks `
  -alias wingrdp -keyalg RSA -keysize 3072 -validity 10000 `
  -dname "CN=WingRDP, OU=Development, O=KAKURITU-P, C=JP"
```

Put the credentials in `local.properties` (gitignored; the keystore directory is gitignored too):

```properties
WINGRDP_RELEASE_STORE_FILE=keystore/wingrdp-release.jks
WINGRDP_RELEASE_STORE_PASSWORD=...
WINGRDP_RELEASE_KEY_ALIAS=wingrdp
WINGRDP_RELEASE_KEY_PASSWORD=...
```

Remove `WINGRDP_USE_DEBUG_SIGNING` (or set it to `false`) and run `./gradlew.bat assembleRelease`. Changing the signing key means users must uninstall and reinstall both apps; see [RELEASE_NOTICE.md](RELEASE_NOTICE.md) for the migration instructions. Losing the keystore makes future updates impossible, so back it up together with `local.properties`.

## Cross-building FreeRDP

FreeRDP is built for `arm64-v8a`, Android API 28, with RDPGFX, RDPSND, MediaCodec, and OpenSL ES enabled. H.264 hardware decoding is used when the server negotiates and sends H.264. WingRDP explicitly selects `sys:opensles`; audio uses the OpenSL ES backend. See `TODO.md` for Windows/NDK build pitfalls from this project.

## Third-party licenses

The Display APK bundles the complete FreeRDP 3.34.2 Apache-2.0 license and OpenSSL 1.1.1w dual OpenSSL/SSLeay license in `assets/third_party/`. The source copies are in [`third_party_licenses/`](third_party_licenses/); the in-app **Open source licenses** button displays these files. See [`THIRD_PARTY_NOTICES.md`](THIRD_PARTY_NOTICES.md) for component versions and distribution notes.
