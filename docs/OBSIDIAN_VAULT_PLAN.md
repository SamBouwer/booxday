# Obsidian vault integration + sync trigger — plan

Status: decisions agreed 2026-12-21, fork-first (propose upstream to fortolano/booxday once proven on device).

Port obsidian-calendar-memo's vault features into BooxDay's existing daily-notes export
(`export/DailyNotes`, `DailyNoteWriter`, `DailyNoteMarkdown`), add a sync-mode setting with a
"Sync now" action, and generalise the OpenRouter AI settings to any OpenAI-compatible endpoint.

## Decisions

| # | Topic | Decision |
|---|---|---|
| D1 | Scope | Vault + folder template, write into the user's own sections, Templater note creation, diagrams + vault health. |
| D2 | File access | **SAF folder picker only** (no `File` paths). The picked tree is the vault root; nested folders are resolved/created through `DocumentsContract`. Every note write goes through the existing `writeOverSafely` (no atomic rename in SAF). |
| D3 | Content mapping | Events → `- HH:MM - HH:MM: Title` under the Meetings heading; memo text → bullets under the Notes heading; tasks (and anything else) stay in BooxDay's `<!-- booxday:start/end -->` block. |
| D4 | Event edits | **Add only.** Insert missing events chronologically, matched by start time + title; never edit or delete lines. A renamed/moved event leaves its old line (accepted). |
| D5 | Memo → Notes | **Automatic.** BooxDay's background memo reading feeds Notes; re-reads update only the bullets BooxDay owns (see "Owned memo bullets"). |
| D6 | Recognizer | BooxDay's own pipeline (ML Kit / AI). Plus **BYOK**: any OpenAI-compatible endpoint, not just OpenRouter. Keep the settings text that suggests suitable models. |
| D7 | Diagram | **Whole memo page** → PNG in `attachments/Diagrams/<week-year>/W<week>/`, `![[…]]` bullet under Notes. |
| D8 | Sync modes | Manual only / Obsidian Sync / Self-hosted LiveSync. |
| D9 | LiveSync trigger | Advanced URI: `obsidian://adv-uri?vault=<name>&commandid=obsidian-livesync%3Alivesync-replicate` (needs the Advanced URI plugin; `adv-uri` is the current host, confirmed on the user's install). No `filepath`, so no note is opened. |
| D10 | When to sync | "Sync now" button, plus automatically **after explicit writes** (Write Today's Note, Save as diagram) — never after the silent background updates. |
| D11 | Return | Advanced URI `x-success=booxday-obsidian://synced` brings BooxDay back (LiveSync mode). Obsidian Sync mode: user switches back. |

## Sync modes

| Mode | "Sync now" does | Auto after explicit writes |
|---|---|---|
| Manual only | Nothing (button hidden); files are just written to the vault. | — |
| Obsidian Sync | `obsidian://open?vault=<name>` — Obsidian picks up the changed files and Sync runs while it's open. | Same launch. |
| Self-hosted LiveSync | Advanced URI replicate command with `x-success` back to BooxDay. | Same launch. |

Vault name defaults to the picked folder's display name, with an override field in Settings.
No `<queries>` entry: opening the link and catching "no app for it" tells whether Obsidian is installed.
The return link `booxday-obsidian://synced` has its own scheme and small screen (`ObsidianSyncedActivity`),
as MainActivity's standard launch mode would start a second main screen inside Obsidian's task.

## Owned memo bullets (D5)

Each memo page's bullets under Notes are one group whose first line ends in a hidden Obsidian
comment `%%booxday:<pageId>%%`. On a re-read the group is replaced in place. Lines outside the
group, and groups whose marker the user removed, are never touched. A page with no text yet writes nothing.

## Tasks ticked in Obsidian (added 2026-12-21, part of phase 9; not working yet)

In vault mode each task line in BooxDay's block ends in a hidden `%%booxday-task:<id>%%`. BooxDay keeps how
it wrote each box (with the task's revision); a box that reads otherwise in the note was changed in Obsidian
and goes back to the task through the widget's tick path (so Task Sync hears of it), before every vault write
and when BooxDay comes to the front. If the task also changed in BooxDay since that write, BooxDay wins.
Task text edited in Obsidian is not taken back; only the box.

## Progress

- [x] Phase 1: vault layer (SAF): done, live-tested on the Note Air 2026-12-21
- [x] Phase 2: vault-mode daily note: done, live-tested on the Note Air 2026-12-21
- [x] Phase 3: Templater note creation: done, live-tested on the Note Air 2026-12-21
- [x] Phase 4: memo page pictures: automatic, one file per page rewritten only when it changed, embedded
  first in the page's Notes group (decided 2026-12-21, replaces the explicit "Save as diagram" button);
  cropped to the writing, optional inverted copy for the dark theme + CSS snippet; done, live-tested on the
  Note Air and in Obsidian (tablet and laptop) 2026-12-21
- [x] Phase 5: vault health check: in the Daily notes card (no banner), checks path, both headings and the
  template, with one-tap fixes; done, live-tested on the Note Air 2026-12-21
- [x] Phase 6: sync modes + "Sync now": Obsidian Sync / LiveSync via Advanced URI, return screen, status line,
  auto after Write Today's Note and export; one-way (BooxDay → vault) confirmed on the Note Air and laptop 2026-12-21
- [ ] Phase 7: BYOK OpenAI-compatible AI endpoint
- [ ] Phase 8: upstream issue + PRs
- [ ] Phase 9: two-way sync (vault → BooxDay) for everything BooxDay writes: task boxes and text, events,
  memo text; added 2026-12-21. Starting point: the task-tick code below (built, not working yet: a box ticked
  in Obsidian did not reach BooxDay after Sync Obsidian Now)

## Phases

1. **Vault layer (`vault/` package, SAF).** `VaultSettings` (tree URI, folder template with
   `{year}/{monthFolder}/{isoDate}`, Meetings/Notes headings, template path, sync mode, vault name),
   `SafVault` (resolve/create a nested path, read, write via `writeOverSafely`). Port `SectionHeading`,
   `MeetingSectionParser` and `NotesSectionParser` with their JVM tests.
2. **Vault-mode daily note.** With a vault configured, `DailyNotes.writeNote` resolves the path from the
   template, inserts events add-only (D4), updates owned memo groups (D5) and rewrites the BooxDay block
   for tasks. With no vault configured, the current flat-folder export is unchanged.
3. **Templater creation.** Port the pure `TemplaterRenderer` + `MomentFormat` (+ tests). The template is read through
   SAF relative to the vault root. A missing note is created from the template (fallback: the two headings),
   replacing the front matter BooxDay writes today. Auto-create for background writes is opt-in (default off).
4. **Diagram.** "Save page to Obsidian" on the memo page menu: reuse the existing page-image export,
   save via `DiagramPaths` naming (ported, tested) and add the embed bullet under Notes. Triggers D10.
5. **Vault health.** Port pure `VaultDiagnostics`. The SAF scanner samples a short lookback (SAF listing is
   slow). Shows a Preferences banner and a check dialog with one-tap fixes (heading / folder template).
6. **Sync.** `SyncMode` + `ObsidianSyncTrigger` (URI builder, pure + tested). "Sync now" in the toolbar menu
   and the Daily notes card, the `x-success` receiver, and a last-sync status line.
7. **BYOK AI endpoint.** AI provider: OpenRouter (today's behaviour) or Custom (base URL, key in the existing
   secret store, free-text model per job). For Custom, hide the OpenRouter-only parts (Connect flow, model
   catalog, key/credit check, ZDR filter, BooxDay fallback model). Keep the suggested-models text.
   `OpenRouterClient.BASE_URL` becomes configurable.
8. **Upstream.** Open an issue on fortolano/booxday with this design; split PRs (vault mode, sync, BYOK).

## Risks to verify on the Note Air

- LiveSync's replicate command is async. `x-success` may return to BooxDay before replication finishes,
  and Android may pause Obsidian once it's in the background. If it does, add a short delay before the callback
  or drop auto-return in that mode.
- LiveSync command id confirmed 2026-12-21 via Advanced URI's "Copy URI for command": "Self-hosted LiveSync:
  Sync now" = `obsidian-livesync:livesync-replicate`. It stays a Settings field (default this value) in case
  LiveSync renames it.
- Obsidian Sync only runs while Obsidian is open. "Sync now" opens it; nothing syncs in the background.
- SAF performance with a deep Periodic Notes tree: cache the resolved folder document IDs per month.
- Add-only events duplicate lines when an event is renamed (accepted in D4).
- Some OpenAI-compatible endpoints don't support structured outputs/JSON schema. Detect the failure and
  surface it, rather than silently falling back to OpenRouter.
