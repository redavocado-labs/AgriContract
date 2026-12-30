package com.agricontract.product.infrastructure.web;

import com.agricontract.product.application.dto.ProductImageAccepted;
import com.agricontract.product.application.dto.ProductImageContent;
import com.agricontract.product.application.dto.ProductImageUpload;
import com.agricontract.product.application.usecase.GetProductImageUseCase;
import com.agricontract.product.application.usecase.UploadProductImageUseCase;
import com.agricontract.product.common.exception.ProductImageNotFoundException;
import com.agricontract.product.common.exception.ProductImageTooLargeException;
import com.agricontract.product.infrastructure.config.SecurityConfig;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.io.ByteArrayInputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Boundary of uploadProductImage (SELLER, raw body) and getProductImage (public, cacheable). */
@WebMvcTest(ProductImageController.class)
@Import(SecurityConfig.class)
@TestPropertySource(properties = {"gateway.internal-secret=gw-secret", "service.internal-secret=svc-secret"})
class ProductImageControllerTest {

    private static final String IMAGE_ID = "3f9a1c2e-7b4d-4e8f-9a0b-1c2d3e4f5a6b";
    private static final String KEY = "0f0e0d0c-0b0a-4908-8706-050403020100";

    @Autowired private MockMvc mockMvc;
    @MockBean private UploadProductImageUseCase uploadProductImageUseCase;
    @MockBean private GetProductImageUseCase getProductImageUseCase;

    private static MockHttpServletRequestBuilder upload(String role) {
        return post("/api/v1/product-images").header("X-Gateway-Secret", "gw-secret").header("X-User-Id", "seller-1")
                .header("X-User-Role", role).header("Idempotency-Key", KEY).contentType("image/png")
                .content(new byte[]{1, 2, 3});
    }

    @Test
    void seller_uploadsTheRawBody_is202() throws Exception {
        String url = "http://localhost:8080/api/v1/product-images/" + IMAGE_ID;
        when(uploadProductImageUseCase.execute(any())).thenReturn(new ProductImageAccepted(IMAGE_ID, url, "PROCESSING"));

        mockMvc.perform(upload("SELLER")).andExpect(status().isAccepted())
                .andExpect(content().json("{\"imageId\":\"" + IMAGE_ID + "\",\"imageUrl\":\"" + url
                        + "\",\"status\":\"PROCESSING\"}", true));

        ArgumentCaptor<ProductImageUpload> sent = ArgumentCaptor.forClass(ProductImageUpload.class);
        verify(uploadProductImageUseCase).execute(sent.capture());
        assertThat(sent.getValue().sellerId()).isEqualTo("seller-1");
        assertThat(sent.getValue().idempotencyKey()).isEqualTo(KEY);
        assertThat(sent.getValue().contentType()).startsWith("image/png");
        assertThat(sent.getValue().contentLength()).isEqualTo(3);
    }

    @Test
    void otherRoles_andAnonymous_cannotUpload() throws Exception {
        mockMvc.perform(upload("BUYER")).andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/product-images").header("X-Gateway-Secret", "gw-secret")
                .contentType("image/png").content(new byte[]{1})).andExpect(status().is4xxClientError());
        verifyNoInteractions(uploadProductImageUseCase);
    }

    @Test
    void refusedUploads_areTheContractsStatuses() throws Exception {
        when(uploadProductImageUseCase.execute(any())).thenThrow(new IllegalArgumentException("not an image"));
        mockMvc.perform(upload("SELLER")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));

        reset(uploadProductImageUseCase);
        when(uploadProductImageUseCase.execute(any())).thenThrow(new ProductImageTooLargeException());
        mockMvc.perform(upload("SELLER")).andExpect(status().isPayloadTooLarge())
                .andExpect(jsonPath("$.code").value("FILE_TOO_LARGE"));
    }

    @Test
    void anonymous_readsAReadyImage_cacheableForever() throws Exception {
        when(getProductImageUseCase.execute(IMAGE_ID)).thenReturn(new ProductImageContent("image/png", 3,
                new ByteArrayInputStream(new byte[]{1, 2, 3})));

        mockMvc.perform(get("/api/v1/product-images/" + IMAGE_ID).header("X-Gateway-Secret", "gw-secret"))
                .andExpect(status().isOk())
                .andExpect(content().contentType("image/png"))
                .andExpect(content().bytes(new byte[]{1, 2, 3}))
                .andExpect(header().string("Cache-Control", "max-age=31536000, public, immutable"))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"));
    }

    @Test
    void imageThatIsNotReady_is404_andNotCached() throws Exception {
        when(getProductImageUseCase.execute(IMAGE_ID)).thenThrow(new ProductImageNotFoundException());

        mockMvc.perform(get("/api/v1/product-images/" + IMAGE_ID).header("X-Gateway-Secret", "gw-secret"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("PRODUCT_IMAGE_NOT_FOUND"))
                .andExpect(header().string("Cache-Control", not(containsString("public"))));
    }
}
