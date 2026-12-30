# Tasks

- [x] Reproduce divergent Add behavior and cover first-exercise creation.
- [x] Share the picker, validation, local save and plan flow across both tabs.
- [x] Preserve library navigation and update English and Russian guidance.
- [x] Verify the debug and optimized builds, lint, JVM, emulator and script tests.

## Verification on 2026-12-31

The original app failed both entry-point tests. The library opened a blank
dialog and the empty picker left the screen. All four shared-flow tests now
pass, including filtered duplicates, special characters in the query, Back
navigation and an offline save followed by cancelling set planning.

Local checks passed for the debug APK, release APK and bundle, R8 mapping,
772 JVM tests, 153 Android 16 emulator tests and 49 Node tests. Lint reported
zero errors and 46 warnings.
