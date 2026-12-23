package io.github.professorengineergit.tentako.features.people

import io.github.professorengineergit.tentako.features.people.markdown.Diagram
import io.github.professorengineergit.tentako.features.people.markdown.Mermaid
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MermaidTest {
    @Test fun flowchartNodesAndEdges() {
        val chart = Mermaid.parse(
            """
            flowchart LR
              A[Start] --> B{Is it?}
              B -->|Yes| C(Do it)
              B -- No --> D((Stop))
              C -.-> E[(Database)] ==> F
              G & H --> A
              %% a comment
              classDef red fill:#f00
              click A "https://example.com"
            """.trimIndent(),
        ) as Diagram.Flowchart
        assertTrue(chart.horizontal)
        val byId = chart.nodes.associateBy { it.id }
        assertEquals("Start", byId["A"]!!.label)
        assertEquals(Diagram.Shape.DIAMOND, byId["B"]!!.shape)
        assertEquals(Diagram.Shape.ROUND, byId["C"]!!.shape)
        assertEquals(Diagram.Shape.CIRCLE, byId["D"]!!.shape)
        assertEquals(Diagram.Shape.DATABASE, byId["E"]!!.shape)
        val edges = chart.edges.map { "${it.from}>${it.to}:${it.label}:${it.line}" }
        assertEquals(
            listOf(
                "A>B:null:SOLID", "B>C:Yes:SOLID", "B>D:No:SOLID", "C>E:null:DOTTED", "E>F:null:THICK", "G>A:null:SOLID", "H>A:null:SOLID",
            ),
            edges,
        )
    }

    @Test fun quotedLabelsAndLineBreaks() {
        val chart = Mermaid.parse("graph TD\n  A[\"Hello [world]\"] --> B[One<br/>Two]") as Diagram.Flowchart
        assertEquals("Hello [world]", chart.nodes[0].label)
        assertEquals("One\nTwo", chart.nodes[1].label)
    }

    @Test fun layersSurviveCycles() {
        val chart = Mermaid.parse("graph TD\nA-->B\nB-->C\nC-->A\nA-->D") as Diagram.Flowchart
        val layers = Mermaid.layers(chart)
        assertEquals(0, layers["A"]!!.first)
        assertEquals(1, layers["B"]!!.first)
        assertEquals(2, layers["C"]!!.first)
        assertEquals(1, layers["D"]!!.first)
    }

    @Test fun sequenceDiagram() {
        val chart = Mermaid.parse(
            "sequenceDiagram\n  participant A as Alice\n  A->>Bob: Hello\n  Bob-->>A: Hi!\n  Note over A,Bob: done",
        ) as Diagram.Sequence
        assertEquals(listOf("A" to "Alice", "Bob" to "Bob"), chart.participants)
        assertEquals(Diagram.Message("A", "Bob", "Hello", dashed = false, arrow = true), chart.steps[0])
        assertEquals(Diagram.Message("Bob", "A", "Hi!", dashed = true, arrow = true), chart.steps[1])
        assertEquals(Diagram.Note(listOf("A", "Bob"), "done"), chart.steps[2])
    }

    @Test fun pieChart() {
        val pie = Mermaid.parse("pie title Pets\n  \"Dogs\" : 386\n  \"Cats\" : 85.5") as Diagram.Pie
        assertEquals("Pets", pie.title)
        assertEquals(listOf("Dogs" to 386.0, "Cats" to 85.5), pie.slices)
    }

    @Test fun otherTypesAreShownAsSource() {
        assertTrue(Mermaid.parse("gantt\n  title A") is Diagram.Unsupported)
        assertTrue(Mermaid.parse("") is Diagram.Unsupported)
    }

    @Test fun hugeDiagramsAreShownAsSource() {
        fun chain(n: Int) = "graph TD\n" + (0 until n).joinToString("\n") { "n$it --> n${it + 1}" }
        assertTrue(Mermaid.parse(chain(150)) is Diagram.Flowchart)
        assertTrue(Mermaid.parse(chain(1000)) is Diagram.Unsupported)
        assertTrue(Mermaid.parse("graph TD\n" + (0..30).joinToString(" & ") { "a$it" } + " --> " + (0..30).joinToString(" & ") { "b$it" }) is Diagram.Unsupported)
        assertTrue(Mermaid.parse("sequenceDiagram\n" + "A->>B: hi\n".repeat(1000)) is Diagram.Unsupported)
        assertTrue(Mermaid.parse("pie\n" + (0..500).joinToString("\n") { "\"s$it\" : 1" }) is Diagram.Unsupported)
        assertTrue((Mermaid.parse("graph TD\nA[" + "word ".repeat(300) + "]") as Diagram.Flowchart).nodes[0].label.length < 250)
    }

    @Test fun layersOfALongChainNeedNoStack() {
        val nodes = (0..20_000).map { Diagram.Node("n$it", "n", Diagram.Shape.BOX) }
        val edges = (0 until 20_000).map { Diagram.Edge("n$it", "n${it + 1}", null, Diagram.Line.SOLID, true) }
        assertEquals(20_000, Mermaid.layers(Diagram.Flowchart(false, false, nodes, edges))["n20000"]!!.first)
    }

    @Test fun idsAndLabelsOfRealDiagrams() {
        val chart = Mermaid.parse("graph LR\n  web-app[Web; app] --> größe; größe --> data-base") as Diagram.Flowchart
        assertEquals(listOf("web-app" to "Web; app", "größe" to "größe", "data-base" to "data-base"), chart.nodes.map { it.id to it.label })
        assertEquals(2, chart.edges.size)
        assertTrue(!chart.partial)
    }

    @Test fun missingPartsAreAdmitted() {
        assertTrue((Mermaid.parse("graph TD\nsubgraph One\nA-->B\nend") as Diagram.Flowchart).partial)
        assertTrue((Mermaid.parse("sequenceDiagram\nloop Daily\nA->>B: hi\nend") as Diagram.Sequence).partial)
        assertTrue(!(Mermaid.parse("sequenceDiagram\nautonumber\nactivate A\nA->>B: hi") as Diagram.Sequence).partial)
    }
}
