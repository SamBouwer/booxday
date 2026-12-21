package com.boox.day.vault

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

/** Reading and adding meetings in the daily note's Meetings section (Dec 2026). */
class MeetingsSectionTest {

    private val heading = VaultSettings.DEFAULT_MEETINGS_HEADING

    // A real daily note, with its bullets and tab indents as written
    private val realDailyNote = """
        ---
        created: 2026-06-17 12:21
        tags:
          - dailynotes
        ---
        # 📝 Notes

        ---
        # 👥 Meetings

        - 12:30 - 13:00: 1:1 with [[Ioana Havsfrid]]
        	- Measurement proposals for Podcasts
        	- Video partnerships
        		- working with Apple, going to general availability next week.
        ---
        # Notes created today
        ```dataview
        List FROM "" WHERE file.cday = date("2026-06-17") SORT file.ctime asc
        ```
    """.trimIndent()

    private fun titles(content: String) = parseMeetingsSection(content, heading)!!.map { it.title }

    @Test
    fun `parses a meeting with nested detail bullets`() {
        val entry = parseMeetingsSection(realDailyNote, heading)!!.single()

        assertEquals(MeetingEntry("12:30", "13:00", "1:1 with [[Ioana Havsfrid]]", listOf(
            "\t- Measurement proposals for Podcasts",
            "\t- Video partnerships",
            "\t\t- working with Apple, going to general availability next week.",
        )), entry)
    }

    @Test
    fun `each meeting owns only its own bullets`() {
        val content = """
            # 👥 Meetings
            - 09:00 - 09:30: Standup
            	- Release timeline
            - 14:00 - 15:00: Design review
            	- Mockups
        """.trimIndent()

        val entries = parseMeetingsSection(content, heading)!!
        assertEquals(listOf("\t- Release timeline"), entries[0].detailLines)
        assertEquals(listOf("\t- Mockups"), entries[1].detailLines)
    }

    @Test
    fun `a heading with no meetings parses to an empty list, a missing heading to null`() {
        assertEquals(emptyList<MeetingEntry>(), parseMeetingsSection("# 👥 Meetings\n-\n---\n# Memos", heading))
        assertNull(parseMeetingsSection("# 📝 Notes\n- a note", heading))
    }

    @Test
    fun `a custom heading is found whatever its level and case`() {
        assertEquals(listOf("Standup"), parseMeetingsSection("## calendar\n- 09:00 - 09:30: Standup", "Calendar")!!.map { it.title })
    }

    @Test
    fun `lines with impossible times are not meetings`() {
        val content = "# 👥 Meetings\n- 24:00 - 25:00: Late\n- 09:75 - 10:00: Bad\n- 09:00 - 09:30: Standup"
        assertEquals(listOf("Standup"), titles(content))
    }

    @Test
    fun `reads nothing outside the section`() {
        val text = parseMeetingsSection(realDailyNote, heading)!!.joinToString { it.title + it.detailLines }
        assertFalse(text.contains("dataview"))
    }

    @Test
    fun `inserts in time order and leaves other meetings' bullets alone`() {
        val content = """
            # 👥 Meetings

            - 09:00 - 09:30: Standup
            	- Release timeline
            - 14:00 - 15:00: Design review
            ---
            # Memos
        """.trimIndent()

        val updated = insertMeeting(content, MeetingEntry("11:00", "11:30", "1:1"), heading)!!

        assertEquals(listOf("Standup", "1:1", "Design review"), titles(updated))
        assertEquals(listOf("\t- Release timeline"), parseMeetingsSection(updated, heading)!![0].detailLines)
    }

    @Test
    fun `inserts before the first meeting and into an empty section`() {
        val first = insertMeeting("# 👥 Meetings\n- 09:00 - 09:30: Standup", MeetingEntry("08:00", "08:30", "Early"), heading)!!
        assertEquals(listOf("Early", "Standup"), titles(first))

        assertEquals("# 👥 Meetings\n- 09:00 - 09:30: Kickoff\n---",
            insertMeeting("# 👥 Meetings\n---", MeetingEntry("09:00", "09:30", "Kickoff"), heading))
    }

    @Test
    fun `a meeting at the same time goes after the one already there`() {
        val updated = insertMeeting("# 👥 Meetings\n- 09:00 - 09:30: Standup", MeetingEntry("09:00", "09:15", "Quick sync"), heading)!!
        assertEquals(listOf("Standup", "Quick sync"), titles(updated))
    }

    @Test
    fun `appending at the end keeps the final newline`() {
        assertEquals(
            "# 👥 Meetings\n- 09:00 - 09:30: Standup\n- 11:00 - 11:30: Review\n",
            insertMeeting("# 👥 Meetings\n- 09:00 - 09:30: Standup\n", MeetingEntry("11:00", "11:30", "Review"), heading)
        )
    }

    @Test
    fun `no heading, no insert`() {
        assertNull(insertMeeting("# 📝 Notes\n---", MeetingEntry("09:00", "09:30", "Kickoff"), heading))
    }
}

/** Adding the day's events to the Meetings section, add-only (Dec 2026). */
class AddMissingMeetingsTest {

    private val heading = VaultSettings.DEFAULT_MEETINGS_HEADING

    @Test
    fun `adds only meetings that aren't there, by start time and title`() {
        val note = "# 👥 Meetings\n- 09:00 - 09:30: 1:1 with [[Sam Bouwer|Sam]]\n\t- my bullet\n"
        val updated = addMissingMeetings(note, listOf(
            MeetingEntry("09:00", "10:00", "1:1 with sam"),
            MeetingEntry("11:00", "12:00", "Review"),
            MeetingEntry("11:00", "12:00", "Review"),
        ), heading)

        assertEquals("# 👥 Meetings\n- 09:00 - 09:30: 1:1 with [[Sam Bouwer|Sam]]\n\t- my bullet\n- 11:00 - 12:00: Review\n", updated)
        assertEquals(updated, addMissingMeetings(updated!!, listOf(MeetingEntry("11:00", "12:00", "Review")), heading))
    }

    @Test
    fun `no heading, nothing added`() {
        assertNull(addMissingMeetings("# 📝 Notes\n", listOf(MeetingEntry("09:00", "10:00", "x")), heading))
    }

    @Test
    fun `titles compare without links, spaces or case`() {
        assertEquals(comparableTitle("Call with Ann"), comparableTitle("Call  with [[Ann]]"))
        assertEquals(comparableTitle("call with ann"), comparableTitle("Call with [[People/Ann Smith|Ann]]"))
    }
}
