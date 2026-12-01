package com.wayrapass.agent.tools;

import com.wayrapass.agent.dto.EnrollmentSummary;
import com.wayrapass.agent.dto.RouteSummary;
import com.wayrapass.agent.dto.StopSummary;
import com.wayrapass.dto.request.OperationalRequests;
import com.wayrapass.service.EnrollmentLifecycleService;
import com.wayrapass.service.StudentAccessService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.List;

/**
 * Controlled student-enrollment operations for WayrIA. The write path deliberately
 * delegates to StudentAccessService.enroll(), the same transaction used by "Mi inscripción".
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class WayriaEnrollmentTools {
    private final StudentAccessService studentAccess;
    private final EnrollmentLifecycleService lifecycle;

    // currentForUse() locks the enrollment to normalize its lifecycle safely; PostgreSQL
    // rejects SELECT FOR UPDATE inside a read-only transaction.
    @Transactional
    public EnrollmentSummary currentEnrollment() {
        var student = studentAccess.requireCurrentStudent();
        return lifecycle.currentForUse(student.getId()).map(this::summary).orElse(null);
    }

    /** Uses the same institution-scoped search used by the normal student route search. */
    @Transactional(readOnly = true)
    public List<RouteSummary> eligibleRoutes() {
        return studentAccess.searchRoutes(null, null, null).stream()
                .collect(java.util.stream.Collectors.toMap(
                        option -> option.routeId(),
                        option -> new RouteSummary(option.routeId(), option.routeCode(), option.routeName(),
                                option.origin(), option.destination(), option.institutionName(), option.campusName()),
                        (first, ignored) -> first, LinkedHashMap::new))
                .values().stream().toList();
    }

    /** Returns only active stops eligible on the selected route, as determined by the existing search rules. */
    @Transactional(readOnly = true)
    public List<StopSummary> eligibleStops(Long routeId) {
        return studentAccess.searchRoutes(null, routeId, null, null, null, null).stream()
                .collect(java.util.stream.Collectors.toMap(
                        option -> option.stopId(),
                        option -> new StopSummary(option.stopId(), option.stopName(), option.stopAddress(), option.stopOrder()),
                        (first, ignored) -> first, LinkedHashMap::new))
                .values().stream().toList();
    }

    /** Revalidates route and stop eligibility through the established transactional manual flow. */
    @Transactional
    public EnrollmentSummary confirmEnrollmentChange(Long routeId, Long stopId) {
        studentAccess.enroll(new OperationalRequests.Enrollment(routeId, stopId));
        EnrollmentSummary updated = currentEnrollment();
        if (updated == null) throw new IllegalStateException("La inscripción no pudo confirmarse.");
        log.info("WayrIA enrollment change confirmed enrollmentId={} routeId={} stopId={}",
                updated.enrollmentId(), routeId, stopId);
        return updated;
    }

    private EnrollmentSummary summary(com.wayrapass.model.StudentRouteEnrollment enrollment) {
        return new EnrollmentSummary(enrollment.getId(), enrollment.getRoute().getId(), enrollment.getRoute().getCode(),
                enrollment.getRoute().getName(), enrollment.getStop().getId(), enrollment.getStop().getName());
    }
}
