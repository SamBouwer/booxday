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

## Two-way sync, phase 9 (decided 2026-12-21)

Decisions (interview 2026-12-21):

| # | Item | Obsidian → BooxDay |
|---|---|---|
| T | Tasks in BooxDay's block | Ticks, edited text, and new `- [ ]` lines typed in the Tasks list become BooxDay tasks. A deleted line is **not** a delete: the task comes back at the next write. |
| M | Meetings section | **Full calendar sync**: new, edited and deleted lines create, change and delete events in the connected calendar. |
| N | Memo page text (owned Notes group) | An edited group **corrects the page's recognised text** (search and later writes); the ink is unchanged. |
| C | Changed on both sides since the last write | **Newest wins**: the note file's modified time against the item's own last change. |

How:

- Every item BooxDay writes carries a hidden id (`%%booxday-task:<id>%%`, `%%booxday-event:<id>%%`, the existing
  `%%booxday:<pageId> <hash>%%`). BooxDay keeps what it last wrote for each item (state, text, the item's
  revision), per day, on the tablet. A difference between that and the note is an Obsidian edit.
- The note is read before every vault write (so an edit is never written over) and whenever BooxDay comes to the
  front. After Sync Obsidian it is read again a few times over the next minute, as LiveSync's replication goes on
  after Advanced URI has returned (the likely reason a tick didn't arrive on 2026-12-21).
- New lines get their id at the next write; until then a created item is remembered by its line, so a second
  read doesn't create it twice.

Steps (each tested on the Note Air before the next):

- 9a: task ticks working: done 2026-12-21, round trip confirmed on the Note Air and laptop. Not by clock: a task's
  update time also moves when nothing visible changes (its ink laid out again), so a box is taken from the note
  when BooxDay's box is still as written; ticked on both sides, they agree. Re-reads for a minute after Sync Obsidian.
- 9b: task text edits and new tasks: done 2026-12-22, tested on the Note Air. Words and priority edited in the
  Tasks list go to the task (a handwritten task keeps its ink; the words correct its reading), and a `- [ ]` line
  without an id becomes a typed task; the note is written at once so it gets its id.
- 9c: done 2026-12-22, tested on the Note Air (memos both ways). Memo text corrections: a group whose hash no longer matches was edited in Obsidian. A group is made of
  parts: the page's reading, then each text box (handwriting converted on the page is a text box, not a reading;
  found on 2026-12-22). The parts as last written are kept per day on the tablet; an edited line goes back to the
  part it came from (the reading via `UnifiedOcrRepository.correctText`, a text box gets the new words, as edited
  on the page), and the group is written again. Added lines join the part before them; lines changed across parts
  in another number can't be placed and stay the user's. Changed in BooxDay too, the newer wins; when BooxDay's
  wins, or how the group was written isn't known (edited before 9c), the group is written over. An edit of layout
  only (same words) leaves the group as the user made it. The editor menu has "Save Note" (the shown day's note,
  then Sync Obsidian) next to "Sync Obsidian".
- 9c+ (decided 2026-12-22): every line of the user's own in the Memos (Notes) section goes to BooxDay, as a typed
  text box on the day's last memo page (a new page when it doesn't fit), and leaves the note: it comes back as that
  page's bullets. Pictures stay. Tasks get their own section: when the note has the Tasks heading, BooxDay's tasks
  are written there (in place of its task items; the user's `- [ ]` lines become BooxDay tasks first), else they stay
  in BooxDay's part under that heading. Headings default to BooxDay's names: Events, Memos, Tasks (saved ones stay).
  Headings inside BooxDay's part are never taken for the user's sections. Vault writes are one at a time, and a
  note that reads the same is not written. A page whose ink is gone (converted to text) loses its pictures.
- Deletes (decided 2026-12-22, replaces "a deleted line is not a delete"): a task line deleted in Obsidian clears the
  task (as on the tablet: with Task Sync on, its copy goes too); a memo group deleted there clears the page's text
  (text boxes and reading), the page and its ink stay. Not when BooxDay changed it after the note was saved, and
  never for a note emptied completely (a sync gone wrong looks the same). A note without the Events or Memos heading
  gets it above BooxDay's part when there is something for it; groups under an old heading move to the configured
  one. Stray `booxday:start/end` lines (a sync merging two versions) are taken out.
  Clearing a page's memos in BooxDay removes its group from the note (an emptied page drops its group and
  pictures): tested on the Note Air 2026-12-22.
