package ai.opcoach.mailmcp;

import ai.opcoach.mailmcp.config.ConfigurationPaths;
import com.icegreen.greenmail.util.GreenMail;
import com.icegreen.greenmail.util.ServerSetup;
import io.modelcontextprotocol.client.McpClient;
import io.modelcontextprotocol.client.transport.ServerParameters;
import io.modelcontextprotocol.client.transport.StdioClientTransport;
import io.modelcontextprotocol.json.McpJsonDefaults;
import io.modelcontextprotocol.spec.McpSchema;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.jar.JarFile;

import static org.junit.jupiter.api.Assertions.*;

/** Runs after shading: test the artifact we publish, not Maven's application classpath. */
class ReleaseJarIT {
    @TempDir Path temp;

    @Test
    @Timeout(30)
    void executableJarInitializesAndReadsASyntheticMailboxOverStdio() throws Exception {
        Path jar = Path.of(System.getProperty("release.jar")).toAbsolutePath();
        try (JarFile archive = new JarFile(jar.toFile())) {
            assertEquals("ai.opcoach.mailmcp.MailMcpApplication", archive.getManifest().getMainAttributes().getValue("Main-Class"));
            assertNotNull(archive.getEntry("ai/opcoach/mailmcp/MailMcpApplication.class"));
            assertNull(archive.getEntry("org/opcoach/mailmcp/MailMcpApplication.class"));
        }
        assertEquals(".opcoach-mcp-mail", ConfigurationPaths.HOME_DIR);
        GreenMail greenMail = new GreenMail(new ServerSetup(0, "127.0.0.1", ServerSetup.PROTOCOL_IMAP));
        greenMail.start();
        try {
            var user = greenMail.setUser("release@example.com", "release@example.com", "synthetic-password");
            var message = new MimeMessage(Session.getInstance(new Properties()));
            message.setFrom("sender@example.com");
            message.setRecipients(jakarta.mail.Message.RecipientType.TO, "release@example.com");
            message.setSubject("Vérification de la livraison", "UTF-8");
            message.setContent("<style>" + "/* layout */".repeat(2000)
                    + "</style><table><tr><td>Référence</td><td>RELEASE-1.1.0</td></tr>"
                    + "<tr><td>Montant</td><td>123,45 &euro;</td></tr></table>", "text/html; charset=UTF-8");
            message.saveChanges();
            user.deliver(message);
            Path config = temp.resolve("config.properties");
            Files.writeString(config, """
                    profile=release
                    imap.host=127.0.0.1
                    imap.port=%d
                    imap.security=none
                    smtp.host=127.0.0.1
                    smtp.port=2525
                    smtp.security=none
                    username=release@example.com
                    from.address=release@example.com
                    from.name=Release Test
                    incoming.mailboxes=INBOX
                    sent.mailbox=Sent
                    trash.mailbox=Trash
                    """.formatted(greenMail.getImap().getPort()));
            String java = Path.of(System.getProperty("java.home"), "bin", "java").toString();
            var parameters = ServerParameters.builder(java)
                    .args("-Duser.home=" + temp, "-Dmail.mcp.config=" + config, "-jar", jar.toString(), "--stdio", "--profile", "release")
                    .env(Map.of("MAIL_MCP_PASSWORD", "synthetic-password", "MAIL_MCP_PASSWORD_RELEASE", "synthetic-password"))
                    .build();
            var mapper = McpJsonDefaults.getMapper();
            var transport = new StdioClientTransport(parameters, mapper);
            try (var client = McpClient.sync(transport).initializationTimeout(Duration.ofSeconds(10))
                    .requestTimeout(Duration.ofSeconds(10)).build()) {
                var initialization = client.initialize();
                assertEquals(System.getProperty("release.version"), initialization.serverInfo().version());
                assertTrue(client.listTools().tools().stream().anyMatch(tool -> tool.name().equals("getMessage")));
                var search = client.callTool(new McpSchema.CallToolRequest("searchMessages", Map.of("limit", 1)));
                assertFalse(search.isError());
                var summaries = (List<?>) data(search).get("messages");
                String uid = (String) ((Map<?, ?>) summaries.getFirst()).get("uid");
                var body = client.callTool(new McpSchema.CallToolRequest("getMessage", Map.of("uid", uid, "bodyFormat", "both", "maxHtmlBytes", 100_000)));
                assertFalse(body.isError());
                assertTrue(((String) data(body).get("textBody")).contains("Référence | RELEASE-1.1.0"));
                assertTrue(((String) data(body).get("textBody")).contains("Montant | 123,45 €"));
                assertTrue(((String) data(body).get("htmlBody")).length() > 20_000);
                assertEquals("html_conversion", ((Map<?, ?>) data(body).get("bodyMetadata")).get("textSource"));
            }
        } finally {
            greenMail.stop();
        }
    }

    private static Map<?, ?> data(McpSchema.CallToolResult result) {
        return (Map<?, ?>) ((Map<?, ?>) result.structuredContent()).get("data");
    }
}
