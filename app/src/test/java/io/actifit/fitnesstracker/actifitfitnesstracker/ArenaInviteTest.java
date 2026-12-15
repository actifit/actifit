package io.actifit.fitnesstracker.actifitfitnesstracker;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class ArenaInviteTest {

    @Test
    public void buildsTheWebsiteLinkFormatWithAndroidSource() {
        assertEquals("https://actifit.io/arena/hold-strong?referrer=alice"
                        + "&utm_source=android&utm_medium=social&utm_campaign=arena_invite&utm_content=hold-strong",
                ArenaInvite.url("hold-strong", "alice"));
    }

    @Test
    public void encodesTheRoundSeparatorLikeEncodeUriComponent() {
        assertEquals("https://actifit.io/arena/def_daily_focus%402026-12-12?referrer=bob.fit"
                        + "&utm_source=android&utm_medium=social&utm_campaign=arena_invite"
                        + "&utm_content=def_daily_focus%402026-12-12",
                ArenaInvite.url("def_daily_focus@2026-12-12", "bob.fit"));
    }

    @Test
    public void normalisesTheSharerName() {
        assertTrue(ArenaInvite.url("hold-strong", "  Alice ").contains("?referrer=alice&"));
    }

    @Test
    public void noLinkForAnInvalidSharer() {
        assertEquals("", ArenaInvite.url("hold-strong", ""));
        assertEquals("", ArenaInvite.url("hold-strong", null));
        assertEquals("", ArenaInvite.url("hold-strong", "ab"));                 // too short
        assertEquals("", ArenaInvite.url("hold-strong", "a-very-long-name-xx")); // > 16
        assertEquals("", ArenaInvite.url("hold-strong", "bad--name"));
        assertEquals("", ArenaInvite.url("hold-strong", "1alice"));
        assertEquals("", ArenaInvite.url("hold-strong", "al.ice"));              // part < 3
        assertEquals("", ArenaInvite.url("hold-strong", "alice&x=1"));
    }

    @Test
    public void noLinkForAnInvalidChallengeId() {
        assertEquals("", ArenaInvite.url("", "alice"));
        assertEquals("", ArenaInvite.url(null, "alice"));
        assertEquals("", ArenaInvite.url("-starts-with-dash", "alice"));
        assertEquals("", ArenaInvite.url("has space", "alice"));
        assertEquals("", ArenaInvite.url("x@2026-1-1", "alice"));
        assertEquals("", ArenaInvite.url("../etc", "alice"));
    }

    @Test
    public void inviteIdFollowsTheWebsite() {
        // a round of a series: its parent
        assertEquals("def_x", ArenaInvite.inviteId("def_x", "daily", "def_x@2026-12-12"));
        // first round of a recurring challenge, no parent yet: its own id before "@"
        assertEquals("hold-strong", ArenaInvite.inviteId("", "weekly", "hold-strong@2026-01-04"));
        assertEquals("hold-strong", ArenaInvite.inviteId(null, "weekly", "hold-strong"));
        // a parent id that carries a round is cut to the series
        assertEquals("def_x", ArenaInvite.inviteId("def_x@2026-12-01", "", "def_x@2026-12-12"));
        // a one-off keeps its whole id, "@" included
        assertEquals("foo@2026-01-04", ArenaInvite.inviteId("", "", "foo@2026-01-04"));
        assertEquals("plain", ArenaInvite.inviteId(null, null, "plain"));
        assertEquals("", ArenaInvite.inviteId(null, null, null));
    }

    @Test
    public void hiveNameRules() {
        assertTrue(ArenaInvite.isHiveName("actifit"));
        assertTrue(ArenaInvite.isHiveName("mcfarhat"));
        assertTrue(ArenaInvite.isHiveName("abc.def-1"));
        assertFalse(ArenaInvite.isHiveName("abc-"));
        assertFalse(ArenaInvite.isHiveName("abc."));
    }
}
