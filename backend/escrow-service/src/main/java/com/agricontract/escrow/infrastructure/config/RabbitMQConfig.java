package com.agricontract.escrow.infrastructure.config;

import com.agricontract.escrow.application.exception.InvalidEventPayloadException;
import com.agricontract.escrow.domain.exception.InvalidDepositLegException;
import com.agricontract.eventing.deadletter.DeadLetterQueues;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.core.*;
import org.springframework.amqp.rabbit.config.RetryInterceptorBuilder;
import org.springframework.amqp.rabbit.config.SimpleRabbitListenerContainerFactory;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.rabbit.retry.RejectAndDontRequeueRecoverer;
import org.springframework.amqp.support.converter.Jackson2JsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.retry.interceptor.RetryOperationsInterceptor;
import org.springframework.retry.policy.SimpleRetryPolicy;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Configuration
public class RabbitMQConfig {

    public static final String CONTRACT_SIGNED_QUEUE = "escrow-svc.contract.signed";
    public static final String LOCK_COMPLETED_QUEUE = "escrow-svc.bank.lock_completed";
    public static final String LOCK_FAILED_QUEUE = "escrow-svc.bank.lock_failed";
    public static final String DEPOSIT_LOCK_RETRY_QUEUE = "escrow-svc.contract.deposit_lock_retry_requested";
    public static final String ACTIVATION_REFUND_QUEUE = "escrow-svc.contract.activation_refund_requested";
    public static final String REFUND_COMPLETED_QUEUE = "escrow-svc.bank.refund_completed";
    public static final String REFUND_FAILED_QUEUE = "escrow-svc.bank.refund_failed";
    public static final String RELEASE_COMPLETED_QUEUE = "escrow-svc.bank.release_completed";
    public static final String RELEASE_FAILED_QUEUE = "escrow-svc.bank.release_failed";
    public static final String MILESTONE_FUNDING_RETRY_QUEUE = "escrow-svc.contract.milestone_funding_retry_requested";
    public static final String MILESTONE_FUNDING_REQUESTED_QUEUE = "escrow-svc.milestone.funding_requested";
    public static final String MILESTONE_SETTLED_QUEUE = "escrow-svc.milestone.settled";
    // Remedy legs (#249). The seize result queues have the name and DLX bank-service declared ahead for them.
    public static final String REMEDY_FINALIZED_QUEUE = "escrow-svc.contract.remedy_finalized";
    public static final String SEIZE_COMPLETED_QUEUE = "escrow-svc.bank.seize_completed";
    public static final String SEIZE_FAILED_QUEUE = "escrow-svc.bank.seize_failed";
    // OPERATOR RetryRemedyLegs (#609, D93).
    public static final String REMEDY_RETRY_QUEUE = "escrow-svc.contract.remedy_retry_requested";
    /** Consumed by the shared listener to cancel the replay proposals of a locked staff member (#258). */
    public static final String STAFF_QUEUE = "escrow-svc." + DeadLetterQueues.STAFF_ACCOUNT_CHANGED;
    /** Every one is about money or staff accounts, so every replay needs an ADMIN (governance design 8b.1). */
    static final Set<String> QUEUES = Set.of(CONTRACT_SIGNED_QUEUE, LOCK_COMPLETED_QUEUE, LOCK_FAILED_QUEUE,
            DEPOSIT_LOCK_RETRY_QUEUE, ACTIVATION_REFUND_QUEUE, REFUND_COMPLETED_QUEUE, REFUND_FAILED_QUEUE,
            RELEASE_COMPLETED_QUEUE, RELEASE_FAILED_QUEUE, MILESTONE_FUNDING_RETRY_QUEUE,
            MILESTONE_FUNDING_REQUESTED_QUEUE, MILESTONE_SETTLED_QUEUE, REMEDY_FINALIZED_QUEUE, SEIZE_COMPLETED_QUEUE,
            SEIZE_FAILED_QUEUE, REMEDY_RETRY_QUEUE, STAFF_QUEUE);

