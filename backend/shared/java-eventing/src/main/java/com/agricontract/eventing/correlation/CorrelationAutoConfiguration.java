package com.agricontract.eventing.correlation;

import feign.RequestInterceptor;
import jakarta.servlet.Filter;
import org.aopalliance.aop.Advice;
import org.springframework.amqp.rabbit.config.AbstractRabbitListenerContainerFactory;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.web.client.RestClientCustomizer;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.web.client.RestClient;
import org.springframework.web.filter.OncePerRequestFilter;

import java.util.stream.Stream;

/** One correlationId through HTTP, events and logs (#530, D185). A service configures nothing. */
@AutoConfiguration
public class CorrelationAutoConfiguration {

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass({Filter.class, OncePerRequestFilter.class})
    @ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
    static class WebConfiguration {

        /** Ahead of Spring Security, so a 401 or 403 is logged with the id too. */
        @Bean
        FilterRegistrationBean<CorrelationIdFilter> correlationIdFilter() {
            FilterRegistrationBean<CorrelationIdFilter> registration =
                    new FilterRegistrationBean<>(new CorrelationIdFilter());
            registration.setOrder(Ordered.HIGHEST_PRECEDENCE);
            return registration;
        }
    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass(RequestInterceptor.class)
    static class FeignConfiguration {

        @Bean
        RequestInterceptor correlationIdFeignInterceptor() {
            return template -> CorrelationIds.current().ifPresent(id -> {
                template.removeHeader(CorrelationIds.HEADER);
                template.header(CorrelationIds.HEADER, id);
            });
        }
    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass({RestClient.class, RestClientCustomizer.class})
    static class RestClientConfiguration {

        @Bean
        RestClientCustomizer correlationIdRestClientCustomizer() {
            return builder -> builder.requestInterceptor((request, body, execution) -> {
                CorrelationIds.current().ifPresent(id -> request.getHeaders().set(CorrelationIds.HEADER, id));
                return execution.execute(request, body);
            });
        }
    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass(AbstractRabbitListenerContainerFactory.class)
    static class RabbitConfiguration {

        /** Outermost advice of every listener factory, so the service's retry runs inside it. */
        @Bean
        static BeanPostProcessor correlationIdListenerFactories() {
            return new BeanPostProcessor() {
                @Override
                public Object postProcessAfterInitialization(Object bean, String beanName) {
                    if (bean instanceof AbstractRabbitListenerContainerFactory<?> factory) {
                        Advice[] own = factory.getAdviceChain();
                        factory.setAdviceChain(Stream.concat(Stream.of(new CorrelationIdListenerAdvice()),
                                own == null ? Stream.empty() : Stream.of(own)).toArray(Advice[]::new));
                    }
                    return bean;
                }
            };
        }
    }
}
