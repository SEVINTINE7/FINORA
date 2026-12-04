package lk.finora.api.advice;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

import lk.finora.api.ApiApplication;

/**
 * T80 emulator check only: starts the normal API with the advice clock fixed at {@code finora.t80.today} (Colombo
 * noon), so a check-in (day 15 or later) can be shown before the real date gets there. Every other clock is real.
 * Test classpath only; run with {@code ./mvnw spring-boot:test-run
 * -Dspring-boot.run.main-class=lk.finora.api.advice.T80CheckInServer -Dspring-boot.run.profiles=dev
 * -Dspring-boot.run.arguments=--finora.t80.today=2026-11-20}.
 */
public final class T80CheckInServer {
    private T80CheckInServer() {}

    @TestConfiguration(proxyBeanMethods = false)
    static class FixedAdviceClock {
        @Bean @Primary
        AdviceDeliveryService t80FixedClockDelivery(AdviceDeliveryRepository deliveries, AdvicePipelineService pipeline,
                                                    @Value("${finora.t80.today}") String today) {
            ZoneId colombo = ZoneId.of("Asia/Colombo");
            Clock fixed = Clock.fixed(LocalDate.parse(today).atTime(12, 0).atZone(colombo).toInstant(), colombo);
            return new AdviceDeliveryService(deliveries, pipeline, fixed);
        }
    }

    public static void main(String[] args) {
        SpringApplication.from(ApiApplication::main).with(FixedAdviceClock.class).run(args);
    }
}
