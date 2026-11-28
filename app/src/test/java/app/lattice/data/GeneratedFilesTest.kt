package app.lattice.data

import org.junit.Assert.*
import org.junit.Test

class GeneratedFilesTest {
    @Test fun codeExamplesEscapedLinksAndUnclosedFencesNeverBecomeCards() {
        val text = "`[inline](inline.pdf)`\n```md\n[fenced](fenced.pdf)\n```\n~~~\n[tilde](tilde.pdf)\n~~~\n    [indented](indented.pdf)\n\\[escaped](escaped.pdf)\n[Actual](actual.pdf \"Download\")\n```\n[unfinished](unfinished.pdf)"
        val files = GeneratedFiles.fromMarkdown(text)
        assertEquals(listOf("actual.pdf"),files.map { it.uri })
        assertEquals("Actual.pdf",files.single().name)
        assertTrue(GeneratedFiles.fromMarkdown("``code `[nested](nested.pdf)` code``").isEmpty())
    }
    @Test fun explicitDocumentLinksAreDeduplicatedWithCorrectMimeAndNoGuessedSandboxRoute() {
        val result = GeneratedFiles.fromMarkdown("[Report](reports/report.pdf) [Slides](<reports/Quarter 1.PPTX>) [Legacy](https://example.test/deck.ppt?download=1) [Guide](notes/Guide.MD?download=1) [Report again](reports/report.pdf) [Sandbox](sandbox:/mnt/data/report.pdf)")
        assertEquals(5,result.size)
        assertEquals(listOf("application/pdf","application/vnd.openxmlformats-officedocument.presentationml.presentation","application/vnd.ms-powerpoint","text/markdown","application/pdf"),result.map { it.mime })
        assertEquals("reports/Quarter 1.PPTX",result[1].uri)
        assertEquals("notes/Guide.MD?download=1",result[3].uri)
        assertEquals("Guide.md",result[3].name)
        assertEquals("sandbox:/mnt/data/report.pdf",result.last().uri)
        assertTrue(result.all { it.serverFile })
    }
    @Test fun proseImagesAndNonDocumentsDoNotBecomeDownloadCardsAndUserTextIsNotScanned() {
        assertTrue(GeneratedFiles.fromMarkdown("report.pdf /workspace/report.pdf ![image](chart.pdf) [data](table.csv)").isEmpty())
        val user = ChatMessage("u","user",listOf(ContentBlock("text","[Report](report.pdf)")))
        assertTrue(GeneratedFiles.forMessage(user).isEmpty())
        val explicit = Attachment("Report.pdf","application/pdf","report.pdf",serverFile = true)
        assertEquals(listOf(explicit),GeneratedFiles.forMessage(user.copy(role = "assistant",files = listOf(explicit))))
    }
    @Test fun v2MessageAndToolFilesKeepInlineBytesAndDoNotReadToolProsePaths() {
        val message = Wire.message(wireJson.parseToJsonElement("""{"id":"m","type":"assistant","files":[{"name":"a.pdf","mime":"application/pdf","data":"YQ==","uri":"file:///pc/a.pdf"}],"content":[{"type":"tool","state":{"output":"/secret/not-a-file.pdf","attachments":[{"filename":"slides.pptx","mime":"application/vnd.openxmlformats-officedocument.presentationml.presentation","url":"/api/media/slides"}],"content":[{"type":"file","name":"b.pdf","mime":"application/pdf","uri":"reports/b.pdf"},{"type":"text","text":"/private/not-a-file.pdf"}]}}]}"""),Engine.V2)
        assertEquals(listOf("data:application/pdf;base64,YQ==","reports/b.pdf","/api/media/slides"),message.files.map { it.uri })
        assertTrue(message.files.all { it.serverFile })
    }
    @Test fun v1FilePartsAndToolAttachmentsUseSameReadOnlyProjection() {
        val message = Wire.message(wireJson.parseToJsonElement("""{"info":{"id":"m","role":"assistant"},"parts":[{"type":"file","filename":"a.pdf","mime":"application/pdf","url":"https://example.test/a.pdf"},{"type":"tool","state":{"attachments":[{"filename":"b.ppt","mime":"application/vnd.ms-powerpoint","url":"file:///workspace/b.ppt"}]}}]}"""),Engine.V1)
        assertEquals(listOf("a.pdf","b.ppt"),message.files.map { it.name })
    }

    @Test fun onlyExplicitMarkdownDocumentLinksBecomeMarkdownFileCards() {
        assertEquals("text/markdown",GeneratedFiles.fromLink("guide.MD","Guide")!!.mime)
        assertTrue(GeneratedFiles.fromMarkdown("guide.md /workspace/guide.md ![image](chart.md) [data](table.csv) ` [code](code.md) `").isEmpty())
    }
}
