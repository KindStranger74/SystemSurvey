# Building

Requires JDK 17+; the included wrapper downloads Gradle 9.8.2 on first use. No system Gradle installation is required.

```sh
./gradlew installMod -PcorePath=/path/to/Starsector/starsector-core
```

On Windows use `gradlew.bat` and native Windows paths. `STARSECTOR_CORE` may be used instead of `-PcorePath`. The build compiles against the game's core JARs and the PatchLib API, which defaults to `<core parent>/mods/PatchLib/jars/PatchLibAPI.jar` (override with `-PpatchLibPath=...` or `PATCHLIB_API`).

`build` creates `build/distributions/SystemSurvey-<version>.zip` and does not change a live installation. `installMod` builds that ZIP and extracts it into `<core parent>/mods` (override with `-PmodsPath=...`); matching files are overwritten and unrelated files are kept. Close the game before installing.
