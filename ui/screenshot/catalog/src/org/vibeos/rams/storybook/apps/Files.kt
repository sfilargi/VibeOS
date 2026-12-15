/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.rams.storybook.apps

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.vibeos.rams.design.Hairline
import org.vibeos.rams.design.HairlineButton
import org.vibeos.rams.design.Label
import org.vibeos.rams.design.Rams
import org.vibeos.rams.design.BackNote
import org.vibeos.rams.design.Field
import org.vibeos.rams.design.Footer
import org.vibeos.rams.design.FormField
import org.vibeos.rams.design.ForwardButton
import org.vibeos.rams.design.Grid
import org.vibeos.rams.design.Header
import org.vibeos.rams.design.Light
import org.vibeos.rams.design.MockScreen
import org.vibeos.rams.design.Name
import org.vibeos.rams.design.PageRow
import org.vibeos.rams.design.PairRow
import org.vibeos.rams.design.Section

/*
 * Files. Everything stored on the phone, in the folders the person sees and names. Nothing is
 * sorted by the phone into kinds it invents ("Recent", "Large files", "Documents it found"), nothing
 * is hidden, nothing is cleaned up unasked.
 *  - One order, said by the letters: in every folder, its folders first under "Folders", then its
 *    files under "Files", each by its name as written, as People orders names. The two sections make
 *    the difference between a place and a thing visible (rule 5); no glyph is needed.
 *  - A row is People's: no tile, 62dp, full hairlines between. Two lines, each with fixed places:
 *    the name, and at the right end of that line the light while choosing; beneath it, at the margin,
 *    what the folder holds or when the file was last changed, and at the right margin its size. Sizes
 *    are always said, in the quiet ink, tabular.
 *  - The folders apps write to are ordinary folders, shown like any other, and say which app uses
 *    them ("Listen plays these"). Nothing is kept anywhere Files does not show.
 *  - A folder is a place: titled in the header. A file is a thing: Header(null, back), then its Name,
 *    its state line (size, and the app that opens it, as Mail's attachment row says), then its facts.
 *    Open, its one act, at the footer's right; Delete at the left; Move and Copy, an equal pair above.
 *  - Select is Photos' Select, at the same place (footer right), with the same lights and the same
 *    footer: Delete N in red at the left, Share at the right; Move and Copy are the pair above.
 *    New folder is the lone secondary act at the left of the row above the footer.
 *  - Move and Copy choose the folder by a row's light, the same light as Select: every folder is
 *    listed, flat, each saying where it lies; nothing is chosen for the person.
 *  - Delete, Put back and Erase exactly as Photos and People: Deleted is the page row at the end of
 *    the top list; Erase is a page row, then a page with the red act.
 */

/** The top of Files: search, the folders, Deleted at the end. Free space at the footer's left, Select at its right. */
@Composable
fun FilesMainMockup() = MockScreen(status = "20:10") {
    Header("Files")
    Spacer(Modifier.height(16.dp))
    Field("Search files", Modifier.fillMaxWidth(), search = true)
    Column(Modifier.weight(1f).clipToBounds()) {
        Section("Folders")
        Item("Documents", "2 folders, 5 files", "24 MB")
        Hairline()
        Item("Downloads", "14 files  ·  Browser saves here", "212 MB")
        Hairline()
        Item("Mail", "38 files  ·  Mail keeps attachments here", "96 MB")
        Hairline()
        Item("Music", "412 files  ·  Listen plays these", "3.8 GB")
        Hairline()
        Item("Photos", "1,206 files  ·  Photos shows these", "11.4 GB")
        Hairline()
        Item("Podcasts", "9 files  ·  Listen plays these", "540 MB")
        Spacer(Modifier.height(28.dp))
        Hairline()
        PageRow("Deleted", "4 files, 2.6 MB, kept until you erase them")
    }
    NewFolder()
    Footer {
        Label("87 GB free of 128 GB", size = 15.sp, color = Rams.QuietInk, tabular = true)
        Spacer(Modifier.weight(1f))
        ForwardButton("Select")
    }
}

/** A folder: a place, so its name is the title. Its folders, then its files; renaming it is the row at the end. */
@Composable
fun FilesFolderMockup() = MockScreen(status = "20:11") {
    Header("Documents", back = "Files")
    Column(Modifier.weight(1f).clipToBounds()) {
        DocumentsList(choosing = false)
        Spacer(Modifier.height(28.dp))
        Hairline()
        PageRow("Rename this folder", "Now called Documents, in Files")
    }
    NewFolder()
    Footer {
        Label("2 folders, 5 files", size = 15.sp, color = Rams.QuietInk)
        Spacer(Modifier.weight(1f))
        ForwardButton("Select")
    }
}

