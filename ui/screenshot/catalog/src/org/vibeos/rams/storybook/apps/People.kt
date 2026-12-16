/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.rams.storybook.apps

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.vibeos.rams.design.Hairline
import org.vibeos.rams.design.HairlineButton
import org.vibeos.rams.design.Label
import org.vibeos.rams.design.Rams
import org.vibeos.rams.design.SectionTitle
import org.vibeos.rams.design.Field
import org.vibeos.rams.design.Footer
import org.vibeos.rams.design.BackNote
import org.vibeos.rams.design.FieldPair
import org.vibeos.rams.design.FieldLabel
import org.vibeos.rams.design.FormField
import org.vibeos.rams.design.ForwardButton
import org.vibeos.rams.design.Grid
import org.vibeos.rams.design.Header
import org.vibeos.rams.design.Name
import org.vibeos.rams.design.LightButton
import org.vibeos.rams.design.MockScreen
import org.vibeos.rams.design.PageRow
import org.vibeos.rams.design.Section

/*
 * People. A plain address book: names in the order of their letters, a page for each person, and a
 * form to write one. Nothing here is picked by the phone: no favourites, no "frequently contacted",
 * no suggested people, no photos pulled from elsewhere.
 *  - A person gets no tile. A tile is an app's mark; a monogram tile would make a person look like an
 *    installed app (rule 5). The name is the mark. Rows without a tile start at the margin, as in Settings,
 *    and are the settings row's 62dp.
 *  - The list is ordered by the name as it is written, first letter first. One rule, visible in the letters.
 *  - A person's page reads like Phone's caller page: each detail is a value with its kind beneath.
 *    Call is the one forward act, green, at the footer's right, exactly as in Phone.
 *  - Message is not a second button: the conversation is a place, reached by an arrow row, as Phone
 *    reaches People. So Call keeps one place and Message needs none of its own.
 *  - When there is more than one number, the person chooses which one Call and Message use, with
 *    Settings' choice of one, under the numbers it chooses between. The phone never chooses.
 *  - Editing is a page of filled fields, Save at the right. Delete, the red act, is on the person's own
 *    page at the footer's left, as on a note or Phone's caller page; Call is the one act at its right.
 *  - Delete is one step and can be undone: the person goes to Deleted, a page row at the end of the
 *    list, and stays there until erased, in two steps, as Settings erases the phone.
 */

/** The list: search, then the names under their letters. The count at the footer's left, New person at its right. */
@Composable
fun PeopleListMockup() = MockScreen(status = "20:10") {
    Header("People")
    Spacer(Modifier.height(16.dp))
    Field("Search people", Modifier.fillMaxWidth(), search = true)
    Column(Modifier.weight(1f).clipToBounds()) {
        Letter("A", "Ahmed Khan", "Anna Weber")
        Letter("B", "Ben Okafor")
        Letter("D", "Dentist")
        Letter("J", "Jonas Berg", "Julia Novak")
        Letter("M", "Marta Ruiz", "Mum")
    }
    Footer {
        Label("84 people", size = 15.sp, color = Rams.QuietInk)
        Spacer(Modifier.weight(1f))
        ForwardButton("New person")
    }
}

/** The end of the list, scrolled down: after the last letter, Deleted, the one row that opens a page. */
@Composable
fun PeopleListEndMockup() = MockScreen(status = "20:10") {
    Header("People")
    Column(Modifier.weight(1f).clipToBounds()) {
        Letter("S", "Sofia Lind", "Studio")
        Letter("T", "Tomás Ortega")
        Letter("W", "Wei Chen")
        Spacer(Modifier.height(28.dp))
        Hairline()
        PageRow("Deleted", "3 people, kept until you erase them")
        Section("Files")
        PageRow("Import from file", "Add people from a .vcf file")
        Hairline()
        PageRow("Export to file", "Save all people to a .vcf file")
    }
    Footer {
        Label("84 people", size = 15.sp, color = Rams.QuietInk)
        Spacer(Modifier.weight(1f))
        ForwardButton("New person")
    }
}

/** No people yet: said once, where the list would start. Nothing to search, so no search field. */
@Composable
fun PeopleEmptyMockup() = MockScreen(status = "20:10") {
    Header("People")
    Spacer(Modifier.height(28.dp))
    Label("No people.", size = 17.sp, color = Rams.QuietInk)
    Section("Files")
    PageRow("Import from file", "Add people from a .vcf file")
    Spacer(Modifier.weight(1f))
    Footer {
        Spacer(Modifier.weight(1f))
        ForwardButton("New person")
    }
}

/**
 * A person with one number: the details as Phone's caller page shows the number, then the arrow rows
 * to the calls, the conversation and the form. Delete is red at the footer's left (it can be undone);
 * Call is green at its right, as in Phone.
 */
