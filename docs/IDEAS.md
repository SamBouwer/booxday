# Ideas (for later)

## A shrunk build for daily use on the tablet (2026-12-22)

On the Note Air (2.8 GB RAM, memory "critical" while BooxDay and Obsidian both run), Android kills Obsidian in the
background, and with it LiveSync's replication. BooxDay's own share, measured with `dumpsys meminfo com.boox.day`
on the debug build: 267 MB PSS, of which Code 140 MB (the APK mapped into memory: 120 MB), Native Heap 67 MB,
Java Heap 28 MB. The debug build's code isn't shrunk: about 135 MB of `classes*.dex`. The release build (R8) has
28.6 MB, so roughly 100 MB less in memory.

Idea: a build type for the tablet that starts from `release` (R8 on) but is signed with the debug key, so it
installs over the debug app without losing data, and stays `debuggable` so `adb shell run-as com.boox.day` keeps
working for inspecting prefs and the database. Use the quick debug build while iterating, this one for daily use.

Costs: an R8 build took about 8 minutes here (`assembleRelease`, lint included) against about 20 s for
`assembleDebug`. Switching to the owner's own release build instead saves the same memory, but it is signed with
another key: the debug install must be uninstalled first, which deletes BooxDay's data on the tablet.

Other things that help meanwhile: the floating "finishing the sync" window keeps Obsidian visible while LiveSync
works, a killed BooxDay restarts cleanly, and replayed Obsidian links are ignored (see OBSIDIAN_VAULT_PLAN.md).
