package com.agricontract.eventing.correlation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.headerDoesNotExist;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import feign.RequestInterceptor;
import feign.RequestTemplate;
import org.aopalliance.aop.Advice;
import org.aopalliance.intercept.MethodInterceptor;
import org.aopalliance.intercept.MethodInvocation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.config.SimpleRabbitListenerContainerFactory;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.boot.web.client.RestClientCustomizer;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.net.URI;
import java.net.http.HttpRequest;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;

class CorrelationAutoConfigurationTest {
    private static final String ID = "0b7e3b7a-1c1e-4c5e-9f0a-3d2b1a0c9e8f";
    private static final String EVENT_ID = "5a4c3b2a-1f0e-4d9c-8b7a-6f5e4d3c2b1a";

    private final ApplicationContextRunner context = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(CorrelationAutoConfiguration.class));

    @Configuration(proxyBeanMethods = false)
    static class ServiceRabbit {
        static final Advice RETRY = (MethodInterceptor) MethodInvocation::proceed;

        @Bean
        SimpleRabbitListenerContainerFactory rabbitListenerContainerFactory() {
            SimpleRabbitListenerContainerFactory factory = new SimpleRabbitListenerContainerFactory();
            factory.setAdviceChain(RETRY);
            return factory;
        }

        @Bean
        SimpleRabbitListenerContainerFactory withoutRetry() {
            return new SimpleRabbitListenerContainerFactory();
        }
    }

    @AfterEach
    void clear() {
        MDC.clear();
    }

    @Test
    void everyListenerFactoryGetsTheAdvice_outsideTheServicesOwnRetry() {
        context.withUserConfiguration(ServiceRabbit.class).run(started -> {
            assertThat(started.getBean("rabbitListenerContainerFactory", SimpleRabbitListenerContainerFactory.class)
                    .getAdviceChain()).satisfiesExactly(
                            first -> assertThat(first).isInstanceOf(CorrelationIdListenerAdvice.class),
                            second -> assertThat(second).isSameAs(ServiceRabbit.RETRY));
            assertThat(started.getBean("withoutRetry", SimpleRabbitListenerContainerFactory.class).getAdviceChain())
                    .singleElement().isInstanceOf(CorrelationIdListenerAdvice.class);
        });
    }

    @Test
    void aListenerRunsWithTheEnvelopesId_orItsEventId_andNeverWithAnUncheckedOne() throws Throwable {
        assertThat(idWhileHandling("{\"eventId\":\"" + EVENT_ID + "\",\"correlationId\":\"" + ID + "\"}"))
                .isEqualTo(ID);
        assertThat(idWhileHandling("{\"eventId\":\"" + EVENT_ID + "\",\"correlationId\":null}")).isEqualTo(EVENT_ID);
        assertThat(idWhileHandling("{\"eventId\":\"" + EVENT_ID + "\",\"correlationId\":\"a\\nb\"}"))
                .isEqualTo(EVENT_ID);
        assertThat(idWhileHandling("not json")).isNull();
        assertThat(idWhileHandling("")).isNull();
    }

    @Test
    void aFailingListenerLeavesNoIdOnTheThread() throws Throwable {
        MethodInvocation failing = invocation("{\"eventId\":\"" + EVENT_ID + "\"}");
        when(failing.proceed()).thenThrow(new IllegalStateException("boom"));

        assertThatThrownBy(() -> new CorrelationIdListenerAdvice().invoke(failing))
                .isInstanceOf(IllegalStateException.class);
        assertThat(CorrelationIds.current()).isEmpty();
    }

    @Test
    void outgoingCallsCarryTheId_andNoHeaderOutsideARequest() {
        context.run(started -> {
            RequestInterceptor feign = started.getBean(RequestInterceptor.class);
            RestClient.Builder builder = RestClient.builder();
            started.getBean(RestClientCustomizer.class).customize(builder);
            MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
            server.expect(header(CorrelationIds.HEADER, ID)).andRespond(withSuccess());
            server.expect(headerDoesNotExist(CorrelationIds.HEADER)).andRespond(withSuccess());
            RestClient client = builder.build();

            RequestTemplate inRequest = new RequestTemplate();
            try (CorrelationIds.Scope ignored = CorrelationIds.open(ID)) {
                feign.apply(inRequest);
                client.get().uri("http://user-service/x").retrieve().toBodilessEntity();
                assertThat(jdkRequest().headers().firstValue(CorrelationIds.HEADER)).contains(ID);
            }
            assertThat(inRequest.headers().get(CorrelationIds.HEADER)).containsExactly(ID);

            RequestTemplate inJob = new RequestTemplate();
            feign.apply(inJob);
            client.get().uri("http://user-service/x").retrieve().toBodilessEntity();
            assertThat(inJob.headers()).doesNotContainKey(CorrelationIds.HEADER);
            assertThat(jdkRequest().headers().firstValue(CorrelationIds.HEADER)).isEmpty();
            server.verify();
        });
    }

    @Test
    void theFilterRunsBeforeEverythingElse_andOnlyInAWebApplication() {
        new WebApplicationContextRunner().withConfiguration(AutoConfigurations.of(CorrelationAutoConfiguration.class))
                .run(started -> assertThat(started.getBean(FilterRegistrationBean.class).getOrder())
                        .isEqualTo(Ordered.HIGHEST_PRECEDENCE));
        context.run(started -> assertThat(started).doesNotHaveBean(FilterRegistrationBean.class));
    }

    @Test
    void theLogPatternPrintsTheId_unlessTheServiceChoseItsOwn() {
        MockEnvironment plain = new MockEnvironment();
        new CorrelationLogPattern().postProcessEnvironment(plain, null);
        assertThat(plain.getProperty("logging.pattern.correlation")).isEqualTo("[%X{correlationId:-}] ");

        MockEnvironment own = new MockEnvironment().withProperty("logging.pattern.correlation", "own");
        new CorrelationLogPattern().postProcessEnvironment(own, null);
        assertThat(own.getProperty("logging.pattern.correlation")).isEqualTo("own");
    }

    private static HttpRequest jdkRequest() {
        return CorrelationIds.forward(HttpRequest.newBuilder(URI.create("http://file-service/x"))).build();
    }

    private static String idWhileHandling(String body) throws Throwable {
        AtomicReference<String> id = new AtomicReference<>();
        MethodInvocation invocation = invocation(body);
        when(invocation.proceed()).thenAnswer(call -> {
            id.set(CorrelationIds.current().orElse(null));
            return null;
        });
        new CorrelationIdListenerAdvice().invoke(invocation);
        assertThat(CorrelationIds.current()).isEmpty();
        return id.get();
    }

    private static MethodInvocation invocation(String body) {
        MethodInvocation invocation = mock(MethodInvocation.class);
        when(invocation.getArguments()).thenReturn(
                new Object[] {null, new Message(body.getBytes(StandardCharsets.UTF_8))});
        return invocation;
    }
}
