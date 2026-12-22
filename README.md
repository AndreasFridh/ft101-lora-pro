# FT101 LoRa Pro

Android walking and radio range tests for rooted Milesight FT101 devices. Version 0.7.0 supports live GPS/peer tracks, signal readings in dBm, saved test replay, CSV export and offline maps.

[Download the signed APK](https://github.com/AndreasFridh/ft101-lora-pro/releases/latest).

FT101 LoRa Pro requires Android 8 or newer and access to the FT101 radio. Use **Milesight Compatible PingPong** with stock radio firmware. **Andreas Mode** requires a compatible AP radio interface already installed on both devices; this project does not distribute radio firmware.

1. In **Settings**, choose Master on one device and Slave on the other. Use the same kit ID, frequency and test mode on both. In fixed mode use the same spreading factor; in Sweep or Adaptive use the same step length.
2. Start Slave, then Master. The live map shows the local and, in Andreas Mode, the peer track when fresh coordinates are available. Confirm contact in the link panel.
3. Stop in the app to close the test. Open **Saved Tests** to browse its timeline, jump to the last received packet, or export the CSV.

The graph shows up to 60 exchanges. Its percentage is packet delivery; RSSI uses dBm. Missed packets and slots that were not transmitted are shown separately. The map limits its visible history and groups nearby points; the saved measurement file retains the full run. Sweep and Adaptive continue at the normal pace by default. Master can optionally send only one SF12 probe per cycle after two silent cycles, and resumes full pacing on the cycle after contact returns.

Under **Settings → Offline maps**, choose an area and download it while connected. The bundled Natural Earth overview is a general reference for Sweden and nearby areas. See [third-party notices](THIRD_PARTY_NOTICES.md) for map and bundled library credits.

Test data stays on the device unless you export it. Exports can contain precise GPS positions, kit IDs and timestamps. Place search and online map tiles use public map services when requested.

## Build and test

The supplied Windows build script requires Python 3, a JDK, and Android SDK Platform 31 / Build Tools 30.0.3. Use the supplied downloader (requires Python `requests`) or point `FT101_SDK_ROOT` at the corresponding extracted SDK. Set `JAVA_HOME` if the JDK commands are not on PATH.

```powershell
python work/android-build/download.py
python work/android-build/build.py
python work/ft101-app/tests/run_tests.py
```

The default build writes an unsigned APK to `outputs`. For a signed build, provide `FT101_SIGNING_KEY` (keystore path), `FT101_SIGNING_ALIAS`, `FT101_STORE_PASSWORD`, and `FT101_KEY_PASSWORD` through your local environment or CI secrets. Passwords are read by the signing tool from the environment. `FT101_APK_OUTPUT` overrides the output path. Updating an installed app without wiping its data requires an APK signed with the existing app key.

Tests also require Node.js (`NODE_EXE` can override PATH) and can use `ANDROID_JAR` for the SDK jar. An optional Android-compatible `org.json` jar at `FT101_JSON_JAR` enables the full saved-log replay regression. The committed test fixtures are synthetic.

In the 0.7.0 bench test, two FT101 devices received packets on every SF from SF7 to SF12. Saved replay was also tested with 100,003 generated measurements. A new multi-day field run remains unverified.