/** An empty folder: said once, where the list would start. Nothing to choose, so no Select; New folder keeps its place. */
@Composable
fun FilesEmptyMockup() = MockScreen(status = "20:11") {
    Header("Receipts", back = "Documents")
    Spacer(Modifier.height(28.dp))
    Label("No files.", size = 17.sp, color = Rams.QuietInk)
    Spacer(Modifier.height(28.dp))
    Hairline()
    PageRow("Rename this folder", "Now called Receipts, in Documents")
    Spacer(Modifier.weight(1f))
    NewFolder()
    Footer {}
}

/**
 * A file: the page of a thing. The state line says its size and which app opens it; the facts say
 * where it is, when it changed, where it came from. Open is its one act.
 */
@Composable
fun FilesFileMockup() = MockScreen(status = "20:12") {
    Header(null, back = "Documents")
    FileHead("Icon sheet v4.pdf", "2.4 MB  ·  Opens in Files")
    Detail("Documents", "Folder")
    Hairline()
    Detail("Today at 19:52", "Changed")
    Hairline()
    Detail("A mail from Anna Weber, today at 19:48", "Came from")
    Hairline()
    PageRow("Rename", "Its name, and nothing in it")
    Hairline()
    PageRow("Share", "A copy in Messages or Mail")
    Hairline()
    Spacer(Modifier.weight(1f))
    MoveCopy()
    Footer {
        HairlineButton("Delete", onClick = {}, color = Rams.Red)
        Spacer(Modifier.weight(1f))
        ForwardButton("Open")
    }
}

/**
 * The attachment opened from a mail ("Opens in Files"): the same page, Back returns to Mail. The
 * attachment is a real file in a real folder, Mail, and its page says so.
 */
@Composable
fun FilesAttachmentMockup() = MockScreen(status = "20:11") {
    Header(null, back = "Mail")
    FileHead("Ticket.pdf", "86 KB  ·  Opens in Files")
    Detail("Mail", "Folder, where Mail keeps attachments")
    Hairline()
    Detail("Today at 17:20", "Changed")
    Hairline()
    Detail("A mail from Rail tickets, today at 17:20", "Came from")
    Hairline()
    PageRow("Rename", "Its name, and nothing in it")
    Hairline()
    PageRow("Share", "A copy in Messages or Mail")
    Hairline()
    Spacer(Modifier.weight(1f))
    MoveCopy()
    Footer {
        HairlineButton("Delete", onClick = {}, color = Rams.Red)
        Spacer(Modifier.weight(1f))
        ForwardButton("Open")
    }
}

/**
 * A file no app on this phone opens: said plainly in the state line. There is nothing to open, so
 * Open's place stays empty; it can still be moved, copied, shared and deleted.
 */
@Composable
fun FilesFileNoAppMockup() = MockScreen(status = "20:12") {
    Header(null, back = "Documents")
    FileHead("Studio budget.ods", "38 KB  ·  No app on this phone opens it")
    Detail("Documents", "Folder")
    Hairline()
    Detail("Yesterday at 18:20", "Changed")
    Hairline()
    Detail("A mail from Jonas Berg, yesterday at 18:02", "Came from")
    Hairline()
    PageRow("Rename", "Its name, and nothing in it")
    Hairline()
    PageRow("Share", "A copy in Messages or Mail")
    Hairline()
    Spacer(Modifier.weight(1f))
    MoveCopy()
    Footer { HairlineButton("Delete", onClick = {}, color = Rams.Red) }
}

/** Renaming: the form. The whole name in one field, as it is written; Save is ready. */
@Composable
fun FilesRenameMockup() = MockScreen(status = "20:13") {
    Header("Rename", back = "Icon sheet v4.pdf", close = false)
    Spacer(Modifier.height(16.dp))
    FormField("Name", "Icon sheet v4.pdf")
    BackNote("Back keeps the name as it was.")
    Spacer(Modifier.weight(1f))
    Footer {
        Spacer(Modifier.weight(1f))
        ForwardButton("Save")
    }
}

/** A new folder: where it will be, said once; the name field empty with an example; Save waits in the quiet ink. */
@Composable
fun FilesNewFolderMockup() = MockScreen(status = "20:13") {
    Header("New folder", back = "Documents", close = false)
    Spacer(Modifier.height(16.dp))
    Label("In Documents", size = 14.sp, color = Rams.QuietInk)
    Spacer(Modifier.height(16.dp))
    FormField("Name", null, example = "Invoices")
    BackNote("Back makes no folder.")
    Spacer(Modifier.weight(1f))
    Footer {
        Spacer(Modifier.weight(1f))
        HairlineButton("Save", onClick = {}, color = Rams.QuietInk)
    }
}

