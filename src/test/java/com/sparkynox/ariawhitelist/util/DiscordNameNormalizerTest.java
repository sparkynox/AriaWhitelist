package com.sparkynox.ariawhitelist.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class DiscordNameNormalizerTest {

    @Test
    void normalAsciiNameRemainsUnchanged() {
        assertEquals("SparkyNox", DiscordNameNormalizer.normalize("SparkyNox", "sparkynox", false));
    }

    @Test
    void mathematicalBoldAndScriptFontsConvertToNormal() {
        assertEquals("SparkyNox", DiscordNameNormalizer.normalize("𝐒𝐩𝐚𝐫𝐤𝐲𝐍𝐨𝐱", "sparkynox", false));
        assertEquals("Aria", DiscordNameNormalizer.normalize("𝒜𝓇𝒾𝒶", "aria_user", false));
        assertEquals("Player123", DiscordNameNormalizer.normalize("Ｐｌａｙｅｒ１２３", "player123", false));
    }

    @Test
    void smallCapsConvertToNormal() {
        assertEquals("sparky", DiscordNameNormalizer.normalize("ꜱᴘᴀʀᴋʏ", "sparkynox", false));
    }

    @Test
    void emojisOnlyFallBackToDiscordUsername() {
        assertEquals("sparkynox", DiscordNameNormalizer.normalize("✨🔥💀", "sparkynox", false));
    }

    @Test
    void zalgoCombiningMarksAreRemoved() {
        assertEquals("Hello", DiscordNameNormalizer.normalize("H̸e̶l̴l̵o̷", "hello_user", false));
    }

    @Test
    void useUsernameOnlyReturnsUsername() {
        assertEquals("sparkynox", DiscordNameNormalizer.normalize("Fancy Name", "sparkynox", true));
    }

    @Test
    void nullOrBlankDisplayNameFallsBackToUsername() {
        assertEquals("sparkynox", DiscordNameNormalizer.normalize("   ", "sparkynox", false));
        assertEquals("sparkynox", DiscordNameNormalizer.normalize(null, "sparkynox", false));
    }
}
