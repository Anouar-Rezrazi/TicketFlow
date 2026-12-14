package com.ticketflow.bookingservice;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

@Import(PostgresTestcontainersConfiguration.class)
@SpringBootTest(properties = {"eureka.client.enabled=false",
        "spring.cloud.openfeign.circuitbreaker.enabled=false"})
class BookingServiceApplicationTests {

	@Test
	void contextLoads() {
	}

}