@Composable
fun PeoplePersonMockup() = MockScreen(status = "20:11") {
    Header(null, back = "People")
    Name("Anna Weber")
    Spacer(Modifier.height(16.dp))
    Detail("+44 7700 900 412", "Mobile", tabular = true)
    Hairline()
    Detail("anna@weberstudio.co.uk", "Work")
    Hairline()
    Detail("14 Fournier Street, E1 6QL", "Home")
    Hairline()
    Detail("Prefers messages before 10:00.", "Note")
    Hairline()
    PageRow("In Phone", "Calls, the last today at 20:02, missed")
    Hairline()
    PageRow("In Messages", "The conversation, the last today at 09:12")
    Hairline()
    PageRow("Edit", "Name, numbers, addresses and the note")
    Hairline()
    PageRow("Share", "Send as a .vcf contact file")
    Hairline()
    Spacer(Modifier.weight(1f))
    Footer {
        HairlineButton("Delete", onClick = {}, color = Rams.Red)
        Spacer(Modifier.weight(1f))
        HairlineButton("Call", onClick = {}, color = Rams.Green, main = true)
    }
}

/**
 * A person with two numbers. Which one Call and Message use is a choice of one, made by the person,
 * shown by the light, kept until they change it. It sits under the numbers it chooses between.
 */
@Composable
fun PeoplePersonNumbersMockup() = MockScreen(status = "20:11") {
    Header(null, back = "People")
    Name("Jonas Berg")
    Spacer(Modifier.height(16.dp))
    Detail("+44 7700 900 518", "Mobile", tabular = true)
    Hairline()
    Detail("+44 20 7946 0874", "Work", tabular = true)
    Hairline()
    Spacer(Modifier.height(20.dp))
    Label("Number to call and message", size = 17.sp)
    Spacer(Modifier.height(8.dp))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        LightButton("Mobile", on = true, Modifier.weight(1f))
        LightButton("Work", on = false, Modifier.weight(1f))
    }
    Spacer(Modifier.height(20.dp))
    Hairline()
    Detail("jonas.berg@mail.com", "Home")
    Hairline()
    PageRow("In Phone", "Calls, the last today at 19:40")
    Hairline()
    PageRow("In Messages", "The conversation, the last yesterday at 18:40")
    Hairline()
    PageRow("Edit", "Name, numbers, addresses and the note")
    Hairline()
    PageRow("Share", "Send as a .vcf contact file")
    Hairline()
    Spacer(Modifier.weight(1f))
    Footer {
        HairlineButton("Delete", onClick = {}, color = Rams.Red)
        Spacer(Modifier.weight(1f))
        HairlineButton("Call", onClick = {}, color = Rams.Green, main = true)
    }
}

/**
 * Editing a person: one filled field per value, its kind in a narrow field beside it, written by the
 * person in their own words. Each group ends with an empty field to add one more; its placeholders
 * are examples, not instructions. Save is the one act, at the right; Delete lives on the person's page.
 */
@Composable
fun PeopleEditMockup() = MockScreen(status = "20:12") {
    Header("Edit", back = "Anna Weber", close = false)
    Spacer(Modifier.height(16.dp))
    Column(Modifier.weight(1f).clipToBounds()) {
        FormField("Name", "Anna Weber")
        FieldLabel("Numbers")
        FieldPair("+44 7700 900 412", "Mobile", "Add a number", "Mobile", tabular = true)
        Spacer(Modifier.height(8.dp))
        FieldPair(null, null, "Add a number", "Mobile")
        Spacer(Modifier.height(20.dp))
        FieldLabel("Email")
        FieldPair("anna@weberstudio.co.uk", "Work", "Add an email", "Work")
        Spacer(Modifier.height(8.dp))
        FieldPair(null, null, "Add an email", "Work")
        Spacer(Modifier.height(20.dp))
        FieldLabel("Addresses")
        FieldPair("14 Fournier Street, E1 6QL", "Home", "Add an address", "Home")
        Spacer(Modifier.height(8.dp))
        FieldPair(null, null, "Add an address", "Home")
        Spacer(Modifier.height(20.dp))
        FormField("Note", "Prefers messages before 10:00.")
        BackNote("Back leaves Anna Weber as she was.")
    }
    Footer {
        Spacer(Modifier.weight(1f))
        ForwardButton("Save")
    }
}

