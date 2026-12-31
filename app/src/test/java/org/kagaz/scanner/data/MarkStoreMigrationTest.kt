package org.kagaz.scanner.data

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** Up to 1.7.0 the one saved signature was filesDir/signature.png; since 1.7.1 marks live in filesDir/marks/. */
class MarkStoreMigrationTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun anOldSignatureMovesIntoMarks() {
        val files = tmp.newFolder()
        val bytes = byteArrayOf(1, 2, 3)
        File(files, "signature.png").writeBytes(bytes)
        val store = MarkStore(files)
        assertTrue(store.has(MarkKind.SIGNATURE))
        assertArrayEquals(bytes, File(files, "marks/signature.png").readBytes())
        assertFalse(File(files, "signature.png").exists())
        assertFalse(store.has(MarkKind.INITIALS))
    }

    @Test fun aNewerSignatureIsKeptAndTheOldOneDropped() {
        val files = tmp.newFolder()
        File(files, "marks").mkdirs()
        File(files, "marks/signature.png").writeBytes(byteArrayOf(9))
        File(files, "signature.png").writeBytes(byteArrayOf(1))
        MarkStore(files)
        assertArrayEquals(byteArrayOf(9), File(files, "marks/signature.png").readBytes())
        assertFalse(File(files, "signature.png").exists())
    }

    @Test fun nothingToMoveLeavesNoFolderBehind() {
        val files = tmp.newFolder()
        val store = MarkStore(files)
        assertFalse(store.has(MarkKind.SIGNATURE))
        assertFalse(File(files, "marks").exists())
    }
}
