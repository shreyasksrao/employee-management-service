package com.shreyasks.employeemanagement.integration.messaging;

/** Transport-neutral message metadata retained by every broker adapter. */
public record BrokerMessage(String id, String key, String payload) {}
