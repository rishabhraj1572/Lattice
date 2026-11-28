package app.lattice.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.LinkAnnotation
import app.lattice.data.Attachment
import org.junit.Assert.*
import org.junit.Test

class MarkdownLinksTest {
    @Test fun sourceOffsetsKeepHiddenLinkMarkupAndBoldDelimitersOutOfTheGradient() {
        val source = "Stable **[link](https://example.test/long-hidden-destination)** new"
        val rendered = renderMarkdownInline(source,Color.Blue) {}
        assertEquals("Stable link new",rendered.text.text)
        assertEquals(rendered.text.length,rendered.sourceOffsets.size)
        assertEquals(3,rendered.fadingCharacters(source.indexOf("new")))
        assertEquals(0,rendered.fadingCharacters(source.length))
        assertEquals(8,rendered.fadingCharacters(source.indexOf("link")))
    }
    @Test fun reportedGithubSentenceAndBoldContainersKeepClickableLinkSemantics() {
        for(source in listOf(
            "Your connected GitHub account is [rishabhraj1572](https://github.com/rishabhraj1572) — Rishabh Raj.",
            "Your connected GitHub account is **[rishabhraj1572](https://github.com/rishabhraj1572)** — Rishabh Raj.")) {
            val text = markdownInline(source,Color.Blue) {}
            assertEquals("Your connected GitHub account is rishabhraj1572 — Rishabh Raj.",text.text)
            assertEquals("https://github.com/rishabhraj1572",(text.getLinkAnnotations(0,text.length).single().item as LinkAnnotation.Url).url)
        }
        val code = markdownInline("**Use `literal` and [Report](reports/a.pdf)**",Color.Blue) {}
        assertEquals("Use literal and Report",code.text)
        assertTrue(code.getLinkAnnotations(0,code.length).single().item is LinkAnnotation.Clickable)
    }
    @Test fun screenshotSandboxLinkHasAClickableLabelAndRoutesToNativeFileActions() {
        val uri = "sandbox:/tmp/opencode/uploads/b28cfeb9-a5d7-4d51-9374-a96c840eb830/Profile.pdf"
        var selected: Attachment? = null
        val text = markdownInline("[Download Profile.pdf]($uri)",Color.Blue) { selected = it }
        assertEquals("Download Profile.pdf",text.text)
        val link = text.getLinkAnnotations(0,text.length).single().item as LinkAnnotation.Clickable
        link.linkInteractionListener!!.onClick(link)
        assertEquals(uri,selected!!.uri)
        assertEquals("application/pdf",selected!!.mime)
    }
    @Test fun httpDocumentsAndRelativeDocumentsOpenActionsWhileWebPagesRemainUrls() {
        for(uri in listOf("reports/a.pdf","file:///workspace/a.pptx","https://example.test/a.pdf?download=1","/api/fs/read/a.pdf")) {
            val text = markdownInline("[Open]($uri)",Color.Blue) {}
            assertTrue(text.getLinkAnnotations(0,text.length).single().item is LinkAnnotation.Clickable)
        }
        val text = markdownInline("[Website](https://example.test/docs)",Color.Blue) {}
        assertEquals("https://example.test/docs",(text.getLinkAnnotations(0,text.length).single().item as LinkAnnotation.Url).url)
    }
    @Test fun titlesSpacesAndCodeDoNotProduceLiteralDownloadMarkdownOrUnsafeBrowserIntents() {
        val text = markdownInline("[Report](<reports/Quarter 1.pdf> \"Download\")",Color.Blue) {}
        assertEquals("Report",text.text)
        assertTrue(text.getLinkAnnotations(0,text.length).single().item is LinkAnnotation.Clickable)
        for(source in listOf("`[Example](sandbox:/a.pdf)`","\\[Example](reports/a.pdf)","![Image](https://example.test/a.pdf)","[Unsafe](javascript:alert)","[Intent](intent://open)")) {
            val parsed = markdownInline(source,Color.Blue) {}
            assertTrue(parsed.getLinkAnnotations(0,parsed.length).isEmpty())
        }
    }
}
