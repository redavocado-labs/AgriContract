package com.agricontract.user.infrastructure.web;

import com.agricontract.user.application.dto.RepresentativeRequestCommand;
import com.agricontract.user.application.usecase.SubmitRepresentativeRequestUseCase;
import com.agricontract.user.infrastructure.config.SecurityConfig;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// submitRepresentativeRequest (#836): public through the gateway, no principal, multipart with the signed letter.
@WebMvcTest(PublicOrganizationController.class)
@Import(SecurityConfig.class)
@TestPropertySource(properties = {
        "gateway.internal-secret=test-gateway-secret",
        "service.internal-secret=test-internal-secret"
})
class PublicOrganizationControllerTest {

    private static final String PATH = "/api/v1/public/organizations/representative-requests";

    @Autowired private MockMvc mockMvc;

    @MockBean private SubmitRepresentativeRequestUseCase submit;

    @Test
    void anonymousRequestThroughTheGateway_is202_andCarriesBothFiles() throws Exception {
        mockMvc.perform(multipart(PATH)
                        .file(new MockMultipartFile("letter", "letter.pdf", "application/pdf", "pdf".getBytes()))
                        .file(new MockMultipartFile("identityDocument", "id.png", "image/png", "png".getBytes()))
                        .param("taxCode", "0312345678").param("representativeName", "Nguyễn Văn Hùng")
                        .param("contact", "hung@example.com").param("requestType", "REVOKE_AUTHORIZATION")
                        .param("noticeToken", "tok")
                        .header("X-Gateway-Secret", "test-gateway-secret"))
                .andExpect(status().isAccepted());

        ArgumentCaptor<RepresentativeRequestCommand> command = ArgumentCaptor.forClass(RepresentativeRequestCommand.class);
        verify(submit).execute(command.capture());
        assertThat(command.getValue().letter().contentType()).isEqualTo("application/pdf");
        assertThat(command.getValue().identityDocument().size()).isEqualTo(3);
        assertThat(command.getValue().noticeToken()).isEqualTo("tok");
    }

    @Test
    void withoutTheLetter_is400_andWithoutTheGatewaySecret_403() throws Exception {
        mockMvc.perform(multipart(PATH)
                        .param("taxCode", "0312345678").param("representativeName", "Hùng")
                        .param("contact", "hung@example.com").param("requestType", "REVOKE_AUTHORIZATION")
                        .header("X-Gateway-Secret", "test-gateway-secret"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        mockMvc.perform(multipart(PATH)
                        .file(new MockMultipartFile("letter", "letter.pdf", "application/pdf", "pdf".getBytes()))
                        .param("taxCode", "0312345678").param("representativeName", "Hùng")
                        .param("contact", "hung@example.com").param("requestType", "REVOKE_AUTHORIZATION"))
                .andExpect(status().isForbidden());
        verifyNoInteractions(submit);
    }
}
