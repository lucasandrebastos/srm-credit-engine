package com.srm.credit_engine.api.error;

import com.srm.credit_engine.domain.exception.FxProviderUnavailableException;
import com.srm.credit_engine.domain.exception.FxRateUnavailableException;
import com.srm.credit_engine.domain.exception.IdempotencyConflictException;
import com.srm.credit_engine.domain.exception.ReceivableAlreadySettledException;
import com.srm.credit_engine.domain.exception.ReceivableNotFoundException;
import java.net.URI;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.TreeMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * Todas as respostas de erro seguem RFC 7807 (application/problem+json). A classe base já converte
 * os erros do próprio Spring MVC (body ilegível, header obrigatório ausente, validação de @Valid).
 * Nenhum erro de negócio vira 500; o que chega ao 500 é bug, e o detalhe interno fica só no log.
 */
@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    /** Bean Validation: devolve todos os campos inválidos, não só "Invalid request content". */
    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(
            MethodArgumentNotValidException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        ProblemDetail problem = problem(HttpStatus.BAD_REQUEST, "invalid-request", "Invalid request",
                "One or more fields are invalid");
        Map<String, String> errors = new TreeMap<>();
        ex.getBindingResult().getFieldErrors()
                .forEach(error -> errors.putIfAbsent(error.getField(), error.getDefaultMessage()));
        problem.setProperty("errors", errors);
        return handleExceptionInternal(ex, problem, headers, status, request);
    }

    @ExceptionHandler(IllegalArgumentException.class)
    ProblemDetail handleInvalidInput(IllegalArgumentException ex) {
        return problem(HttpStatus.BAD_REQUEST, "invalid-request", "Invalid request", ex.getMessage());
    }

    @ExceptionHandler({ReceivableNotFoundException.class, NoSuchElementException.class})
    ProblemDetail handleNotFound(RuntimeException ex) {
        return problem(HttpStatus.NOT_FOUND, "not-found", "Resource not found", ex.getMessage());
    }

    @ExceptionHandler(ReceivableAlreadySettledException.class)
    ProblemDetail handleAlreadySettled(ReceivableAlreadySettledException ex) {
        return problem(HttpStatus.CONFLICT, "receivable-already-settled", "Receivable already settled",
                ex.getMessage());
    }

    /** 422, não 409: mesma chave com outro pedido (draft IETF do header Idempotency-Key). */
    @ExceptionHandler(IdempotencyConflictException.class)
    ProblemDetail handleIdempotencyConflict(IdempotencyConflictException ex) {
        return problem(HttpStatus.UNPROCESSABLE_CONTENT, "idempotency-key-reused", "Idempotency key reused",
                ex.getMessage());
    }

    /** 503: condição operacional temporária (taxa ausente/velha); BRL continua disponível. */
    @ExceptionHandler(FxRateUnavailableException.class)
    ProblemDetail handleFxRateUnavailable(FxRateUnavailableException ex) {
        return problem(HttpStatus.SERVICE_UNAVAILABLE, "fx-rate-unavailable", "FX rate unavailable",
                ex.getMessage());
    }

    @ExceptionHandler(FxProviderUnavailableException.class)
    ProblemDetail handleFxProviderUnavailable(FxProviderUnavailableException ex) {
        log.warn("FX provider unavailable", ex);
        return problem(HttpStatus.SERVICE_UNAVAILABLE, "fx-provider-unavailable", "FX provider unavailable",
                "The FX quote provider did not return a valid quote; try again later");
    }

    @ExceptionHandler(Exception.class)
    ProblemDetail handleUnexpected(Exception ex) {
        log.error("Unhandled error", ex);
        return problem(HttpStatus.INTERNAL_SERVER_ERROR, "internal-error", "Internal error",
                "An unexpected error occurred");
    }

    private static ProblemDetail problem(HttpStatus status, String code, String title, String detail) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setType(URI.create("urn:srm:problem:" + code));
        problem.setTitle(title);
        return problem;
    }
}
