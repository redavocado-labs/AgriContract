package com.agricontract.user.infrastructure.config;

import com.agricontract.eventing.deadletter.DeadLetterQueues;
import com.agricontract.eventing.deadletter.DeadLetters;
import com.agricontract.user.application.exception.InvalidEventPayloadException;
import com.agricontract.user.infrastructure.messaging.DlqMonitor;
import com.agricontract.user.infrastructure.messaging.OutboxConsentChangePublisher;
import com.agricontract.user.infrastructure.messaging.OutboxOrganizationBankAccountPublisher;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.config.RetryInterceptorBuilder;
import org.springframework.amqp.rabbit.config.SimpleRabbitListenerContainerFactory;
import org.springframework.amqp.rabbit.connection.CachingConnectionFactory;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.amqp.rabbit.retry.RejectAndDontRequeueRecoverer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.amqp.SimpleRabbitListenerContainerFactoryConfigurer;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.retry.interceptor.RetryOperationsInterceptor;
import org.springframework.retry.policy.SimpleRetryPolicy;
import org.springframework.scheduling.annotation.EnableScheduling;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Commands leave on the user exchange through the java-eventing outbox poller. The exchange is declared from the
 * poller's own property, so an override cannot leave it publishing to an undeclared exchange.
 * reputation.locked/unlocked come in on agricontract.reputation; both routing keys share one queue so they are
 * consumed in publish order. The reputation exchange is declared here too (idempotent), so the binding exists
 * before reputation-service first publishes. file.ready/file.failed come in on file-service's agricontract.files, bound
 * by FilesExchangeBinder (#748). user.staff_account_changed, this service's own event, comes back in on the user
 * exchange to cancel the replay proposals of a locked staff member (#1086).
 * Each .dlq is also bound with its queue's own name: a replayed message (#1086) carries that as routing key, and would
 * be lost if it failed again.
 */
@Configuration
// java-eventing only enables scheduling while the outbox poller is on; the DLQ monitor must not depend on that.
@EnableScheduling
public class RabbitConfiguration {

    public static final String REPUTATION_EXCHANGE = "agricontract.reputation";
    public static final String USER_DLX = "agricontract.user.dlx";
    public static final String REPUTATION_LOCK_QUEUE = "user-svc.reputation";
    public static final String REPUTATION_LOCK_DLQ = REPUTATION_LOCK_QUEUE + ".dlq";
    public static final String REPUTATION_LOCKED_KEY = "reputation.locked";
    public static final String REPUTATION_UNLOCKED_KEY = "reputation.unlocked";
    // file.ready / file.failed for KYC documents (#748). agricontract.files belongs to file-service (D70): only the
    // queues are declared here, FilesExchangeBinder binds them once file-service has declared the exchange.
    public static final String FILES_EXCHANGE = "agricontract.files";
    public static final String FILE_READY_QUEUE = "user-svc.file.ready";
    public static final String FILE_FAILED_QUEUE = "user-svc.file.failed";
    public static final String FILE_READY_KEY = "file.ready";
    public static final String FILE_FAILED_KEY = "file.failed";
    static final String AUDIT_DLX = "agricontract.audit.dlx";
    static final String AUDIT_CONSENT_QUEUE = "audit-svc." + OutboxConsentChangePublisher.EVENT_TYPE;
    static final String BANK_DLX = "agricontract.bank.dlx";
    static final String BANK_ACCOUNT_SET_QUEUE = "bank-svc." + OutboxOrganizationBankAccountPublisher.EVENT_TYPE;
    /** This service's own event, consumed to cancel the replay proposals of a locked staff member (#1086). */
    public static final String STAFF_QUEUE = "user-svc." + DeadLetterQueues.STAFF_ACCOUNT_CHANGED;
    static final List<String> QUEUES =
            List.of(REPUTATION_LOCK_QUEUE, FILE_READY_QUEUE, FILE_FAILED_QUEUE, STAFF_QUEUE);
    /** Replay needs an ADMIN (governance design 8b.1): account locks and staff accounts are security events. */
    static final Set<String> APPROVAL_QUEUES = Set.of(REPUTATION_LOCK_QUEUE, STAFF_QUEUE);
    public static final List<String> DLQS = QUEUES.stream().map(queue -> queue + ".dlq").toList();

    @Bean
    TopicExchange userExchange(@Value("${agricontract.eventing.outbox.exchange}") String name) {
        return new TopicExchange(name, true, false);
    }

    @Bean
    Declarables reputationLockDeclarables() {
        TopicExchange reputation = new TopicExchange(REPUTATION_EXCHANGE, true, false);
        DirectExchange dlx = new DirectExchange(USER_DLX, true, false);
        Queue queue = QueueBuilder.durable(REPUTATION_LOCK_QUEUE).deadLetterExchange(USER_DLX).build();
        Queue dlq = QueueBuilder.durable(REPUTATION_LOCK_DLQ).build();
        return new Declarables(reputation, dlx, queue, dlq,
                BindingBuilder.bind(queue).to(reputation).with(REPUTATION_LOCKED_KEY),
                BindingBuilder.bind(queue).to(reputation).with(REPUTATION_UNLOCKED_KEY),
                // Dead-lettered messages keep their original routing key.
                BindingBuilder.bind(dlq).to(dlx).with(REPUTATION_LOCKED_KEY),
                BindingBuilder.bind(dlq).to(dlx).with(REPUTATION_UNLOCKED_KEY),
                BindingBuilder.bind(dlq).to(dlx).with(REPUTATION_LOCK_QUEUE));
    }

    @Bean
    Declarables staffAccountDeclarables(TopicExchange userExchange) {
        DirectExchange dlx = new DirectExchange(USER_DLX, true, false);
        Queue queue = QueueBuilder.durable(STAFF_QUEUE).deadLetterExchange(USER_DLX).build();
        Queue dlq = QueueBuilder.durable(STAFF_QUEUE + ".dlq").build();
        return new Declarables(dlx, queue, dlq,
                BindingBuilder.bind(queue).to(userExchange).with(DeadLetterQueues.STAFF_ACCOUNT_CHANGED),
                BindingBuilder.bind(dlq).to(dlx).with(DeadLetterQueues.STAFF_ACCOUNT_CHANGED),
                BindingBuilder.bind(dlq).to(dlx).with(STAFF_QUEUE));
    }

    @Bean
    DeadLetterQueues deadLetterQueues() {
        return new DeadLetterQueues("user", QUEUES, APPROVAL_QUEUES, STAFF_QUEUE);
    }

    @Bean
    Declarables fileScanDeclarables() {
        Queue ready = QueueBuilder.durable(FILE_READY_QUEUE).deadLetterExchange(USER_DLX).build();
        Queue failed = QueueBuilder.durable(FILE_FAILED_QUEUE).deadLetterExchange(USER_DLX).build();
        Queue readyDlq = QueueBuilder.durable(FILE_READY_QUEUE + ".dlq").build();
        Queue failedDlq = QueueBuilder.durable(FILE_FAILED_QUEUE + ".dlq").build();
        DirectExchange dlx = new DirectExchange(USER_DLX, true, false);
        return new Declarables(ready, failed, readyDlq, failedDlq,
                BindingBuilder.bind(readyDlq).to(dlx).with(FILE_READY_KEY),
                BindingBuilder.bind(failedDlq).to(dlx).with(FILE_FAILED_KEY),
                BindingBuilder.bind(readyDlq).to(dlx).with(FILE_READY_QUEUE),
                BindingBuilder.bind(failedDlq).to(dlx).with(FILE_FAILED_QUEUE));
    }

    // The outbox poller stops its batch on an event no queue receives, so before audit-service has ever started the
    // first consent.changed would hold back every later event and mail. Declared exactly as audit-service declares it
    // (its RabbitConfiguration), so either service may start first (#851).
    @Bean
    Declarables auditConsentDeclarables(TopicExchange userExchange) {
        DirectExchange dlx = new DirectExchange(AUDIT_DLX, true, false);
        Queue queue = QueueBuilder.durable(AUDIT_CONSENT_QUEUE).deadLetterExchange(AUDIT_DLX).build();
        Queue dlq = QueueBuilder.durable(AUDIT_CONSENT_QUEUE + ".dlq").build();
        return new Declarables(dlx, queue, dlq,
                BindingBuilder.bind(queue).to(userExchange).with(OutboxConsentChangePublisher.EVENT_TYPE),
                BindingBuilder.bind(dlq).to(dlx).with(OutboxConsentChangePublisher.EVENT_TYPE));
    }

    // The outbox poller stops its batch on an event no queue receives, and bank-service consumes this one only from
    // #797 on: without the queue the first verified organization would hold back every later event and mail. Declared
    // as bank-service declares its own queues (RabbitConfiguration.commandQueue), so its declaration is then a no-op
    // and the accounts set meanwhile are waiting for it.
    @Bean
    Declarables bankAccountSetDeclarables(TopicExchange userExchange) {
        DirectExchange dlx = new DirectExchange(BANK_DLX, true, false);
        Queue queue = QueueBuilder.durable(BANK_ACCOUNT_SET_QUEUE).deadLetterExchange(BANK_DLX).build();
        Queue dlq = QueueBuilder.durable(BANK_ACCOUNT_SET_QUEUE + ".dlq").build();
        return new Declarables(dlx, queue, dlq,
                BindingBuilder.bind(queue).to(userExchange).with(OutboxOrganizationBankAccountPublisher.EVENT_TYPE),
                BindingBuilder.bind(dlq).to(dlx).with(OutboxOrganizationBankAccountPublisher.EVENT_TYPE));
    }

    @Bean
    @ConditionalOnProperty(name = "user.dlq-monitor.enabled", havingValue = "true", matchIfMissing = true)
    DlqMonitor userDlqMonitor(CachingConnectionFactory connectionFactory, DeadLetters deadLetters,
                              @Value("${user.dlq-monitor.timeout-ms:3000}") int timeoutMillis) {
        return new DlqMonitor(connectionFactory.getRabbitConnectionFactory(), DLQS, timeoutMillis,
                deadLetters::countWaiting);
    }

    // Keeps Boot's spring.rabbitmq.listener.simple.* settings (tests turn auto-startup off) and adds the retry policy.
    @Bean
    SimpleRabbitListenerContainerFactory rabbitListenerContainerFactory(
            SimpleRabbitListenerContainerFactoryConfigurer configurer, ConnectionFactory connectionFactory) {
        SimpleRabbitListenerContainerFactory factory = new SimpleRabbitListenerContainerFactory();
        configurer.configure(factory, connectionFactory);
        factory.setDefaultRequeueRejected(false);
        factory.setAdviceChain(listenerRetry());
        return factory;
    }

    // 3 attempts, 1s then 2s apart, then the DLQ. A schema violation goes to the DLQ at once.
    private static RetryOperationsInterceptor listenerRetry() {
        Map<Class<? extends Throwable>, Boolean> retryable = Map.of(InvalidEventPayloadException.class, false,
                AmqpRejectAndDontRequeueException.class, false);
        return RetryInterceptorBuilder.stateless()
                .retryPolicy(new SimpleRetryPolicy(3, retryable, true, true))
                .backOffOptions(1000, 2, 4000)
                .recoverer(new RejectAndDontRequeueRecoverer())
                .build();
    }
}
