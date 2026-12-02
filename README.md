# Screen Companions (Android Personal Overlay Cast)

100% offline Android passthrough screen companion engine (`minSdk 29`, `compileSdk 35`) with:
- **OS-Trusted Passthrough Overlay (`TYPE_ACCESSIBILITY_OVERLAY`)**: Crisp 100% opacity sprites with zero touch blocking across browsers, Home Screen, and apps.
- **Live Home Screen Shortcut Platforming**: Real-time launcher shortcut & folder ledge detection for climbing and parabolic icon-to-icon jumping.
- **Smart Visibility Guard**: Zero CPU while locked/asleep; exits automatically during full-screen apps and inline video playback while allowing background music.
- **Character #1 (`Ace`)**: Floppy-eared beagle aviator with a 6-node Verlet wind-blown red scarf, climb/jump/wave animations, and timed vintage biplane flybys.
- **Expandable Cast Architecture**: Drop new `CharacterPack` modules into `CharacterRegistry.kt` one at a time.

## Cloud Build (GitHub Actions — No Android Studio Required)
1. Create a new private GitHub repository.
2. Extract `screen_companions.zip` and upload all files/folders to the repository root (make sure hidden folders are visible so `.github/workflows/build-apk.yml` is included).
3. Open the **Actions** tab, select **Build Screen Companions APK**, and download `app-debug.apk` or `app-release.apk` directly under **Artifacts**.
