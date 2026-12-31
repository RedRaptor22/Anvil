# Shipping a release

What to do, in order, to put a build in front of people. The first section is
once; the rest is every time.

## Before the first one

Only the owner can do these.

- [ ] **Be sure of `art.plume.anvil`.** The `applicationId` in
      `app/build.gradle.kts` can never change once it is published. A new one is
      a new app, with no way across for anybody who has the old one.
- [ ] **Keep the key somewhere that is not one laptop.** It is described under
      "Signing" in [HANDOFF.md](HANDOFF.md). Losing it before Play App Signing is
      set up means never updating the app again.
- [ ] **A Play Console account**, and the app created in it. Personal accounts
      opened recently have to run a closed test before they may publish; the
      Console says what applies to yours.
- [ ] **Play App Signing**: upload the first bundle signed with Anvil's key. If
      you want copies installed from CI to be replaceable by the Play one, choose
      to give Play *this* key for app signing. Left to make its own, Play signs
      with a different one, and moving a phone from a CI build to the Play build
      means uninstalling, which deletes the drawings on it.
- [ ] **Fill in the contact** in [store/privacy-policy.md](../store/privacy-policy.md)
      and publish it at a public address. Play asks for the link.
- [ ] **Choose a licence.** The README says "same as Pl"; there is no licence
      file in this repository.

## Every release

1. **Raise `versionCode`** in `app/build.gradle.kts`, always, and `versionName`
   if people should see a difference. Play refuses a `versionCode` it has seen,
   whether or not that upload was ever let out.
2. **Push, and wait for green.** CI runs the core tests, starts the app under
   Robolectric, drives it on an emulator, runs lint, and builds the release with
   the real key. The artifact is **anvil-release**: the bundle for Play, an APK
   of the same thing, and `mapping.txt`. If it is called
   **anvil-release-unsigned** the secrets are not set and it is no use.
3. **Look at it.** Open the **anvil-screenshots** artifact and go through the
   `tour-` pictures. They are every screen, and are there because most of what
   has been wrong with this app was plain to see.
4. **Install the release APK on a real phone and a real tablet**, over the last
   version, with drawings already on it. It is not the debug build: R8 has
   rewritten it. Then, at least:
   - the old drawings are all there and open
   - draw with a stylus, and with a finger; orbit, pinch, undo
   - New, draw, Home, open the first one again: both are intact
   - export an STL and an OBJ, and open them in something else
   - turn the phone round, and switch dark mode, in the middle of a drawing
5. **Keep `mapping.txt`.** The bundle carries it to Play, so crash reports in the
   Console read normally. Anything sent to you directly does not.
6. **Upload the `.aab`** to the internal testing track first, then promote it.

## What to answer in the Console

| Question | Answer | Why |
|---|---|---|
| Data collected or shared | None | No network permission; nothing leaves the device by itself |
| Ads | No | |
| Account needed | No | |
| Content rating | Answer the questionnaire; there is no violence, chat, sharing or purchase | |
| Category | Art & Design | |

The app asks for **no permissions at all**. If a release ever adds one, that
table and the privacy policy are both wrong.

Crashes and freezes on phones that share diagnostics turn up under Android vitals
in the Console, with nothing in the app to do it.

## Looking at every screen yourself

`TourTest` goes through the app and photographs each screen, on whatever size of
device it is run on:

```bash
./gradlew :app:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=art.plume.anvil.TourTest \
  -Pandroid.injected.androidTest.leaveApksInstalledAfterRun=true
```

```bash
adb exec-out run-as art.plume.anvil tar cf - files/tour | tar xf -
```

To see a phone on a tablet emulator, `adb shell wm size 1080x2340` and
`adb shell wm density 420`; `wm size reset` and `wm density reset` put it back.
