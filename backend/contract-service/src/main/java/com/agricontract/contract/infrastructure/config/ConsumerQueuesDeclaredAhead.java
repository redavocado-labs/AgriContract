package com.agricontract.contract.infrastructure.config;

import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Queues of consumers that are not built yet, for events contract-service already writes to event_outbox.
 *
 * <p>The outbox poller publishes with mandatory=true and stops its whole batch on an event no queue receives (D23).
 * Without these queues, the first {@code notification.contract_anchor_requested} or {@code contract.activated}
 * blocks every later contract event, the next {@code contract.signed} included, so no further contract could
 * lock its deposits. Each queue is declared exactly as its owner will declare it (same name, DLX and DLQ), so the
 * owner's own declaration later is a no-op and the messages kept here are consumed then:
 * <ul>
 *   <li>notification-service (#278, and #234 for {@code notification.contract_activation_failed_requested}; D96 for
 *       the BF-04 milestone status, breach notice, remedy finalized and funding status commands; #734 for the
 *       D105 mutual termination proposal):
 *       {@code notification-svc.<routingKey>}, DLX {@code notification-svc.contracts.dlx} (topology.ts);</li>
 *   <li>product-service: {@code product-svc.<routingKey>}, DLX {@code agricontract.product.dlx} (RabbitMQConfig);</li>
 *   <li>analytics-service (not in compose yet): {@code analytics-svc.<eventType>}, DLX {@code agricontract.analytics.dlx}
 *       (topology.ts), for {@code contract.terminated};</li>
 *   <li>audit-service (#104, not built yet): {@code audit-svc.<routingKey>}, DLX {@code agricontract.audit.dlx}, for
 *       {@code contract.signed} and {@code contract.terminated} (#399), so contracts signed or ended before audit
 *       exists still reach the audit chain;</li>
 *   <li>escrow-service, until #385 merges: {@code escrow-svc.contract.activation_refund_requested}, DLX
 *       {@code agricontract.contracts.dlx} (its RabbitMQConfig);</li>
 *   <li>escrow-service, until #120 merges: {@code escrow-svc.milestone.funding_requested}, same DLX (D63).</li>
 *   <li>audit-service: {@code audit-svc.milestone.seller_weighed} (#121, D75), same DLX as its other queues: every
 *       weigh declaration reaches the audit chain once audit exists.</li>
 *   <li>inspection-service: {@code inspection.level1_5_cancelled} (D57, #494) is routed to the queue it already
 *       declares for {@code inspection.level1_5_requested} ({@code inspection-svc.inspection.level1_5_requested}, DLX
 *       {@code agricontract.inspection.dlx}), as the event contract says; only the binding is new.</li>
 * </ul>
 * Remove a pair once its consumer declares it. Plain Queue/Binding beans, not a Declarables: DlqMonitor watches
 * contract-service's own DLQs only.
 */
@Configuration
public class ConsumerQueuesDeclaredAhead {

    static final String ANCHOR_REQUESTED_KEY = "notification.contract_anchor_requested";
    static final String ANCHOR_REQUESTED_QUEUE = "notification-svc." + ANCHOR_REQUESTED_KEY;
    static final String NOTIFICATION_DLX = "notification-svc.contracts.dlx";

    /** D96, BF-04 mail commands; notification-service consumes them in #132, #147, #277. */
    static final String MILESTONE_STATUS_KEY = "notification.milestone_status_requested";
    static final String BREACH_NOTICE_KEY = "notification.breach_notice_requested";
    static final String REMEDY_FINALIZED_REQUESTED_KEY = "notification.remedy_finalized_requested";
    static final String FUNDING_STATUS_KEY = "notification.milestone_funding_status_requested";
    /** D105: notification-service consumes it in #734. */
    static final String MUTUAL_PROPOSED_KEY = "notification.mutual_termination_proposed_requested";

    /** #909, D147. */
    static final String OFFER_RECEIVED_KEY = "notification.contract_offer_received_requested";
    static final String SIGNATURE_RECORDED_KEY = "notification.contract_signature_recorded_requested";
    static final String ACTIVATED_REQUESTED_KEY = "notification.contract_activated_requested";
    static final String TERMS_REVISED_KEY = "contract.terms_revised";
    static final String CONVERSATION_DLX = "agricontract.conversation.dlx";

    static final String ACTIVATED_KEY = "contract.activated";
    static final String ACTIVATED_QUEUE = "product-svc." + ACTIVATED_KEY;
    static final String PRODUCT_DLX = "agricontract.product.dlx";

    static final String ACTIVATION_FAILED_KEY = "notification.contract_activation_failed_requested";
    static final String ACTIVATION_FAILED_QUEUE = "notification-svc." + ACTIVATION_FAILED_KEY;

    static final String CANCEL_REQUESTED_KEY = "notification.activation_cancel_requested";
    static final String CANCEL_REQUESTED_QUEUE = "notification-svc." + CANCEL_REQUESTED_KEY;
    static final String ACTIVATION_FAILED_EVENT_KEY = "contract.activation_failed";
    static final String ACTIVATION_FAILED_EVENT_QUEUE = "product-svc." + ACTIVATION_FAILED_EVENT_KEY;
    static final String REFUND_REQUESTED_KEY = "contract.activation_refund_requested";
    static final String REFUND_REQUESTED_QUEUE = "escrow-svc." + REFUND_REQUESTED_KEY;
    static final String ESCROW_DLX = "agricontract.contracts.dlx";
    static final String FUNDING_REQUESTED_KEY = "milestone.funding_requested";
    static final String FUNDING_REQUESTED_QUEUE = "escrow-svc." + FUNDING_REQUESTED_KEY;
    static final String FUNDING_RETRY_KEY = "contract.milestone_funding_retry_requested";
    static final String FUNDING_RETRY_QUEUE = "escrow-svc." + FUNDING_RETRY_KEY;

    static final String WITHDRAWN_KEY = "contract.withdrawn";
    static final String WITHDRAWN_QUEUE = "product-svc." + WITHDRAWN_KEY;
    static final String TERMINATED_REQUESTED_KEY = "notification.contract_terminated_requested";
    static final String TERMINATED_REQUESTED_QUEUE = "notification-svc." + TERMINATED_REQUESTED_KEY;
    static final String TERMINATED_KEY = "contract.terminated";
    static final String TERMINATED_QUEUE = "analytics-svc." + TERMINATED_KEY;
    static final String ANALYTICS_DLX = "agricontract.analytics.dlx";
    static final String SIGNED_KEY = "contract.signed";
    static final String AUDIT_SIGNED_QUEUE = "audit-svc." + SIGNED_KEY;
    static final String AUDIT_TERMINATED_QUEUE = "audit-svc." + TERMINATED_KEY;
    static final String AUDIT_DLX = "agricontract.audit.dlx";
    static final String SELLER_WEIGHED_KEY = "milestone.seller_weighed";
    static final String AUDIT_SELLER_WEIGHED_QUEUE = "audit-svc." + SELLER_WEIGHED_KEY;

    static final String LEVEL1_5_CANCELLED_KEY = "inspection.level1_5_cancelled";
    static final String INSPECTION_REQUESTS_QUEUE = "inspection-svc.inspection.level1_5_requested";
    static final String INSPECTION_DLX = "agricontract.inspection.dlx";

    private static final TopicExchange CONTRACTS = new TopicExchange("agricontract.contracts", true, false);

    @Bean
    DirectExchange notificationContractsDlx() {
        return new DirectExchange(NOTIFICATION_DLX, true, false);
    }

    @Bean
    Queue anchorRequestedQueue() {
        return QueueBuilder.durable(ANCHOR_REQUESTED_QUEUE).deadLetterExchange(NOTIFICATION_DLX).build();
    }

    @Bean
    Queue anchorRequestedDlq() {
        return QueueBuilder.durable(ANCHOR_REQUESTED_QUEUE + ".dlq").build();
    }

    @Bean
    Binding anchorRequestedBinding() {
        return BindingBuilder.bind(anchorRequestedQueue()).to(CONTRACTS).with(ANCHOR_REQUESTED_KEY);
    }

    @Bean
    Binding anchorRequestedDlqBinding() {
        return BindingBuilder.bind(anchorRequestedDlq()).to(notificationContractsDlx()).with(ANCHOR_REQUESTED_KEY);
    }

    @Bean
    Queue mutualProposedQueue() {
        return QueueBuilder.durable("notification-svc." + MUTUAL_PROPOSED_KEY).deadLetterExchange(NOTIFICATION_DLX)
                .build();
    }

    @Bean
    Queue mutualProposedDlq() {
        return QueueBuilder.durable("notification-svc." + MUTUAL_PROPOSED_KEY + ".dlq").build();
    }

    @Bean
    Binding mutualProposedBinding() {
        return BindingBuilder.bind(mutualProposedQueue()).to(CONTRACTS).with(MUTUAL_PROPOSED_KEY);
    }

    @Bean
    Binding mutualProposedDlqBinding() {
        return BindingBuilder.bind(mutualProposedDlq()).to(notificationContractsDlx()).with(MUTUAL_PROPOSED_KEY);
    }

    @Bean
    Queue milestoneStatusQueue() {
        return QueueBuilder.durable("notification-svc." + MILESTONE_STATUS_KEY).deadLetterExchange(NOTIFICATION_DLX).build();
    }

    @Bean
    Queue milestoneStatusDlq() {
        return QueueBuilder.durable("notification-svc." + MILESTONE_STATUS_KEY + ".dlq").build();
    }

    @Bean
    Binding milestoneStatusBinding() {
        return BindingBuilder.bind(milestoneStatusQueue()).to(CONTRACTS).with(MILESTONE_STATUS_KEY);
    }

    @Bean
    Binding milestoneStatusDlqBinding() {
        return BindingBuilder.bind(milestoneStatusDlq()).to(notificationContractsDlx()).with(MILESTONE_STATUS_KEY);
    }

    @Bean
    Queue breachNoticeQueue() {
        return QueueBuilder.durable("notification-svc." + BREACH_NOTICE_KEY).deadLetterExchange(NOTIFICATION_DLX).build();
    }

    @Bean
    Queue breachNoticeDlq() {
        return QueueBuilder.durable("notification-svc." + BREACH_NOTICE_KEY + ".dlq").build();
    }

    @Bean
    Binding breachNoticeBinding() {
        return BindingBuilder.bind(breachNoticeQueue()).to(CONTRACTS).with(BREACH_NOTICE_KEY);
    }

    @Bean
    Binding breachNoticeDlqBinding() {
        return BindingBuilder.bind(breachNoticeDlq()).to(notificationContractsDlx()).with(BREACH_NOTICE_KEY);
    }

    @Bean
    Queue remedyFinalizedRequestedQueue() {
        return QueueBuilder.durable("notification-svc." + REMEDY_FINALIZED_REQUESTED_KEY).deadLetterExchange(NOTIFICATION_DLX).build();
    }

    @Bean
    Queue remedyFinalizedRequestedDlq() {
        return QueueBuilder.durable("notification-svc." + REMEDY_FINALIZED_REQUESTED_KEY + ".dlq").build();
    }

    @Bean
    Binding remedyFinalizedRequestedBinding() {
        return BindingBuilder.bind(remedyFinalizedRequestedQueue()).to(CONTRACTS).with(REMEDY_FINALIZED_REQUESTED_KEY);
    }

    @Bean
    Binding remedyFinalizedRequestedDlqBinding() {
        return BindingBuilder.bind(remedyFinalizedRequestedDlq()).to(notificationContractsDlx()).with(REMEDY_FINALIZED_REQUESTED_KEY);
    }

    @Bean
    Queue fundingStatusQueue() {
        return QueueBuilder.durable("notification-svc." + FUNDING_STATUS_KEY).deadLetterExchange(NOTIFICATION_DLX).build();
    }

    @Bean
    Queue fundingStatusDlq() {
        return QueueBuilder.durable("notification-svc." + FUNDING_STATUS_KEY + ".dlq").build();
    }

    @Bean
    Binding fundingStatusBinding() {
        return BindingBuilder.bind(fundingStatusQueue()).to(CONTRACTS).with(FUNDING_STATUS_KEY);
    }

    @Bean
    Binding fundingStatusDlqBinding() {
        return BindingBuilder.bind(fundingStatusDlq()).to(notificationContractsDlx()).with(FUNDING_STATUS_KEY);
    }

    @Bean
    DirectExchange productDlx() {
        return new DirectExchange(PRODUCT_DLX, true, false);
    }

    @Bean
    Queue activatedQueue() {
        return QueueBuilder.durable(ACTIVATED_QUEUE).deadLetterExchange(PRODUCT_DLX).build();
    }

    @Bean
    Queue activatedDlq() {
        return QueueBuilder.durable(ACTIVATED_QUEUE + ".dlq").build();
    }

    @Bean
    Binding activatedBinding() {
        return BindingBuilder.bind(activatedQueue()).to(CONTRACTS).with(ACTIVATED_KEY);
    }

    @Bean
    Binding activatedDlqBinding() {
        return BindingBuilder.bind(activatedDlq()).to(productDlx()).with(ACTIVATED_KEY);
    }

    @Bean
    Queue activationFailedRequestedQueue() {
        return QueueBuilder.durable(ACTIVATION_FAILED_QUEUE).deadLetterExchange(NOTIFICATION_DLX).build();
    }

    @Bean
    Queue activationFailedRequestedDlq() {
        return QueueBuilder.durable(ACTIVATION_FAILED_QUEUE + ".dlq").build();
    }

    @Bean
    Binding activationFailedRequestedBinding() {
        return BindingBuilder.bind(activationFailedRequestedQueue()).to(CONTRACTS).with(ACTIVATION_FAILED_KEY);
    }

    @Bean
    Binding activationFailedRequestedDlqBinding() {
        return BindingBuilder.bind(activationFailedRequestedDlq()).to(notificationContractsDlx())
                .with(ACTIVATION_FAILED_KEY);
    }

    @Bean
    Queue cancelRequestedQueue() {
        return QueueBuilder.durable(CANCEL_REQUESTED_QUEUE).deadLetterExchange(NOTIFICATION_DLX).build();
    }

    @Bean
    Queue cancelRequestedDlq() {
        return QueueBuilder.durable(CANCEL_REQUESTED_QUEUE + ".dlq").build();
    }

    @Bean
    Binding cancelRequestedBinding() {
        return BindingBuilder.bind(cancelRequestedQueue()).to(CONTRACTS).with(CANCEL_REQUESTED_KEY);
    }

    @Bean
    Binding cancelRequestedDlqBinding() {
        return BindingBuilder.bind(cancelRequestedDlq()).to(notificationContractsDlx()).with(CANCEL_REQUESTED_KEY);
    }

    @Bean
    Queue activationFailedEventQueue() {
        return QueueBuilder.durable(ACTIVATION_FAILED_EVENT_QUEUE).deadLetterExchange(PRODUCT_DLX).build();
    }

    @Bean
    Queue activationFailedEventDlq() {
        return QueueBuilder.durable(ACTIVATION_FAILED_EVENT_QUEUE + ".dlq").build();
    }

    @Bean
    Binding activationFailedEventBinding() {
        return BindingBuilder.bind(activationFailedEventQueue()).to(CONTRACTS).with(ACTIVATION_FAILED_EVENT_KEY);
    }

    @Bean
    Binding activationFailedEventDlqBinding() {
        return BindingBuilder.bind(activationFailedEventDlq()).to(productDlx()).with(ACTIVATION_FAILED_EVENT_KEY);
    }

    @Bean
    DirectExchange escrowContractsDlx() {
        return new DirectExchange(ESCROW_DLX, true, false);
    }

    @Bean
    Queue refundRequestedQueue() {
        return QueueBuilder.durable(REFUND_REQUESTED_QUEUE).deadLetterExchange(ESCROW_DLX).build();
    }

    @Bean
    Queue refundRequestedDlq() {
        return QueueBuilder.durable(REFUND_REQUESTED_QUEUE + ".dlq").build();
    }

    @Bean
    Binding refundRequestedBinding() {
        return BindingBuilder.bind(refundRequestedQueue()).to(CONTRACTS).with(REFUND_REQUESTED_KEY);
    }

    @Bean
    Binding refundRequestedDlqBinding() {
        return BindingBuilder.bind(refundRequestedDlq()).to(escrowContractsDlx()).with(REFUND_REQUESTED_KEY);
    }

    @Bean
    Queue fundingRequestedQueue() {
        return QueueBuilder.durable(FUNDING_REQUESTED_QUEUE).deadLetterExchange(ESCROW_DLX).build();
    }

    @Bean
    Queue fundingRequestedDlq() {
        return QueueBuilder.durable(FUNDING_REQUESTED_QUEUE + ".dlq").build();
    }

    @Bean
    Binding fundingRequestedBinding() {
        return BindingBuilder.bind(fundingRequestedQueue()).to(CONTRACTS).with(FUNDING_REQUESTED_KEY);
    }

    @Bean
    Binding fundingRequestedDlqBinding() {
        return BindingBuilder.bind(fundingRequestedDlq()).to(escrowContractsDlx()).with(FUNDING_REQUESTED_KEY);
    }

    @Bean
    Queue fundingRetryQueue() {
        return QueueBuilder.durable(FUNDING_RETRY_QUEUE).deadLetterExchange(ESCROW_DLX).build();
    }

    @Bean
    Queue fundingRetryDlq() {
        return QueueBuilder.durable(FUNDING_RETRY_QUEUE + ".dlq").build();
    }

    @Bean
    Binding fundingRetryBinding() {
        return BindingBuilder.bind(fundingRetryQueue()).to(CONTRACTS).with(FUNDING_RETRY_KEY);
    }

    @Bean
    Binding fundingRetryDlqBinding() {
        return BindingBuilder.bind(fundingRetryDlq()).to(escrowContractsDlx()).with(FUNDING_RETRY_KEY);
    }

    // #233 withdraw: product-service (#126) releases the reservation, notification-service (#278) emails the other
    // party, analytics-service records the termination.

    @Bean
    Queue withdrawnQueue() {
        return QueueBuilder.durable(WITHDRAWN_QUEUE).deadLetterExchange(PRODUCT_DLX).build();
    }

    @Bean
    Queue withdrawnDlq() {
        return QueueBuilder.durable(WITHDRAWN_QUEUE + ".dlq").build();
    }

    @Bean
    Binding withdrawnBinding() {
        return BindingBuilder.bind(withdrawnQueue()).to(CONTRACTS).with(WITHDRAWN_KEY);
    }

    @Bean
    Binding withdrawnDlqBinding() {
        return BindingBuilder.bind(withdrawnDlq()).to(productDlx()).with(WITHDRAWN_KEY);
    }

    @Bean
    Queue terminatedRequestedQueue() {
        return QueueBuilder.durable(TERMINATED_REQUESTED_QUEUE).deadLetterExchange(NOTIFICATION_DLX).build();
    }

    @Bean
    Queue terminatedRequestedDlq() {
        return QueueBuilder.durable(TERMINATED_REQUESTED_QUEUE + ".dlq").build();
    }

    @Bean
    Binding terminatedRequestedBinding() {
        return BindingBuilder.bind(terminatedRequestedQueue()).to(CONTRACTS).with(TERMINATED_REQUESTED_KEY);
    }

    @Bean
    Binding terminatedRequestedDlqBinding() {
        return BindingBuilder.bind(terminatedRequestedDlq()).to(notificationContractsDlx())
                .with(TERMINATED_REQUESTED_KEY);
    }

    @Bean
    DirectExchange analyticsDlx() {
        return new DirectExchange(ANALYTICS_DLX, true, false);
    }

    @Bean
    Queue terminatedQueue() {
        return QueueBuilder.durable(TERMINATED_QUEUE).deadLetterExchange(ANALYTICS_DLX).build();
    }

    @Bean
    Queue terminatedDlq() {
        return QueueBuilder.durable(TERMINATED_QUEUE + ".dlq").build();
    }

    @Bean
    Binding terminatedBinding() {
        return BindingBuilder.bind(terminatedQueue()).to(CONTRACTS).with(TERMINATED_KEY);
    }

    @Bean
    Binding terminatedDlqBinding() {
        return BindingBuilder.bind(terminatedDlq()).to(analyticsDlx()).with(TERMINATED_KEY);
    }

    // #399: audit-service (#104) is the only writer of the audit chain and is not built yet. Without these queues
    // every contract.signed / contract.terminated published before it exists would never reach the chain.

    @Bean
    DirectExchange auditDlx() {
        return new DirectExchange(AUDIT_DLX, true, false);
    }

    @Bean
    Queue auditSignedQueue() {
        return QueueBuilder.durable(AUDIT_SIGNED_QUEUE).deadLetterExchange(AUDIT_DLX).build();
    }

    @Bean
    Queue auditSignedDlq() {
        return QueueBuilder.durable(AUDIT_SIGNED_QUEUE + ".dlq").build();
    }

    @Bean
    Binding auditSignedBinding() {
        return BindingBuilder.bind(auditSignedQueue()).to(CONTRACTS).with(SIGNED_KEY);
    }

    @Bean
    Binding auditSignedDlqBinding() {
        return BindingBuilder.bind(auditSignedDlq()).to(auditDlx()).with(SIGNED_KEY);
    }

    @Bean
    Queue auditTerminatedQueue() {
        return QueueBuilder.durable(AUDIT_TERMINATED_QUEUE).deadLetterExchange(AUDIT_DLX).build();
    }

    @Bean
    Queue auditTerminatedDlq() {
        return QueueBuilder.durable(AUDIT_TERMINATED_QUEUE + ".dlq").build();
    }

    @Bean
    Binding auditTerminatedBinding() {
        return BindingBuilder.bind(auditTerminatedQueue()).to(CONTRACTS).with(TERMINATED_KEY);
    }

    @Bean
    Binding auditTerminatedDlqBinding() {
        return BindingBuilder.bind(auditTerminatedDlq()).to(auditDlx()).with(TERMINATED_KEY);
    }

    @Bean
    Queue auditSellerWeighedQueue() {
        return QueueBuilder.durable(AUDIT_SELLER_WEIGHED_QUEUE).deadLetterExchange(AUDIT_DLX).build();
    }

    @Bean
    Queue auditSellerWeighedDlq() {
        return QueueBuilder.durable(AUDIT_SELLER_WEIGHED_QUEUE + ".dlq").build();
    }

    @Bean
    Binding auditSellerWeighedBinding() {
        return BindingBuilder.bind(auditSellerWeighedQueue()).to(CONTRACTS).with(SELLER_WEIGHED_KEY);
    }

    @Bean
    Binding auditSellerWeighedDlqBinding() {
        return BindingBuilder.bind(auditSellerWeighedDlq()).to(auditDlx()).with(SELLER_WEIGHED_KEY);
    }

    @Bean
    Queue inspectionRequestsQueue() {
        return QueueBuilder.durable(INSPECTION_REQUESTS_QUEUE).deadLetterExchange(INSPECTION_DLX).build();
    }

    @Bean
    Binding level15CancelledBinding() {
        return BindingBuilder.bind(inspectionRequestsQueue()).to(CONTRACTS).with(LEVEL1_5_CANCELLED_KEY);
    }

    // #909 (D147): notification-service consumes the three commands in #897, conversation-service the event in #840.

    @Bean
    Queue offerReceivedQueue() {
        return QueueBuilder.durable("notification-svc." + OFFER_RECEIVED_KEY).deadLetterExchange(NOTIFICATION_DLX).build();
    }

    @Bean
    Queue offerReceivedDlq() {
        return QueueBuilder.durable("notification-svc." + OFFER_RECEIVED_KEY + ".dlq").build();
    }

    @Bean
    Binding offerReceivedBinding() {
        return BindingBuilder.bind(offerReceivedQueue()).to(CONTRACTS).with(OFFER_RECEIVED_KEY);
    }

    @Bean
    Binding offerReceivedDlqBinding() {
        return BindingBuilder.bind(offerReceivedDlq()).to(notificationContractsDlx()).with(OFFER_RECEIVED_KEY);
    }

    @Bean
    Queue signatureRecordedQueue() {
        return QueueBuilder.durable("notification-svc." + SIGNATURE_RECORDED_KEY).deadLetterExchange(NOTIFICATION_DLX).build();
    }

    @Bean
    Queue signatureRecordedDlq() {
        return QueueBuilder.durable("notification-svc." + SIGNATURE_RECORDED_KEY + ".dlq").build();
    }

    @Bean
    Binding signatureRecordedBinding() {
        return BindingBuilder.bind(signatureRecordedQueue()).to(CONTRACTS).with(SIGNATURE_RECORDED_KEY);
    }

    @Bean
    Binding signatureRecordedDlqBinding() {
        return BindingBuilder.bind(signatureRecordedDlq()).to(notificationContractsDlx()).with(SIGNATURE_RECORDED_KEY);
    }

    @Bean
    Queue activatedRequestedQueue() {
        return QueueBuilder.durable("notification-svc." + ACTIVATED_REQUESTED_KEY).deadLetterExchange(NOTIFICATION_DLX).build();
    }

    @Bean
    Queue activatedRequestedDlq() {
        return QueueBuilder.durable("notification-svc." + ACTIVATED_REQUESTED_KEY + ".dlq").build();
    }

    @Bean
    Binding activatedRequestedBinding() {
        return BindingBuilder.bind(activatedRequestedQueue()).to(CONTRACTS).with(ACTIVATED_REQUESTED_KEY);
    }

    @Bean
    Binding activatedRequestedDlqBinding() {
        return BindingBuilder.bind(activatedRequestedDlq()).to(notificationContractsDlx()).with(ACTIVATED_REQUESTED_KEY);
    }

    @Bean
    DirectExchange conversationDlx() {
        return new DirectExchange(CONVERSATION_DLX, true, false);
    }

    @Bean
    Queue termsRevisedQueue() {
        return QueueBuilder.durable("conversation-svc." + TERMS_REVISED_KEY).deadLetterExchange(CONVERSATION_DLX).build();
    }

    @Bean
    Queue termsRevisedDlq() {
        return QueueBuilder.durable("conversation-svc." + TERMS_REVISED_KEY + ".dlq").build();
    }

    @Bean
    Binding termsRevisedBinding() {
        return BindingBuilder.bind(termsRevisedQueue()).to(CONTRACTS).with(TERMS_REVISED_KEY);
    }

    @Bean
    Binding termsRevisedDlqBinding() {
        return BindingBuilder.bind(termsRevisedDlq()).to(conversationDlx()).with(TERMS_REVISED_KEY);
    }
}
