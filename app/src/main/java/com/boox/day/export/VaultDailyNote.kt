package com.boox.day.export

import com.boox.day.today.DayDigest
import com.boox.day.today.DigestEvent
import com.boox.day.today.DigestMemoPage
import com.boox.day.vault.MeetingEntry
import com.boox.day.vault.NoteMemos
import com.boox.day.vault.NoteTasks
import com.boox.day.vault.removeNoteLines
import com.boox.day.vault.withoutOwnedOutside
import com.boox.day.vault.PagePicture
import com.boox.day.vault.SectionHeading
import com.boox.day.vault.VaultSettings
import com.boox.day.vault.addMissingMeetings
import com.boox.day.vault.ownersInNotes
import com.boox.day.vault.writeOwnedNotes
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * The day in the user's own Obsidian daily note (Dec 2026), when the daily notes folder is a vault
 * ([VaultSettings.enabled]):
 * - timed events are added to the Meetings section as `- HH:MM - HH:MM: Title`, and never changed
 *   or removed there afterwards (the user's bullets under them are safe);
 * - each memo page is a group of bullets in the Notes section: its picture, then its text. The
 *   group follows the page until the user edits it ([writeOwnedNotes]); the edit then corrects
 *   the page's text ([VaultNoteMemos]);
 * - tasks go to the Tasks section ([NoteTasks.writeTaskSection]);
 * - the rest (all-day events, pages not read yet) stays in BooxDay's own part of the note.
 * A note without the Events, Memos or Tasks heading gets it (above BooxDay's part) when there is
 * something to go there.
 */
object VaultDailyNote {

    /** The note with its sections brought up to date, and what is in them (so BooxDay's part leaves it out). */
    data class Update(val note: String, val eventsInMeetings: Set<String>, val pagesInNotes: Set<String>, val tasksInSection: Boolean = false)

    /**
     * [pictures]: page id to the page's picture in the vault ([VaultPagePictures]). [overwrite]: pages
     * whose group was edited in Obsidian, but changed later in BooxDay ([VaultNoteMemos]). [absorbed]:
     * the user's own lines in the Notes section that have just become text on a memo page (they
     * come back as that page's bullets).
     */
    fun update(
        note: String,
        digest: DayDigest,
        settings: VaultSettings,
        zone: ZoneId = ZoneId.systemDefault(),
        pictures: Map<String, PagePicture> = emptyMap(),
        overwrite: Set<String> = emptySet(),
        absorbed: List<String> = emptyList(),
        taskPictures: Map<String, PagePicture> = emptyMap()
    ): Update {
        var text = note

        // Dec 2026 (decided 2026-12-22): a note without a chosen heading gets it when there is something
        // for it, in the order Events, Memos, Tasks
        val meetings = digest.events.mapNotNull { event -> meetingOf(event, digest.date, zone)?.let { event.id to it } }
        val hasBullets = digest.memoPages.any { bulletsOf(it, pictures[it.pageId]).isNotEmpty() }
        listOf(settings.meetingsHeading to meetings.isNotEmpty(), settings.notesHeading to hasBullets, settings.tasksHeading to digest.tasks.isNotEmpty())
            .filter { it.second }
            .forEach { (heading, _) -> text = SectionHeading.withSection(text.lines(), heading).joinToString("\n") }

        // The tasks, in the Tasks section when the note has one
        val tasksInSection = NoteTasks.writeTaskSection(
            text, settings.tasksHeading, DailyNoteMarkdown.taskLines(digest, inVault = true, pictures = taskPictures)
        )?.also { text = it } != null
        val eventsInMeetings = addMissingMeetings(text, meetings.map { it.second }, settings.meetingsHeading)
            ?.let { updated ->
                text = updated
                meetings.mapTo(mutableSetOf()) { it.first }
            }
            ?: emptySet()

        val pagesInNotes = mutableSetOf<String>()
        val heading = settings.notesHeading
        if (SectionHeading.bodyRange(text.lines(), heading) != null) {
            // Bullets under a heading since changed in the settings move to this one
            text = withoutOwnedOutside(text, heading)
            if (absorbed.isNotEmpty()) text = removeNoteLines(text, absorbed, heading)
            // A page deleted in BooxDay takes its bullets along
            val pageIds = digest.memoPages.mapTo(mutableSetOf()) { it.pageId }
            ownersInNotes(text, heading).filter { it !in pageIds }.forEach { gone ->
                text = writeOwnedNotes(text, gone, emptyList(), heading)!!
            }
            val written = ownersInNotes(text, heading)
            digest.memoPages.forEach { page ->
                val bullets = bulletsOf(page, pictures[page.pageId])
                // A page not read (again) yet keeps the bullets it has; one emptied in BooxDay (Dec 2026:
                // cleared, no ink or picture left) takes them along, edited in Obsidian or not
                if (bullets.isEmpty()) {
                    if (page.pageId !in written) Unit
                    else if (!page.hasInk && !page.hasPicture) text = writeOwnedNotes(text, page.pageId, emptyList(), heading, overwrite = true)!!
                    else pagesInNotes += page.pageId
                } else {
                    text = writeOwnedNotes(text, page.pageId, bullets, heading, overwrite = page.pageId in overwrite)!!
                    pagesInNotes += page.pageId
                }
            }
        }
        return Update(text, eventsInMeetings, pagesInNotes, tasksInSection)
    }

    /**
     * [event] as a Meetings line on [date], or null for an all-day event. An event from the day
     * before starts at 00:00 here, one going on into the next day ends at 23:59.
     */
    internal fun meetingOf(event: DigestEvent, date: LocalDate, zone: ZoneId): MeetingEntry? {
        if (event.allDay) return null
        val start = Instant.ofEpochMilli(event.startMs).atZone(zone)
        val startText = if (start.toLocalDate().isBefore(date)) "00:00" else start.format(CLOCK)
        val end = event.endMs?.takeIf { it > event.startMs }?.let { Instant.ofEpochMilli(it).atZone(zone) }
        val endText = when {
            end == null -> startText
            end.toLocalDate().isAfter(date) -> "23:59"
            else -> end.format(CLOCK)
        }
        val title = event.title.replace(Regex("\\s*\\n\\s*"), " ").trim().ifEmpty { "Event" }
        return MeetingEntry(startText, endText, title)
    }

    /** The page's [picture] (when there is one) and its text and text boxes as bullets, one per line. */
    internal fun bulletsOf(page: DigestMemoPage, picture: PagePicture? = null): List<String> =
        listOfNotNull(picture?.let { "- ${it.embed()}" }) +
            (listOfNotNull(page.text) + page.textBoxes).flatMap(NoteMemos::textLines).map { "- $it" }

    // Locale.ROOT: digits stay 0-9 whatever the tablet's language
    private val CLOCK = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT)
}
