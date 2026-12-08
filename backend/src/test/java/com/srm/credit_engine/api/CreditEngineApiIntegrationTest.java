package com.srm.credit_engine.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.matchesPattern;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static com.srm.credit_engine.support.PostgresIntegrationTest.TEST_MAX_RATE_AGE;

import com.jayway.jsonpath.JsonPath;
import com.srm.credit_engine.api.filter.RequestIdFilter;
import com.srm.credit_engine.application.port.out.FxRateProvider;
import com.srm.credit_engine.support.IntegrationTestConfig;
import com.srm.credit_engine.support.MutableClock;
import com.srm.credit_engine.support.PostgresIntegrationTest;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/**
 * Contrato HTTP de ponta a ponta (controller → use case → PostgreSQL): status semânticos,
 * Location, Problem Details e dinheiro serializado como string. Relógio fixo em 2026-12-07.
 */
@ExtendWith(OutputCaptureExtension.class)
class CreditEngineApiIntegrationTest extends PostgresIntegrationTest {

    private static final String DUE_IN_3_MONTHS = "2027-03-07";
    private static final AtomicLong FX_SEQUENCE = new AtomicLong();

    @Autowired
    private WebApplicationContext context;
    @Autowired
    private FxRateProvider fxRateProvider;
    @Autowired
    private MutableClock clock;

    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        // webAppContextSetup não registra filtros sozinho: o RequestIdFilter entra explicitamente.
        mvc = MockMvcBuilders.webAppContextSetup(context)
                .addFilters(context.getBean(RequestIdFilter.class))
                .build();
        clock.setInstant(IntegrationTestConfig.BASE_INSTANT);
        // Banco compartilhado entre classes: esta taxa é deliberadamente mais antiga que as das outras
        // classes, para não virar a "vigente" que elas conferem por id. Todas usam 5.4321.
        fxRateProvider.registerRate("USD", "BRL", new BigDecimal("5.4321"),
                IntegrationTestConfig.BASE_INSTANT.minus(Duration.ofDays(30))
                        .plusMillis(FX_SEQUENCE.incrementAndGet()));
    }

    // ---------- recebíveis ----------

    @Test
    void registerReceivableReturns201WithLocationAndMoneyAsString() throws Exception {
        String body = registerReceivable("100000.00", DUE_IN_3_MONTHS)
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", matchesPattern(
                        ".*/api/v1/receivables/\\d+$")))
                .andExpect(jsonPath("$.faceValue").value("100000.00"))
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andReturn().getResponse().getContentAsString();

        long id = idFrom(body, "$.id");
        mvc.perform(get("/api/v1/receivables/{id}", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.dueDate").value(DUE_IN_3_MONTHS));
    }

    @Test
    void registerReceivableReportsEveryInvalidField() throws Exception {
        mvc.perform(post("/api/v1/receivables").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"assignorName\":\" \",\"faceValue\":\"10.001\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.type").value("urn:srm:problem:invalid-request"))
                .andExpect(jsonPath("$.errors.assignorName").exists())
                .andExpect(jsonPath("$.errors.type").exists())
                .andExpect(jsonPath("$.errors.faceValue").exists())
                .andExpect(jsonPath("$.errors.dueDate").exists());
    }

    @Test
    void registerReceivableRejectsUnknownTypeAs400() throws Exception {
        mvc.perform(post("/api/v1/receivables").contentType(MediaType.APPLICATION_JSON)
                        .content(receivableJson("CRYPTO", "1000.00", DUE_IN_3_MONTHS)))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
    }

    @Test
    void registerReceivableRejectsDueDateOnOperationDate() throws Exception {
        registerReceivable("1000.00", "2026-12-07")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.type").value("urn:srm:problem:invalid-request"));
    }

    @Test
    void unknownReceivableReturns404() throws Exception {
        mvc.perform(get("/api/v1/receivables/{id}", Long.MAX_VALUE))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.type").value("urn:srm:problem:not-found"));
    }

    // ---------- simulação ----------

    @Test
    void simulationReproducesGoldenCasesC1AndC3() throws Exception {
        mvc.perform(post("/api/v1/simulations").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"faceValue":"100000.00","type":"DUPLICATA_MERCANTIL",
                                 "dueDate":"%s","paymentCurrency":"USD"}""".formatted(DUE_IN_3_MONTHS)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.termMonths").value(3))
                // string, não número: jsonPath compararia Double com String e falharia
                .andExpect(jsonPath("$.presentValue").value("92859.94"))
                .andExpect(jsonPath("$.discountAmount").value("7140.06"))
                .andExpect(jsonPath("$.convertedPresentValue").value("17094.67"));
    }

    @Test
    void simulationRejectsUnsupportedCurrency() throws Exception {
        mvc.perform(post("/api/v1/simulations").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"faceValue":"100000.00","type":"DUPLICATA_MERCANTIL",
                                 "dueDate":"%s","paymentCurrency":"EUR"}""".formatted(DUE_IN_3_MONTHS)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.paymentCurrency").value("must be BRL or USD"));
    }

    // ---------- liquidação ----------

    @Test
    void settlementLifecycleFollowsIdempotencySemantics() throws Exception {
        long receivableId = createReceivable();
        String key = UUID.randomUUID().toString();

        MockHttpServletResponse created = settle(key, receivableId, "BRL")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.settledAmount").value("92859.94"))
                .andExpect(jsonPath("$.termMonths").value(3))
                .andReturn().getResponse();
        long settlementId = idFrom(created.getContentAsString(), "$.settlementId");
        assertThat(created.getHeader("Location")).endsWith("/api/v1/settlements/" + settlementId);

        // retry com mesma chave e mesmo pedido → replay, 200, mesma liquidação
        settle(key, receivableId, "BRL")
                .andExpect(status().isOk())
                .andExpect(header().doesNotExist("Location"))
                .andExpect(jsonPath("$.settlementId").value(settlementId));

        // mesma chave, outro pedido → 422
        settle(key, receivableId, "USD")
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.type").value("urn:srm:problem:idempotency-key-reused"));

        // nova chave para recebível já liquidado → 409
        settle(UUID.randomUUID().toString(), receivableId, "BRL")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.type").value("urn:srm:problem:receivable-already-settled"));

        mvc.perform(get("/api/v1/settlements/{id}", settlementId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.receivableId").value(receivableId))
                .andExpect(jsonPath("$.presentValueBrl").value("92859.94"));
        mvc.perform(get("/api/v1/receivables/{id}", receivableId))
                .andExpect(jsonPath("$.status").value("SETTLED"));
    }

    @Test
    void settlementInUsdReturnsGoldenCaseC3AndTheFxRateUsed() throws Exception {
        settle(UUID.randomUUID().toString(), createReceivable(), "USD")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.paymentCurrency").value("USD"))
                .andExpect(jsonPath("$.fxRateUsed").value("5.432100"))
                .andExpect(jsonPath("$.fxRateId").isNumber())
                .andExpect(jsonPath("$.settledAmount").value("17094.67"));
    }

    @Test
    void settlementRequiresIdempotencyKeyHeader() throws Exception {
        mvc.perform(post("/api/v1/settlements").contentType(MediaType.APPLICATION_JSON)
                        .content(settleJson(createReceivable(), "BRL")))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
    }

    @Test
    void settlementRejectsIdempotencyKeyLongerThan128Characters() throws Exception {
        settle("k".repeat(129), createReceivable(), "BRL")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.type").value("urn:srm:problem:invalid-request"));
    }

    @Test
    void unknownSettlementReturns404() throws Exception {
        mvc.perform(get("/api/v1/settlements/{id}", Long.MAX_VALUE))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.type").value("urn:srm:problem:not-found"));
    }

    // ---------- extrato ----------

    @Test
    void statementReturnsFilteredPageWithMoneyAsString() throws Exception {
        String receivable = registerReceivable("100000.00", DUE_IN_3_MONTHS)
                .andReturn().getResponse().getContentAsString();
        String assignor = JsonPath.read(receivable, "$.assignorName");
        settle(UUID.randomUUID().toString(), idFrom(receivable, "$.id"), "BRL")
                .andExpect(status().isCreated());

        mvc.perform(get("/api/v1/settlements")
                        .param("assignor", assignor)
                        .param("currency", "BRL")
                        .param("from", "2026-12-07")
                        .param("to", "2026-12-07"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.totalPages").value(1))
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(20))
                .andExpect(jsonPath("$.content[0].assignorName").value(assignor))
                .andExpect(jsonPath("$.content[0].settledAmount").value("92859.94"))
                .andExpect(jsonPath("$.content[0].settledAt").value("2026-12-07T16:00:00Z"));
    }

    @Test
    void statementRejectsInvalidFiltersAs400() throws Exception {
        mvc.perform(get("/api/v1/settlements").param("from", "2026-12-08").param("to", "2026-12-01"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.type").value("urn:srm:problem:invalid-request"));
        mvc.perform(get("/api/v1/settlements").param("size", "500"))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/settlements").param("from", "07/12/2026"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
    }

    // ---------- câmbio: integração e política de queda ----------

    @Test
    void fxRefreshRegistersTheProviderQuote() throws Exception {
        // Relógio no passado: a taxa gravada não pode virar a "vigente" das outras classes de teste.
        clock.setInstant(IntegrationTestConfig.BASE_INSTANT.minus(Duration.ofDays(90)));

        mvc.perform(post("/api/v1/fx-rates/refresh"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.baseCurrency").value("USD"))
                .andExpect(jsonPath("$.quoteCurrency").value("BRL"))
                .andExpect(jsonPath("$.rate").value("5.4321"))
                .andExpect(jsonPath("$.validFrom").value("2026-09-08T16:00:00Z"));
    }

    @Test
    void staleRateBlocksUsdWithoutPartialStateWhileBrlKeepsWorking() throws Exception {
        // Toda taxa registrada fica mais velha que a janela de tolerância dos testes.
        clock.setInstant(IntegrationTestConfig.BASE_INSTANT.plus(Duration.parse(TEST_MAX_RATE_AGE)).plus(Duration.ofDays(1)));
        String farDueDate = "2040-01-01";
        String simulation = """
                {"faceValue":"100000.00","type":"DUPLICATA_MERCANTIL","dueDate":"%s","paymentCurrency":"%s"}""";

        mvc.perform(post("/api/v1/simulations").contentType(MediaType.APPLICATION_JSON)
                        .content(simulation.formatted(farDueDate, "USD")))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.type").value("urn:srm:problem:fx-rate-unavailable"));
        mvc.perform(post("/api/v1/simulations").contentType(MediaType.APPLICATION_JSON)
                        .content(simulation.formatted(farDueDate, "BRL")))
                .andExpect(status().isOk());

        String receivable = registerReceivable("100000.00", farDueDate)
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        long receivableId = idFrom(receivable, "$.id");

        settle(UUID.randomUUID().toString(), receivableId, "USD")
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.type").value("urn:srm:problem:fx-rate-unavailable"));
        mvc.perform(get("/api/v1/receivables/{id}", receivableId))
                .andExpect(jsonPath("$.status").value("PENDING"));
    }

    // ---------- observabilidade ----------

    @Test
    void requestIdIsReturnedAndCorrelatesTheSettlementLog(CapturedOutput output) throws Exception {
        String requestId = "trace-" + UUID.randomUUID();
        mvc.perform(post("/api/v1/settlements").contentType(MediaType.APPLICATION_JSON)
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .header(RequestIdFilter.HEADER, requestId)
                        .content(settleJson(createReceivable(), "BRL")))
                .andExpect(status().isCreated())
                .andExpect(header().string(RequestIdFilter.HEADER, requestId));

        assertThat(output.getOut().lines()
                .filter(line -> line.contains("Settlement created"))
                .filter(line -> line.contains("\"requestId\":\"" + requestId + "\"")))
                .as("the settlement log line must carry the request id from the MDC")
                .hasSize(1);
    }

    // ---------- OpenAPI ----------

    @Test
    void openApiDocumentsEndpointsAndMoneyAsDecimalString() throws Exception {
        mvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['/api/v1/settlements'].post").exists())
                .andExpect(jsonPath("$.paths['/api/v1/simulations'].post").exists())
                .andExpect(jsonPath("$.paths['/api/v1/receivables'].post").exists())
                .andExpect(jsonPath("$.components.schemas.SettlementResult.properties.settledAmount.type")
                        .value("string"));
    }

    // ---------- helpers ----------

    private long createReceivable() throws Exception {
        String body = registerReceivable("100000.00", DUE_IN_3_MONTHS)
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return idFrom(body, "$.id");
    }

    private ResultActions registerReceivable(String faceValue, String dueDate) throws Exception {
        return mvc.perform(post("/api/v1/receivables").contentType(MediaType.APPLICATION_JSON)
                .content(receivableJson("DUPLICATA_MERCANTIL", faceValue, dueDate)));
    }

    private ResultActions settle(String key, long receivableId, String currency) throws Exception {
        return mvc.perform(post("/api/v1/settlements").contentType(MediaType.APPLICATION_JSON)
                .header("Idempotency-Key", key)
                .content(settleJson(receivableId, currency)));
    }

    private static String receivableJson(String type, String faceValue, String dueDate) {
        return """
                {"assignorName":"Cedente %s","type":"%s","faceValue":"%s","dueDate":"%s"}"""
                .formatted(UUID.randomUUID(), type, faceValue, dueDate);
    }

    private static String settleJson(long receivableId, String currency) {
        return """
                {"receivableId":%d,"paymentCurrency":"%s"}""".formatted(receivableId, currency);
    }

    private static long idFrom(String json, String path) {
        return JsonPath.<Number>read(json, path).longValue();
    }
}
