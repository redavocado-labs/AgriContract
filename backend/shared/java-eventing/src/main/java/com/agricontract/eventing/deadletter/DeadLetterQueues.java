package com.agricontract.eventing.deadletter;

import java.util.List;
import java.util.Set;

/**
 * The queues of one service whose dead letters staff handle (data-governance design §8b.1). A service that declares
 * this bean gets the intake, the staff lock listener (it can be turned off, see DeadLetterAutoConfiguration) and the
 * four operations under /api/v1/admin/dlq/{service}.
 *
 * @param service        the {service} of the path, e.g. "user"
 * @param queues         every consumer queue of the service, without .dlq, staffQueue included
 * @param approvalQueues those whose replay an ADMIN approves
 * @param staffQueue     the service's queue of user.staff_account_changed: a locked proposer loses their proposals
 */
public record DeadLetterQueues(String service, List<String> queues, Set<String> approvalQueues, String staffQueue) {

    public static final String STAFF_ACCOUNT_CHANGED = "user.staff_account_changed";

    public DeadLetterQueues {
        queues = List.copyOf(queues);
        approvalQueues = Set.copyOf(approvalQueues);
        if (!queues.containsAll(approvalQueues) || !approvalQueues.contains(staffQueue)) {
            throw new IllegalArgumentException(
                    "approvalQueues must be queues of the service and include its staff queue");
        }
    }

    boolean needsApproval(String queue) {
        return approvalQueues.contains(queue);
    }
}