/** A new person: the same form, empty. Save waits in the quiet ink until there is a name, as Send and Call wait. */
@Composable
fun PeopleNewMockup() = MockScreen(status = "20:12") {
    Header("New person", back = "People", close = false)
    Spacer(Modifier.height(16.dp))
    Column(Modifier.weight(1f).clipToBounds()) {
        FormField("Name", null, example = "Anna Weber")
        FieldLabel("Numbers")
        FieldPair(null, null, "Add a number", "Mobile")
        Spacer(Modifier.height(20.dp))
        FieldLabel("Email")
        FieldPair(null, null, "Add an email", "Work")
        Spacer(Modifier.height(20.dp))
        FieldLabel("Addresses")
        FieldPair(null, null, "Add an address", "Home")
        Spacer(Modifier.height(20.dp))
        FormField("Note", null)
        BackNote("Back leaves People as it was.")
    }
    Footer {
        Spacer(Modifier.weight(1f))
        HairlineButton("Save", onClick = {}, color = Rams.QuietInk)
    }
}

/**
 * Deleted: the people deleted, newest first, each with when. A row opens the person, to restore them.
 * Erasing is the page row at the end, as Settings reaches Erase phone: a second step, never a single touch.
 */
@Composable
fun PeopleDeletedMockup() = MockScreen(status = "20:15") {
    Header("Deleted", back = "People")
    Spacer(Modifier.height(16.dp))
    Detail("Anna Weber", "Deleted today at 20:14")
    Hairline()
    Detail("Plumber", "Deleted 9 Dec")
    Hairline()
    Detail("Hotel Adler", "Deleted 2 Dec")
    Section("Erase")
    PageRow("Erase deleted people", "All 3, for good")
    Spacer(Modifier.weight(1f))
}

/** A deleted person: the page as it was, read only, with no Call. Put back is the forward act, the same words as in Mail. */
@Composable
fun PeopleDeletedPersonMockup() = MockScreen(status = "20:15") {
    Header(null, back = "Deleted")
    Name("Anna Weber")
    Spacer(Modifier.height(16.dp))
    Label("Deleted today at 20:14. Kept here until erased.", size = 14.sp, color = Rams.QuietInk)
    Spacer(Modifier.height(16.dp))
    Hairline()
    Detail("+44 7700 900 412", "Mobile", tabular = true)
    Hairline()
    Detail("anna@weberstudio.co.uk", "Work")
    Hairline()
    Detail("14 Fournier Street, E1 6QL", "Home")
    Hairline()
    Detail("Prefers messages before 10:00.", "Note")
    Hairline()
    Spacer(Modifier.weight(1f))
    Footer {
        Spacer(Modifier.weight(1f))
        ForwardButton("Put back")
    }
}

/** Erasing, the second step: the loss in plain words, the red act at the footer's left, Back keeps them. */
@Composable
fun PeopleEraseMockup() = MockScreen(status = "20:15") {
    Header("Erase", back = "Deleted")
    Spacer(Modifier.height(16.dp))
    Label(
        "Anna Weber, Plumber and Hotel Adler are erased: their numbers, addresses and notes. " +
            "It cannot be undone. Calls and messages stay in Phone and Messages.",
        size = 17.sp,
    )
    Spacer(Modifier.height(12.dp))
    Label("Back keeps them in Deleted.", size = 15.sp, color = Rams.QuietInk)
    Spacer(Modifier.weight(1f))
    Footer { HairlineButton("Erase 3 people", onClick = {}, color = Rams.Red, main = true) }
}

/* Private parts. */

/** A letter and its names: the section label, then one 62dp row per name, full hairlines between (no tiles). */
@Composable
private fun Letter(letter: String, vararg names: String) {
    Section(letter)
    names.forEachIndexed { i, name ->
        Row(Modifier.fillMaxWidth().height(62.dp), verticalAlignment = Alignment.CenterVertically) {
            Label(name, size = 17.sp)
        }
        if (i < names.lastIndex) Hairline()
    }
}

/** A detail: the value, then its kind in the quiet ink beneath. Phone's caller page shows the number this way. */
@Composable
private fun Detail(value: String, kind: String, tabular: Boolean = false) {
    Column(
        Modifier.fillMaxWidth().heightIn(min = 62.dp).padding(vertical = 10.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Label(value, size = 17.sp, tabular = tabular)
        Label(kind, size = 13.sp, color = Rams.QuietInk)
    }
}

/** The storybook of this app: every screen and state, by key ("app-screen"). */
internal val peopleMockups: Map<String, @Composable () -> Unit> = linkedMapOf(
    "people-list" to { PeopleListMockup() },
    "people-list-end" to { PeopleListEndMockup() },
    "people-empty" to { PeopleEmptyMockup() },
    "people-person" to { PeoplePersonMockup() },
    "people-person-numbers" to { PeoplePersonNumbersMockup() },
    "people-edit" to { PeopleEditMockup() },
    "people-new" to { PeopleNewMockup() },
    "people-deleted" to { PeopleDeletedMockup() },
    "people-deleted-person" to { PeopleDeletedPersonMockup() },
    "people-erase" to { PeopleEraseMockup() },
)
