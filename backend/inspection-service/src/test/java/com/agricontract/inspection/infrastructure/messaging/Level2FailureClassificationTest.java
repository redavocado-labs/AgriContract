package com.agricontract.inspection.infrastructure.messaging;

import static org.assertj.core.api.Assertions.*;
import com.agricontract.inspection.application.exception.*;
import com.agricontract.inspection.infrastructure.config.AssignmentRabbitConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.dao.TransientDataAccessResourceException;

class Level2FailureClassificationTest {
    @Test void unknownOrganisationAndMalformedPayloadAreNonRetryableButTransientDatabaseFailureRetries() {
        var policy=AssignmentRabbitConfiguration.deliveryRetryPolicy();
        for (RuntimeException failure : new RuntimeException[]{new UnknownLevel2OrganisationException(),new InvalidEventPayloadException("malformed")}) {
            var context=policy.open(null);policy.registerThrowable(context,failure);
            assertThat(policy.canRetry(context)).isFalse();policy.close(context);
        }
        var context=policy.open(null);policy.registerThrowable(context,new TransientDataAccessResourceException("temporary"));
        assertThat(policy.canRetry(context)).isTrue();policy.close(context);
    }
}
