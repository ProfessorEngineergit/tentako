package io.github.professorengineergit.tentako.features.repos

import org.junit.Assert.assertEquals
import org.junit.Test

class RepoPapersTest {
    private fun paths(vararg files: String) = RepoPapers.find(files.toList()).map { it.path }

    @Test fun theyComeInTheOrderOfTheWebsite() {
        assertEquals(
            listOf("CODE_OF_CONDUCT.md", "CONTRIBUTING.md", "LICENSE", "SECURITY.md"),
            paths("SECURITY.md", "README.md", "LICENSE", "CONTRIBUTING.md", "CODE_OF_CONDUCT.md", "gradlew"),
        )
    }

    @Test fun theFolderForGitHubComesFirst() {
        assertEquals(listOf(".github/CONTRIBUTING.md"), paths("CONTRIBUTING.md", ".github/CONTRIBUTING.md", "docs/CONTRIBUTING.md"))
        assertEquals(listOf("docs/security.md"), paths("docs/security.md"))
        assertEquals(emptyList<String>(), paths("src/SECURITY.md", ".github/LICENSE"))
    }

    @Test fun severalLicensesAreAllShown() {
        assertEquals(listOf("LICENSE-APACHE", "LICENSE-MIT"), paths("LICENSE-MIT", "LICENSE-APACHE"))
        assertEquals(listOf("COPYING"), paths("COPYING"))
        assertEquals(listOf("LICENCE.txt"), paths("LICENCE.txt", "licenses.gradle", "license_header", "security_test.py").take(1))
    }

    @Test fun plainTextFlows() {
        val text = "MIT License\n\nCopyright (c) 2026 Someone\nAll rights reserved\n\nPermission is hereby granted, free of charge, to any person obtaining a copy\nof this software."
        assertEquals(
            listOf("MIT License", "Copyright (c) 2026 Someone\nAll rights reserved", "Permission is hereby granted, free of charge, to any person obtaining a copy of this software."),
            RepoPapers.paragraphs(text),
        )
    }
}
