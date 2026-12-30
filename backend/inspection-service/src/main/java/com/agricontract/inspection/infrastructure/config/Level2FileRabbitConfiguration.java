package com.agricontract.inspection.infrastructure.config;

import org.springframework.amqp.core.*;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods=false)
public class Level2FileRabbitConfiguration {
    public static final String FILES_EXCHANGE = "agricontract.files";
    public static final String READY_QUEUE = "inspection-svc.file.ready";
    public static final String NOTICE_QUEUE = "inspection-svc.file.email_notice";
    @Bean Declarables level2FileQueues() {
        var dlx = new DirectExchange(AssignmentRabbitConfiguration.DLX, true, false);
        var ready = QueueBuilder.durable(READY_QUEUE).deadLetterExchange(dlx.getName()).build();
        var notice = QueueBuilder.durable(NOTICE_QUEUE).deadLetterExchange(dlx.getName()).build();
        var readyDead = QueueBuilder.durable(READY_QUEUE + ".dlq").build();
        var noticeDead = QueueBuilder.durable(NOTICE_QUEUE + ".dlq").build();
        // File Service owns its exchange (D70). The passive binder attaches our queues afterwards.
        return new Declarables(dlx, ready, notice, readyDead, noticeDead,
                BindingBuilder.bind(readyDead).to(dlx).with("file.ready"),
                BindingBuilder.bind(readyDead).to(dlx).with(READY_QUEUE),
                BindingBuilder.bind(noticeDead).to(dlx).with("file.email_notice"),
                BindingBuilder.bind(noticeDead).to(dlx).with(NOTICE_QUEUE));
    }
}
