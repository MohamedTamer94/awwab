package app.awwab.protection

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** A phone in memory. [failOn] makes one named step throw, once. */
private class FakeDpm(override val sdk: Int = 36, var owner: Boolean = true) : DpmGateway {
    var admin = true
    val restrictions = mutableSetOf<String>()
    var blockedUninstall = false
    var alwaysOn = false
    var privateDnsHostname = false
    var failOn: String? = null

    private fun maybeFail(step: String) {
        if (failOn == step) { failOn = null; throw SecurityException(step) }
    }
    override fun isDeviceOwner() = owner
    override fun isAdminActive() = admin
    override fun hasRestriction(key: String) = key in restrictions
    override fun addRestriction(key: String) { maybeFail(key); restrictions += key }
    override fun clearRestriction(key: String) { maybeFail(key); restrictions -= key }
    override fun isUninstallBlocked() = blockedUninstall
    override fun setUninstallBlocked(blocked: Boolean) { maybeFail("uninstall"); blockedUninstall = blocked }
    override fun alwaysOnVpnIsMine() = alwaysOn
    override fun setAlwaysOnVpn(on: Boolean) { maybeFail("always_on_vpn"); alwaysOn = on }
    override fun privateDnsIsHostname() = privateDnsHostname
    override fun setPrivateDnsOpportunistic() { privateDnsHostname = false }
    override fun clearDeviceOwner() { maybeFail("owner"); owner = false }
    override fun removeAdmin() { maybeFail("admin"); admin = false }
}

class FortressTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test
    fun restrictionsFollowTheAndroidVersion() {
        assertEquals(
            listOf("no_safe_boot", "no_factory_reset", "no_config_vpn", "no_add_user", "no_add_managed_profile"),
            FortressPolicy.restrictionsFor(26),
        )
        assertTrue("no_add_private_profile" in FortressPolicy.restrictionsFor(35))
        assertFalse("no_add_clone_profile" in FortressPolicy.restrictionsFor(33))
    }

    @Test
    fun adminClassNameIsPinned() {
        assertEquals(FortressPolicy.ADMIN_CLASS, AwwabAdminReceiver::class.java.name)
    }

    @Test
    fun applyPutsEverythingInPlaceAndIsRepeatable() {
        val g = FakeDpm().apply { privateDnsHostname = true }
        assertEquals(emptyList<String>(), Fortress.apply(g, exiting = false))
        assertEquals(emptyList<String>(), Fortress.missing(g))
        assertEquals(emptyList<String>(), Fortress.apply(g, exiting = false))
        assertFalse(g.privateDnsHostname)
    }

    @Test
    fun applyDoesNothingWhenNotOwnerOrWhileLeaving() {
        val notOwner = FakeDpm(owner = false)
        Fortress.apply(notOwner, exiting = false)
        assertTrue(notOwner.restrictions.isEmpty())
        val leaving = FakeDpm()
        Fortress.apply(leaving, exiting = true)
        assertTrue(leaving.restrictions.isEmpty())
    }

    @Test
    fun exitLiftsEverythingAndGivesUpOwnershipLast() {
        val g = FakeDpm().also { Fortress.apply(it, false) }
        val marker = tmp.root.resolve("m")
        assertEquals(FortressExit.Result.Done, FortressExit.run(g, marker, keepAdmin = false))
        assertTrue(g.restrictions.isEmpty())
        assertFalse(g.blockedUninstall || g.alwaysOn || g.owner || g.admin)
        assertFalse(marker.exists())
    }

    @Test
    fun leavingFortressOnlyDoesNotRemoveTheAdminItself() {
        val g = FakeDpm().also { Fortress.apply(it, false) }
        FortressExit.run(g, tmp.root.resolve("m"), keepAdmin = true)
        assertFalse(g.owner)
        assertTrue(g.admin)
    }

    @Test
    fun aFinishedExitIsNotMistakenForFortressVanishing() {
        val seen = tmp.root.resolve(Fortress.SEEN).apply { writeText("1") }
        FortressExit.run(FakeDpm(), tmp.root.resolve("m"), keepAdmin = false)
        assertFalse(seen.exists())
    }

    @Test
    fun aFailureAtAnyStepLeavesOwnershipAndResumesWithoutHarm() {
        val steps = listOf("always_on_vpn") + FortressPolicy.restrictionsFor(36) + listOf("uninstall", "owner")
        for (s in steps) {
            val g = FakeDpm().also { Fortress.apply(it, false) }
            val marker = tmp.root.resolve("m-$s")
            g.failOn = s
            assertEquals(s, FortressExit.Result.Failed(s), FortressExit.run(g, marker, keepAdmin = false))
            // Ownership is given up last, so the phone is never left with restrictions and no owner.
            assertTrue(s, g.owner)
            assertTrue(s, marker.exists())
            // While leaving, re-applying must not undo the progress.
            Fortress.apply(g, exiting = marker.exists())
            assertEquals(s, FortressExit.Result.Done, FortressExit.run(g, marker, keepAdmin = false))
            assertFalse(s, g.owner || g.alwaysOn || g.blockedUninstall)
            assertTrue(s, g.restrictions.isEmpty())
        }
    }

    @Test
    fun runningExitWhenAlreadyOutIsHarmless() {
        val g = FakeDpm(owner = false)
        assertEquals(FortressExit.Result.Done, FortressExit.run(g, tmp.root.resolve("m"), keepAdmin = true))
    }
}
