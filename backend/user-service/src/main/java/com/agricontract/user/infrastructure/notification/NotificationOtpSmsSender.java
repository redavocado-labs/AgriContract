package com.agricontract.user.infrastructure.notification;

import com.agricontract.user.application.exception.VerificationSmsNotSentException;
import com.agricontract.user.application.port.OtpSmsSender;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.time.Instant;

/**
 * POST /internal/v1/notifications/otp-sms (golden-flow-api.yaml OtpSmsRequest, D141). Same timeouts and rules as
 * {@link NotificationVerificationEmailSender}: no retry (a second attempt is a new request with a new code), and logs
 * carry the requestId only, never the code or the number.
 */
@Component
@Slf4j
public class NotificationOtpSmsSender implements OtpSmsSender {
    static final String PATH = "/internal/v1/notifications/otp-sms";
    static final int CONNECT_TIMEOUT_MS = 1000;
    static final int READ_TIMEOUT_MS = 5000;

    private final RestClient restClient;

    public NotificationOtpSmsSender(RestClient.Builder builder,
                                    @Value("${notification-service.url}") String baseUrl,
                                    @Value("${service.internal-secret}") String internalSecret) {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(CONNECT_TIMEOUT_MS);
        requestFactory.setReadTimeout(READ_TIMEOUT_MS);
        this.restClient = builder.clone()
                .baseUrl(baseUrl)
                .requestFactory(requestFactory)
                .defaultHeader("X-Internal-Secret", internalSecret)
                .build();
    }

    @Override
    public void send(String requestId, String userId, String recipientPhone, String code, Instant expiresAt,
                     Purpose purpose) {
        try {
            restClient.post()
                    .uri(PATH)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(new OtpSmsBody(requestId, userId, recipientPhone, code, expiresAt.toString(), purpose.name()))
                    .retrieve()
                    .toBodilessEntity();
        } catch (RestClientException e) {
            log.warn("Verification SMS {} not sent: {}", requestId, e.getClass().getSimpleName());
            throw new VerificationSmsNotSentException("notification-service did not accept the SMS", e);
        }
    }

    record OtpSmsBody(String requestId, String recipientUserId, String recipientPhone, String otpCode,
                      String expiresAt, String purpose) {
        @Override
        public String toString() {
            return "OtpSmsBody[requestId=" + requestId + "]";
        }
    }
}
