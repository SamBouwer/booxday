package com.boox.day.export

import com.boox.day.today.DayDigest
import com.boox.day.today.DigestEvent
import com.boox.day.today.DigestMemoPage
import com.boox.day.today.DigestTask
import com.boox.day.vault.MeetingEntry
import com.boox.day.vault.PagePicture
import com.boox.day.vault.VaultSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

/** The day in the user's own Obsidian daily note (Dec 2026): events to Meetings, memo text to Notes, the rest in BooxDay's part. */
class VaultDailyNoteTest {

    private val zone = ZoneId.of("Europe/Amsterdam")
    private val day = LocalDate.of(2026, 12, 21)
    private val settings = VaultSettings(enabled = true, meetingsHeading = "# 👥 Meetings", notesHeading = "# 📝 Notes")

    private fun at(d: LocalDate, h: Int, m: Int) = d.atTime(h, m).atZone(zone).toInstant().toEpochMilli()

    private val digest = DayDigest(
        date = day,
        events = listOf(
            DigestEvent("allday", "Holiday", at(day, 0, 0), null, allDay = true),
            DigestEvent("e1", "Stand\nup", at(day, 9, 0), at(day, 9, 15), allDay = false),
            DigestEvent("e2", "Late call", at(day, 22, 30), at(day.plusDays(1), 1, 0), allDay = false),
        ),
        tasks = listOf(DigestTask("t1", "Buy bread", completed = false)),
        streakDays = 0,
        memoPages = listOf(
            DigestMemoPage("p1", "Ideas\n- garden", textBoxes = listOf("Typed"), hasInk = true),
            DigestMemoPage("p2", null, hasInk = true),
        ),
    )

    private val note = "---\ntags: daily\n---\n# 👥 Meetings\n- 09:00 - 09:15: [[Stand up]]\n\t- my bullet\n\n# 📝 Notes\n- my note\n"

    @Test
    fun `events go to Meetings once, memo text to Notes`() {
        val update = VaultDailyNote.update(note, digest, settings, zone)

        assertEquals(setOf("e1", "e2"), update.eventsInMeetings)
        assertEquals(setOf("p1"), update.pagesInNotes)
        val lines = update.note.lines()
        assertTrue(lines.contains("- 22:30 - 23:59: Late call"))
        assertEquals(listOf("- 09:00 - 09:15: [[Stand up]]", "\t- my bullet"), lines.subList(4, 6)) // already there: not added again
        assertEquals(listOf("- my note", "- Ideas", "- garden", "- Typed"),
            lines.dropWhile { it != "# 📝 Notes" }.drop(1).takeWhile { !it.startsWith("#") }.filter { it.isNotBlank() }.map { it.substringBefore(" %%") })
        assertEquals(update.note, VaultDailyNote.update(update.note, digest, settings, zone).note)
    }

    @Test
    fun `a note without the headings gets them, when there is something for them (decided 2026-12-22)`() {
        val update = VaultDailyNote.update("# Journal\n", digest, settings, zone)
        assertEquals(
            listOf("# Journal", "", "# 👥 Meetings", "- 09:00 - 09:15: Stand up", "- 22:30 - 23:59: Late call", "",
                "# 📝 Notes", "- Ideas", "- garden", "- Typed", "", "# Tasks", "- [ ] Buy bread", ""),
            update.note.lines().map { it.substringBefore(" %%") }
        )
        assertEquals(setOf("e1", "e2"), update.eventsInMeetings)
        assertEquals(setOf("p1"), update.pagesInNotes)
        // Nothing for them: no headings
        assertEquals("# Journal\n", VaultDailyNote.update("# Journal\n", digest.copy(events = emptyList(), memoPages = emptyList(), tasks = emptyList()), settings, zone).note)
    }

    @Test
    fun `a page deleted in BooxDay takes its bullets along, one not read again keeps them`() {
        val written = VaultDailyNote.update(note, digest, settings, zone).note
        val unread = VaultDailyNote.update(written, digest.copy(memoPages = listOf(DigestMemoPage("p1", null, hasInk = true))), settings, zone)
        assertEquals(written, unread.note)
        assertEquals(setOf("p1"), unread.pagesInNotes)

        val gone = VaultDailyNote.update(written, digest.copy(memoPages = emptyList()), settings, zone).note
        assertFalse(gone.contains("Ideas"))

        // Dec 2026: cleared in BooxDay (no ink, text or picture left), the page's bullets go too
        val cleared = VaultDailyNote.update(written, digest.copy(memoPages = listOf(DigestMemoPage("p1", null))), settings, zone)
        assertFalse(cleared.note.contains("Ideas"))
        assertEquals(emptySet<String>(), cleared.pagesInNotes)
        assertTrue(gone.contains("- my note"))
    }

    @Test
    fun `meeting times`() {
        assertNull(VaultDailyNote.meetingOf(digest.events[0], day, zone))
        assertEquals(MeetingEntry("09:00", "09:15", "Stand up"), VaultDailyNote.meetingOf(digest.events[1], day, zone))
        val overnight = DigestEvent("x", "", at(day.minusDays(1), 23, 0), null, allDay = false)
        assertEquals(MeetingEntry("00:00", "00:00", "Event"), VaultDailyNote.meetingOf(overnight, day, zone))
    }

