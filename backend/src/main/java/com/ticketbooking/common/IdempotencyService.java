package com.ticketbooking.common;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ticketbooking.domain.exception.IdempotencyConflictException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Optional;

@Service
public class IdempotencyService {

    private final IdempotencyRecordRepository repository;
    private final ObjectMapper objectMapper;

    public IdempotencyService(
            IdempotencyRecordRepository repository,
            ObjectMapper objectMapper
    ) {
        this.repository = repository;
        this.objectMapper = objectMapper;
    }

    @Transactional(readOnly = true)
    public <T> Optional<IdempotencyResult<T>> find(
            String key,
            String endpoint,
            Object request,
            Class<T> responseType
    ) {
        String requestHash = hash(request);
        return repository.findById(key).map(record -> {
            if (!record.getEndpoint().equals(endpoint)
                    || !record.getRequestHash().equals(requestHash)) {
                throw new IdempotencyConflictException(
                        "Idempotency-Key was already used for a different request."
                );
            }
            try {
                T response = objectMapper.readValue(record.getResponseBody(), responseType);
                return new IdempotencyResult<>(record.getResponseStatus(), response);
            } catch (JsonProcessingException exception) {
                throw new IllegalStateException(
                        "Stored idempotency response could not be decoded.", exception
                );
            }
        });
    }

    @Transactional
    public void store(
            String key,
            String endpoint,
            Object request,
            int responseStatus,
            Object responseBody
    ) {
        try {
            repository.saveAndFlush(new IdempotencyRecord(
                    key,
                    endpoint,
                    hash(request),
                    responseStatus,
                    objectMapper.writeValueAsString(responseBody)
            ));
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Idempotency response could not be serialized.", exception);
        }
    }

    private String hash(Object request) {
        try {
            byte[] body = objectMapper.writeValueAsBytes(request);
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(body);
            return HexFormat.of().formatHex(digest);
        } catch (JsonProcessingException exception) {
            throw new IllegalArgumentException("Idempotency request could not be serialized.", exception);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable.", exception);
        }
    }
}
