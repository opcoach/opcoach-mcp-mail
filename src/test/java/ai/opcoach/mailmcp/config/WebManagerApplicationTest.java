package ai.opcoach.mailmcp.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class WebManagerApplicationTest {

    @TempDir
    Path tempDir;

    @Test
    void displaysEscapedImapUsernameRatherThanSenderAddress() {
        ServerRegistration registration = registration("training");
        writeConfiguration(registration, "ops&alerts@example.test");

        assertEquals("<td class=\"email-column\">ops&amp;alerts@example.test</td>",
                WebManagerApplication.ServerRow.load(registration).emailCell());
    }

    @Test
    void displaysUnavailableForMissingOrMalformedConfig() throws Exception {
        ServerRegistration registration = registration("training");
        String unavailable = "<td class=\"email-column\">Unavailable</td>";
        assertEquals(unavailable, WebManagerApplication.ServerRow.load(registration).emailCell());

        Files.writeString(registration.configFile(), "username=\\u00xx\n");
        assertEquals(unavailable, WebManagerApplication.ServerRow.load(registration).emailCell());
    }

    @Test
    void sortsEmailInBothDirectionsIgnoringCaseAndKeepingUnavailableLast() {
        ServerRegistration zulu = registration("a-profile");
        ServerRegistration alpha = registration("b-profile");
        ServerRegistration sameEmail = registration("c-profile");
        ServerRegistration unavailable = registration("missing");
        writeConfiguration(zulu, "Zulu@example.test");
        writeConfiguration(alpha, "alpha@example.test");
        writeConfiguration(sameEmail, "ALPHA@example.test");
        List<ServerRegistration> registrations = List.of(unavailable, sameEmail, zulu, alpha);

        assertEquals(List.of(alpha, sameEmail, zulu, unavailable), emailOrder(registrations, "asc"));
        assertEquals(List.of(zulu, alpha, sameEmail, unavailable), emailOrder(registrations, "desc"));
    }

    private static List<ServerRegistration> emailOrder(List<ServerRegistration> registrations, String direction) {
        return WebManagerApplication.sortedServerRows(registrations, "email", direction).stream()
                .map(WebManagerApplication.ServerRow::registration)
                .toList();
    }

    @Test
    void sortsProfilesByReadableNameInBothDirectionsWithoutChangingLabels() {
        ServerRegistration alpha = registration("z-profile", "🧠 alpha");
        ServerRegistration bravo = registration("b-profile", "Bravo");
        ServerRegistration zulu = registration("a-profile", "😀 Zulu");
        List<ServerRegistration> rows = List.of(zulu, bravo, alpha);

        assertEquals(List.of(alpha, bravo, zulu), profileOrder(rows, "asc"));
        assertEquals(List.of(zulu, bravo, alpha), profileOrder(rows, "desc"));
        assertEquals("🧠 alpha", alpha.label());
        assertEquals("😀 Zulu", zulu.label());
    }

    @Test
    void ignoresCompleteLeadingEmojiClustersAndUnicodeWhitespace() {
        for (String prefix : List.of("😀", "✉️", "👩🏽‍💻", "🇫🇷", "🏳️‍🌈", "1️⃣", "#️⃣", "*️⃣", "👨‍👩‍👧‍👦", "🧠\u00A0📩\u2009")) {
            ServerRegistration alpha = registration("z-profile", "\u00A0" + prefix + "\u00A0alpha");
            ServerRegistration bravo = registration("a-profile", "Bravo");
            assertEquals(List.of(alpha, bravo), profileOrder(List.of(bravo, alpha), "asc"), prefix);
            assertEquals(List.of(bravo, alpha), profileOrder(List.of(alpha, bravo), "desc"), prefix);
        }
    }

    @Test
    void preservesOrdinaryLeadingNumbersAndPunctuationAndEmbeddedEmoji() {
        ServerRegistration numbered = registration("numbered", "1 Projects");
        ServerRegistration punctuation = registration("punctuation", "# Projects");
        ServerRegistration embedded = registration("embedded", "Al🧠pha");
        ServerRegistration alpha = registration("alpha", "Alpha");
        assertEquals(List.of(punctuation, numbered, alpha, embedded),
                profileOrder(List.of(embedded, alpha, numbered, punctuation), "asc"));
    }

    @Test
    void keepsAccentedLettersAndBreaksEqualNamesByProfileId() {
        ServerRegistration ecole = registration("ecole", "👩🏽‍💻 École");
        ServerRegistration ecurie = registration("ecurie", "Écurie");
        assertEquals(List.of(ecole, ecurie), profileOrder(List.of(ecurie, ecole), "asc"));
        ServerRegistration first = registration("a-profile", "🧠 Alpha");
        ServerRegistration second = registration("z-profile", "📩 aLPHa");
        assertEquals(List.of(first, second), profileOrder(List.of(second, first), "asc"));
        assertEquals(List.of(second, first), profileOrder(List.of(first, second), "desc"));
    }

    @Test
    void fallsBackToProfileIdWhenNoReadableNameRemains() {
        ServerRegistration emojiOnly = registration("alpha", "🏳️‍🌈 🧠");
        ServerRegistration unnamed = registration("bravo", "");
        ServerRegistration zulu = registration("zulu", "Zulu");
        assertEquals(List.of(emojiOnly, unnamed, zulu), profileOrder(List.of(zulu, unnamed, emojiOnly), "asc"));
    }

    @Test
    void leavesEmailTieBreaksAndUrlOrderingUnchanged() {
        ServerRegistration alpha = registration("z-profile", "🧠 Alpha");
        ServerRegistration zulu = registration("a-profile", "😀 Zulu");
        writeConfiguration(alpha, "same@example.test");
        writeConfiguration(zulu, "same@example.test");
        List<ServerRegistration> rows = List.of(alpha, zulu);
        assertEquals(List.of(zulu, alpha), emailOrder(rows, "asc"));
        assertEquals(List.of(zulu, alpha), emailOrder(rows, "desc"));
        var otherPort = new ServerRegistration("url", tempDir.resolve("url.properties"), tempDir.resolve("url-run"),
                "127.0.0.1", 8096, "Aardvark");
        assertEquals(List.of(alpha, otherPort), WebManagerApplication.sortedServerRows(List.of(otherPort, alpha), "url", "asc")
                .stream().map(WebManagerApplication.ServerRow::registration).toList());
    }

    private static List<ServerRegistration> profileOrder(List<ServerRegistration> registrations, String direction) {
        return WebManagerApplication.sortedServerRows(registrations, "profile", direction).stream()
                .map(WebManagerApplication.ServerRow::registration).toList();
    }

    private static void writeConfiguration(ServerRegistration registration, String username) {
        new ConfigurationWriter(registration.configFile()).write(new ConfigurationDraft(
                registration.profile(), "imap.example.test", 993, ConnectionSecurity.SSL_TLS,
                "smtp.example.test", 465, ConnectionSecurity.SSL_TLS,
                username, "sender@example.test", "", "",
                "INBOX", "Sent", "Trash"
        ));
    }

    private ServerRegistration registration(String profile) {
        return registration(profile, "");
    }

    private ServerRegistration registration(String profile, String displayName) {
        ServerRegistry registry = new ServerRegistry(tempDir);
        return new ServerRegistration(profile, tempDir.resolve(profile + ".properties"),
                registry.runDir(profile), "127.0.0.1", 8095, displayName);
    }
}
