package com.pfaPrjt.services.request.service;

import static com.pfaPrjt.services.request.entity.RequestStatus.APPROVED;
import static com.pfaPrjt.services.request.entity.RequestStatus.CANCELLED;
import static com.pfaPrjt.services.request.entity.RequestStatus.CLOSED;
import static com.pfaPrjt.services.request.entity.RequestStatus.NEED_MORE_INFORMATION;
import static com.pfaPrjt.services.request.entity.RequestStatus.REJECTED;
import static com.pfaPrjt.services.request.entity.RequestStatus.SUBMITTED;
import static com.pfaPrjt.services.request.entity.RequestStatus.UNDER_REVIEW;

import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

import com.pfaPrjt.services.request.entity.AdminRequest;
import com.pfaPrjt.services.request.entity.RequestStatus;

/**
 * The request lifecycle (README §4.4, §7.3 step 4). Who may make each move:
 *
 * <pre>
 *                staff                    staff                 staff
 *   SUBMITTED ─────────▶ UNDER_REVIEW ─────────▶ APPROVED ─────────▶ CLOSED
 *      │  staff: REJECTED   │  ▲    │ staff: REJECTED
 *      │                    │  │ requester replies (or staff resumes)
 *      │             staff  ▼  │
 *      │          NEED_MORE_INFORMATION
 *      └── requester: CANCELLED (from SUBMITTED, UNDER_REVIEW, NEED_MORE_INFORMATION)
 * </pre>
 * REJECTED, CLOSED and CANCELLED are final. Rejecting and asking for more information need a
 * reason, which the requester sees.
 */
public final class StatusWorkflow {

    private static final Map<RequestStatus, Set<RequestStatus>> STAFF = Map.of(
            SUBMITTED, EnumSet.of(UNDER_REVIEW, REJECTED),
            UNDER_REVIEW, EnumSet.of(NEED_MORE_INFORMATION, APPROVED, REJECTED),
            NEED_MORE_INFORMATION, EnumSet.of(UNDER_REVIEW, REJECTED),
            APPROVED, EnumSet.of(CLOSED));

    private static final Map<RequestStatus, Set<RequestStatus>> REQUESTER = Map.of(
            SUBMITTED, EnumSet.of(CANCELLED),
            UNDER_REVIEW, EnumSet.of(CANCELLED),
            NEED_MORE_INFORMATION, EnumSet.of(UNDER_REVIEW, CANCELLED));

    private static final Set<RequestStatus> NEED_REASON = EnumSet.of(REJECTED, NEED_MORE_INFORMATION);

    private StatusWorkflow() {
    }

    /** Statuses the caller may move the request to now (empty if none). */
    public static Set<RequestStatus> allowed(AdminRequest request, RequestAccess access) {
        Set<RequestStatus> result = EnumSet.noneOf(RequestStatus.class);
        if (access.canProcess(request)) {
            result.addAll(STAFF.getOrDefault(request.getStatus(), Set.of()));
        }
        if (access.isRequester(request)) {
            result.addAll(REQUESTER.getOrDefault(request.getStatus(), Set.of()));
        }
        return result;
    }

    public static boolean needsReason(RequestStatus target) {
        return NEED_REASON.contains(target);
    }

    /** A move the requester alone could make (used to tell who acted in notifications). */
    public static boolean isRequesterMove(RequestStatus from, RequestStatus to) {
        return REQUESTER.getOrDefault(from, Set.of()).contains(to);
    }
}
