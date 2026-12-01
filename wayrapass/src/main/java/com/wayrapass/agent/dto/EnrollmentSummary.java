package com.wayrapass.agent.dto;

/** Minimal enrollment projection used by the deterministic student enrollment flow. */
public record EnrollmentSummary(Long enrollmentId, Long routeId, String routeCode, String routeName,
                                Long stopId, String stopName) {
}
