package com.ticketflow.bookingservice;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest(properties = {"eureka.client.enabled=false",
        "spring.cloud.openfeign.circuitbreaker.enabled=false"})
class BookingServiceApplicationTests {

	@Test
	void contextLoads() {
	}

}
