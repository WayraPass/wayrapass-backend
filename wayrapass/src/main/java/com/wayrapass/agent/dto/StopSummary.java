package com.wayrapass.agent.dto;

/** A visible, eligible boarding stop. Never exposes a JPA entity to the agent. */
public record StopSummary(Long stopId, String name, String address, int order) {
}