- 9d: done 2026-12-22, tested on the Note Air. Target behaviour (stated 2026-12-22), replacing "meetings to the calendar" (now phase 10):
  - A day with something new in BooxDay gets its note in Obsidian on its own: with the default headings a new note
    has `# Events`, `# Memos`, `# Tasks`, in that order (a template missing them gets them added).
  - Tasks live under the Tasks heading (added to a note that lacks it): box, priority, due date (`📅 YYYY-MM-DD`,
    the Tasks plugin's), words, and a picture of the task's handwriting when it isn't read. Edits in Obsidian go
    back; a line whose syntax is broken (no longer a task line in the list) counts as deleted.
  - Memos: text and handwriting (pictures) to Obsidian, edits both ways (9c).

Sync Obsidian, read back (2026-12-22): the menu's Sync Obsidian passes the day shown; after BooxDay is back, today's
note and that day's are read, then for two minutes each is read again as soon as its file changes (looked at every
3 s), with "Updated from Obsidian" when something came back. LiveSync's commands are run by name (Advanced URI's
`commandname`), not id: Advanced URI awaits a named command before opening x-success, and starts one given by id
without waiting, which brought BooxDay back before the sync was done (found in Advanced URI 2.2.1's code). The chain is
"Apply pending changes now" → "Sync now" → "Apply pending changes now" → back to BooxDay (setting, on by default).
"Scan storage and database again" is not used: it isn't awaited and needs LiveSync's advanced mode.
"Sync now" can still return before the replication is done (seen 2026-12-22: 0.5 s), and Obsidian stops in the
background, so the return screen (`ObsidianSyncedActivity`) is a small floating window over Obsidian, which stays
visible and syncing behind it, and brings BooxDay back after `liveSyncWaitSeconds` (default 10, "Back Now" button).
It answers only a return BooxDay is waiting for (asked in the last 10 min, not back yet): Android replays the stored
link when a killed Obsidian is reopened (both tested on the Note Air 2026-12-22). Waiting on LiveSync's own "Replication completed" would need a companion
Obsidian plugin reading LiveSync internals; not done. The memo
canvas reload is not held back by recent pen use (that reloader was made once, so nothing redrew later).
BooxDay writes `.obsidian/snippets/booxday-hidden-config.css` (hides its ids while editing) when missing only.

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
- [x] Phase 7: BYOK OpenAI-compatible AI endpoint: AI Provider card (OpenRouter or own https endpoint, key
  encrypted, model for every job + per job with BooxDay's models as suggestions); handwriting recognition
  confirmed on the Note Air 2026-12-21
- [ ] Phase 8: upstream issue + PRs
- [x] Phase 9: two-way sync (vault ↔ BooxDay) for tasks and memos; added 2026-12-21, steps 9a–9d done 2026-12-22
- [ ] Phase 10: events (how they sync is still to decide; was 9d "meetings to the calendar": new, edited and
  deleted Meetings lines to the connected calendar, with event ids in the note)
  - 10a: find out why connecting to Nextcloud (calendar, maybe tasks) fails with "Couldn't connect. Try again":
    done 2026-12-22: the well-known redirect to http (handled in BooxDay) and the proxy's `Upgrade` header
    (fixed in the proxy), see ISSUES.md
  below. Starting point: the task-tick code (built, not working yet: a box ticked in Obsidian did not reach
  BooxDay after Sync Obsidian Now)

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
- Add-only events duplicate lines when an event is renamed (accepted in D4; phase 9d replaces add-only).
- Some OpenAI-compatible endpoints don't support structured outputs/JSON schema. Detect the failure and
  surface it, rather than silently falling back to OpenRouter.
