// SPDX-License-Identifier: MPL-2.0
package com.pauldavis.crest

import com.pauldavis.crest.model.*
import java.io.File
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SitePermissionsTest {
    @get:Rule val temp = TemporaryFolder()
    private val site = "https://example.com"
    private val page = "$site/docs"
    private val camera = setOf(Capability.Camera)
    private val both = camera + Capability.Microphone
    private val empty = Space()
    private val allowed = SitePermissions.set(empty, site, camera, SiteDecision.Allow)

    @Test fun onlyTheSameSecureOriginIsEligible() {
        assertEquals(site, SitePermissions.origin("https://EXAMPLE.COM:443/path"))
        assertEquals(site, SitePermissions.origin("$site/path?q=a|b%"))
        assertEquals(SiteDecision.Allow, SitePermissions.decide(allowed, page, "$site:443/", camera))
        for (other in listOf("http://example.com", "$site:8443", "https://sub.example.com", "https://example.org",
                 "https://example.com.evil.invalid", "data:text/plain,demo", "about:blank", "https://actor@example.com")) {
            assertEquals(SiteDecision.Block, SitePermissions.decide(allowed, page, other, camera))
        }
        assertEquals(SiteDecision.Block, SitePermissions.decide(empty, page, site, emptySet()))
    }

    @Test fun combinedRequestRequiresBothDecisionsAndBlockTakesPrecedence() {
        assertEquals(SiteDecision.Ask, SitePermissions.decide(allowed, page, site, both))
        val blocked = SitePermissions.set(allowed, site, setOf(Capability.Microphone), SiteDecision.Block)
        assertEquals(SiteDecision.Block, SitePermissions.decide(blocked, page, site, both))
        assertEquals(SiteDecision.Allow, SitePermissions.decide(blocked, page, site, camera))
        assertEquals(empty, SitePermissions.set(blocked, site, both, SiteDecision.Ask))
        assertEquals(SiteDecision.Ask, SitePermissions.decide(Space(), page, site, camera))
    }

    @Test fun privateBrowsingAndSubSpacesCannotStoreIndependentGrants() {
        val isolated = Session.privateSession(Preferences()).active
        val sub = Space(parentId = empty.id)
        for (space in listOf(isolated, sub)) assertEquals(space, SitePermissions.set(space, site, both, SiteDecision.Allow))
        assertEquals(SiteDecision.Block, SitePermissions.decide(isolated, page, site, camera))
    }

    @Test fun rememberedChoicesStayInLocalSessionOnly() {
        val store = SessionStore(File(temp.root, "session.json"))
        val session = Session(spaces = listOf(allowed))
        store.write(session)
        assertEquals(allowed, store.read().active)
        val text = WorkspaceDocument.snapshot(session).json()
        assertFalse(text.contains(site))
        assertFalse(text.contains("permissions"))
        assertTrue(WorkspaceDocument.read(text).asSession().active.permissions.isEmpty())
    }
}