/**
 * Choosing several: Photos' Select. Every row shows its light at the right end of its name line; the
 * chosen are lit. Move and Copy are the pair above; Delete N in red at the left, Share at the right.
 */
@Composable
fun FilesSelectMockup() = MockScreen(status = "20:14") {
    Header("Select", back = "Documents")
    Column(Modifier.weight(1f).clipToBounds()) {
        DocumentsList(choosing = true)
    }
    MoveCopy()
    Footer {
        HairlineButton("Delete 3", onClick = {}, color = Rams.Red)
        Spacer(Modifier.weight(1f))
        ForwardButton("Share")
    }
}

/**
 * Moving: every folder on the phone, flat, each saying where it lies; one is chosen by its light.
 * Where the files are now cannot be chosen and says so. Copy is the same page, titled Copy.
 */
@Composable
fun FilesMoveMockup() = MockScreen(status = "20:14") {
    Header("Move", back = "Select")
    Spacer(Modifier.height(16.dp))
    Label("3 files, 6.1 MB, now in Documents.", size = 15.sp, color = Rams.QuietInk)
    Column(Modifier.weight(1f).clipToBounds()) {
        Section("To the folder")
        Item("Documents", "Where they are now", "")
        Hairline()
        Item("Receipts", "In Documents", "", chosen = false)
        Hairline()
        Item("Studio", "In Documents", "", chosen = true)
        Hairline()
        Item("Downloads", "In Files", "", chosen = false)
        Hairline()
        Item("Mail", "In Files", "", chosen = false)
        Hairline()
        Item("Music", "In Files", "", chosen = false)
        Hairline()
        Item("Photos", "In Files", "", chosen = false)
        Hairline()
        Item("Podcasts", "In Files", "", chosen = false)
    }
    NewFolder()
    Footer {
        Spacer(Modifier.weight(1f))
        ForwardButton("Move")
    }
}

/** Share: Photos' page. Where a copy can go, a fixed list in a fixed order; the file stays here. */
@Composable
fun FilesShareMockup() = MockScreen(status = "20:15") {
    Header("Share", back = "Icon sheet v4.pdf")
    Spacer(Modifier.height(16.dp))
    Label("A copy of Icon sheet v4.pdf, 2.4 MB. The file stays here.", size = 15.sp, color = Rams.QuietInk)
    Spacer(Modifier.height(16.dp))
    Hairline()
    PageRow("In Messages", "To a person, in a new message")
    Hairline()
    PageRow("In Mail", "As an attachment to a new mail")
    Hairline()
    Spacer(Modifier.weight(1f))
}

/** Deleted: the files deleted, newest first, each saying when and from where. Erasing is the page row at the end. */
@Composable
fun FilesDeletedMockup() = MockScreen(status = "20:16") {
    Header("Deleted", back = "Files")
    Spacer(Modifier.height(16.dp))
    Item("Boarding pass.pdf", "Today at 20:14, from Downloads", "180 KB")
    Hairline()
    Item("Draft budget.ods", "Yesterday, from Documents", "31 KB")
    Hairline()
    Item("Invoice 0412.pdf", "9 Dec, from Mail", "220 KB")
    Hairline()
    Item("Old icon sheet.pdf", "2 Dec, from Documents", "2.2 MB")
    Section("Erase")
    PageRow("Erase deleted files", "All 4, 2.6 MB, for good")
    Spacer(Modifier.weight(1f))
}

/** A deleted file: its page as it was, read only, with one act, Put back, which returns it where it was. */
@Composable
fun FilesDeletedFileMockup() = MockScreen(status = "20:16") {
    Header(null, back = "Deleted")
    FileHead("Boarding pass.pdf", "Deleted today at 20:14. Kept here until erased.")
    Detail("Downloads", "Where it was, and where Put back returns it")
    Hairline()
    Detail("180 KB", "Size")
    Hairline()
    Detail("Browser, from rail.example, 11 Dec at 08:02", "Came from")
    Hairline()
    Spacer(Modifier.weight(1f))
    Footer {
        Spacer(Modifier.weight(1f))
        ForwardButton("Put back")
    }
}

