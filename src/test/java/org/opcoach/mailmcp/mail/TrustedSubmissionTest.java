/*
 * OPCoach MCP Mail — Copyright (c) 2026 OPCoach.
 * Initial author: olivier.prouvost@opcoach.com
 * Website: https://www.opcoach.com
 * Project: https://github.com/opcoach/opcoach-mcp-mail
 * Contributors: see project history.
 */
package org.opcoach.mailmcp.mail;

import static org.junit.jupiter.api.Assertions.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.opcoach.mailmcp.config.*;
import org.opcoach.mailmcp.history.SendHistoryStore;
import com.icegreen.greenmail.util.GreenMail;
import com.icegreen.greenmail.util.ServerSetup;
import jakarta.mail.internet.InternetAddress;

class TrustedSubmissionTest {
    @TempDir Path directory;
    static Map<String,Object> request() {
        return Map.of("to", List.of("recipient@example.test"), "subject", "Approved message", "textBody", "Hello\n\nRegards\nCamille",
                "sendingIdentity", Map.of("address", "alias@example.test", "displayName", "Camille 🧭", "language", "en"),
                "idempotencyKey", "approved-message-0001");
    }
    private MailConfiguration configuration(int port) {
        return new MailConfiguration("fixture", null, new MailEndpoint("127.0.0.1", port, ConnectionSecurity.NONE),
                "account@example.test", "alias@example.test", "Profile name", "legacy-reply@example.test", List.of(), "", "",
                MailLimits.DEFAULTS, directory.resolve("profile.properties"), null, false);
    }
    @Test void sendsApprovedUtf8IdentityAndReturnsSameReceiptWithoutAnotherSmtpSubmission() throws Exception {
        var mail = new GreenMail(new ServerSetup(0, "127.0.0.1", ServerSetup.PROTOCOL_SMTP));mail.start();
        try {
            mail.setUser("account@example.test", "account@example.test", "synthetic-password");
            mail.setUser("recipient@example.test", "recipient@example.test", "synthetic-password");
            var config=configuration(mail.getSmtp().getPort());var service=new MailApplicationService(config,"synthetic-password");
            var first=(SendReceiptStore.Receipt)service.sendEmail(request());assertEquals("accepted",first.status());
            assertTrue(mail.waitForIncomingEmail(5_000,1));var received=mail.getReceivedMessages()[0];
            var from=(InternetAddress)received.getFrom()[0];assertEquals("Camille 🧭",from.getPersonal());assertEquals("alias@example.test",from.getAddress());
            assertEquals("alias@example.test",((InternetAddress)received.getReplyTo()[0]).getAddress());assertEquals("en",received.getHeader("Content-Language",null));
            assertEquals(first.messageId(),received.getMessageID());assertTrue(received.getMessageID().matches("<[0-9a-f]{64}@mail\\.brainmotor\\.invalid>"));assertTrue(received.getContent().toString().contains("Regards"));
            assertEquals("not_configured",first.sentCopyStatus());
            SendHistoryStore.forConfig(config.configPath()).purge(); // User history deletion cannot make a send replayable.
            var restarted=new MailApplicationService(config,"synthetic-password");assertEquals(first,restarted.sendEmail(request()));assertEquals(1,mail.getReceivedMessages().length);
            assertEquals(first,restarted.getSendReceipt(Map.of("idempotencyKey","approved-message-0001")));
            var changed=new HashMap<>(request());changed.put("textBody","Changed content");assertThrows(IllegalArgumentException.class,()->restarted.sendEmail(changed));
            assertEquals(1,mail.getReceivedMessages().length);
        } finally {mail.stop();}
    }
    @Test void preservesFullSupplementaryUnicodeNamesWithoutWeakeningHeaderValidation() throws Exception {
        var mail=new GreenMail(new ServerSetup(0,"127.0.0.1",ServerSetup.PROTOCOL_SMTP));mail.start();
        try {
            mail.setUser("account@example.test","account@example.test","synthetic-password");
            mail.setUser("recipient@example.test","recipient@example.test","synthetic-password");
            var service=new MailApplicationService(configuration(mail.getSmtp().getPort()),"synthetic-password");
            String name="👋 "+"🧭".repeat(160);var request=new HashMap<>(request());
            request.put("sendingIdentity",Map.of("address","alias@example.test","displayName",name,"language","en"));
            assertEquals("accepted",((SendReceiptStore.Receipt)service.sendEmail(request)).status());
            assertTrue(mail.waitForIncomingEmail(5_000,1));assertEquals(name,((InternetAddress)mail.getReceivedMessages()[0].getFrom()[0]).getPersonal());
            for(String invalid:List.of("A".repeat(201),"🧭".repeat(201),"name\r\nBcc: other@example.test",String.valueOf((char)0xD800))) {
                request.put("sendingIdentity",Map.of("address","alias@example.test","displayName",invalid,"language","en"));
                assertThrows(IllegalArgumentException.class,()->service.sendEmail(request));
            }
            assertEquals(1,mail.getReceivedMessages().length);
        } finally {mail.stop();}
    }

