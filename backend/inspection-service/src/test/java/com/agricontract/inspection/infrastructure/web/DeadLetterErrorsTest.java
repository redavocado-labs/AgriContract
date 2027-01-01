package com.agricontract.inspection.infrastructure.web;

import com.agricontract.eventing.deadletter.DeadLetterController;
import com.agricontract.eventing.deadletter.DeadLetterQueues;
import com.agricontract.eventing.deadletter.DeadLetters;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class DeadLetterErrorsTest {
    @Test
    void sharedControllerErrorsUseTheSharedEnvelope() throws Exception {
        var letters = mock(DeadLetters.class);
        var queues = new DeadLetterQueues("inspection", List.of("staff"), Set.of("staff"), "staff");
        var mvc = MockMvcBuilders.standaloneSetup(new DeadLetterController(letters, queues))
                .setControllerAdvice(new DeadLetterErrors()).build();
        mvc.perform(get("/api/v1/admin/dlq/other/messages").with(request -> {
            request.addUserRole("OPERATOR");
            return request;
        })).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("NOT_FOUND"));
        mvc.perform(get("/api/v1/admin/dlq/inspection/messages").param("page", "-1").with(request -> {
            request.addUserRole("OPERATOR");
            return request;
        })).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }
}
