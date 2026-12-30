# Shared picker implementation

Use the existing Compose picker route for both tab stacks. Keep the library's
search separate from the picker's saved state. Route both confirmations into
the existing Today logger and remove the picker from Back navigation.
Use the same local repository write, sync request and plan dialog for each path.
Keep rename and delete in the library. Update first-use guidance in English and Russian.

## Constitution check

Native Kotlin and Compose only. Start with failing tests. Reuse Room, Google
Sheets sync and the app's existing monitoring. No new service, dependency,
permission, schema, error handling path or conflict policy is required.

## Verification

Exercise both entry points with a populated and empty library. Check navigation,
prefill, duplicate rejection, cancellation and saving offline. Run the Android
build, unit, lint, emulator and Node suites before pushing. Verify the signed
bundle and Play testing tracks after CI.
