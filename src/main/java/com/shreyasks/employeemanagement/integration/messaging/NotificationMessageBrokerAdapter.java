package com.shreyasks.employeemanagement.integration.messaging;

/** Port implemented by the selected broker adapter for transactional-outbox publication. */
public interface NotificationMessageBrokerAdapter {

  void publish(String destination, String routingKey, BrokerMessage message) throws Exception;
}
