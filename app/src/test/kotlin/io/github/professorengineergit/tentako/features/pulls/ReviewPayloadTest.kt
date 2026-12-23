package io.github.professorengineergit.tentako.features.pulls

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class ReviewPayloadTest {
    private val draft = ReviewDraft(
        "octo/repo", 1347, "6dcb09b5b57875f334f61aebed695e2e4193db5e",
        listOf(
            DraftComment("1", "core/Http.kt", 16, Side.RIGHT, body = "Why 30?"),
            DraftComment("2", "core/Http.kt", 46, Side.RIGHT, 42, Side.LEFT, "```suggestion\nreturn chain.proceed(request)\n```"),
        ),
    )

    @Test
    fun reviewBodyMatchesTheApi() {
        val body = Json.parseToJsonElement(ReviewPayload.review(draft, ReviewEvent.REQUEST_CHANGES, "Two things")).jsonObject
        assertEquals("REQUEST_CHANGES", body["event"]!!.jsonPrimitive.content)
        assertEquals("Two things", body["body"]!!.jsonPrimitive.content)
        assertEquals(draft.commitId, body["commit_id"]!!.jsonPrimitive.content)
        val comments = body["comments"]!!.jsonArray
        val single = comments[0].jsonObject
        assertEquals("16", single["line"]!!.jsonPrimitive.content)
        assertEquals("RIGHT", single["side"]!!.jsonPrimitive.content)
        assertFalse("start_line" in single)
        val range = comments[1].jsonObject
        assertEquals("42", range["start_line"]!!.jsonPrimitive.content)
        assertEquals("LEFT", range["start_side"]!!.jsonPrimitive.content)
    }

    @Test
    fun emptySummaryIsLeftOut() {
        val body = Json.parseToJsonElement(ReviewPayload.review(draft, ReviewEvent.APPROVE, " ")).jsonObject
        assertFalse("body" in body)
    }

    @Test
    fun aRefusedReviewBecomesADraftAgain() {
        val back = ReviewPayload.draftOf(ReviewPayload.review(draft, ReviewEvent.COMMENT, "Summary"), "octo/repo", 1347)!!
        assertEquals(draft.commitId, back.commitId)
        assertEquals("Summary", back.summary)
        assertEquals(draft.comments.map { it.anchor }, back.comments.map { it.anchor })
        assertEquals(draft.comments.map { it.body }, back.comments.map { it.body })
        assertNull(ReviewPayload.draftOf("not json", "octo/repo", 1))
    }

    @Test
    fun singleCommentAndReviewers() {
        val comment = Json.parseToJsonElement(ReviewPayload.comment("abc1234", "a.kt", CommentAnchor(3, Side.LEFT), "Hm")).jsonObject
        assertEquals("a.kt", comment["path"]!!.jsonPrimitive.content)
        assertEquals("LEFT", comment["side"]!!.jsonPrimitive.content)
        assertEquals("""{"reviewers":["hubot"],"team_reviewers":["core"]}""", ReviewPayload.reviewers(listOf("hubot"), listOf("core")))
    }

    @Test
    fun mutationsCarryTheirInput() {
        val body = Json.parseToJsonElement(PullsQueries.viewed("PR_1", "a/b.kt", viewed = true)).jsonObject
        val query = body["query"]!!.jsonPrimitive.content
        assertEquals("mutation(\$input: MarkFileAsViewedInput!) { markFileAsViewed(input: \$input) { clientMutationId } }", query)
        val input = body["variables"]!!.jsonObject["input"]!!.jsonObject
        assertEquals("PR_1", input["pullRequestId"]!!.jsonPrimitive.content)
        assertEquals("a/b.kt", input["path"]!!.jsonPrimitive.content)
        val auto = Json.parseToJsonElement(PullsQueries.autoMerge("PR_1", MergeMethod.REBASE, "t", "m")).jsonObject
        val autoInput = auto["variables"]!!.jsonObject["input"]!!.jsonObject
        assertEquals("REBASE", autoInput["mergeMethod"]!!.jsonPrimitive.content)
        assertFalse("commitHeadline" in autoInput)
    }

    @Test
    fun joinsAReviewStartedOnGitHub() {
        val text = ReviewPayload.joined(draft, ReviewEvent.APPROVE, "Fine", "PRR_1", "bbb2222")
        val body = Json.parseToJsonElement(text).jsonObject
        val query = body["query"]!!.jsonPrimitive.content
        assertEquals(2, Regex("addPullRequestReviewThread\\(").findAll(query).count())
        val variables = body["variables"]!!.jsonObject
        assertEquals("PRR_1", variables["c0"]!!.jsonObject["pullRequestReviewId"]!!.jsonPrimitive.content)
        assertEquals("LEFT", variables["c1"]!!.jsonObject["startSide"]!!.jsonPrimitive.content)
        assertEquals("APPROVE", variables["s"]!!.jsonObject["event"]!!.jsonPrimitive.content)
        // and back, when it is undone
        val back = ReviewPayload.draftOf(text, "octo/repo", 1347)!!
        assertEquals("bbb2222", back.commitId)
        assertEquals("Fine", back.summary)
        assertEquals(draft.comments.map { it.anchor to it.body }, back.comments.map { it.anchor to it.body })
    }

    @Test
    fun anUndoneCommentKeepsItsCommit() {
        val back = ReviewPayload.commentOf(ReviewPayload.comment("abc1234", "a.kt", CommentAnchor(3, Side.LEFT, 1, Side.LEFT), "Hm"))!!
        assertEquals("abc1234", back.commitId)
        assertEquals(CommentAnchor(3, Side.LEFT, 1, Side.LEFT), back.anchor)
        assertEquals("Hm", back.body)
        assertEquals("Hm", ReviewPayload.textOf(ReviewPayload.reply("Hm")))
        assertNull(ReviewPayload.textOf(null))
    }

    @Test
    fun twoDraftsBecomeOneWithoutMixingCommits() {
        val newer = ReviewDraft("octo/repo", 1347, "bbb2222", listOf(DraftComment("3", "b.kt", 1, Side.RIGHT, body = "New")), "Later")
        val both = ReviewPayload.together(draft.copy(summary = "First"), newer)
        assertEquals(listOf(draft.commitId, draft.commitId, "bbb2222"), both.comments.map { both.commitOf(it) })
        assertEquals("First\n\nLater", both.summary)
        assertEquals(1, both.stray(draft.commitId).size)
    }

    @Test
    fun aDismissalKeepsItsReason() {
        assertEquals("""{"message":"Out of date"}""", ReviewPayload.dismissal("Out of date"))
        assertEquals("Out of date", ReviewPayload.dismissalOf(ReviewPayload.dismissal("Out of date")))
    }

    @Test
    fun onlyAChangedMergeTextIsSent() {
        assertEquals(null, MergeText.sent(null, "Title"))
        assertEquals(null, MergeText.sent("Title", "Title"))
        assertEquals("Mine", MergeText.sent("Mine", "Title"))
        assertEquals("", MergeText.sent("", "Title"))
        assertEquals(null, MergeText.sent("", null))
    }

    @Test
    fun mergeTextsByMethod() {
        val body = """{"data":{"repository":{"pullRequest":{"mergeTitle":"Merge #1","mergeText":"Fix","squashTitle":"Fix (#1)","squashText":""}}}}"""
        assertEquals(mapOf(MergeMethod.MERGE to MergeText("Merge #1", "Fix"), MergeMethod.SQUASH to MergeText("Fix (#1)", "")), PullParse.mergeTexts(body))
        assertEquals(emptyMap<MergeMethod, MergeText>(), PullParse.mergeTexts("""{"data":{"repository":null}}"""))
    }
}
