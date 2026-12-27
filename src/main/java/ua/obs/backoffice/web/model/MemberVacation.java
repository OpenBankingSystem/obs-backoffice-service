package ua.obs.backoffice.web.model;

import java.time.Instant;

/** Membership grants no access during this interval. */
public record MemberVacation(Instant from, Instant until) { }
