package com.agricontract.product.infrastructure.web;

import com.agricontract.product.application.dto.CreateProductRequest;
import com.agricontract.product.application.dto.ProductResponse;
import com.agricontract.product.application.dto.UpdateProductRequest;
import com.agricontract.product.application.usecase.CreateProductUseCase;
import com.agricontract.product.application.usecase.GetProductUseCase;
import com.agricontract.product.application.usecase.UpdateProductUseCase;
import com.agricontract.product.common.exception.NotProductOwnerException;
import com.agricontract.product.common.exception.ProductNotFoundException;
import com.agricontract.product.infrastructure.config.SecurityConfig;
import com.agricontract.product.infrastructure.contract.FrozenSchemas;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Boundary of getProduct (public, unknown id 404) and updateProduct (SELLER, the caller from the gateway). */
@WebMvcTest(ProductController.class)
@Import(SecurityConfig.class)
@TestPropertySource(properties = {"gateway.internal-secret=gw-secret", "service.internal-secret=svc-secret"})
class ProductControllerTest {

    private static final String PRODUCT_ID = "3f9a1c2e-7b4d-4e8f-9a0b-1c2d3e4f5a6b";

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @MockBean private CreateProductUseCase createProductUseCase;
    @MockBean private UpdateProductUseCase updateProductUseCase;
    @MockBean private GetProductUseCase getProductUseCase;

    private static ProductResponse product(Integer cropYear, String harvestSeason, List<String> certifications) {
        return new ProductResponse(PRODUCT_ID, "Robusta Buôn Ma Thuột", "kg",
                "0b6f7a2e-5c1d-4f4e-9a51-2a8d3c1e9f01", List.of("https://cdn.example.com/p/1.jpg"),
                cropYear, harvestSeason, certifications);
    }

    @Test
    void anonymous_found_is200_withFrozenProductResponse() throws Exception {
        when(getProductUseCase.execute(PRODUCT_ID)).thenReturn(product(2026, "2025-2026", List.of("4C")));

        String body = mockMvc.perform(get("/api/v1/products/" + PRODUCT_ID).header("X-Gateway-Secret", "gw-secret"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.productId").value(PRODUCT_ID))
                .andReturn().getResponse().getContentAsString();

        FrozenSchemas.assertApiSchema(FrozenSchemas.SUPPLEMENTARY_API, "ProductResponse", objectMapper.readTree(body));
    }

    @Test
    void optionalFields_areSentAsNull() throws Exception {
        when(getProductUseCase.execute(PRODUCT_ID)).thenReturn(product(null, null, null));

        String body = mockMvc.perform(get("/api/v1/products/" + PRODUCT_ID).header("X-Gateway-Secret", "gw-secret"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cropYear").value(nullValue()))
                .andReturn().getResponse().getContentAsString();

        JsonNode json = objectMapper.readTree(body);
        assertThat(json.has("harvestSeason")).isTrue();
        assertThat(json.has("certifications")).isTrue();
        FrozenSchemas.assertApiSchema(FrozenSchemas.SUPPLEMENTARY_API, "ProductResponse", json);
    }

    @Test
    void unknownOrNonUuidId_is404() throws Exception {
        for (String id : new String[]{"9e8d7c6b-5a4f-4e3d-8c2b-1a0f9e8d7c6b", "not-a-uuid"}) {
            when(getProductUseCase.execute(id)).thenThrow(new ProductNotFoundException(id));

            mockMvc.perform(get("/api/v1/products/" + id).header("X-Gateway-Secret", "gw-secret"))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("PRODUCT_NOT_FOUND"));
        }
    }

    private static final String KEY = "0f0e0d0c-0b0a-4908-8706-050403020100";
    private static final String BODY = """
            {"name":"Robusta","unit":"kg","categoryId":"category-1","imageUrls":["https://cdn.example.com/p/2.jpg"]}""";

    private static MockHttpServletRequestBuilder as(MockHttpServletRequestBuilder request, String role, String body) {
        return request.header("X-Gateway-Secret", "gw-secret").header("X-User-Id", "seller-1")
                .header("X-User-Role", role).contentType(MediaType.APPLICATION_JSON).content(body);
    }

    private static MockHttpServletRequestBuilder update(String role, String body) {
        return as(put("/api/v1/products/" + PRODUCT_ID), role, body);
    }

    @Test
    void updateProduct_passesTheCallerAndKey_is200() throws Exception {
        when(updateProductUseCase.execute("seller-1", PRODUCT_ID, KEY, new UpdateProductRequest("Robusta", "kg",
                "category-1", List.of("https://cdn.example.com/p/2.jpg"), null, null, null)))
                .thenReturn(product(null, null, null));

        String body = mockMvc.perform(update("SELLER", BODY).header("Idempotency-Key", KEY))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();

        FrozenSchemas.assertApiSchema(FrozenSchemas.SUPPLEMENTARY_API, "ProductResponse", objectMapper.readTree(body));
    }

    @Test
    void updateProduct_notTheOwner_is403() throws Exception {
        when(updateProductUseCase.execute(any(), any(), any(), any())).thenThrow(new NotProductOwnerException());

        mockMvc.perform(update("SELLER", BODY).header("Idempotency-Key", KEY))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("NOT_PRODUCT_OWNER"));
    }

    @Test
    void updateProduct_otherRole_missingKey_orBadBody_neverReachesTheUseCase() throws Exception {
        mockMvc.perform(update("BUYER", BODY).header("Idempotency-Key", KEY)).andExpect(status().isForbidden());
        mockMvc.perform(update("SELLER", BODY)).andExpect(status().isBadRequest());
        for (String bad : List.of(
                BODY.replace("[\"https://cdn.example.com/p/2.jpg\"]", "[]"),
                BODY.replace("\"Robusta\"", "\" \""),
                BODY.replace("\"unit\"", "\"sellerOrganizationId\":\"org-9\",\"unit\""))) {
            mockMvc.perform(update("SELLER", bad).header("Idempotency-Key", KEY)).andExpect(status().isBadRequest());
        }
        verifyNoInteractions(updateProductUseCase);
    }

    @Test
    void theOldImagesEndpointIsGone() throws Exception {
        mockMvc.perform(as(put("/api/v1/products/" + PRODUCT_ID + "/images"), "SELLER",
                "{\"imageUrls\":[\"https://cdn.example.com/p/2.jpg\"]}")).andExpect(status().isNotFound());
    }

    @Test
    void createProduct_passesTheCaller() throws Exception {
        when(createProductUseCase.execute(eq("seller-1"), any(CreateProductRequest.class)))
                .thenReturn(product(null, null, null));

        mockMvc.perform(as(post("/api/v1/products"), "SELLER", BODY)).andExpect(status().isCreated());

        verify(createProductUseCase).execute(eq("seller-1"), any(CreateProductRequest.class));
    }
}
