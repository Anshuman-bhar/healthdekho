package com.healthdekho;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.DateTimeException;
import java.time.ZoneId;
import org.junit.jupiter.api.Test;

class HealthDekhoApplicationTest {
    @Test void businessClockUsesTheConfiguredZone() {
        assertThat(new HealthDekhoApplication().businessClock("Asia/Kolkata").getZone()).isEqualTo(ZoneId.of("Asia/Kolkata"));
    }

    @Test void anUnknownBusinessZoneFailsStartup() {
        assertThatThrownBy(() -> new HealthDekhoApplication().businessClock("Mars/Olympus")).isInstanceOf(DateTimeException.class);
    }
}