    // One Declarables bean on purpose: DlqMonitor reads the .dlq queues from it.
    // The bank.lock_* queues are read by BankLockResultConsumer (#102). They must always exist: bank's outbox poller
    // stops its whole batch on a result it cannot route (D23), so an unbound result would stall bank-service.
    @Bean
    public Declarables escrowDeclarables() {
        TopicExchange contracts = new TopicExchange("agricontract.contracts", true, false);
        TopicExchange bank = new TopicExchange("agricontract.bank", true, false);
        DirectExchange dlx = new DirectExchange("agricontract.contracts.dlx", true, false);

        List<Declarable> declarables = new ArrayList<>(List.of(
                new TopicExchange("agricontract.escrow", true, false), contracts, bank, dlx));
        bindWithDlq(declarables, CONTRACT_SIGNED_QUEUE, contracts, "contract.signed", dlx);
        // OPERATOR RetryDepositLock (D42), read by DepositLockRetryConsumer.
        bindWithDlq(declarables, DEPOSIT_LOCK_RETRY_QUEUE, contracts, "contract.deposit_lock_retry_requested", dlx);
        // Activation deposit returns when the parties cancel (#247, D42). The bank result queues have the same name and
        // DLX bank-service declared ahead for them (#384), so both declarations agree.
        bindWithDlq(declarables, ACTIVATION_REFUND_QUEUE, contracts, "contract.activation_refund_requested", dlx);
        bindWithDlq(declarables, REFUND_COMPLETED_QUEUE, bank, "bank.refund_completed", dlx);
        bindWithDlq(declarables, REFUND_FAILED_QUEUE, bank, "bank.refund_failed", dlx);
        bindWithDlq(declarables, RELEASE_COMPLETED_QUEUE, bank, "bank.release_completed", dlx);
        bindWithDlq(declarables, RELEASE_FAILED_QUEUE, bank, "bank.release_failed", dlx);
        bindWithDlq(declarables, LOCK_COMPLETED_QUEUE, bank, "bank.lock_completed", dlx);
        bindWithDlq(declarables, LOCK_FAILED_QUEUE, bank, "bank.lock_failed", dlx);
        // Milestone funding (#120, D63). contract-service declares this queue ahead with the same DLX.
        bindWithDlq(declarables, MILESTONE_FUNDING_RETRY_QUEUE, contracts, "contract.milestone_funding_retry_requested", dlx);
        bindWithDlq(declarables, MILESTONE_FUNDING_REQUESTED_QUEUE, contracts, "milestone.funding_requested", dlx);
        // Clean-path settlement (#248): release / refund commands; their results come back on the bank queues above.
        bindWithDlq(declarables, MILESTONE_SETTLED_QUEUE, contracts, "milestone.settled", dlx);
        // remedy.finalized (#249): sole trigger of remedy money; the commands go out as release / refund / seize.
        bindWithDlq(declarables, REMEDY_FINALIZED_QUEUE, contracts, "remedy.finalized", dlx);
        bindWithDlq(declarables, SEIZE_COMPLETED_QUEUE, bank, "bank.seize_completed", dlx);
        bindWithDlq(declarables, SEIZE_FAILED_QUEUE, bank, "bank.seize_failed", dlx);
        // OPERATOR RetryRemedyLegs (#609, D93), read by RemedyRetryRequestedConsumer.
        bindWithDlq(declarables, REMEDY_RETRY_QUEUE, contracts, "contract.remedy_retry_requested", dlx);
        TopicExchange user = new TopicExchange("agricontract.user", true, false);
        declarables.add(user);
        bindWithDlq(declarables, STAFF_QUEUE, user, DeadLetterQueues.STAFF_ACCOUNT_CHANGED, dlx);
        return new Declarables(declarables);
    }

    @Bean
    DeadLetterQueues deadLetterQueues() {
        return new DeadLetterQueues("escrow", List.copyOf(QUEUES), QUEUES, STAFF_QUEUE);
    }

    private static void bindWithDlq(List<Declarable> declarables, String queueName, TopicExchange exchange,
                                    String routingKey, DirectExchange dlx) {
        Queue queue = QueueBuilder.durable(queueName).deadLetterExchange(dlx.getName()).build();
        Queue dlq = QueueBuilder.durable(queueName + ".dlq").build();
        declarables.add(queue);
        declarables.add(dlq);
        declarables.add(BindingBuilder.bind(queue).to(exchange).with(routingKey));
        declarables.add(BindingBuilder.bind(dlq).to(dlx).with(routingKey));
        // A replayed message (#258) carries its queue's own name: it would be lost if it failed again.
        declarables.add(BindingBuilder.bind(dlq).to(dlx).with(queueName));
    }

    // JSON <-> Object converter, shared by both the sender (rabbitTemplate) and receiver (rabbitListenerContainerFactory) below
    @Bean
    public MessageConverter jsonMessageConverter(ObjectMapper objectMapper) {
        ObjectMapper amqpObjectMapper = objectMapper.copy();
        amqpObjectMapper.configure(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS, true);
        return new Jackson2JsonMessageConverter(amqpObjectMapper);
    }

    // SEND side (e.g. OutboxPoller.publish...) — uses jsonMessageConverter to serialize object -> JSON
    @Bean
    public RabbitTemplate rabbitTemplate(ConnectionFactory connectionFactory, MessageConverter jsonMessageConverter) {
        RabbitTemplate template = new RabbitTemplate(connectionFactory);
        template.setMessageConverter(jsonMessageConverter);
        return template;
    }

    // RECEIVE side (every @RabbitListener) — same converter parses JSON -> the param type declared in the method
    @Bean
    public SimpleRabbitListenerContainerFactory rabbitListenerContainerFactory(
            ConnectionFactory connectionFactory, MessageConverter jsonMessageConverter) {
        SimpleRabbitListenerContainerFactory factory = new SimpleRabbitListenerContainerFactory();
        factory.setConnectionFactory(connectionFactory);
        factory.setMessageConverter(jsonMessageConverter);
        factory.setAdviceChain(retryInterceptor());
        return factory;
    }

    @Bean
    public RetryOperationsInterceptor retryInterceptor() {
        Map<Class<? extends Throwable>, Boolean> retryableExceptions = Map.of(
                InvalidEventPayloadException.class, false,
                // The shared staff listener's answer to a broken payload (#258).
                AmqpRejectAndDontRequeueException.class, false,
                // A payload that passed the schema but breaks a deposit rule will not pass on a retry either.
                InvalidDepositLegException.class, false
        );
        SimpleRetryPolicy retryPolicy = new SimpleRetryPolicy(3, retryableExceptions, true, true);

        return RetryInterceptorBuilder.stateless()
                .retryPolicy(retryPolicy)
                .backOffOptions(1000, 2, 4000)
                .recoverer(new RejectAndDontRequeueRecoverer())
                .build();
    }
}
