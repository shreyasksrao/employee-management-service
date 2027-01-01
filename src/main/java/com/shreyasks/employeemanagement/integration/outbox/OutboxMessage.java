package com.shreyasks.employeemanagement.integration.outbox;

import java.util.UUID;

public record OutboxMessage(UUID id, String aggregateKey, String payload, int attempts) {}
