package app.lattice.data

import org.junit.Assert.*
import org.junit.Test

class AttachmentFilesTest {
    private val profile = ServerProfile(url = "https://example.test/base",directory = "/workspace/project",auth = "Bearer",secret = "synthetic-file-token")
    private val access = AttachmentAccess(profile,Connection(Engine.V2,"test",setOf("/api/fs/read/*")))
    private fun file(uri: String,server: Boolean = true) = Attachment("Report.pdf","application/pdf",uri,serverFile = server)
    private fun blocked(uri: String,using: AttachmentAccess = access,server: Boolean = true) {
        try { AttachmentFilePolicy.request(file(uri,server),using); fail("Unsafe/unsupported file accepted: $uri") }
        catch(_: IllegalArgumentException) { } catch(_: java.io.IOException) { }
    }
    @Test fun workspacePathsUseOnlyAdvertisedReadContractWithEncodedSegmentsAndLocation() {
        for(uri in listOf("reports/Quarter 1.pdf","/workspace/project/reports/Quarter 1.pdf","file:///workspace/project/reports/Quarter%201.pdf")) {
            val request = AttachmentFilePolicy.request(file(uri),access)
            assertEquals("/base/api/fs/read/reports/Quarter%201.pdf",request.url.encodedPath)
            assertEquals("/workspace/project",request.url.queryParameter("location[directory]"))
            assertEquals("Bearer synthetic-file-token",request.header("Authorization"))
            assertEquals("*/*",request.header("Accept"))
        }
        val session = AttachmentFilePolicy.request(file("/other/session/a.pdf"),access.copy(directory = "/other/session"))
        assertEquals("/other/session",session.url.queryParameter("location[directory]"))
        val literal = AttachmentFilePolicy.request(file("reports/a?b#c.pdf"),access)
        assertTrue(literal.url.encodedPath.endsWith("a%3Fb%23c.pdf"))
        val root = AttachmentFilePolicy.request(file("/a.pdf"),access.copy(directory = "/"))
        assertEquals("/",root.url.queryParameter("location[directory]"))
        assertEquals("/base/api/fs/read/a.pdf",root.url.encodedPath)
    }
    @Test fun traversalCrossWorkspaceAndNonContractSchemesAreBlocked() {
        for(uri in listOf("../a.pdf","a/../../a.pdf","./a.pdf","a//b.pdf","a\\b.pdf","a/\u0000.pdf","/workspace/project-other/a.pdf","/data/data/app.lattice/files/private.pdf","//host/a.pdf","file://host/workspace/project/a.pdf","file:///workspace/project/%2e%2e/a.pdf","content://host/a.pdf","sandbox:/mnt/data/a.pdf","")) blocked(uri)
        blocked("a.pdf",server = false)
        blocked("a.pdf",access.copy(connection = Connection(Engine.V1,"test",setOf("/api/fs/read/*"))))
        blocked("a.pdf",access.copy(connection = Connection(Engine.V2,"test",emptySet())))
        blocked("a.pdf",access.copy(profile = null))
        for(directory in listOf("relative","/a/../b","/a//b","/a\\b","/a/\u0000")) blocked("a.pdf",access.copy(directory = directory))
    }
    @Test fun explicitServerUploadReferencesUseTheirExactLocationNotThePhoneOrAGuessedRoute() {
        val root = "/tmp/opencode/uploads/b28cfeb9-a5d7-4d51-9374-a96c840eb830"
        for(uri in listOf("sandbox:$root/Profile.pdf","$root/Profile.pdf","file://$root/Profile.pdf")) {
            val request = AttachmentFilePolicy.request(file(uri),access)
            assertEquals("/base/api/fs/read/Profile.pdf",request.url.encodedPath)
            assertEquals(root,request.url.queryParameter("location[directory]"))
            assertEquals("Bearer synthetic-file-token",request.header("Authorization"))
        }
        for(uri in listOf("sandbox://host$root/Profile.pdf","sandbox:$root/../private.pdf","sandbox:$root/%2e%2e/private.pdf",
            "sandbox:/tmp/opencode/uploads/not-a-uuid/a.pdf","sandbox:/tmp/opencode/uploads/a.pdf","sandbox:$root/a.pdf?path=/private",
            "sandbox:$root/..","sandbox:$root/a\\b.pdf","sandbox:/etc/private.pdf")) blocked(uri)
        blocked("sandbox:$root/Profile.pdf",access.copy(connection = Connection(Engine.V2,"test",emptySet())))
    }
    @Test fun downloadUrlsNeverForwardCredentialsToOtherOriginsOrRedirects() {
        val same = AttachmentFilePolicy.request(file("https://example.test/file.pdf"),access)
        assertNotNull(same.header("Authorization"))
        for(uri in listOf("https://other.test/file.pdf","https://example.test:444/file.pdf"))
            assertNull(AttachmentFilePolicy.request(file(uri),access).header("Authorization"))
        blocked("http://example.test/file.pdf"); blocked("https://user:secret@example.test/file.pdf")
        assertFalse(OpenCodeApi.defaultClient.followRedirects)
        assertFalse(OpenCodeApi.defaultClient.followSslRedirects)
    }
    @Test fun filenamesCannotAddressParentDirectoriesOrBeEmpty() {
        assertEquals("Report.pdf",AttachmentFilePolicy.safeName("../../Report.pdf"))
        assertEquals("Report.pdf",AttachmentFilePolicy.safeName("C:\\files\\Report.pdf"))
        for(name in listOf(".",".."," ","/","\u0000\n")) assertEquals("Attachment",AttachmentFilePolicy.safeName(name))
        assertEquals("Report.pdf",AttachmentFilePolicy.safeName("Report\u0000.pdf"))
        assertEquals(160,AttachmentFilePolicy.safeName("x".repeat(200)).length)
    }
}
