package ai.opcoach.mailmcp.config;

import ai.opcoach.mailmcp.security.SafeErrorMessage;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Predicate;

final class ServerBulkActions {
    private ServerBulkActions() { }

    record Result(int changed, List<String> errors) { }

    static Result run(List<ServerRegistration> registrations, boolean start,
                      Predicate<ServerRegistration> running, Consumer<ServerRegistration> action) {
        int changed = 0;
        List<String> errors = new ArrayList<>();
        for (ServerRegistration registration : registrations) {
            try {
                if (running.test(registration) != start) {
                    action.accept(registration);
                    changed++;
                }
            } catch (RuntimeException exception) {
                errors.add(registration.profile() + ": " + SafeErrorMessage.clean(exception.getMessage()));
            }
        }
        return new Result(changed, List.copyOf(errors));
    }
}
