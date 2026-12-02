package com.ai.assistance.operit.util

import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SandboxPackageInstallerFilesTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test fun acceptsKnownGitBlobIncludingItsHeader() {
        val file = temporary.newFile("hello.md").apply { writeText("hello\n", Charsets.UTF_8) }
        SandboxPackageInstallerFiles.verifyGitBlob(file.path, 6, "ce013625030ba8dba906f756967f9e9ca394464a")
    }

    @Test fun acceptsTheEmptyGitBlob() {
        val file = temporary.newFile("empty")
        SandboxPackageInstallerFiles.verifyGitBlob(file.path, 0, "e69de29bb2d1d6434b8b29ae775ad8c2e48c5391")
    }

    @Test fun rejectsAFileThatWasOnlyPartlyDownloaded() {
        val file = temporary.newFile("partial.md").apply { writeText("hello", Charsets.UTF_8) }
        assertThrows(IllegalStateException::class.java) {
            SandboxPackageInstallerFiles.verifyGitBlob(file.path, 6, "ce013625030ba8dba906f756967f9e9ca394464a")
        }
    }

    @Test fun rejectsDifferentContentEvenWhenTheByteCountMatches() {
        val file = temporary.newFile("wrong.md").apply { writeText("jello\n", Charsets.UTF_8) }
        assertThrows(IllegalStateException::class.java) {
            SandboxPackageInstallerFiles.verifyGitBlob(file.path, 6, "ce013625030ba8dba906f756967f9e9ca394464a")
        }
    }

    @Test fun rejectsMissingFilesAndInvalidMetadata() {
        val missing = temporary.root.resolve("missing.md")
        assertThrows(IllegalStateException::class.java) {
            SandboxPackageInstallerFiles.verifyGitBlob(missing.path, 0, "e69de29bb2d1d6434b8b29ae775ad8c2e48c5391")
        }
        assertThrows(IllegalArgumentException::class.java) { SandboxPackageInstallerFiles.verifyGitBlob(missing.path, -1, "invalid") }
    }
}
