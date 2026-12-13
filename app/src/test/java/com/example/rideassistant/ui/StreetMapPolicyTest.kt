package com.example.rideassistant.ui

import com.example.rideassistant.ui.components.StreetMapPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StreetMapPolicyTest {
    private val host = StreetMapPolicy.TILE_HOST

    @Test fun theAppsOwnMapPageIsAllowedOnlyAsTheMainFrame() {
        assertTrue(StreetMapPolicy.allowsOwnPage("data:text/html;charset=utf-8;base64,PGh0bWw+", true))
        assertFalse(StreetMapPolicy.allowsOwnPage("data:text/html;charset=utf-8;base64,PGh0bWw+", false))
        assertFalse(StreetMapPolicy.allowsOwnPage("data:image/png;base64,AAAA", true))
        assertFalse(StreetMapPolicy.allowsOwnPage("https://evil.example.com/", true))
        assertFalse(StreetMapPolicy.allowsOwnPage("file:///data/data/x/page.html", true))
        assertFalse(StreetMapPolicy.allowsOwnPage(null, true))
    }

    @Test fun anOrdinaryTileIsAllowed() {
        assertTrue(StreetMapPolicy.allowsRequest("https://$host/12/2345/1567.png"))
        assertTrue(StreetMapPolicy.allowsRequest("https://$host/0/0/0.png"))
    }

    @Test fun plainHttpIsRefused() {
        assertFalse(StreetMapPolicy.allowsRequest("http://$host/12/2345/1567.png"))
    }

    @Test fun anotherHostIsRefused() {
        assertFalse(StreetMapPolicy.allowsRequest("https://evil.example.com/12/2345/1567.png"))
        assertFalse(StreetMapPolicy.allowsRequest("https://a.$host/12/2345/1567.png"))
        assertFalse(StreetMapPolicy.allowsRequest("https://$host.evil.example.com/12/2345/1567.png"))
    }

    @Test fun lookAlikeAuthoritiesAreRefused() {
        assertFalse(StreetMapPolicy.allowsRequest("https://$host@evil.example.com/12/2345/1567.png"))
        assertFalse(StreetMapPolicy.allowsRequest("https://evil.example.com@$host/12/2345/1567.png"))
        assertFalse(StreetMapPolicy.allowsRequest("https://$host:8443/12/2345/1567.png"))
    }

    @Test fun nothingButATilePathIsAllowed() {
        assertFalse(StreetMapPolicy.allowsRequest("https://$host/"))
        assertFalse(StreetMapPolicy.allowsRequest("https://$host/12/2345/1567.png?x=1"))
        assertFalse(StreetMapPolicy.allowsRequest("https://$host/12/2345/1567.png#a"))
        assertFalse(StreetMapPolicy.allowsRequest("https://$host/12/2345/1567.js"))
        assertFalse(StreetMapPolicy.allowsRequest("https://$host/../etc/passwd"))
        assertFalse(StreetMapPolicy.allowsRequest("https://$host/12/2345/../1567.png"))
    }

    @Test fun otherSchemesAndGarbageAreRefused() {
        for (url in listOf("file:///data/data/x/db", "content://x/y", "javascript:alert(1)", "data:text/html,hi", "ftp://$host/1/1/1.png", "", "not a url", "https://")) {
            assertFalse(url, StreetMapPolicy.allowsRequest(url))
        }
        assertFalse(StreetMapPolicy.allowsRequest(null))
    }

    @Test fun theUserAgentNamesTheAppVersionAndTheContactUrlWhenThereIsOne() {
        val agent = StreetMapPolicy.userAgent("0.8.2", "Mozilla/5.0 WebView")
        val contact = StreetMapPolicy.CONTACT_URL
        val expected = if (contact == null) "RideAssistant/0.8.2 (Android) Mozilla/5.0 WebView"
        else "RideAssistant/0.8.2 (Android; $contact) Mozilla/5.0 WebView"
        assertEquals(expected, agent)
        // OpenStreetMap blocks placeholder identities, so one must never ship.
        assertTrue(contact == null || (contact.startsWith("https://") && !contact.contains("example.")))
    }
}
