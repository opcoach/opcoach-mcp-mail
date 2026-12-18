package ai.opcoach.mailmcp.config;

import org.junit.jupiter.api.Test;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class ServerBulkActionsTest {
    private final ServerRegistration stopped = registration("stopped");
    private final ServerRegistration running = registration("running");

    @Test
    void startsOnlyStoppedAndStopsOnlyRunningServers() {
        for (boolean start : List.of(true, false)) {
            List<ServerRegistration> changed = new ArrayList<>();
            var result = ServerBulkActions.run(List.of(stopped, running), start,
                    running::equals, changed::add);
            assertEquals(List.of(start ? stopped : running), changed);
            assertEquals(1, result.changed());
            assertTrue(result.errors().isEmpty());
        }
    }

    @Test
    void continuesAfterFailuresAndReportsTheirProfile() {
        List<ServerRegistration> changed = new ArrayList<>();
        var result = ServerBulkActions.run(List.of(stopped, running), true, registration -> false,
                registration -> {
                    if (registration.equals(stopped)) throw new ConfigurationException("Port unavailable");
                    changed.add(registration);
                });
        assertEquals(List.of(running), changed);
        assertEquals(1, result.changed());
        assertEquals(List.of("stopped: Port unavailable"), result.errors());
    }

    @Test
    void handlesEmptyRegistryAndStatusFailures() {
        assertEquals(new ServerBulkActions.Result(0, List.of()),
                ServerBulkActions.run(List.of(), true, registration -> false, registration -> fail()));
        var result = ServerBulkActions.run(List.of(stopped), false,
                registration -> { throw new ConfigurationException("Status unavailable"); }, registration -> fail());
        assertEquals(0, result.changed());
        assertEquals(List.of("stopped: Status unavailable"), result.errors());
    }

    private static ServerRegistration registration(String profile) {
        return new ServerRegistration(profile, Path.of(profile + ".properties"),
                Path.of(profile), "127.0.0.1", 8095, "");
    }
}
