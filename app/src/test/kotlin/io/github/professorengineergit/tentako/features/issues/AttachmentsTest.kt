package io.github.professorengineergit.tentako.features.issues

import io.github.professorengineergit.tentako.features.issues.Attachments.Repo
import io.github.professorengineergit.tentako.features.issues.Attachments.Rights
import io.github.professorengineergit.tentako.features.issues.Attachments.Target
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AttachmentsTest {
    private val mine = Repo(7, "me/notes", permissions = Rights(push = true))

    @Test fun whereFilesGo() {
        assertEquals(Target(1), Attachments.choose(Repo(1, "o/r", permissions = Rights(push = true)), listOf(mine)))
        assertEquals(Target(7, "me/notes"), Attachments.choose(Repo(1, "o/r"), listOf(mine.copy(id = 5, archived = true), mine.copy(id = 6, private = true), mine)))
        assertNull(Attachments.choose(Repo(1, "o/r"), emptyList()))
    }

    @Test fun nothingPrivateGoesThroughAPublicRepository() =
        assertNull(Attachments.choose(Repo(1, "o/secret", private = true), listOf(mine)))

    @Test fun textForPicturesAndVideos() {
        assertEquals("![Screenshot 2026 a b](u)", Attachments.markdown("Screenshot.2026 a[]b.png", "image/png", "u"))
        assertEquals("![image](u)", Attachments.markdown("36.jpg", "image/jpeg", "u"))
        assertEquals("u", Attachments.markdown("clip.mp4", "video/mp4", "u"))
        assertEquals("Hi\n\na\n\nb\n\n" to 10, Attachments.placed("Hi\n", 3, listOf("a", "b")))
        assertEquals("a\n\n" to 3, Attachments.placed("", 0, listOf("a")))
    }

    @Test fun filesGoToTheCursor() {
        assertEquals("One\n\na\n\ntwo" to 8, Attachments.placed("One two", 3, listOf("a")))
        assertEquals("One\n\na\n\nTwo" to 8, Attachments.placed("One\n\nTwo", 4, listOf("a")))
        assertEquals("a\n\nOne" to 3, Attachments.placed("One", 0, listOf("a")))
        assertEquals("One\n\na\n\n  - two" to 8, Attachments.placed("One\n  - two", 4, listOf("a")))
    }

    @Test fun theEndingFitsTheKind() {
        assertEquals("IMG_1.jpg", Attachments.fileName("IMG_1.HEIC", "image/jpeg"))
        assertEquals("a_b.png", Attachments.fileName("a/b", "image/png"))
    }

    @Test fun largePhotosGetSmaller() {
        assertEquals(1, Attachments.sample(4096, 3000))
        assertEquals(4, Attachments.sample(12000, 9000))
    }
}
