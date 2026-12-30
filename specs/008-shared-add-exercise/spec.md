# 008 · Add an exercise from either tab

**Date** 2026-12-31

As someone browsing my exercise library, I want **Add exercise** to give me the
same choices as it does on Today. I should be able to find a movement I already
use, create a missing one, and plan my sets without switching tabs by hand.

## Acceptance scenarios

1. On Today or Exercises, tap **Add exercise**. Both entry points show the same
   picker with recent exercises, last logged dates, muscle group chips, search,
   ranked matches and similar names. From Exercises, carry over any library
   search as editable text. A search is never an automatic selection.
2. Select a result, a recent exercise or **Use existing**. Plan 1–20 sets with
   the same history-based default on both paths. Confirm to start logging on
   Today. Picking an existing exercise creates no library entry.
3. Search for a new name with a group selected. **Create** opens the shared
   editor with the trimmed name and selected group. All groups and the
   ungrouped filter leave the group blank. Check duplicates across the entire
   library, even when a filter hides the match. Keep the existing name and
   group limits, similar-exercise suggestions and **Create anyway** option.
4. With an empty library, either entry point offers first-exercise creation
   directly in the picker. Cancelling returns to the empty picker.
5. Saving creates one pending exercise on the phone and requests sync. Planning
   sets is optional. Cancelling the plan keeps the exercise, with no set logged.
   Offline changes use the existing queue and spreadsheet conflict rules.
6. Back from the picker returns to its originating tab with its previous search.
   Normal library row taps still open details. Rename, delete, pull-to-refresh
   and **Log today** from details keep their existing behavior.

## Scope

This updates the picker and first-exercise flow in specs 002 and 004. No changes
to the spreadsheet, permissions, monitoring, account data or production access.
