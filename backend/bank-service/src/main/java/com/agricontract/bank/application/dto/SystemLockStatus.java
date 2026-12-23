package com.agricontract.bank.application.dto;

import java.time.Instant;
import java.util.List;

/** Whether the emergency lock is on, since when (null while off), and its latest changes, newest first. */
public record SystemLockStatus(boolean locked, Instant since, List<SystemLockAction> history) {
}