/** Erasing, the second step: the loss in plain words, the red act at the footer's left, Back keeps them. */
@Composable
fun FilesEraseMockup() = MockScreen(status = "20:16") {
    Header("Erase", back = "Deleted")
    Spacer(Modifier.height(16.dp))
    Label(
        "The 4 files in Deleted, 2.6 MB, are erased from this phone. It cannot be undone. " +
            "Copies you shared stay where you sent them.",
        size = 17.sp,
    )
    Spacer(Modifier.height(12.dp))
    Label("Back keeps them in Deleted.", size = 15.sp, color = Rams.QuietInk)
    Spacer(Modifier.weight(1f))
    Footer { HairlineButton("Erase 4 files", onClick = {}, color = Rams.Red, main = true) }
}

/* Private parts. */

/** The contents of Documents: its folders, then its files, each by name. While choosing, each row shows its light. */
@Composable
private fun DocumentsList(choosing: Boolean) {
    fun c(on: Boolean): Boolean? = if (choosing) on else null
    Section("Folders")
    Item("Receipts", "No files", "", chosen = c(false))
    Hairline()
    Item("Studio", "6 files", "18 MB", chosen = c(false))
    Section("Files")
    Item("Icon sheet v4.pdf", "Today at 19:52", "2.4 MB", chosen = c(true))
    Hairline()
    Item("Lease 2026.pdf", "3 Nov", "1.1 MB", chosen = c(true))
    Hairline()
    Item("Notes on the T3.txt", "11 Dec", "4 KB", chosen = c(false))
    Hairline()
    Item("Passport.jpg", "2 Sep", "2.6 MB", chosen = c(true))
    Hairline()
    Item("Studio budget.ods", "Yesterday at 18:20", "38 KB", chosen = c(false))
}

/**
 * A folder or a file in a list: People's 62dp row, no tile. The name, and at the right end of its line
 * the light while choosing ([chosen] null when not choosing). Beneath: what it holds or when it changed
 * at the margin, its size at the right margin. Every row puts each of these in the same place.
 */
@Composable
private fun Item(name: String, about: String, size: String, chosen: Boolean? = null) {
    Column(Modifier.fillMaxWidth().height(62.dp), verticalArrangement = Arrangement.Center) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Label(name, Modifier.weight(1f), size = 17.sp, maxLines = 1, ellipsis = true)
            if (chosen != null) {
                Spacer(Modifier.width(16.dp))
                Light(on = chosen)
            }
        }
        Row(Modifier.fillMaxWidth()) {
            Label(about, Modifier.weight(1f), size = 13.sp, color = Rams.QuietInk, maxLines = 1, tabular = true)
            Label(size, size = 13.sp, color = Rams.QuietInk, tabular = true)
        }
    }
}

/** The head of a file's page: its name, its state line, then the hairline that opens its facts. */
@Composable
private fun FileHead(name: String, state: String) {
    Name(name)
    Spacer(Modifier.height(8.dp))
    Label(state, size = 14.sp, color = Rams.QuietInk, tabular = true)
    Spacer(Modifier.height(16.dp))
    Hairline()
}

/** A fact: the value, then its kind in the quiet ink beneath, as People's details. */
@Composable
private fun Detail(value: String, kind: String) {
    Column(
        Modifier.fillMaxWidth().heightIn(min = 62.dp).padding(vertical = 10.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Label(value, size = 17.sp, tabular = true)
        Label(kind, size = 13.sp, color = Rams.QuietInk)
    }
}

/** Move and Copy: the equal pair above the footer, on a file's page and while choosing. */
@Composable
private fun MoveCopy() = PairRow(
    { HairlineButton("Move", onClick = {}, Modifier.width(Grid.Button)) },
    { HairlineButton("Copy", onClick = {}, Modifier.width(Grid.Button)) },
)

/** New folder: the lone secondary act, pair width, at the left of the row above the footer. */
@Composable
private fun NewFolder() = PairRow(
    { HairlineButton("New folder", onClick = {}, Modifier.width(Grid.Button)) },
    {},
)

/** The storybook of this app: every screen and state, by key ("app-screen"). */
internal val filesMockups: Map<String, @Composable () -> Unit> = linkedMapOf(
    "files-main" to { FilesMainMockup() },
    "files-folder" to { FilesFolderMockup() },
    "files-empty" to { FilesEmptyMockup() },
    "files-file" to { FilesFileMockup() },
    "files-attachment" to { FilesAttachmentMockup() },
    "files-file-no-app" to { FilesFileNoAppMockup() },
    "files-rename" to { FilesRenameMockup() },
    "files-new-folder" to { FilesNewFolderMockup() },
    "files-select" to { FilesSelectMockup() },
    "files-move" to { FilesMoveMockup() },
    "files-share" to { FilesShareMockup() },
    "files-deleted" to { FilesDeletedMockup() },
    "files-deleted-file" to { FilesDeletedFileMockup() },
    "files-erase" to { FilesEraseMockup() },
)
