package com.cafe.events;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;

class EventEnvelopeTest {

    @Test
    void topicsCountIsTenAndDltSuffixWorks() {
        assertThat(Topics.ALL_TOPICS).hasSize(10);
        assertThat(Topics.dlt(Topics.ORDER_EVENTS)).isEqualTo("order.events.DLT");
    }

    @Test
    void envelopeSerializesWithVnOffset() throws Exception {
        Clock fixed = Clock.fixed(Instant.parse("2026-12-18T02:30:00Z"), ZoneOffset.UTC);
        EventEnvelope<String> env = EventEnvelope.of("TEST_EVENT", "order-service", "trace-1", "ok", fixed);

        ObjectMapper mapper = new ObjectMapper()
                .registerModule(new JavaTimeModule())
                .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
        String json = mapper.writeValueAsString(env);

        assertThat(json).contains("+07:00");
        assertThat(json).contains("2026-12-18T09:30:00+07:00");
        assertThat(env.version()).isEqualTo(1);
    }
}

