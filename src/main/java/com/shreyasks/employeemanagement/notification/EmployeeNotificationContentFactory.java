package com.shreyasks.employeemanagement.notification;

import java.util.Locale;
import org.springframework.stereotype.Component;

/** Employee-domain presentation text stays with this producer, outside the generic notification service. */
@Component
public class EmployeeNotificationContentFactory {

  public EmployeeNotificationContent create(String notificationType, String resourceType) {
    String noun = resourceNoun(resourceType);
    String titleNoun = capitalize(noun);
    return switch (notificationType) {
      case "APPROVAL_REQUESTED" ->
          new EmployeeNotificationContent(
              titleNoun + " request needs your review",
              "A " + noun + " request is waiting for your review.");
      case "APPROVAL_SUBMITTED" ->
          new EmployeeNotificationContent(
              titleNoun + " request submitted",
              "Your " + noun + " request was submitted for approval.");
      case "APPROVAL_SUBMITTED_BY_ACTOR" ->
          new EmployeeNotificationContent(
              titleNoun + " request submitted",
              "The " + noun + " request you submitted was sent for approval.");
      case "APPROVAL_APPROVED" ->
          new EmployeeNotificationContent(
              titleNoun + " request approved", "Your " + noun + " request was approved.");
      case "APPROVAL_REJECTED" ->
          new EmployeeNotificationContent(
              titleNoun + " request rejected", "Your " + noun + " request was rejected.");
      case "APPROVAL_SUBMISSION_APPROVED" ->
          new EmployeeNotificationContent(
              titleNoun + " request approved",
              "The " + noun + " request you submitted was approved.");
      case "APPROVAL_SUBMISSION_REJECTED" ->
          new EmployeeNotificationContent(
              titleNoun + " request rejected",
              "The " + noun + " request you submitted was rejected.");
      case "APPROVAL_UPDATED" ->
          new EmployeeNotificationContent(
              titleNoun + " request updated",
              "A " + noun + " request you are associated with was updated.");
      case "APPROVAL_CANCELLED" ->
          new EmployeeNotificationContent(
              titleNoun + " request cancelled",
              "A " + noun + " request you are associated with was cancelled.");
      case "FEEDBACK_REQUESTED" ->
          new EmployeeNotificationContent(
              "Feedback requested", "You were asked to provide feedback for an employee.");
      case "FEEDBACK_RECEIVED" ->
          new EmployeeNotificationContent(
              "New peer feedback", "A named colleague shared feedback with you.");
      case "FEEDBACK_RESPONSE_RECEIVED" ->
          new EmployeeNotificationContent(
              "Feedback response received", "A reviewer submitted feedback for an employee you oversee.");
      default -> new EmployeeNotificationContent("New notification", "You have a new notification.");
    };
  }

  private String resourceNoun(String resourceType) {
    if (resourceType == null) return "request";
    return switch (resourceType.toUpperCase(Locale.ROOT)) {
      case "LEAVE" -> "leave";
      case "EXPENSE" -> "expense";
      default -> "request";
    };
  }

  private String capitalize(String value) {
    return value.isEmpty() ? value : value.substring(0, 1).toUpperCase(Locale.ROOT) + value.substring(1);
  }
}