    @Test
    fun `an empty BooxDay part is left out, and taken out of a note that has one`() {
        val empty = DailyNoteMarkdown.block(DayDigest(day, emptyList(), emptyList(), 0), use24Hour = true, inVault = true)
        assertTrue(DailyNoteMarkdown.isEmpty(empty))
        assertFalse(DailyNoteMarkdown.isEmpty(DailyNoteMarkdown.block(digest, use24Hour = true, inVault = true)))

        val written = "# 👥 Meetings\n\n# 📝 Notes\n\n<!-- booxday:start -->\n\n<!-- booxday:end -->\n"
        assertEquals("# 👥 Meetings\n\n# 📝 Notes\n", DailyNoteMarkdown.withoutBlock(written))
        assertEquals("# A\n\n# B\n", DailyNoteMarkdown.withoutBlock("# A\n<!-- booxday:start -->\nx\n<!-- booxday:end -->\n\n# B\n"))
        assertEquals("# A\n", DailyNoteMarkdown.withoutBlock("# A\n"))
    }

    @Test
    fun `BooxDay's part in a vault note has no title and only what isn't in the sections`() {
        val update = VaultDailyNote.update(note, digest, settings, zone)
        val block = DailyNoteMarkdown.block(
            digest.copy(events = digest.events.filter { it.id !in update.eventsInMeetings }),
            use24Hour = true, zone = zone, locale = Locale.US, inVault = true, pagesInNotes = update.pagesInNotes
        )
        assertEquals(
            """
            <!-- booxday:start -->
            ## Schedule
            - All day: Holiday

            ## Tasks
            - [ ] Buy bread %%booxday-task:t1%%

            ## Memos

            ### Page 2

            _Handwriting not read yet._

            <!-- booxday:end -->
            """.trimIndent(),
            block
        )
        val merged = DailyNoteMarkdown.merge(update.note, block, frontMatter = "")
        assertTrue(merged.startsWith("---\ntags: daily\n---\n# 👥 Meetings"))
        // Written again, a new memo bullet still goes into Notes, before BooxDay's part
        val again = VaultDailyNote.update(merged, digest.copy(memoPages = listOf(DigestMemoPage("p3", "New"))), settings, zone).note
        assertTrue(again.indexOf("- New") < again.indexOf(DailyNoteMarkdown.START))
    }
}

/** Memo page pictures in the daily note (Dec 2026): the picture first in the page's group, also before the page is read. */
class VaultPagePicturesNoteTest {

    private val day = LocalDate.of(2026, 12, 21)
    private val settings = VaultSettings(enabled = true, meetingsHeading = "# 👥 Meetings", notesHeading = "# 📝 Notes")
    private val note = "# 👥 Meetings\n\n# 📝 Notes\n- my note\n"

    private fun notes(text: String) =
        text.lines().dropWhile { it != "# 📝 Notes" }.drop(1).filter { it.isNotBlank() }.map { it.substringBefore(" %%") }

    @Test
    fun `a page not read yet shows its picture, and its text joins it once read`() {
        val unread = DayDigest(day, emptyList(), emptyList(), 0, memoPages = listOf(DigestMemoPage("p1", null, hasInk = true)))
        val pictures = mapOf("p1" to PagePicture("2026-12-21 Memo p1.png"))

        val first = VaultDailyNote.update(note, unread, settings, pictures = pictures)
        assertEquals(setOf("p1"), first.pagesInNotes)
        assertEquals(listOf("- my note", "- ![[2026-12-21 Memo p1.png]]"), notes(first.note))

        val read = unread.copy(memoPages = listOf(DigestMemoPage("p1", "Ideas", hasInk = true)))
        val second = VaultDailyNote.update(first.note, read, settings, pictures = pictures)
        assertEquals(listOf("- my note", "- ![[2026-12-21 Memo p1.png]]", "- Ideas"), notes(second.note))
    }

    @Test
    fun `BooxDay's part then has no 'not read yet' line`() {
        val unread = DayDigest(day, emptyList(), emptyList(), 0, memoPages = listOf(DigestMemoPage("p1", null, hasInk = true)))
        val update = VaultDailyNote.update(note, unread, settings, pictures = mapOf("p1" to PagePicture("x.png")))
        val block = DailyNoteMarkdown.block(unread, use24Hour = true, inVault = true, pagesInNotes = update.pagesInNotes)
        assertTrue(DailyNoteMarkdown.isEmpty(block))
    }
}

/** With dark pictures on (Dec 2026): both pictures in one bullet, each marked with its theme. */
class DarkPicturesNoteTest {

    @Test
    fun `the page's bullet embeds both pictures`() {
        val page = DigestMemoPage("p1", "Ideas", hasInk = true)
        assertEquals(
            listOf("- ![[a.png|light]] ![[a dark.png|dark]]", "- Ideas"),
            VaultDailyNote.bulletsOf(page, PagePicture("a.png", "a dark.png"))
        )
        assertEquals(listOf("- ![[a.png]]", "- Ideas"), VaultDailyNote.bulletsOf(page, PagePicture("a.png")))
    }
}