    @Test void rejectsSenderReplyToHeadersAndMissingKeyBeforeConnectingOrRecording() {
        var service=new MailApplicationService(configuration(1),"unused");
        for (var identity: List.of(Map.of("address","other@example.test","displayName","Camille","language","en"),
                Map.of("address","alias@example.test","displayName","Camille\r\nBcc: other@example.test","language","en"),
                Map.of("address","alias@example.test","displayName","Camille","language","en","replyTo","other@example.test"),
                Map.of("address","alias@example.test","displayName","Camille","language","en","password","forbidden"))) {
            var values=new HashMap<>(request());values.put("sendingIdentity",identity);assertThrows(IllegalArgumentException.class,()->service.sendEmail(values));
        }
        var subject=new HashMap<>(request());subject.put("subject","Subject\r\nBcc: other@example.test");assertThrows(IllegalArgumentException.class,()->service.sendEmail(subject));
        var key=new HashMap<>(request());key.remove("idempotencyKey");assertThrows(IllegalArgumentException.class,()->service.sendEmail(key));
        var unpaired=new HashMap<>(request());unpaired.remove("sendingIdentity");assertThrows(IllegalArgumentException.class,()->service.sendEmail(unpaired));
        assertThrows(IllegalArgumentException.class,()->service.getSendReceipt(Map.of("idempotencyKey","../invalid")));
        assertFalse(Files.exists(directory.resolve("profile.properties.send-receipts")));
    }
    @Test void retainsUncertaintyAndAcceptedStateAcrossNewStoreInstances() {
        var parser=new SendEmailCommandParser(MailLimits.DEFAULTS);var command=parser.parse(request());var path=directory.resolve("profile.properties");var count=new AtomicInteger();
        var first=new SendReceiptStore(path).submit(command,accepted->{count.incrementAndGet();throw new IllegalStateException("synthetic lost result");});
        assertEquals("uncertain",first.status());assertEquals(first,new SendReceiptStore(path).submit(command,accepted->{throw new AssertionError("Must not replay unknown outcome");}));assertEquals(1,count.get());
        var accepted=new SendReceiptStore(directory.resolve("second.properties")).submit(command,callback->{callback.accept("fixture-message-id");throw new IllegalStateException("copy interrupted");});
        assertEquals("accepted",accepted.status());assertEquals("unknown",accepted.sentCopyStatus());
        assertEquals("not_found",new SendReceiptStore(directory.resolve("other.properties")).get(command.idempotencyKey()).status());
    }
    @Test void onlyDefinitiveFailedSubmissionCanBeRetriedWithTheSameKey() {
        var command=new SendEmailCommandParser(MailLimits.DEFAULTS).parse(request());var store=new SendReceiptStore(directory.resolve("retry.properties"));
        var failed=store.submit(command,ignored->{throw new SmtpSendException(org.opcoach.mailmcp.history.SendAttempt.Status.FAILED,"Refused",550,null);});assertEquals("failed",failed.status());
        var accepted=store.submit(command,callback->{callback.accept("accepted-id");return new SendEmailResult("sent","accepted-id",command.allRecipients(),false,"not_configured","");});assertEquals("accepted",accepted.status());assertEquals("accepted-id",accepted.messageId());
    }
    @Test void processRestartCannotReplayAnUncertainSubmission() throws Exception {
        var config=directory.resolve("process.properties");var counter=directory.resolve("submissions");
        for(int i=0;i<2;i++){
            var log=directory.resolve("process-"+i+".log");
            var process=new ProcessBuilder(Path.of(System.getProperty("java.home"),"bin/java").toString(),"-cp",System.getProperty("java.class.path"),
                    ReceiptProcess.class.getName(),config.toString(),counter.toString()).redirectErrorStream(true).redirectOutput(log.toFile()).start();
            try{assertTrue(process.waitFor(15,TimeUnit.SECONDS));assertEquals(0,process.exitValue(),()->{try{return Files.readString(log);}catch(Exception failed){return failed.toString();}});}
            finally{if(process.isAlive())process.destroyForcibly().waitFor();}
        }
        assertEquals("submitted\n",Files.readString(counter));
    }
    @Test void concurrentProcessesClaimTheSameMessageOnlyOnce() throws Exception {
        var config=directory.resolve("concurrent.properties");var counter=directory.resolve("concurrent-submissions");
        var processes=new ArrayList<Process>();
        try {
            for(int i=0;i<2;i++) processes.add(new ProcessBuilder(Path.of(System.getProperty("java.home"),"bin/java").toString(),"-cp",System.getProperty("java.class.path"),
                    ReceiptProcess.class.getName(),config.toString(),counter.toString()).redirectErrorStream(true).redirectOutput(directory.resolve("concurrent-"+i+".log").toFile()).start());
            for(var process:processes){assertTrue(process.waitFor(15,TimeUnit.SECONDS));assertEquals(0,process.exitValue());}
            assertEquals("submitted\n",Files.readString(counter));
        } finally {for(var process:processes)if(process.isAlive())process.destroyForcibly().waitFor();}
    }
    public static class ReceiptProcess {
        public static void main(String[] args) {
            var command=new SendEmailCommandParser(MailLimits.DEFAULTS).parse(request());
            var result=new SendReceiptStore(Path.of(args[0])).submit(command,ignored->{
                try{Files.writeString(Path.of(args[1]),"submitted\n",StandardOpenOption.CREATE,StandardOpenOption.APPEND);}catch(Exception failed){throw new AssertionError(failed);}
                throw new IllegalStateException("Simulated process interruption after submission");
            });
            if(!result.status().equals("uncertain"))throw new AssertionError(result.status());
        }
    }
}
