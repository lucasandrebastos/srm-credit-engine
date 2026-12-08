package com.srm.credit_engine.api.error;

import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.srm.credit_engine.domain.exception.FxProviderUnavailableException;
import com.srm.credit_engine.domain.exception.FxRateUnavailableException;
import com.srm.credit_engine.domain.exception.IdempotencyConflictException;
import com.srm.credit_engine.domain.exception.ReceivableAlreadySettledException;
import com.srm.credit_engine.domain.exception.ReceivableNotFoundException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

/** Contrato HTTP dos erros: status semântico e corpo RFC 7807, sem vazar detalhe interno. */
class GlobalExceptionHandlerTest {

    @RestController
    static class ThrowingController {

        @GetMapping("/invalid")
        void invalid() {
            throw new IllegalArgumentException("faceValue must be greater than zero");
        }

        @GetMapping("/not-found")
        void notFound() {
            throw new ReceivableNotFoundException(42L);
        }

        @GetMapping("/already-settled")
        void alreadySettled() {
            throw new ReceivableAlreadySettledException(42L);
        }

        @GetMapping("/key-reused")
        void keyReused() {
            throw new IdempotencyConflictException("abc-123");
        }

        @GetMapping("/fx-rate-stale")
        void fxRateStale() {
            throw new FxRateUnavailableException("Latest USD/BRL rate is older than PT24H");
        }

        @GetMapping("/fx-provider-down")
        void fxProviderDown() {
            throw new FxProviderUnavailableException("after 3 attempts",
                    new IllegalStateException("upstream host fx.internal:8443 refused"));
        }

        @GetMapping("/bug")
        void bug() {
            throw new IllegalStateException("connection string jdbc:postgresql://secret-host");
        }

        @GetMapping("/requires-header")
        void requiresHeader(@RequestHeader("Idempotency-Key") String key) {
        }
    }

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(new ThrowingController())
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    void unusableFxRateIsServiceUnavailable() throws Exception {
        mockMvc.perform(get("/fx-rate-stale"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.type").value("urn:srm:problem:fx-rate-unavailable"))
                .andExpect(jsonPath("$.detail").value("Latest USD/BRL rate is older than PT24H"));
    }

    @Test
    void fxProviderOutageIsServiceUnavailableWithoutLeakingUpstreamDetails() throws Exception {
        mockMvc.perform(get("/fx-provider-down"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.type").value("urn:srm:problem:fx-provider-unavailable"))
                .andExpect(content().string(not(containsString("fx.internal"))));
    }

    @Test
    void invalidInputIsBadRequest() throws Exception {
        mockMvc.perform(get("/invalid"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.type").value("urn:srm:problem:invalid-request"))
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.detail").value("faceValue must be greater than zero"));
    }

    @Test
    void unknownReceivableIsNotFound() throws Exception {
        mockMvc.perform(get("/not-found"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.type").value("urn:srm:problem:not-found"));
    }

    @Test
    void alreadySettledReceivableIsConflict() throws Exception {
        mockMvc.perform(get("/already-settled"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.type").value("urn:srm:problem:receivable-already-settled"));
    }

    @Test
    void reusedIdempotencyKeyIsUnprocessable() throws Exception {
        mockMvc.perform(get("/key-reused"))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.type").value("urn:srm:problem:idempotency-key-reused"));
    }

    @Test
    void unexpectedErrorIsInternalErrorWithoutLeakingDetails() throws Exception {
        mockMvc.perform(get("/bug"))
                .andExpect(status().isInternalServerError())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value("An unexpected error occurred"))
                .andExpect(content().string(not(containsString("secret-host"))));
    }

    @Test
    void missingRequiredHeaderIsBadRequestProblem() throws Exception {
        mockMvc.perform(get("/requires-header"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail", containsString("Idempotency-Key")));
    }
}
