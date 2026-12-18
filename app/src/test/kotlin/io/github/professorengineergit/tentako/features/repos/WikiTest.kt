package io.github.professorengineergit.tentako.features.repos

import org.junit.Assert.assertEquals
import org.junit.Test

class WikiTest {
    @Test fun wikiLinksBecomeLinks() {
        assertEquals(
            "[Install](https://github.com/o/r/wiki/Install) [Start](https://github.com/o/r/wiki/Getting-started)",
            Wiki.links("[[Install]] [[Start|Getting started]]", "o/r"),
        )
    }

    @Test fun relativeLinksStayInTheWiki() {
        assertEquals(
            "[FAQ](https://github.com/o/r/wiki/FAQ) ![a](https://raw.githubusercontent.com/wiki/o/r/img/a.png) [x](https://x.test) [top](#top)",
            Wiki.links("[FAQ](FAQ.md) ![a](img/a.png) [x](https://x.test) [top](#top)", "o/r"),
        )
    }

    @Test fun routes() {
        assertEquals(listOf("o/r", "wiki", "FAQ"), RepoPaths.route(listOf("o", "r", "wiki", "FAQ"), emptyMap()))
        assertEquals(RepoPage.Wiki("o/r", null), RepoPaths.decode(listOf("o/r", "wiki")))
        assertEquals(RepoPage.Wiki("o/r", "FAQ"), RepoPaths.decode(listOf("o/r", "wiki", "FAQ")))
    }
}
