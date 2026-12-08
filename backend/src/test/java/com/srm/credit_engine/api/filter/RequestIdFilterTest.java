package com.srm.credit_engine.api.filter;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class RequestIdFilterTest {

    private final RequestIdFilter filter = new RequestIdFilter();

    @Test
    void generatesAnIdVisibleInMdcDuringTheRequestAndInTheResponse() throws Exception {
        AtomicReference<String> seenInMdc = new AtomicReference<>();
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(new MockHttpServletRequest(), response,
                (req, res) -> seenInMdc.set(MDC.get(RequestIdFilter.MDC_KEY)));

        assertThat(seenInMdc.get()).isNotBlank();
        assertThat(response.getHeader(RequestIdFilter.HEADER)).isEqualTo(seenInMdc.get());
        assertThat(MDC.get(RequestIdFilter.MDC_KEY)).as("MDC must be cleared for the next request").isNull();
    }

    @Test
    void reusesASafeClientId() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(RequestIdFilter.HEADER, "mesa-42.retry_1");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, (req, res) -> { });

        assertThat(response.getHeader(RequestIdFilter.HEADER)).isEqualTo("mesa-42.retry_1");
    }

    @Test
    void replacesAnUnsafeClientIdInsteadOfLoggingIt() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(RequestIdFilter.HEADER, "abc\n{\"level\":\"ERROR\",\"message\":\"forged\"}");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, (req, res) -> { });

        assertThat(response.getHeader(RequestIdFilter.HEADER))
                .doesNotContain("forged")
                .matches("[0-9a-f-]{36}");
    }

    @Test
    void clearsMdcEvenWhenTheRequestFails() {
        try {
            filter.doFilter(new MockHttpServletRequest(), new MockHttpServletResponse(), (req, res) -> {
                throw new IllegalStateException("boom");
            });
        } catch (Exception expected) {
            // a falha em si não interessa aqui
        }

        assertThat(MDC.get(RequestIdFilter.MDC_KEY)).isNull();
    }
}
