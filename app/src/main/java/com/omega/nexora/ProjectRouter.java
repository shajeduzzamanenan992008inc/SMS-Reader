package com.omega.nexora;

import java.util.ArrayList;
import java.util.List;

/**
 * Deterministic single-owner SMS router.
 * An SMS receives an authoritative owner ONLY when exactly one active project matches.
 * 0 matches -> UNASSIGNED. >1 matches -> AMBIGUOUS. Both fail closed and never upload.
 */
public final class ProjectRouter {
    private ProjectRouter() {}

    public static final class RoutingDecision {
        public final Sms.OwnershipState state;
        public final String ownerProjectId;
        public final int matchingCount;

        public RoutingDecision(Sms.OwnershipState state, String ownerProjectId, int matchingCount) {
            this.state = state;
            this.ownerProjectId = ownerProjectId != null ? ownerProjectId : "";
            this.matchingCount = matchingCount;
        }
    }

    public static RoutingDecision route(String provider, int smsSlot, List<Project> projects) {
        if (provider == null || provider.trim().isEmpty() || projects == null || projects.isEmpty()) {
            return new RoutingDecision(Sms.OwnershipState.UNASSIGNED, "", 0);
        }
        List<Project> matches = new ArrayList<>();
        for (Project p : projects) {
            if (p != null && p.accepts(provider, smsSlot)) {
                matches.add(p);
            }
        }
        if (matches.isEmpty()) {
            return new RoutingDecision(Sms.OwnershipState.UNASSIGNED, "", 0);
        }
        if (matches.size() == 1) {
            String pid = matches.get(0).id;
            if (pid == null || pid.trim().isEmpty()) {
                return new RoutingDecision(Sms.OwnershipState.UNASSIGNED, "", 0);
            }
            return new RoutingDecision(Sms.OwnershipState.ASSIGNED, pid, 1);
        }
        return new RoutingDecision(Sms.OwnershipState.AMBIGUOUS, "", matches.size());
    }
}
