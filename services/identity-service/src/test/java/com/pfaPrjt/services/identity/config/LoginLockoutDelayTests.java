package com.pfaPrjt.services.identity.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;

import org.junit.jupiter.api.Test;

class LoginLockoutDelayTests {

    private final IdentityProperties.LoginLockout lockout =
            new IdentityProperties.LoginLockout(5, Duration.ofMinutes(1), Duration.ofMinutes(30));

    @Test
    void delayStartsAtTheThresholdDoublesAndIsCapped() {
        assertThat(lockout.delayAfter(4)).isZero();
        assertThat(lockout.delayAfter(5)).isEqualTo(Duration.ofMinutes(1));
        assertThat(lockout.delayAfter(6)).isEqualTo(Duration.ofMinutes(2));
        assertThat(lockout.delayAfter(9)).isEqualTo(Duration.ofMinutes(16));
        assertThat(lockout.delayAfter(10)).isEqualTo(Duration.ofMinutes(30));
        assertThat(lockout.delayAfter(Integer.MAX_VALUE)).isEqualTo(Duration.ofMinutes(30));
    }
}
